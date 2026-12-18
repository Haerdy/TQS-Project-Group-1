import json
import math
import os
import random
import threading
import time
import uuid
from datetime import datetime, timezone

import paho.mqtt.client as mqtt
import yaml

SCHEMA_VERSION = "1.0.0"
BATTERY_DRAIN_PERCENT_PER_KM = 5.0
ARRIVAL_THRESHOLD_KM = 0.05
BATTERY_DEPLETED_FAULT = "BATTERY_DEPLETED"
FAULT_CODES = [
    ("BRAKE_WEAR", "WARNING"),
    ("FLAT_TIRE", "WARNING"),
    ("BATTERY_OVERHEAT", "CRITICAL"),
]


def utc_now_iso() -> str:
    return datetime.now(timezone.utc).strftime("%Y-%m-%dT%H:%M:%SZ")


def parse_utc(ts: str) -> datetime:
    return datetime.fromisoformat(ts.replace("Z", "+00:00"))


def haversine_km(lat1: float, lon1: float, lat2: float, lon2: float) -> float:
    r = 6371.0
    p1, p2 = math.radians(lat1), math.radians(lat2)
    dp = math.radians(lat2 - lat1)
    dl = math.radians(lon2 - lon1)
    a = math.sin(dp / 2) ** 2 + math.cos(p1) * math.cos(p2) * math.sin(dl / 2) ** 2
    return 2 * r * math.atan2(math.sqrt(a), math.sqrt(1 - a))


class VehicleState:
    def __init__(self, vid: str, hub: dict, battery: float):
        self.id = vid
        self.battery = max(0.0, float(battery))
        self.lock_state = "locked"
        self.paused = False
        self.hub_id: str | None = hub["id"]
        self.lat = float(hub["position"]["lat"])
        self.lon = float(hub["position"]["lon"])
        self.speed_kmh = 0.0
        self.fault_code: str | None = None
        self.dest_hub: dict | None = None
        self.dest_coords: tuple[float, float] | None = None
        self.auto_trip = False
        # Seconds spent parked away from a hub (e.g. at a patient's address) since the last trip ended.
        self.parked_away_seconds = 0.0


class FleetSimulator:
    def __init__(self, scenario: dict):
        self.fleet_id: str = scenario["fleetId"]
        sim = scenario.get("simulation", {})
        self.interval = float(sim.get("emissionIntervalSeconds", 5))
        self.rng = random.Random(int(sim.get("seed", 42)))
        self.fault_prob = float(sim.get("faultProbability", 0.0))
        self.drain_per_min = float(sim.get("drainPercentPerMinute", 1.0))
        self.charge_per_min = float(sim.get("chargePercentPerMinute", 0.5))
        self.trip_prob = float(sim.get("tripProbability", 0.0))
        self.ride_speed_kmh = float(sim.get("rideSpeedKmh", 15.0))
        # After a delivery to a patient's address the vehicle waits this long for a new order, then drives
        # back to the nearest hub to recharge (BR8).
        self.return_to_hub_delay_s = float(sim.get("returnToHubDelaySeconds", 10))

        self.hubs = {h["id"]: h for h in scenario.get("hubs", [])}
        self.vehicles: dict[str, VehicleState] = {}
        for v in scenario.get("vehicles", []):
            hub = self.hubs[v["hub"]]
            self.vehicles[v["id"]] = VehicleState(v["id"], hub, v.get("battery", 100.0))

        self.lock = threading.Lock()
        self.client: mqtt.Client | None = None

    def _envelope(self, msg_type: str, vehicle_id: str, data: dict) -> str:
        payload = {
            "schemaVersion": SCHEMA_VERSION,
            "messageId": str(uuid.UUID(int=self.rng.getrandbits(128), version=4)),
            "type": msg_type,
            "timestamp": utc_now_iso(),
            "fleetId": self.fleet_id,
            "vehicleId": vehicle_id,
            "data": data,
        }
        return json.dumps(payload)

    def publish_telemetry(self, v: VehicleState):
        topic = f"fleet/{self.fleet_id}/vehicles/{v.id}/telemetry"
        data = {
            "batteryPercent": round(max(0.0, v.battery), 2),
            "lockState": v.lock_state,
            "position": {"lat": round(v.lat, 6), "lon": round(v.lon, 6)},
            "hubId": v.hub_id,
            "faultCode": v.fault_code,
            "speedKmh": round(v.speed_kmh, 2),
        }
        self.client.publish(topic, self._envelope("telemetry", v.id, data), qos=1, retain=True)

    def publish_event(
        self,
        v: VehicleState,
        event_type: str,
        severity: str,
        fault_code: str | None = None,
        lock_state: str | None = None,
    ):
        topic = f"fleet/{self.fleet_id}/vehicles/{v.id}/events"
        data = {
            "eventType": event_type,
            "severity": severity,
            "faultCode": fault_code,
            "lockState": lock_state,
        }
        self.client.publish(topic, self._envelope("event", v.id, data), qos=1, retain=False)

    def publish_response(
        self,
        vehicle_id: str,
        command_id: str,
        command: str,
        status: str,
        reason: str | None = None,
    ):
        topic = f"fleet/{self.fleet_id}/vehicles/{vehicle_id}/responses"
        data = {
            "commandId": command_id,
            "command": command,
            "status": status,
            "reason": None if status == "COMPLETED" else reason,
        }
        self.client.publish(topic, self._envelope("response", vehicle_id, data), qos=1, retain=False)

    def _pick_other_hub(self, current_hub_id: str | None) -> dict | None:
        candidates = [h for hid, h in self.hubs.items() if hid != current_hub_id]
        return self.rng.choice(candidates) if candidates else None

    def _nearest_hub(self, v: VehicleState) -> dict | None:
        if not self.hubs:
            return None
        return min(
            self.hubs.values(),
            key=lambda h: haversine_km(v.lat, v.lon, float(h["position"]["lat"]), float(h["position"]["lon"])),
        )

    def _set_route_to_hub(self, v: VehicleState, hub: dict | None):
        v.dest_hub = hub
        v.dest_coords = (
            (float(hub["position"]["lat"]), float(hub["position"]["lon"]))
            if hub
            else None
        )

    def _start_trip(
        self,
        v: VehicleState,
        auto: bool,
        dest_lat: float | None = None,
        dest_lon: float | None = None,
    ):
        # Remember the hub the vehicle is leaving before clearing it, so it is never picked as the destination.
        current_hub_id = v.hub_id
        v.lock_state = "unlocked"
        v.paused = False
        v.hub_id = None
        v.speed_kmh = self.ride_speed_kmh
        v.auto_trip = auto
        v.parked_away_seconds = 0.0
        if dest_lat is not None and dest_lon is not None:
            v.dest_coords = (float(dest_lat), float(dest_lon))
            v.dest_hub = None
        else:
            self._set_route_to_hub(v, self._pick_other_hub(current_hub_id))

    def _return_to_nearest_hub(self, v: VehicleState):
        """Send the vehicle back to the nearest hub (recall, or after a delivery to a patient's address).

        The trip is driven with the compartment locked: the vehicle is empty, and a locked vehicle with an
        assigned order still gets an unlock (with the new destination) from the platform.
        """
        hub = self._nearest_hub(v)
        if hub is None:
            return
        if v.hub_id is not None and v.hub_id == hub["id"]:
            # Already parked there: nothing to drive.
            v.dest_hub = None
            v.dest_coords = None
            v.paused = False
            v.speed_kmh = 0.0
            v.lock_state = "locked"
            return
        v.lock_state = "locked"
        v.paused = False
        v.hub_id = None
        v.speed_kmh = self.ride_speed_kmh
        v.auto_trip = True
        v.parked_away_seconds = 0.0
        self._set_route_to_hub(v, hub)

    def _has_active_route(self, v: VehicleState) -> bool:
        return v.dest_coords is not None or v.dest_hub is not None

    def step_vehicle(self, v: VehicleState):
        if v.paused:
            return

        dt_min = self.interval / 60.0
        dt_hours = self.interval / 3600.0

        # Random fault generation
        if v.fault_code is None and self.fault_prob > 0 and self.rng.random() < self.fault_prob:
            code, sev = self.rng.choice(FAULT_CODES)
            v.fault_code = code
            v.speed_kmh = 0.0
            self.publish_event(v, "FAULT_RAISED", sev, fault_code=code)

        # Riding toward destination coordinates or hub
        if self._has_active_route(v) and v.fault_code is None:
            t_lat, t_lon = (
                v.dest_coords
                if v.dest_coords is not None
                else (float(v.dest_hub["position"]["lat"]), float(v.dest_hub["position"]["lon"]))
            )
            dist_km = haversine_km(v.lat, v.lon, t_lat, t_lon)
            step_km = self.ride_speed_kmh * dt_hours
            km_to_travel = min(dist_km, step_km)
            drain_from_distance = km_to_travel * BATTERY_DRAIN_PERCENT_PER_KM
            drain_from_time = self.drain_per_min * dt_min
            v.battery = max(0.0, v.battery - max(drain_from_distance, drain_from_time))

            if v.battery <= 0.0 and dist_km > step_km:
                # Out of battery before the destination: stop and raise a fault, so the platform handles
                # the vehicle as a malfunction instead of waiting for it forever.
                v.speed_kmh = 0.0
                v.fault_code = BATTERY_DEPLETED_FAULT
                self.publish_event(v, "FAULT_RAISED", "CRITICAL", fault_code=BATTERY_DEPLETED_FAULT)
                return

            if dist_km <= step_km or dist_km <= ARRIVAL_THRESHOLD_KM:
                v.lat, v.lon = t_lat, t_lon
                v.hub_id = v.dest_hub["id"] if v.dest_hub is not None else None
                v.dest_hub = None
                v.dest_coords = None
                v.speed_kmh = 0.0
                v.lock_state = "locked"
                v.auto_trip = False
                v.parked_away_seconds = 0.0
            else:
                ratio = step_km / dist_km
                v.lat += (t_lat - v.lat) * ratio
                v.lon += (t_lon - v.lon) * ratio
            return

        # Parked & locked at hub
        if v.lock_state == "locked" and v.hub_id is not None:
            v.battery = min(100.0, v.battery + self.charge_per_min * dt_min)
            if v.fault_code is None and self.trip_prob > 0 and self.rng.random() < self.trip_prob:
                self._start_trip(v, auto=True)
            return

        # Parked & locked away from a hub (after a delivery to a patient's address): wait for a new order,
        # then go back to the nearest hub to recharge.
        if v.lock_state == "locked" and v.hub_id is None and v.fault_code is None:
            v.parked_away_seconds += self.interval
            if v.parked_away_seconds >= self.return_to_hub_delay_s:
                self._return_to_nearest_hub(v)

    def handle_command(self, topic: str, payload_bytes: bytes):
        parts = topic.split("/")
        if len(parts) != 6:
            return
        _, fleet_id, _, vehicle_id, _, action = parts
        if fleet_id != self.fleet_id:
            return

        try:
            msg = json.loads(payload_bytes.decode("utf-8"))
            data = msg.get("data", {})
            command_id = data.get("commandId")
            if not command_id:
                return
        except Exception:
            return

        with self.lock:
            v = self.vehicles.get(vehicle_id)
            if not v:
                self.publish_response(vehicle_id, command_id, action, "REJECTED", "UNKNOWN_VEHICLE")
                return

            expires_at = data.get("expiresAt")
            if expires_at and datetime.now(timezone.utc) > parse_utc(expires_at):
                self.publish_response(vehicle_id, command_id, action, "REJECTED", "EXPIRED")
                return

            if action == "ping":
                self.publish_response(vehicle_id, command_id, action, "COMPLETED")
            elif action == "pause":
                v.paused = True
                v.speed_kmh = 0.0
                print(f"[Simulator] Vehicle {vehicle_id} paused at ({v.lat:.6f}, {v.lon:.6f})", flush=True)
                self.publish_response(vehicle_id, command_id, action, "COMPLETED")
                self.publish_telemetry(v)
            elif action == "resume":
                if v.fault_code is not None:
                    self.publish_response(vehicle_id, command_id, action, "REJECTED", "VEHICLE_FAULT")
                    return
                v.paused = False
                v.speed_kmh = self.ride_speed_kmh if self._has_active_route(v) else 0.0
                print(f"[Simulator] Vehicle {vehicle_id} resumed -> heading to {v.dest_coords or (v.dest_hub['id'] if v.dest_hub else 'none')}", flush=True)
                self.publish_response(vehicle_id, command_id, action, "COMPLETED")
                self.publish_telemetry(v)
            elif action == "unlock":
                if v.fault_code is not None:
                    self.publish_response(vehicle_id, command_id, action, "REJECTED", "VEHICLE_FAULT")
                    return
                dest_lat = data.get("destLat")
                dest_lon = data.get("destLon")
                if dest_lat is not None and dest_lon is not None:
                    self._start_trip(v, auto=False, dest_lat=dest_lat, dest_lon=dest_lon)
                elif v.dest_hub is None and v.dest_coords is None:
                    self._start_trip(v, auto=False)
                else:
                    v.auto_trip = False
                print(f"[Simulator] Vehicle {vehicle_id} unlocked -> heading to {v.dest_coords or (v.dest_hub['id'] if v.dest_hub else 'none')}", flush=True)
                self.publish_response(vehicle_id, command_id, action, "COMPLETED")
                self.publish_telemetry(v)
            elif action == "return":
                # Recall to base (BR12 / US11): abandon the current route and drive to the nearest hub.
                if v.fault_code is not None:
                    self.publish_response(vehicle_id, command_id, action, "REJECTED", "VEHICLE_FAULT")
                    return
                self._return_to_nearest_hub(v)
                print(f"[Simulator] Vehicle {vehicle_id} recalled -> heading to {v.dest_hub['id'] if v.dest_hub else v.hub_id}", flush=True)
                self.publish_response(vehicle_id, command_id, action, "COMPLETED")
                self.publish_telemetry(v)
            elif action == "lock":
                # Locking mid-route would abort the trip: only a vehicle that has arrived can be locked.
                if self._has_active_route(v):
                    self.publish_response(vehicle_id, command_id, action, "REJECTED", "NOT_AT_DESTINATION")
                    return
                v.lock_state = "locked"
                v.speed_kmh = 0.0
                v.dest_coords = None
                v.dest_hub = None
                self.publish_response(vehicle_id, command_id, action, "COMPLETED")
                self.publish_telemetry(v)
            elif action == "repair":
                if v.fault_code is not None:
                    cleared = v.fault_code
                    v.fault_code = None
                    if cleared == BATTERY_DEPLETED_FAULT:
                        # A depleted vehicle cannot drive back: it is towed to the nearest hub to recharge.
                        hub = self._nearest_hub(v)
                        if hub is not None:
                            v.lat = float(hub["position"]["lat"])
                            v.lon = float(hub["position"]["lon"])
                            v.hub_id = hub["id"]
                        v.dest_hub = None
                        v.dest_coords = None
                        v.paused = False
                        v.speed_kmh = 0.0
                        v.lock_state = "locked"
                    self.publish_event(v, "FAULT_CLEARED", "INFO", fault_code=cleared)
                self.publish_response(vehicle_id, command_id, action, "COMPLETED")
                self.publish_telemetry(v)

    def run(self, host: str, port: int):
        self.client = mqtt.Client(mqtt.CallbackAPIVersion.VERSION2, client_id=f"tahelaev-sim-{self.fleet_id[:8]}")

        def on_connect(client, userdata, flags, reason_code, properties):
            sub_topic = f"fleet/{self.fleet_id}/vehicles/+/commands/+"
            client.subscribe(sub_topic, qos=1)
            print(f"[Simulator] Connected to {host}:{port}, subscribed to {sub_topic}", flush=True)

        def on_message(client, userdata, msg):
            self.handle_command(msg.topic, msg.payload)

        self.client.on_connect = on_connect
        self.client.on_message = on_message
        self.client.reconnect_delay_set(min_delay=1, max_delay=30)
        self.client.connect(host, port, keepalive=60)
        self.client.loop_start()

        while True:
            start = time.monotonic()
            with self.lock:
                for v in self.vehicles.values():
                    self.publish_telemetry(v)
                    self.step_vehicle(v)
            elapsed = time.monotonic() - start
            time.sleep(max(0.1, self.interval - elapsed))


if __name__ == "__main__":
    scenario_path = os.getenv("SIMULATOR_SCENARIO_FILE", "/config/scenario.yml")
    mqtt_host = os.getenv("SIMULATOR_MQTT_HOST", "localhost")
    mqtt_port = int(os.getenv("SIMULATOR_MQTT_PORT", "1883"))

    with open(scenario_path, "r", encoding="utf-8") as f:
        scenario_data = yaml.safe_load(f)

    FleetSimulator(scenario_data).run(mqtt_host, mqtt_port)