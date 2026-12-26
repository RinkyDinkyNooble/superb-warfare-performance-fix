package com.rinkynooble.superbwarfareperformancefix.rules;

import com.atsuishio.superbwarfare.data.vehicle.subdata.EngineInfo;
import com.atsuishio.superbwarfare.entity.vehicle.DroneEntity;
import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.atsuishio.superbwarfare.tools.EntityFindUtil;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.registries.ForgeRegistries;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * What the rules do to one vehicle. Each vehicle keeps its own, made when there are rules at all.
 *
 * <p>Superb Warfare moves a vehicle on the server, from the keys its driver's client sends, and every client works out the
 * same movement for itself in between the server's updates. This runs on both, around the engine in every tick of the
 * vehicle, so they agree; the server's is the one that counts.
 *
 * <p>A vehicle that comes into a place where a rule applies keeps its power for {@link #warning()} ticks, while its driver is
 * warned, then loses it over {@link #FADE} ticks, and gets it back as slowly outside. After that an aircraft can still be
 * steered but always sinks, slowly enough to land unhurt: a plane glides, a helicopter comes down on its freewheeling rotor,
 * an airship settles where it would float without a pilot. On the ground there is nothing to break gently, so there an
 * aircraft is grounded at once.
 *
 * <p>Speeds are in blocks per tick.
 */
public final class VehicleLimits {
    /** On the ground it takes longer: a truck needs most of it to stop and drive back out, and one that doesn't make it is stuck. */
    private static final int WARNING = 100;
    private static final int GROUND_WARNING = 200;
    private static final int FADE = 100;
    /** A ground vehicle that stands in such a place when it is loaded or put down has nothing to fade either. */
    private static final int SETTLING = 20;
    private static final int BIOME_INTERVAL = 10;

    /** An aircraft without power sinks at least this fast. */
    private static final double SINK = 0.2;
    /** What keeps one on the ground, also an airship, which has no weight. */
    private static final double GROUND_PRESSURE = 0.06;
    /** And a plane or a helicopter at most this fast, unless its pilot wants to go down. Superb Warfare hurts it from 0.4. */
    private static final double GLIDE = 0.3;
    private static final double GLIDE_BRAKE = 0.1;
    /** A plane with its nose this far down is meant to dive. */
    private static final float DIVE_PITCH = 15.0F;
    /** From this far above its mooring height an airship counts as down. */
    private static final double MOORING_REACH = 1.0;
    /** What Superb Warfare leaves a plane that is throttled back in the air, and a drone. */
    private static final float WINGS_IDLE = 0.025F;
    private static final float DRONE_IDLE = 0.02F;
    /** The rotor turns, with less than half the power it takes to lift off. */
    private static final float ROTOR_IDLE = 0.04F;
    /** A grounded plane still rolls: full taxi power standing, none left at taxi speed. */
    private static final float TAXI_POWER = 0.3F;
    private static final double TAXI_SPEED = 0.6;

    private static final int REFUSAL_SHOWN = 40;
    private static final int REFUSAL_PAUSE = 100;

    // What the rules say, looked up again when the rules, the level or (only where a rule names biomes) the biome changes
    private VehicleRules rules;
    private Level level;
    private VehicleKind.Lift lift = VehicleKind.Lift.NONE;
    private final List<VehicleRule> everywhereInLevel = new ArrayList<>();
    private final List<VehicleRule> inSomeBiomes = new ArrayList<>();
    private int nextBiomeCheck;
    private BlockPos biomeCheckedAt;
    /** The rule that applies here, or null. When several do, one that turns the whole engine off comes first. */
    private VehicleRule rule;

    private int age;
    /** Ticks spent under a rule, up to stopped(); counts back down outside. */
    private int progress;
    /** Whether the rule that applies, or did last, turns the whole engine off. */
    private boolean operationOff;
    private float powerAtFade;
    private double climbAtFade;
    private double aboveMooring;

    private boolean wasTrying;
    private int refusalEnds;
    private int nextRefusal;

    private VehicleLimits() {
    }

    /** Before Superb Warfare's engine runs. Returns what the vehicle has to keep for {@link #afterEngine}. */
    public static VehicleLimits beforeEngine(VehicleEntity vehicle, VehicleLimits limits) {
        VehicleRules rules = VehicleRules.current();
        if (rules.isEmpty()) {
            return null;
        }
        if (limits == null) {
            limits = new VehicleLimits();
        }
        limits.lookUp(vehicle, rules);
        limits.count(vehicle);
        if (limits.progress > 0) {
            limits.tellDriver(vehicle);
            limits.holdControls(vehicle);
        }
        return limits;
    }

    /** After the engine has set the power and the motion, before towing, gravity and the move. */
    public static void afterEngine(VehicleEntity vehicle, VehicleLimits limits) {
        if (limits != null && limits.progress > limits.warning()) {
            limits.holdBack(vehicle);
        }
    }

    // ------------------------------------------------------------------ which rule

    private void lookUp(VehicleEntity vehicle, VehicleRules current) {
        if (rules != current || level != vehicle.level()) {
            rules = current;
            level = vehicle.level();
            lookUpVehicle(vehicle);
        } else if (inSomeBiomes.isEmpty() || --nextBiomeCheck > 0 || vehicle.blockPosition().equals(biomeCheckedAt)) {
            return;
        }
        nextBiomeCheck = BIOME_INTERVAL;
        BlockPos at = vehicle.blockPosition();
        // A client would make up the biome of a chunk it doesn't have. (isLoaded would be false above the world's height too.)
        if (inSomeBiomes.isEmpty() || level.hasChunkAt(at)) {
            biomeCheckedAt = at;
            rule = strictest(inSomeBiomes.isEmpty() ? null : level.getBiome(at));
        }
    }

    private void lookUpVehicle(VehicleEntity vehicle) {
        everywhereInLevel.clear();
        inSomeBiomes.clear();
        rule = null;
        lift = VehicleKind.lift(vehicle);
        ResourceLocation id = ForgeRegistries.ENTITY_TYPES.getKey(vehicle.getType());
        Set<VehicleKind> kinds = VehicleKind.of(vehicle);
        for (VehicleRule candidate : rules.list()) {
            boolean matters = candidate.operationOff() ? VehicleKind.moves(vehicle) : lift != VehicleKind.Lift.NONE;
            if (matters && candidate.appliesTo(vehicle.getType(), id, kinds) && candidate.appliesIn(level)) {
                (candidate.biomes() == null ? everywhereInLevel : inSomeBiomes).add(candidate);
            }
        }
    }

    private VehicleRule strictest(Holder<Biome> biome) {
        VehicleRule strictest = null;
        for (VehicleRule candidate : everywhereInLevel) {
            strictest = stricter(strictest, candidate);
        }
        for (VehicleRule candidate : inSomeBiomes) {
            if (candidate.appliesIn(biome)) {
                strictest = stricter(strictest, candidate);
            }
        }
        return strictest;
    }

    private static VehicleRule stricter(VehicleRule first, VehicleRule second) {
        return first == null || second.operationOff() && !first.operationOff() ? second : first;
    }

    // ------------------------------------------------------------------ how far along

    private void count(VehicleEntity vehicle) {
        age++;
        if (rule == null && progress == 0) {
            return;
        }
        if (rule != null) {
            operationOff = rule.operationOff();
        }
        aboveMooring = lift == VehicleKind.Lift.BALLOON ? aboveMooring(vehicle) : Double.POSITIVE_INFINITY;
        if (isDown(vehicle) && (lift != VehicleKind.Lift.NONE || age <= SETTLING)) {
            progress = rule != null ? stopped() : 0;
        } else {
            progress = Mth.clamp(progress + (rule != null ? 1 : -1), 0, stopped());
        }
        if (progress <= warning()) {
            powerAtFade = vehicle.getPower();
            climbAtFade = Math.max(vehicle.getDeltaMovement().y, 0.0);
        }
    }

    private boolean isDown(VehicleEntity vehicle) {
        return vehicle.onGround() || vehicle.isInFluidType() || aboveMooring < MOORING_REACH;
    }

    /**
     * Superb Warfare keeps an empty airship floating at a set height over the ground, as low as it should go: the Kirov's hull
     * would end up under it. How far the airship is above that height, infinite when it isn't near.
     */
    private static double aboveMooring(VehicleEntity vehicle) {
        if (!(vehicle.getEngineInfo() instanceof EngineInfo.AirShip airship)) {
            return Double.POSITIVE_INFINITY;
        }
        Vec3 from = vehicle.position();
        Vec3 to = from.subtract(0.0, airship.getFloatHeight() + MOORING_REACH, 0.0);
        BlockHitResult ground = vehicle.level().clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, vehicle));
        return ground.getType() == HitResult.Type.MISS ? Double.POSITIVE_INFINITY
                : from.y - ground.getLocation().y - airship.getFloatHeight();
    }

    private int warning() {
        return lift == VehicleKind.Lift.NONE ? GROUND_WARNING : WARNING;
    }

    private int stopped() {
        return warning() + FADE;
    }

    /** 1: all of its power, 0: none. */
    private float strength() {
        return Mth.clamp((stopped() - progress) / (float) FADE, 0.0F, 1.0F);
    }

    // ------------------------------------------------------------------ what it does

    /** Keys that would move the vehicle without its power, or that a client without this mod would act on. */
    private void holdControls(VehicleEntity vehicle) {
        if (progress < stopped()) {
            return;
        }
        if (engineOff(vehicle)) {
            vehicle.setForwardInputDown(false);
            vehicle.setBackInputDown(false);
            vehicle.setLeftInputDown(false);
            vehicle.setRightInputDown(false);
            vehicle.setUpInputDown(false);
            vehicle.setDownInputDown(false);
            vehicle.setSprintInputDown(false);
            vehicle.setPower(0.0F);
        } else if (climbsByKey()) {
            vehicle.setUpInputDown(false);
            vehicle.setForwardInputDown(false);
            vehicle.setBackInputDown(false);
            if (lift == VehicleKind.Lift.DRONE) {
                // Its keys push it whatever its power, also sideways
                vehicle.setLeftInputDown(false);
                vehicle.setRightInputDown(false);
            }
        }
    }

    /** In the air even an aircraft with its engine off has to be steered down. */
    private boolean engineOff(VehicleEntity vehicle) {
        return operationOff && (lift == VehicleKind.Lift.NONE || isDown(vehicle));
    }

    /** These have no wings or rotor to glide on, so nothing but sinking is left to them. */
    private boolean climbsByKey() {
        return lift == VehicleKind.Lift.BALLOON || lift == VehicleKind.Lift.DRONE || lift == VehicleKind.Lift.OWN;
    }

    private void holdBack(VehicleEntity vehicle) {
        float strength = strength();
        if (engineOff(vehicle)) {
            limitPower(vehicle, strength * Math.max(Math.abs(powerAtFade), 1.0F));
            if (lift == VehicleKind.Lift.NONE) {
                return;
            }
        } else if (lift == VehicleKind.Lift.NONE || shotDown(vehicle)) {
            return;
        } else {
            limitPower(vehicle, aircraftPower(vehicle, strength));
        }
        if (vehicle.getLoiterActive()) {
            // The autopilot would hold the keys back from the pilot and try to stay up
            vehicle.setLoiterActive(false);
        }
        limitClimb(vehicle, strength);
    }

    private float aircraftPower(VehicleEntity vehicle, float strength) {
        float idle = switch (lift) {
            case WINGS -> WINGS_IDLE;
            case ROTOR -> ROTOR_IDLE;
            case DRONE -> DRONE_IDLE;
            default -> 0.0F;
        };
        if (lift == VehicleKind.Lift.WINGS && vehicle.onGround()) {
            double rolling = vehicle.getDeltaMovement().horizontalDistance() / TAXI_SPEED;
            return TAXI_POWER * (float) Math.max(1.0 - rolling, 0.0);
        }
        return Mth.lerp(strength, idle, Math.max(powerAtFade, idle));
    }

    private static void limitPower(VehicleEntity vehicle, float limit) {
        float power = vehicle.getPower();
        if (Math.abs(power) > limit) {
            vehicle.setPower(Math.copySign(limit, power));
        }
    }

    /** Lowers what it may climb from what it did to sinking. Gravity comes off after this. */
    private void limitClimb(VehicleEntity vehicle, float strength) {
        double gravity = vehicle.computed().getGravity();
        Vec3 motion = vehicle.getDeltaMovement();
        double sink = vehicle.onGround() ? GROUND_PRESSURE : SINK;
        double climb = Math.min(motion.y - gravity, Mth.lerp(strength, -sink, climbAtFade));
        if (aboveMooring < MOORING_REACH) {
            climb = Mth.clamp(-0.2 * aboveMooring, -SINK, SINK);
        } else if (climb < -GLIDE && glides(vehicle)) {
            climb = Math.min(climb + GLIDE_BRAKE, -GLIDE);
        }
        vehicle.setDeltaMovement(new Vec3(motion.x, climb + gravity, motion.z));
    }

    private boolean glides(VehicleEntity vehicle) {
        return !vehicle.downInputDown() && (lift == VehicleKind.Lift.ROTOR
                || lift == VehicleKind.Lift.WINGS && !vehicle.onGround() && vehicle.getXRot() < DIVE_PITCH);
    }

    /** From here on Superb Warfare brings it down itself. */
    private boolean shotDown(VehicleEntity vehicle) {
        return vehicle.isWreck() || (lift == VehicleKind.Lift.WINGS || lift == VehicleKind.Lift.ROTOR)
                && vehicle.getHealth() <= 0.1F * vehicle.getMaxHealth();
    }

    // ------------------------------------------------------------------ why

    /**
     * While it loses its power, the driver sees why the whole time. After that only when they try: once for each time they
     * press a key, and not again for a while.
     */
    private void tellDriver(VehicleEntity vehicle) {
        if (rule == null || vehicle.level().isClientSide || vehicle.isWreck()) {
            return;
        }
        boolean trying = vehicle.forwardInputDown() || climbsByKey() && vehicle.upInputDown()
                || operationOff && (vehicle.backInputDown() || vehicle.leftInputDown() || vehicle.rightInputDown());
        boolean losing = progress < stopped();
        boolean refused = !losing && trying && !wasTrying && age >= nextRefusal;
        wasTrying = !losing && trying;
        // Right after Superb Warfare's own message about missing ammo, which comes every second and would stay instead
        boolean again = vehicle.tickCount % 20 == 1;
        if (losing) {
            // One that was just put down or loaded may turn out to stand on the ground
            if (age > SETTLING && (again || progress == 1)) {
                tell(vehicle, true);
            }
        } else if (refused || again && age < refusalEnds) {
            if (refused) {
                refusalEnds = age + REFUSAL_SHOWN;
                nextRefusal = age + REFUSAL_PAUSE;
            }
            tell(vehicle, false);
        }
    }

    private void tell(VehicleEntity vehicle, boolean losing) {
        if (driver(vehicle) instanceof ServerPlayer driver) {
            driver.displayClientMessage(reason(vehicle, losing), true);
        }
    }

    private static Entity driver(VehicleEntity vehicle) {
        return vehicle instanceof DroneEntity ? EntityFindUtil.findPlayer(vehicle.level(), vehicle.getEntityData().get(DroneEntity.CONTROLLER))
                : vehicle.getFirstPassenger();
    }

    /** With the English text along, for a client without this mod. */
    private Component reason(VehicleEntity vehicle, boolean losing) {
        MutableComponent reason;
        if (rule.message() != null) {
            reason = Component.translatableWithFallback(rule.message(), rule.message(), vehicle.getDisplayName());
        } else if (operationOff) {
            reason = Component.translatableWithFallback("superbwarfareperformancefix.rules.no_operation", "%s doesn't run here.", vehicle.getDisplayName());
        } else {
            reason = Component.translatableWithFallback("superbwarfareperformancefix.rules.no_flight", "%s can't fly here.", vehicle.getDisplayName());
        }
        if (losing) {
            reason.append(" ").append(Component.translatableWithFallback("superbwarfareperformancefix.rules.losing_power", "Losing power!"));
        }
        return reason.withStyle(losing ? ChatFormatting.RED : ChatFormatting.YELLOW);
    }
}
