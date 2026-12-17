package com.tahelaev.tahelaev.service;

import com.tahelaev.tahelaev.domain.Location;
import com.tahelaev.tahelaev.domain.Parcel;
import com.tahelaev.tahelaev.domain.ParcelStatusChange;
import com.tahelaev.tahelaev.domain.Refrigerated;
import com.tahelaev.tahelaev.domain.Robot;
import com.tahelaev.tahelaev.dto.LocationDto;
import com.tahelaev.tahelaev.dto.MalfunctionEventDto;
import com.tahelaev.tahelaev.dto.ParcelStatusUpdateDto;
import com.tahelaev.tahelaev.dto.RobotDto;
import com.tahelaev.tahelaev.dto.RobotTelemetryDto;
import com.tahelaev.tahelaev.dto.SimulationRouteRequestDto;
import com.tahelaev.tahelaev.dto.SimulationStartRequestDto;
import com.tahelaev.tahelaev.dto.SimulationStatusDto;
import com.tahelaev.tahelaev.dto.SimulationTickResultDto;
import com.tahelaev.tahelaev.enums.ParcelStatus;
import com.tahelaev.tahelaev.enums.RobotLifecycle;
import com.tahelaev.tahelaev.enums.RobotStatus;
import com.tahelaev.tahelaev.exception.BadRequestException;
import com.tahelaev.tahelaev.exception.InvalidStateException;
import com.tahelaev.tahelaev.exception.ResourceNotFoundException;
import com.tahelaev.tahelaev.repository.ParcelRepository;
import com.tahelaev.tahelaev.repository.RobotRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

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
    public static final int MAX_TICKS_PER_CALL = 1000;
    private static final float LOW_BATTERY_THRESHOLD = 20.0f;
    private static final float BATTERY_DRAIN_PER_KM = 5.0f;
    private static final double DEFAULT_LAT = 40.6300;
    private static final double DEFAULT_LON = -8.6500;
    private static final double KM_PER_DEGREE_LAT = 111.0;

    private final RobotRepository robotRepository;
    private final ParcelRepository parcelRepository;
    private final RobotService robotService;
    private final AlertService alertService;
    private final DispatchService dispatchService;
    private final ParcelService parcelService;

    private TransactionTemplate transactionTemplate;

    @Autowired(required = false)
    public void setTransactionManager(PlatformTransactionManager transactionManager) {
        if (transactionManager != null) {
            this.transactionTemplate = new TransactionTemplate(transactionManager);
        }
    }

    @Value("${tahelaev.simulation.tick-ms:2000}")
    private long tickIntervalMs = 2000L;

    private volatile boolean running = false;
    private long seed = 42L;
    private Random random = new Random(42L);
    private Random schedulerRandom = new Random(42L);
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
        this.schedulerRandom = new Random(requestedSeed ^ 0x5DEECE66DL);
        this.currentTick = 0L;
        this.malfunctionProbabilityPerTick = probability;
        this.activeRoutes.clear();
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
        this.schedulerRandom = new Random(this.seed ^ 0x5DEECE66DL);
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

    public synchronized UUID getRobotFleetId(UUID robotId) {
        Robot robot = robotRepository.findById(robotId)
                .orElseThrow(() -> new ResourceNotFoundException("Robot not found with id: " + robotId));
        return robot.getFleet() != null ? robot.getFleet().getId() : null;
    }

    public synchronized RobotDto assignRoute(UUID robotId, SimulationRouteRequestDto request) {
        return executeInTransaction(() -> {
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

            Location origin = new Location(originDto.getLatitude(), originDto.getLongitude());
            Location destination = new Location(destDto.getLatitude(), destDto.getLongitude());

            double distanceKm = request.getTotalDistanceKm() != null
                    ? request.getTotalDistanceKm()
                    : Math.max(0.1, DispatchService.distanceToPickupKm(origin, destination));

            if (distanceKm <= 0) {
                throw new BadRequestException("Route distance must be greater than 0");
            }

            activeRoutes.put(robotId, new RoutePlan(origin, destination, distanceKm));
            robot.setLocation(new Location(origin.getLatitude(), origin.getLongitude()));
            robot.setStatus(RobotStatus.EN_ROUTE);

            return robotService.toDto(robotRepository.save(robot));
        });
    }

    @Scheduled(fixedRateString = "${tahelaev.simulation.tick-ms:2000}")
    public void scheduledTick() {
        if (!running) {
            return;
        }
        synchronized (this) {
            if (!running) {
                return;
            }
            executeInTransaction(() -> executeSingleTick(schedulerRandom));
        }
    }

    public synchronized SimulationTickResultDto advanceTicks(int count) {
        if (count < 1 || count > MAX_TICKS_PER_CALL) {
            throw new BadRequestException("Tick count must be between 1 and " + MAX_TICKS_PER_CALL);
        }
        return executeInTransaction(() -> {
            SimulationTickResultDto lastResult = null;
            List<MalfunctionEventDto> aggregatedMalfunctions = new ArrayList<>();
            for (int i = 0; i < count; i++) {
                lastResult = executeSingleTick(random);
                aggregatedMalfunctions.addAll(lastResult.getNewMalfunctions());
            }
            return SimulationTickResultDto.builder()
                    .tickNumber(lastResult.getTickNumber())
                    .robots(lastResult.getRobots())
                    .newMalfunctions(aggregatedMalfunctions)
                    .build();
        });
    }

    public synchronized SimulationTickResultDto tick() {
        return executeInTransaction(() -> executeSingleTick(random));
    }

    private SimulationTickResultDto executeSingleTick(Random rng) {
        currentTick++;
        List<MalfunctionEventDto> tickMalfunctions = new ArrayList<>();

        List<Robot> robots = new ArrayList<>(robotRepository.findAll());
        robots.sort(Comparator
                .comparing((Robot r) -> r.getId() != null ? r.getId().toString() : "")
                .thenComparing(r -> r.getName() != null ? r.getName() : ""));

        List<RobotDto> updatedDtos = new ArrayList<>(robots.size());

        for (Robot robot : robots) {
            if (robot.getLifecycle() != RobotLifecycle.ACTIVE) {
                updatedDtos.add(robotService.toDto(robot));
                continue;
            }

            if (robot.getStatus() == RobotStatus.OFFLINE || robot.getStatus() == RobotStatus.PAUSED) {
                updatedDtos.add(robotService.toDto(robot));
                continue;
            }

            if (robot.getStatus() == RobotStatus.CHARGING) {
                float currentBattery = robot.getBattery() != null ? robot.getBattery() : 0.0f;
                float charged = Math.min(100.0f, currentBattery + CHARGE_STEP_PER_TICK);
                robot.setBattery(charged);
                if (charged >= 100.0f) {
                    robot.setStatus(RobotStatus.IDLE);
                }
            } else if (robot.getStatus() == RobotStatus.IDLE && getBatterySafe(robot) < LOW_BATTERY_THRESHOLD) {
                alertService.evaluateLowBattery(robot);
                robot.setStatus(RobotStatus.CHARGING);
            } else {
                ensureRouteIfAssignedParcel(robot);

                if (robot.getStatus() == RobotStatus.EN_ROUTE) {
                    if (malfunctionProbabilityPerTick > 0.0 && rng.nextDouble() < malfunctionProbabilityPerTick) {
                        MalfunctionEventDto event = applyMalfunction(robot, "Simulated malfunction");
                        tickMalfunctions.add(event);
                        updatedDtos.add(robotService.toDto(robotRepository.save(robot)));
                        continue;
                    }
                    MalfunctionEventDto batteryFailure = advanceRobotMovement(robot, rng);
                    if (batteryFailure != null) {
                        tickMalfunctions.add(batteryFailure);
                    }
                }
            }

            if (robot instanceof Refrigerated refrigerated && robot.getStatus() != RobotStatus.OFFLINE) {
                simulateRefrigeratedTemperature(refrigerated, rng);
            }

            updatedDtos.add(robotService.toDto(robotRepository.save(robot)));
        }

        return SimulationTickResultDto.builder()
                .tickNumber(currentTick)
                .robots(updatedDtos)
                .newMalfunctions(tickMalfunctions)
                .build();
    }

    public synchronized MalfunctionEventDto injectMalfunction(UUID robotId, String reason) {
        return executeInTransaction(() -> {
            Robot robot = robotRepository.findById(robotId)
                    .orElseThrow(() -> new ResourceNotFoundException("Robot not found with id: " + robotId));

            String effectiveReason = (reason != null && !reason.isBlank()) ? reason.trim() : "Injected malfunction";
            MalfunctionEventDto event = applyMalfunction(robot, effectiveReason);
            robotRepository.save(robot);
            return event;
        });
    }

    public RobotDto reportSimulatedTemperature(UUID robotId, float tempC) {
        RobotTelemetryDto telemetry = RobotTelemetryDto.builder()
                .currentTempC(tempC)
                .build();
        return robotService.updateTelemetry(robotId, telemetry);
    }

    public synchronized List<MalfunctionEventDto> getMalfunctionHistory() {
        return List.copyOf(malfunctionHistory);
    }

    /**
     * An order is carried in two legs: the robot first drives to the hospital's pickup point (the order
     * is still ASSIGNED), then from there to the destination (IN_TRANSIT). Each arrival moves the order on.
     */
    private void ensureRouteIfAssignedParcel(Robot robot) {
        Parcel parcel = robot.getCurrentParcel();
        RoutePlan plan = activeRoutes.get(robot.getId());
        if (plan != null && plan.parcelId != null && (parcel == null || !plan.parcelId.equals(parcel.getId()))) {
            // The order was cancelled or given to another robot: drop its route.
            activeRoutes.remove(robot.getId());
            plan = null;
        }
        if (parcel == null || plan != null) {
            return;
        }
        Location start = currentLocation(robot);
        if (parcel.getStatus() == ParcelStatus.ASSIGNED) {
            Location pickup = hasCoordinates(parcel.getPickupLocation()) ? parcel.getPickupLocation() : start;
            Location destination = new Location(pickup.getLatitude(), pickup.getLongitude());
            activeRoutes.put(robot.getId(), new RoutePlan(start, destination,
                    DispatchService.distanceToPickupKm(start, destination), parcel.getId(), Leg.TO_PICKUP));
        } else if (parcel.getStatus() == ParcelStatus.IN_TRANSIT) {
            double distanceKm = (parcel.getDeliveryCost() != null && parcel.getDeliveryCost().getDistanceKm() > 0)
                    ? parcel.getDeliveryCost().getDistanceKm()
                    : 2.0;
            Location destination;
            if (hasCoordinates(parcel.getDeliveryLocation())) {
                // The geocoded destination (see RoutePlanner).
                destination = new Location(parcel.getDeliveryLocation().getLatitude(),
                        parcel.getDeliveryLocation().getLongitude());
                distanceKm = Math.max(DispatchService.distanceToPickupKm(start, destination), 0.0);
            } else {
                // Without geocoding the destination is placed at the order's distance.
                destination = new Location(start.getLatitude() + (distanceKm / KM_PER_DEGREE_LAT), start.getLongitude());
            }
            activeRoutes.put(robot.getId(), new RoutePlan(start, destination, distanceKm, parcel.getId(),
                    Leg.TO_DESTINATION));
        } else {
            return;
        }
        robot.setLocation(start);
        robot.setStatus(RobotStatus.EN_ROUTE);
    }

    /** Moves the order on when its robot reaches the pickup point (picked up) or the destination (delivered). */
    private void completeLeg(Robot robot, RoutePlan plan) {
        activeRoutes.remove(robot.getId());
        ParcelStatus next = plan.leg == Leg.TO_PICKUP ? ParcelStatus.IN_TRANSIT : ParcelStatus.DELIVERED;
        try {
            // Delivering frees the robot (or sends it to charge) and offers it to the waiting orders.
            parcelService.updateStatus(plan.parcelId, new ParcelStatusUpdateDto(next));
        } catch (InvalidStateException | ResourceNotFoundException ex) {
            // The order moved on outside the simulation (e.g. cancelled); just stop driving it.
            robot.setCurrentParcel(null);
            robot.setStatus(getBatterySafe(robot) < LOW_BATTERY_THRESHOLD ? RobotStatus.CHARGING : RobotStatus.IDLE);
        }
    }

    private static boolean hasCoordinates(Location location) {
        return location != null && location.getLatitude() != null && location.getLongitude() != null;
    }

    private static Location currentLocation(Robot robot) {
        double lat = robot.getLocation() != null && robot.getLocation().getLatitude() != null
                ? robot.getLocation().getLatitude()
                : DEFAULT_LAT;
        double lon = robot.getLocation() != null && robot.getLocation().getLongitude() != null
                ? robot.getLocation().getLongitude()
                : DEFAULT_LON;
        return new Location(lat, lon);
    }

    private MalfunctionEventDto advanceRobotMovement(Robot robot, Random rng) {
        RoutePlan plan = activeRoutes.get(robot.getId());
        double stepKm;

        if (plan != null && !plan.arrived) {
            double remainingKm = Math.max(0.0, plan.totalDistanceKm - plan.distanceTraveledKm);
            stepKm = Math.min(remainingKm, DEFAULT_DISTANCE_STEP_KM);
            plan.distanceTraveledKm += stepKm;

            double progress = plan.totalDistanceKm <= 0
                    ? 1.0
                    : Math.min(1.0, plan.distanceTraveledKm / plan.totalDistanceKm);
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
            stepKm = DEFAULT_DISTANCE_STEP_KM;
            double currentLat = robot.getLocation() != null && robot.getLocation().getLatitude() != null
                    ? robot.getLocation().getLatitude()
                    : DEFAULT_LAT;
            double currentLon = robot.getLocation() != null && robot.getLocation().getLongitude() != null
                    ? robot.getLocation().getLongitude()
                    : DEFAULT_LON;

            double angleRad = rng.nextDouble() * 2.0 * Math.PI;
            double deltaLat = (stepKm / KM_PER_DEGREE_LAT) * Math.cos(angleRad);
            double deltaLon = (stepKm / KM_PER_DEGREE_LAT) * Math.sin(angleRad);
            robot.setLocation(new Location(round6(currentLat + deltaLat), round6(currentLon + deltaLon)));
        }

        float currentMileage = robot.getMileageKm() != null ? robot.getMileageKm() : 0.0f;
        robot.setMileageKm(currentMileage + (float) stepKm);

        float drainedBattery = Math.max(0.0f, getBatterySafe(robot) - (float) (stepKm * BATTERY_DRAIN_PER_KM));
        robot.setBattery(round2(drainedBattery));

        if (robot.getBattery() < LOW_BATTERY_THRESHOLD) {
            alertService.evaluateLowBattery(robot);
        }

        if (robot.getBattery() <= 0.0f) {
            return applyMalfunction(robot, "Battery depleted (0%)");
        }

        if (plan != null && plan.arrived) {
            if (plan.parcelId != null) {
                completeLeg(robot, plan);
            } else {
                robot.setStatus(robot.getBattery() < LOW_BATTERY_THRESHOLD
                        ? RobotStatus.CHARGING
                        : RobotStatus.IDLE);
            }
        }
        return null;
    }

    private void completeAssignedDelivery(Robot robot) {
        Parcel parcel = robot.getCurrentParcel();
        if (parcel != null) {
            if (parcel.getStatus() != ParcelStatus.DELIVERED && parcel.getStatus() != ParcelStatus.CANCELLED) {
                parcel.setStatus(ParcelStatus.DELIVERED);
                if (parcel.getStatusHistory() != null) {
                    parcel.getStatusHistory().add(ParcelStatusChange.builder()
                            .parcel(parcel)
                            .status(ParcelStatus.DELIVERED)
                            .changedAt(LocalDateTime.now())
                            .build());
                }
                parcelRepository.save(parcel);
            }
            robot.setCurrentParcel(null);
        }
    }

    private void simulateRefrigeratedTemperature(Refrigerated refrigerated, Random rng) {
        float target = refrigerated.getTargetTempC() != null ? refrigerated.getTargetTempC() : 4.0f;
        float current = refrigerated.getCurrentTempC() != null ? refrigerated.getCurrentTempC() : target;

        float drift = (rng.nextFloat() - 0.5f) * 0.6f + (target - current) * 0.25f;
        float nextTemp = Math.round((current + drift) * 10.0f) / 10.0f;
        refrigerated.setCurrentTempC(nextTemp);

        if (!RobotService.isTemperatureInSafeRange(nextTemp)) {
            alertService.evaluateTemperature(refrigerated);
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

    private <T> T executeInTransaction(java.util.function.Supplier<T> action) {
        if (transactionTemplate != null) {
            return transactionTemplate.execute(status -> action.get());
        }
        return action.get();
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

    private enum Leg { TO_PICKUP, TO_DESTINATION }

    private static final class RoutePlan {
        private final Location origin;
        private final Location destination;
        private final double totalDistanceKm;
        /** The order this route carries; null for a manual route from assignRoute. */
        private final Long parcelId;
        private final Leg leg;
        private double distanceTraveledKm;
        private boolean arrived;

        private RoutePlan(Location origin, Location destination, double totalDistanceKm) {
            this(origin, destination, totalDistanceKm, null, null);
        }

        private RoutePlan(Location origin, Location destination, double totalDistanceKm, Long parcelId, Leg leg) {
            this.origin = origin;
            this.destination = destination;
            this.totalDistanceKm = totalDistanceKm;
            this.parcelId = parcelId;
            this.leg = leg;
            this.distanceTraveledKm = 0.0;
            this.arrived = false;
        }
    }
}