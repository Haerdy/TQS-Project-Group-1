import json
import runpy
import sys
import types
from datetime import datetime, timedelta, timezone
from pathlib import Path
from unittest.mock import MagicMock, patch

import pytest


def _ensure_optional_dependencies():
    if "paho" not in sys.modules:
        paho_mod = types.ModuleType("paho")
        mqtt_mod = types.ModuleType("paho.mqtt")
        client_mod = types.ModuleType("paho.mqtt.client")
        client_mod.CallbackAPIVersion = types.SimpleNamespace(VERSION2="VERSION2")
        client_mod.Client = MagicMock
        mqtt_mod.client = client_mod
        paho_mod.mqtt = mqtt_mod
        sys.modules["paho"] = paho_mod
        sys.modules["paho.mqtt"] = mqtt_mod
        sys.modules["paho.mqtt.client"] = client_mod

    if "yaml" not in sys.modules:
        yaml_mod = types.ModuleType("yaml")
        yaml_mod.safe_load = lambda f: {}
        sys.modules["yaml"] = yaml_mod


_ensure_optional_dependencies()
sys.path.insert(0, str(Path(__file__).resolve().parent))

import simulator  # noqa: E402
from simulator import FleetSimulator, VehicleState, haversine_km, parse_utc, utc_now_iso  # noqa: E402


FLEET_ID = "11111111-1111-1111-1111-111111111111"
VEHICLE_ID = "22222222-2222-2222-2222-222222222222"


def make_scenario(**sim_overrides):
    sim_cfg = {
        "emissionIntervalSeconds": 6,
        "seed": 42,
        "faultProbability": 0.0,
        "drainPercentPerMinute": 10.0,
        "chargePercentPerMinute": 20.0,
        "tripProbability": 0.0,
        "rideSpeedKmh": 30.0,
    }
    sim_cfg.update(sim_overrides)
    return {
        "fleetId": FLEET_ID,
        "simulation": sim_cfg,
        "hubs": [
            {"id": "hub-a", "position": {"lat": 40.6405, "lon": -8.6538}},
            {"id": "hub-b", "position": {"lat": 40.6495, "lon": -8.6538}},
        ],
        "vehicles": [
            {"id": VEHICLE_ID, "hub": "hub-a", "battery": 80.0},
        ],
    }


def make_sim(**sim_overrides) -> FleetSimulator:
    sim = FleetSimulator(make_scenario(**sim_overrides))
    sim.client = MagicMock()
    return sim


def command_payload(command_id="cmd-1", expires_at=None):
    data = {"commandId": command_id}
    if expires_at is not None:
        data["expiresAt"] = expires_at
    return json.dumps({"schemaVersion": "1.0.0", "data": data}).encode("utf-8")


# --- Utility tests ---


def test_utc_now_iso_and_parse_utc():
    ts = utc_now_iso()
    assert ts.endswith("Z")
    parsed = parse_utc(ts)
    assert parsed.tzinfo == timezone.utc


def test_haversine_km_zero_and_known_distance():
    assert haversine_km(40.6405, -8.6538, 40.6405, -8.6538) == pytest.approx(0.0)
    dist = haversine_km(40.6405, -8.6538, 40.6495, -8.6538)
    assert 0.9 < dist < 1.1


# --- Initialization & Envelope tests ---


def test_init_loads_hubs_and_vehicles():
    sim = make_sim()
    assert sim.fleet_id == FLEET_ID
    assert set(sim.hubs.keys()) == {"hub-a", "hub-b"}
    v = sim.vehicles[VEHICLE_ID]
    assert isinstance(v, VehicleState)
    assert v.battery == 80.0
    assert v.lock_state == "locked"
    assert v.hub_id == "hub-a"
    assert v.speed_kmh == 0.0
    assert v.dest_hub is None
    assert v.fault_code is None


def test_init_with_empty_optional_sections_uses_defaults():
    sim = FleetSimulator({"fleetId": FLEET_ID})
    assert sim.fleet_id == FLEET_ID
    assert sim.interval == 5.0
    assert sim.fault_prob == 0.0
    assert sim.drain_per_min == 1.0
    assert sim.charge_per_min == 0.5
    assert sim.trip_prob == 0.0
    assert sim.ride_speed_kmh == 15.0
    assert sim.hubs == {}
    assert sim.vehicles == {}


def test_main_entrypoint_loads_scenario_and_runs(tmp_path):
    scenario_file = tmp_path / "scenario.yml"
    scenario_file.write_text("fleetId: test\n", encoding="utf-8")
    scenario_data = make_scenario()
    mock_client = MagicMock()

    with patch.dict(
        "os.environ",
        {
            "SIMULATOR_SCENARIO_FILE": str(scenario_file),
            "SIMULATOR_MQTT_HOST": "test-broker",
            "SIMULATOR_MQTT_PORT": "1884",
        },
    ), patch.object(simulator.yaml, "safe_load", return_value=scenario_data), \
         patch.object(simulator.mqtt, "Client", return_value=mock_client), \
         patch("time.sleep", side_effect=StopIteration):
        with pytest.raises(StopIteration):
            runpy.run_path(str(Path(__file__).resolve().parent / "simulator.py"), run_name="__main__")

    mock_client.connect.assert_called_once_with("test-broker", 1884, keepalive=60)


def test_publish_telemetry_event_and_response_formats():
    sim = make_sim()
    v = sim.vehicles[VEHICLE_ID]

    sim.publish_telemetry(v)
    topic = sim.client.publish.call_args.args[0]
    raw = sim.client.publish.call_args.args[1]
    kwargs = sim.client.publish.call_args.kwargs
    assert topic == f"fleet/{FLEET_ID}/vehicles/{VEHICLE_ID}/telemetry"
    assert kwargs == {"qos": 1, "retain": True}
    msg = json.loads(raw)
    assert msg["schemaVersion"] == "1.0.0"
    assert msg["type"] == "telemetry"
    assert msg["fleetId"] == FLEET_ID
    assert msg["vehicleId"] == VEHICLE_ID
    assert msg["data"]["batteryPercent"] == 80.0
    assert msg["data"]["lockState"] == "locked"
    assert msg["data"]["hubId"] == "hub-a"

    sim.publish_event(v, "FAULT_RAISED", "WARNING", fault_code="BRAKE_WEAR")
    topic = sim.client.publish.call_args.args[0]
    raw = sim.client.publish.call_args.args[1]
    kwargs = sim.client.publish.call_args.kwargs
    assert topic == f"fleet/{FLEET_ID}/vehicles/{VEHICLE_ID}/events"
    assert kwargs == {"qos": 1, "retain": False}
    assert json.loads(raw)["data"]["eventType"] == "FAULT_RAISED"

    sim.publish_response(VEHICLE_ID, "cmd-99", "ping", "REJECTED", reason="EXPIRED")
    topic = sim.client.publish.call_args.args[0]
    raw = sim.client.publish.call_args.args[1]
    assert topic == f"fleet/{FLEET_ID}/vehicles/{VEHICLE_ID}/responses"
    resp = json.loads(raw)
    assert resp["data"] == {"commandId": "cmd-99", "command": "ping", "status": "REJECTED", "reason": "EXPIRED"}

    sim.publish_response(VEHICLE_ID, "cmd-100", "ping", "COMPLETED", reason="IGNORED")
    resp = json.loads(sim.client.publish.call_args.args[1])
    assert resp["data"] == {"commandId": "cmd-100", "command": "ping", "status": "COMPLETED", "reason": None}


# --- step_vehicle tests ---


def test_step_vehicle_charges_at_hub_and_caps_at_100():
    sim = make_sim(chargePercentPerMinute=20.0, emissionIntervalSeconds=60)
    v = sim.vehicles[VEHICLE_ID]
    v.battery = 90.0

    sim.step_vehicle(v)
    assert v.battery == 100.0


def test_step_vehicle_auto_trip_starts_when_trip_probability_is_one():
    sim = make_sim(tripProbability=1.0)
    v = sim.vehicles[VEHICLE_ID]

    sim.step_vehicle(v)
    assert v.lock_state == "unlocked"
    assert v.hub_id is None
    assert v.dest_hub["id"] == "hub-b"
    assert v.speed_kmh == 30.0
    assert v.auto_trip is True


def test_step_vehicle_moves_toward_destination_and_arrives():
    # ~1.00075 km between hub-a and hub-b; at 36 km/h and 60s interval -> 0.6 km per step (exact 2 steps)
    sim = make_sim(emissionIntervalSeconds=60, rideSpeedKmh=36.0, drainPercentPerMinute=1.0)
    v = sim.vehicles[VEHICLE_ID]
    sim._start_trip(v, auto=False)

    # Step 1: 0.6 km covered, still en route; distance drain (0.6 km * 5 %/km = 3 %) beats time drain (1 %)
    sim.step_vehicle(v)
    assert v.dest_hub["id"] == "hub-b"
    assert v.hub_id is None
    assert 40.6405 < v.lat < 40.6495
    assert v.battery == pytest.approx(77.0)

    # Step 2: remaining ~0.40075 km <= 0.6 km, arrives at hub-b
    sim.step_vehicle(v)
    assert v.dest_hub is None
    assert v.hub_id == "hub-b"
    assert v.lat == pytest.approx(40.6495)
    assert v.lon == pytest.approx(-8.6538)
    assert v.speed_kmh == 0.0
    assert v.lock_state == "locked"
    assert v.auto_trip is False
    assert v.battery == pytest.approx(77.0 - 0.40075 * 5.0, abs=0.01)


def test_step_vehicle_with_active_fault_at_hub_does_not_start_trip():
    sim = make_sim(tripProbability=1.0, faultProbability=0.0)
    v = sim.vehicles[VEHICLE_ID]
    v.fault_code = "BRAKE_WEAR"

    sim.step_vehicle(v)
    assert v.dest_hub is None
    assert v.hub_id == "hub-a"
    assert v.lock_state == "locked"
    assert v.speed_kmh == 0.0


def test_step_vehicle_raises_fault_if_battery_hits_zero_before_destination():
    sim = make_sim(emissionIntervalSeconds=60, rideSpeedKmh=5.0, drainPercentPerMinute=100.0)
    v = sim.vehicles[VEHICLE_ID]
    sim._start_trip(v, auto=False)

    sim.step_vehicle(v)
    assert v.battery == 0.0
    assert v.hub_id is None
    assert v.dest_hub["id"] == "hub-b"
    assert v.speed_kmh == 0.0
    assert v.fault_code == simulator.BATTERY_DEPLETED_FAULT
    topic, raw = sim.client.publish.call_args.args
    assert topic.endswith("/events")
    event = json.loads(raw)["data"]
    assert event["eventType"] == "FAULT_RAISED"
    assert event["severity"] == "CRITICAL"
    assert event["faultCode"] == "BATTERY_DEPLETED"

    # A faulted vehicle stays where it is on the next tick
    lat_before = v.lat
    sim.step_vehicle(v)
    assert v.lat == lat_before


def test_repair_of_depleted_vehicle_tows_it_to_nearest_hub():
    sim = make_sim()
    v = sim.vehicles[VEHICLE_ID]
    v.hub_id = None
    v.lat, v.lon = 40.6480, -8.6538  # closer to hub-b
    v.battery = 0.0
    v.fault_code = simulator.BATTERY_DEPLETED_FAULT
    sim._set_route_to_hub(v, sim.hubs["hub-a"])

    sim.handle_command(f"fleet/{FLEET_ID}/vehicles/{VEHICLE_ID}/commands/repair", command_payload("c-tow"))

    assert v.fault_code is None
    assert v.hub_id == "hub-b"
    assert (v.lat, v.lon) == (40.6495, -8.6538)
    assert v.dest_hub is None and v.dest_coords is None
    assert v.lock_state == "locked"
    sim.step_vehicle(v)
    assert v.battery > 0.0


def test_step_vehicle_fault_generation_stops_vehicle_and_publishes_event():
    sim = make_sim(faultProbability=1.0)
    v = sim.vehicles[VEHICLE_ID]
    sim._start_trip(v, auto=False)

    sim.step_vehicle(v)
    assert v.fault_code in {code for code, _ in simulator.FAULT_CODES}
    assert v.speed_kmh == 0.0
    topic, raw = sim.client.publish.call_args.args
    assert topic.endswith("/events")
    assert json.loads(raw)["data"]["eventType"] == "FAULT_RAISED"


# --- handle_command tests ---


def test_handle_command_ignores_malformed_or_other_fleet_messages():
    sim = make_sim()
    sim.handle_command("invalid/topic", b"{}")
    sim.handle_command(f"fleet/other-fleet/vehicles/{VEHICLE_ID}/commands/ping", command_payload())
    sim.handle_command(f"fleet/{FLEET_ID}/vehicles/{VEHICLE_ID}/commands/ping", b"not-json")
    sim.handle_command(f"fleet/{FLEET_ID}/vehicles/{VEHICLE_ID}/commands/ping", json.dumps({"data": {}}).encode())
    sim.client.publish.assert_not_called()


def test_handle_command_unknown_vehicle_and_expired():
    sim = make_sim()
    sim.handle_command(f"fleet/{FLEET_ID}/vehicles/unknown-id/commands/ping", command_payload("c1"))
    resp = json.loads(sim.client.publish.call_args.args[1])
    assert resp["data"] == {"commandId": "c1", "command": "ping", "status": "REJECTED", "reason": "UNKNOWN_VEHICLE"}

    past = (datetime.now(timezone.utc) - timedelta(minutes=5)).strftime("%Y-%m-%dT%H:%M:%SZ")
    sim.handle_command(f"fleet/{FLEET_ID}/vehicles/{VEHICLE_ID}/commands/ping", command_payload("c2", expires_at=past))
    resp = json.loads(sim.client.publish.call_args.args[1])
    assert resp["data"] == {"commandId": "c2", "command": "ping", "status": "REJECTED", "reason": "EXPIRED"}


def test_handle_command_ping_unlock_lock_and_repair():
    sim = make_sim()
    v = sim.vehicles[VEHICLE_ID]

    # ping
    sim.handle_command(f"fleet/{FLEET_ID}/vehicles/{VEHICLE_ID}/commands/ping", command_payload("c-ping"))
    assert json.loads(sim.client.publish.call_args.args[1])["data"]["status"] == "COMPLETED"

    # unlock starts trip and emits telemetry
    sim.handle_command(f"fleet/{FLEET_ID}/vehicles/{VEHICLE_ID}/commands/unlock", command_payload("c-unlock"))
    assert v.lock_state == "unlocked"
    assert v.dest_hub["id"] == "hub-b"
    assert v.auto_trip is False

    # unlock again while en route keeps dest_hub and clears auto_trip
    v.auto_trip = True
    sim.handle_command(f"fleet/{FLEET_ID}/vehicles/{VEHICLE_ID}/commands/unlock", command_payload("c-unlock-2"))
    assert v.auto_trip is False

    # lock while the route is still active is rejected and does not abort the trip
    sim.handle_command(f"fleet/{FLEET_ID}/vehicles/{VEHICLE_ID}/commands/lock", command_payload("c-lock-fail"))
    resp = json.loads(sim.client.publish.call_args.args[1])
    assert resp["data"]["reason"] == "NOT_AT_DESTINATION"
    assert v.dest_hub["id"] == "hub-b"
    assert v.lock_state == "unlocked"

    # arrived at hub: lock succeeds
    v.hub_id = "hub-b"
    v.dest_hub = None
    v.dest_coords = None
    sim.handle_command(f"fleet/{FLEET_ID}/vehicles/{VEHICLE_ID}/commands/lock", command_payload("c-lock-ok"))
    assert v.lock_state == "locked"
    assert v.speed_kmh == 0.0

    # unlock rejected when faulted, then repair clears fault
    v.fault_code = "FLAT_TIRE"
    sim.handle_command(f"fleet/{FLEET_ID}/vehicles/{VEHICLE_ID}/commands/unlock", command_payload("c-unlock-fault"))
    resp = json.loads(sim.client.publish.call_args.args[1])
    assert resp["data"] == {"commandId": "c-unlock-fault", "command": "unlock", "status": "REJECTED", "reason": "VEHICLE_FAULT"}

    sim.handle_command(f"fleet/{FLEET_ID}/vehicles/{VEHICLE_ID}/commands/repair", command_payload("c-repair"))
    assert v.fault_code is None
    published_topics = [call.args[0] for call in sim.client.publish.call_args_list]
    assert any(t.endswith("/events") for t in published_topics)

    # repair when no fault is active does not publish FAULT_CLEARED event
    sim.client.publish.reset_mock()
    sim.handle_command(f"fleet/{FLEET_ID}/vehicles/{VEHICLE_ID}/commands/repair", command_payload("c-repair-noop"))
    noop_topics = [call.args[0] for call in sim.client.publish.call_args_list]
    assert not any(t.endswith("/events") for t in noop_topics)
    assert any(t.endswith("/responses") for t in noop_topics)
    assert any(t.endswith("/telemetry") for t in noop_topics)


def test_start_trip_never_picks_the_hub_the_vehicle_is_parked_at():
    for seed in range(20):
        sim = make_sim(seed=seed)
        v = sim.vehicles[VEHICLE_ID]
        sim._start_trip(v, auto=False)
        assert v.dest_hub["id"] == "hub-b"
        assert v.dest_coords == (40.6495, -8.6538)


def test_unlock_with_destination_coordinates_drives_there_and_parks_locked():
    sim = make_sim(emissionIntervalSeconds=60, rideSpeedKmh=120.0)
    v = sim.vehicles[VEHICLE_ID]
    payload = json.dumps({"data": {"commandId": "c-dest", "destLat": 40.6440, "destLon": -8.6500}}).encode()

    sim.handle_command(f"fleet/{FLEET_ID}/vehicles/{VEHICLE_ID}/commands/unlock", payload)
    assert v.dest_coords == (40.6440, -8.6500)
    assert v.dest_hub is None
    assert v.lock_state == "unlocked"
    assert v.hub_id is None

    sim.step_vehicle(v)
    assert (v.lat, v.lon) == (40.6440, -8.6500)
    assert v.dest_coords is None
    assert v.hub_id is None
    assert v.lock_state == "locked"

    # the platform's lock after the delivery is accepted at the patient's address
    sim.handle_command(f"fleet/{FLEET_ID}/vehicles/{VEHICLE_ID}/commands/lock", command_payload("c-lock"))
    resp = json.loads(sim.client.publish.call_args_list[-2].args[1])
    assert resp["data"]["status"] == "COMPLETED"


def test_vehicle_returns_to_nearest_hub_after_delivery_and_recharges():
    sim = make_sim(emissionIntervalSeconds=6, returnToHubDelaySeconds=12, rideSpeedKmh=600.0)
    v = sim.vehicles[VEHICLE_ID]
    v.hub_id = None
    v.lat, v.lon = 40.6480, -8.6538  # parked at a patient's address, closer to hub-b
    v.battery = 15.0

    sim.step_vehicle(v)  # 6 s parked: still waiting for a new order
    assert not sim._has_active_route(v)
    assert v.battery == 15.0

    sim.step_vehicle(v)  # 12 s parked: heads back to the nearest hub, compartment locked
    assert v.dest_hub["id"] == "hub-b"
    assert v.lock_state == "locked"
    assert v.speed_kmh == 600.0

    sim.step_vehicle(v)  # arrives
    assert v.hub_id == "hub-b"
    assert not sim._has_active_route(v)
    battery_on_arrival = v.battery

    sim.step_vehicle(v)  # charges at the hub
    assert v.battery > battery_on_arrival


def test_new_unlock_while_parked_at_patient_address_cancels_the_return():
    sim = make_sim(emissionIntervalSeconds=6, returnToHubDelaySeconds=12)
    v = sim.vehicles[VEHICLE_ID]
    v.hub_id = None
    v.lat, v.lon = 40.6480, -8.6538
    sim.step_vehicle(v)
    payload = json.dumps({"data": {"commandId": "c-next", "destLat": 40.6300, "destLon": -8.6600}}).encode()

    sim.handle_command(f"fleet/{FLEET_ID}/vehicles/{VEHICLE_ID}/commands/unlock", payload)
    sim.step_vehicle(v)
    sim.step_vehicle(v)

    assert v.dest_hub is None
    assert v.dest_coords == (40.6300, -8.6600)
    assert v.lock_state == "unlocked"


def test_return_command_recalls_vehicle_to_nearest_hub():
    sim = make_sim()
    v = sim.vehicles[VEHICLE_ID]
    payload = json.dumps({"data": {"commandId": "c-go", "destLat": 40.6300, "destLon": -8.6600}}).encode()
    sim.handle_command(f"fleet/{FLEET_ID}/vehicles/{VEHICLE_ID}/commands/unlock", payload)
    v.lat, v.lon = 40.6480, -8.6538
    v.paused = True

    sim.handle_command(f"fleet/{FLEET_ID}/vehicles/{VEHICLE_ID}/commands/return", command_payload("c-return"))

    assert v.dest_hub["id"] == "hub-b"
    assert v.paused is False
    assert v.speed_kmh == 30.0
    resp = json.loads(sim.client.publish.call_args_list[-2].args[1])
    assert resp["data"] == {"commandId": "c-return", "command": "return", "status": "COMPLETED", "reason": None}


def test_return_command_at_nearest_hub_stays_parked_and_is_rejected_when_faulted():
    sim = make_sim()
    v = sim.vehicles[VEHICLE_ID]

    sim.handle_command(f"fleet/{FLEET_ID}/vehicles/{VEHICLE_ID}/commands/return", command_payload("c-r1"))
    assert v.hub_id == "hub-a"
    assert not sim._has_active_route(v)
    assert v.lock_state == "locked"

    v.fault_code = "FLAT_TIRE"
    sim.handle_command(f"fleet/{FLEET_ID}/vehicles/{VEHICLE_ID}/commands/return", command_payload("c-r2"))
    resp = json.loads(sim.client.publish.call_args.args[1])
    assert resp["data"]["reason"] == "VEHICLE_FAULT"


def test_pause_stops_vehicle_and_resume_continues_route():
    sim = make_sim(emissionIntervalSeconds=60, rideSpeedKmh=36.0)
    v = sim.vehicles[VEHICLE_ID]
    sim._start_trip(v, auto=False)

    sim.handle_command(f"fleet/{FLEET_ID}/vehicles/{VEHICLE_ID}/commands/pause", command_payload("c-pause"))
    assert v.paused is True
    assert v.speed_kmh == 0.0
    position = (v.lat, v.lon)
    battery = v.battery
    sim.step_vehicle(v)
    assert (v.lat, v.lon) == position
    assert v.battery == battery

    sim.handle_command(f"fleet/{FLEET_ID}/vehicles/{VEHICLE_ID}/commands/resume", command_payload("c-resume"))
    assert v.paused is False
    assert v.speed_kmh == 36.0
    sim.step_vehicle(v)
    assert v.lat > position[0]


def test_resume_is_rejected_when_faulted_and_has_zero_speed_without_route():
    sim = make_sim()
    v = sim.vehicles[VEHICLE_ID]
    v.paused = True

    sim.handle_command(f"fleet/{FLEET_ID}/vehicles/{VEHICLE_ID}/commands/resume", command_payload("c-res"))
    assert v.paused is False
    assert v.speed_kmh == 0.0

    v.paused = True
    v.fault_code = "BRAKE_WEAR"
    sim.handle_command(f"fleet/{FLEET_ID}/vehicles/{VEHICLE_ID}/commands/resume", command_payload("c-res-2"))
    resp = json.loads(sim.client.publish.call_args.args[1])
    assert resp["data"]["reason"] == "VEHICLE_FAULT"
    assert v.paused is True


def test_run_connects_subscribes_and_steps_loop():
    sim = FleetSimulator(make_scenario())
    mock_client = MagicMock()

    with patch.object(simulator.mqtt, "Client", return_value=mock_client), \
         patch.object(simulator.time, "sleep", side_effect=StopIteration):
        with pytest.raises(StopIteration):
            sim.run("broker", 1883)

    mock_client.connect.assert_called_once_with("broker", 1883, keepalive=60)
    mock_client.loop_start.assert_called_once()

    # Trigger on_connect and on_message callbacks
    mock_client.on_connect(mock_client, None, None, 0, None)
    mock_client.subscribe.assert_called_once_with(f"fleet/{FLEET_ID}/vehicles/+/commands/+", qos=1)

    fake_msg = types.SimpleNamespace(
        topic=f"fleet/{FLEET_ID}/vehicles/{VEHICLE_ID}/commands/ping",
        payload=command_payload("c-cb"),
    )
    mock_client.on_message(mock_client, None, fake_msg)
    assert any(call.args[0].endswith("/responses") for call in mock_client.publish.call_args_list)
