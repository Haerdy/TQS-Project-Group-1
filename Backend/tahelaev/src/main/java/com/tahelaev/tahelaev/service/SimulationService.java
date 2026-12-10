package com.tahelaev.tahelaev.service;

import com.tahelaev.tahelaev.domain.Location;
import com.tahelaev.tahelaev.domain.Parcel;
import com.tahelaev.tahelaev.domain.Refrigerated;
import com.tahelaev.tahelaev.domain.Robot;
import com.tahelaev.tahelaev.dto.LocationDto;
import com.tahelaev.tahelaev.dto.MalfunctionEventDto;
import com.tahelaev.tahelaev.dto.RobotDto;
import com.tahelaev.tahelaev.dto.RobotTelemetryDto;
import com.tahelaev.tahelaev.dto.SimulationRouteRequestDto;
import com.tahelaev.tahelaev.dto.SimulationStartRequestDto;
import com.tahelaev.tahelaev.dto.SimulationStatusDto;
import com.tahelaev.tahelaev.dto.SimulationTickResultDto;
import com.tahelaev.tahelaev.enums.AlertType;
import com.tahelaev.tahelaev.enums.ParcelStatus;
import com.tahelaev.tahelaev.enums.RobotLifecycle;
import com.tahelaev.tahelaev.enums.RobotStatus;
import com.tahelaev.tahelaev.exception.BadRequestException;
import com.tahelaev.tahelaev.exception.ResourceNotFoundException;
import com.tahelaev.tahelaev.repository.RobotRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class SimulationService {

    public static final double DEFAULT_DISTANCE_STEP_KM = 0.25;
    public static final float CHARGE_STEP_PER_TICK = 10.0f;
    public static final double DEFAULT_MALFUNCTION_PROBABILITY = 0.01;
    private static final float LOW_BATTERY_THRESHOLD = 20.0f;
    private static final float BATTERY_DRAIN_PER_KM = 5.0f;
    private static final double DEFAULT_LAT = 40.6300;
    private static final double DEFAULT_LON = -8.6500;
    private static final double KM_PER_DEGREE_LAT = 111.0;

    private final RobotRepository robotRepository;
    private final RobotService robotService;
    private final AlertService alertService;
    private final DispatchService dispatchService;

    @Value("${tahelaev.simulation.tick-ms:2000}")
    private long tickIntervalMs = 2000L;

    private volatile boolean running = false;
    private long seed = 42L;
    private Random random = new Random(42L);
    private long currentTick = 0L;
    private double malfunctionProbabilityPerTick = DEFAULT_MALFUNCTION_PROBABILITY;

    private final Map<UUID, RoutePlan> activeRoutes = new LinkedHashMap<>();
    private final List<MalfunctionEventDto> malfunctionHistory = new ArrayList<>();

    public synchronized SimulationStatusDto start(SimulationStartRequestDto request) {
        long requestedSeed = (request != null && request.getSeed() != null) ? request.getSeed() : 42L;
        double probability = (request != null && request.getMalfunctionProbabilityPerTick() != null)
                ? request.getMalfunctionProbabilityPerTick()
                : DEFAULT_MALFUNCTION_PROBABILITY;

        if (probability < 0.0 || probability > 1.0) {
            throw new BadRequestException("Malfunction probability must be between 0.0 and 1.0");
        }

        this.seed = requestedSeed;
        this.random = new Random(requestedSeed);
        this.currentTick = 0L;
        this.malfunctionProbabilityPerTick = probability;
        this.malfunctionHistory.clear();
        this.running = true;

        return getStatus();
    }

    public synchronized SimulationStatusDto stop() {
        this.running = false;
        return getStatus();
    }

    public synchronized SimulationStatusDto reset(Long seed, Double malfunctionProbability) {
        this.running = false;
        this.activeRoutes.clear();
        this.malfunctionHistory.clear();
        this.currentTick = 0L;
        this.seed = seed != null ? seed : 42L;
        this.random = new Random(this.seed);
        if (malfunctionProbability != null) {
            if (malfunctionProbability < 0.0 || malfunctionProbability > 1.0) {
                throw new BadRequestException("Malfunction probability must be between 0.0 and 1.0");
            }
            this.malfunctionProbabilityPerTick = malfunctionProbability;
        }
        return getStatus();
    }

    public synchronized SimulationStatusDto getStatus() {
        return SimulationStatusDto.builder()
                .running(running)
                .seed(seed)
                .currentTick(currentTick)
                .tickIntervalMs(tickIntervalMs)
                .malfunctionProbabilityPerTick(malfunctionProbabilityPerTick)
                .activeRoutes((int) activeRoutes.values().stream().filter(r -> !r.arrived).count())
                .malfunctionEvents(List.copyOf(malfunctionHistory))
                .build();
    }

    @Transactional
    public synchronized RobotDto assignRoute(UUID robotId, SimulationRouteRequestDto request) {
        Robot robot = robotRepository.findById(robotId)
                .orElseThrow(() -> new ResourceNotFoundException("Robot not found with id: " + robotId));

        if (robot.getLifecycle() != RobotLifecycle.ACTIVE) {
            throw new IllegalStateException("Only active robots can be assigned a simulated route");
        }

        LocationDto originDto = request.getOrigin();
        LocationDto destDto = request.getDestination();
        if (originDto == null || destDto == null
                || originDto.getLatitude() == null || originDto.getLongitude() == null
                || destDto.getLatitude() == null || destDto.getLongitude() == null) {
            throw new BadRequestException("Origin and destination coordinates are required");
        }

        double distanceKm = request.getTotalDistanceKm() != null
                ? request.getTotalDistanceKm()
                : Math.max(0.1, haversineKm(originDto.getLatitude(), originDto.getLongitude(),
                destDto.getLatitude(), destDto.getLongitude()));

        if (distanceKm <= 0) {
            throw new BadRequestException("Route distance must be greater than 0");
        }

        Location origin = new Location(originDto.getLatitude(), originDto.getLongitude());
        Location destination = new Location(destDto.getLatitude(), destDto.getLongitude());

        activeRoutes.put(robotId, new RoutePlan(origin, destination, distanceKm));
        robot.setLocation(new Location(origin.getLatitude(), origin.getLongitude()));
        robot.setStatus(RobotStatus.EN_ROUTE);

        return robotService.toDto(robotRepository.save(robot));
    }

    @Scheduled(fixedRateString = "${tahelaev.simulation.tick-ms:2000}")
    @Transactional
    public void scheduledTick() {
        if (!running) {
            return;
        }
        tick();
    }

    @Transactional
    public synchronized SimulationTickResultDto advanceTicks(int count) {
        if (count < 1) {
            throw new BadRequestException("Tick count must be at least 1");
        }
        SimulationTickResultDto lastResult = null;
        List<MalfunctionEventDto> aggregatedMalfunctions = new ArrayList<>();
        for (int i = 0; i < count; i++) {
            lastResult = tick();
            aggregatedMalfunctions.addAll(lastResult.getNewMalfunctions());
        }
        return SimulationTickResultDto.builder()
                .tickNumber(lastResult.getTickNumber())
                .robots(lastResult.getRobots())
                .newMalfunctions(aggregatedMalfunctions)
                .build();
    }

    @Transactional
    public synchronized SimulationTickResultDto tick() {
        currentTick++;
        List<MalfunctionEventDto> tickMalfunctions = new ArrayList<>();

        List<Robot> robots = new ArrayList<>(robotRepository.findAll());
        robots.sort(Comparator
                .comparing((Robot r) -> r.getId() != null ? r.getId().toString() : "")
                .thenComparing(r -> r.getName() != null ? r.getName() : ""));

        List<RobotDto> updatedDtos = new ArrayList<>(robots.size());

        for (Robot robot : robots) {
            // US05 Scenario 6: Robots that are not Active are not simulated
            if (robot.getLifecycle() != RobotLifecycle.ACTIVE) {
                updatedDtos.add(robotService.toDto(robot));
                continue;
            }

            // Offline or Paused robots do not move
            if (robot.getStatus() == RobotStatus.OFFLINE || robot.getStatus() == RobotStatus.PAUSED) {
                updatedDtos.add(robotService.toDto(robot));
                continue;
            }

            // US05 Scenario 3 & BR8: Charging progression and Idle -> Charging below 20%
            if (robot.getStatus() == RobotStatus.CHARGING) {
                float currentBattery = robot.getBattery() != null ? robot.getBattery() : 0.0f;
                float charged = Math.min(100.0f, currentBattery + CHARGE_STEP_PER_TICK);
                robot.setBattery(charged);
                if (charged >= 100.0f) {
                    robot.setStatus(RobotStatus.IDLE);
                }
            } else if (robot.getStatus() == RobotStatus.IDLE && getBatterySafe(robot) < LOW_BATTERY_THRESHOLD) {
                raiseAlertSafe(robot, AlertType.LOW_BATTERY,
                        String.format("Low battery: %s (%.0f %%)", robot.getName(), getBatterySafe(robot)),
                        getBatterySafe(robot));
                robot.setStatus(RobotStatus.CHARGING);
            } else {
                ensureRouteIfAssignedParcel(robot);

                if (robot.getStatus() == RobotStatus.EN_ROUTE) {
                    if (malfunctionProbabilityPerTick > 0.0 && random.nextDouble() < malfunctionProbabilityPerTick) {
                        MalfunctionEventDto event = applyMalfunction(robot, "Simulated malfunction");
                        tickMalfunctions.add(event);
                        updatedDtos.add(robotService.toDto(robotRepository.save(robot)));
                        continue;
                    }
                    advanceRobotMovement(robot);
                }
            }

            // US05 Scenario 4 & BR9: Simulate refrigerated compartment temperature
            if (robot instanceof Refrigerated refrigerated && robot.getStatus() != RobotStatus.OFFLINE) {
                simulateRefrigeratedTemperature(refrigerated);
            }

            updatedDtos.add(robotService.toDto(robotRepository.save(robot)));
        }

        return SimulationTickResultDto.builder()
                .tickNumber(currentTick)
                .robots(updatedDtos)
                .newMalfunctions(tickMalfunctions)
                .build();
    }

    @Transactional
    public synchronized MalfunctionEventDto injectMalfunction(UUID robotId, String reason) {
        Robot robot = robotRepository.findById(robotId)
                .orElseThrow(() -> new ResourceNotFoundException("Robot not found with id: " + robotId));

        String effectiveReason = (reason != null && !reason.isBlank()) ? reason.trim() : "Injected malfunction";
        MalfunctionEventDto event = applyMalfunction(robot, effectiveReason);
        robotRepository.save(robot);
        return event;
    }

    @Transactional
    public RobotDto reportSimulatedTemperature(UUID robotId, float tempC) {
        RobotTelemetryDto telemetry = RobotTelemetryDto.builder()
                .currentTempC(tempC)
                .build();
        return robotService.updateTelemetry(robotId, telemetry);
    }

    public synchronized List<MalfunctionEventDto> getMalfunctionHistory() {
        return List.copyOf(malfunctionHistory);
    }

    private void ensureRouteIfAssignedParcel(Robot robot) {
        if (robot.getCurrentParcel() == null || activeRoutes.containsKey(robot.getId())) {
            return;
        }
        Parcel parcel = robot.getCurrentParcel();
        if (parcel.getStatus() == ParcelStatus.ASSIGNED || parcel.getStatus() == ParcelStatus.IN_TRANSIT) {
            double distanceKm = (parcel.getDeliveryCost() != null && parcel.getDeliveryCost().getDistanceKm() > 0)
                    ? parcel.getDeliveryCost().getDistanceKm()
                    : 2.0;

            double startLat = robot.getLocation() != null && robot.getLocation().getLatitude() != null
                    ? robot.getLocation().getLatitude()
                    : DEFAULT_LAT;
            double startLon = robot.getLocation() != null && robot.getLocation().getLongitude() != null
                    ? robot.getLocation().getLongitude()
                    : DEFAULT_LON;

            double destLat = startLat + (distanceKm / KM_PER_DEGREE_LAT);
            Location origin = new Location(startLat, startLon);
            Location destination = new Location(destLat, startLon);

            activeRoutes.put(robot.getId(), new RoutePlan(origin, destination, distanceKm));
            robot.setLocation(new Location(startLat, startLon));
            robot.setStatus(RobotStatus.EN_ROUTE);
        }
    }

    private void advanceRobotMovement(Robot robot) {
        RoutePlan plan = activeRoutes.get(robot.getId());
        double stepKm;

        if (plan != null && !plan.arrived) {
            double remainingKm = Math.max(0.0, plan.totalDistanceKm - plan.distanceTraveledKm);
            stepKm = Math.min(remainingKm, DEFAULT_DISTANCE_STEP_KM);
            plan.distanceTraveledKm += stepKm;

            double progress = Math.min(1.0, plan.distanceTraveledKm / plan.totalDistanceKm);
            double newLat = plan.origin.getLatitude()
                    + (plan.destination.getLatitude() - plan.origin.getLatitude()) * progress;
            double newLon = plan.origin.getLongitude()
                    + (plan.destination.getLongitude() - plan.origin.getLongitude()) * progress;

            robot.setLocation(new Location(round6(newLat), round6(newLon)));

            if (progress >= 1.0 - 1e-9) {
                plan.arrived = true;
                robot.setLocation(new Location(plan.destination.getLatitude(), plan.destination.getLongitude()));
            }
        } else {
            // Free-roaming deterministic step when EN_ROUTE without an explicit RoutePlan
            stepKm = DEFAULT_DISTANCE_STEP_KM;
            double currentLat = robot.getLocation() != null && robot.getLocation().getLatitude() != null
                    ? robot.getLocation().getLatitude()
                    : DEFAULT_LAT;
            double currentLon = robot.getLocation() != null && robot.getLocation().getLongitude() != null
                    ? robot.getLocation().getLongitude()
                    : DEFAULT_LON;

            double angleRad = random.nextDouble() * 2.0 * Math.PI;
            double deltaLat = (stepKm / KM_PER_DEGREE_LAT) * Math.cos(angleRad);
            double deltaLon = (stepKm / KM_PER_DEGREE_LAT) * Math.sin(angleRad);
            robot.setLocation(new Location(round6(currentLat + deltaLat), round6(currentLon + deltaLon)));
        }

        // Update mileage and drain battery (BR2: 5%/km)
        float currentMileage = robot.getMileageKm() != null ? robot.getMileageKm() : 0.0f;
        robot.setMileageKm(currentMileage + (float) stepKm);

        float drainedBattery = Math.max(0.0f, getBatterySafe(robot) - (float) (stepKm * BATTERY_DRAIN_PER_KM));
        robot.setBattery(round2(drainedBattery));

        if (robot.getBattery() < LOW_BATTERY_THRESHOLD) {
            raiseAlertSafe(robot, AlertType.LOW_BATTERY,
                    String.format("Low battery: %s (%.0f %%)", robot.getName(), robot.getBattery()),
                    robot.getBattery());
        }

        if (plan != null && plan.arrived) {
            robot.setStatus(robot.getBattery() < LOW_BATTERY_THRESHOLD
                    ? RobotStatus.CHARGING
                    : RobotStatus.IDLE);
        }
    }

    private void simulateRefrigeratedTemperature(Refrigerated refrigerated) {
        float target = refrigerated.getTargetTempC() != null ? refrigerated.getTargetTempC() : 4.0f;
        float current = refrigerated.getCurrentTempC() != null ? refrigerated.getCurrentTempC() : target;

        // Mean-reverting small deterministic fluctuation around targetTempC
        float drift = (random.nextFloat() - 0.5f) * 0.6f + (target - current) * 0.25f;
        float nextTemp = Math.round((current + drift) * 10.0f) / 10.0f;
        refrigerated.setCurrentTempC(nextTemp);

        if (!RobotService.isTemperatureInSafeRange(nextTemp)) {
            raiseAlertSafe(refrigerated, AlertType.TEMP_OUT_OF_RANGE,
                    String.format("Temperature out of range: %s (%.1f °C)", refrigerated.getName(), nextTemp),
                    nextTemp);
        }
    }

    private MalfunctionEventDto applyMalfunction(Robot robot, String reason) {
        robot.setStatus(RobotStatus.OFFLINE);
        activeRoutes.remove(robot.getId());
        dispatchService.handleRobotMalfunction(robot.getId(), reason);

        LocalDateTime now = LocalDateTime.now();

        MalfunctionEventDto event = MalfunctionEventDto.builder()
                .robotId(robot.getId())
                .robotName(robot.getName())
                .reason(reason)
                .tickNumber(currentTick)
                .timestamp(now)
                .build();
        malfunctionHistory.add(event);
        return event;
    }

    private void raiseAlertSafe(Robot robot, AlertType type, String message, float value) {
        if (robot.getFleet() != null && robot.getFleet().getId() != null) {
            alertService.createAlert(robot.getFleet().getId(), robot.getId(), type, message, value);
        }
    }

    private float getBatterySafe(Robot robot) {
        return robot.getBattery() != null ? robot.getBattery() : 0.0f;
    }

    private double round6(double value) {
        return Math.round(value * 1_000_000.0) / 1_000_000.0;
    }

    private float round2(float value) {
        return Math.round(value * 100.0f) / 100.0f;
    }

    private double haversineKm(double lat1, double lon1, double lat2, double lon2) {
        double earthRadiusKm = 6371.0;
        double dLat = Math.toRadians(lat2 - lat1);
        double dLon = Math.toRadians(lon2 - lon1);
        double a = Math.sin(dLat / 2) * Math.sin(dLat / 2)
                + Math.cos(Math.toRadians(lat1)) * Math.cos(Math.toRadians(lat2))
                * Math.sin(dLon / 2) * Math.sin(dLon / 2);
        double c = 2 * Math.atan2(Math.sqrt(a), Math.sqrt(1 - a));
        return earthRadiusKm * c;
    }

    private static final class RoutePlan {
        private final Location origin;
        private final Location destination;
        private final double totalDistanceKm;
        private double distanceTraveledKm;
        private boolean arrived;

        private RoutePlan(Location origin, Location destination, double totalDistanceKm) {
            this.origin = origin;
            this.destination = destination;
            this.totalDistanceKm = totalDistanceKm;
            this.distanceTraveledKm = 0.0;
            this.arrived = false;
        }
    }
}
