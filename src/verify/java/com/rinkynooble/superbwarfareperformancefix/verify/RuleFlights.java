package com.rinkynooble.superbwarfareperformancefix.verify;

import com.atsuishio.superbwarfare.data.vehicle.subdata.EngineInfo;
import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.mojang.authlib.GameProfile;
import com.rinkynooble.superbwarfareperformancefix.rules.RuleFile;
import com.rinkynooble.superbwarfareperformancefix.rules.VehicleLimits;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraftforge.common.util.FakePlayer;
import net.minecraftforge.registries.ForgeRegistries;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;

/**
 * /sbwfixflights: real vehicles driven through the same inputs a driver's client sends, several at a time, each in its own
 * lane. "trace" writes every tick of a fixed set of drives to flights.csv, to compare versions of the mod and rules that
 * don't concern them, digit for digit; it works with a version that has no rules. "rules" drives under rules and compares
 * what happened with what should. research/server/run_test.py waits for "Rule flights done".
 */
final class RuleFlights {
    static final Logger LOGGER = LogManager.getLogger("SBW fix verify");
    static final ResourceKey<Level> MOON = ResourceKey.create(Registries.DIMENSION, new ResourceLocation("sbwfix", "moon"));
    /** In the Overworld, desert from here on, plains before. */
    static final int BORDER = 408;
    private static final int LANES = 8;
    private static final int LANE_WIDTH = 32;
    private static final int CHUNKS_AHEAD = 130;
    private static final double TICKS_PER_SECOND = 20.0;

    /** Keys held the whole time. */
    enum Key { FORWARD, BACK, LEFT, RIGHT, UP, DOWN, SPRINT }

    enum Driver { NONE, MOB, PLAYER }

    /** A drive: what, where, from which start, with which keys, for how long, under which rules. */
    static final class Drive {
        final String name;
        final String vehicle;
        ResourceKey<Level> dimension = Level.OVERWORLD;
        String rules = "";
        double x = 8.5;
        double height;
        double speed;
        float power;
        double nose = Double.NaN;
        int ticks = 400;
        Set<Key> keys = EnumSet.noneOf(Key.class);
        Driver driver = Driver.MOB;
        boolean engineOn;
        boolean loiter;
        boolean chatty;
        boolean water;
        /** Turns back over the side after this many ticks: forward keys become backward ones. */
        int reverseAt = Integer.MAX_VALUE;
        String tower;
        String expectation = "";
        Predicate<Run> expected = run -> true;

        Drive(String name, String vehicle) {
            this.name = name;
            this.vehicle = vehicle.contains(":") ? vehicle : "superbwarfare:" + vehicle;
        }

        Drive rules(String rules) { this.rules = rules; return this; }
        Drive in(ResourceKey<Level> dimension) { this.dimension = dimension; return this; }
        Drive from(double x) { this.x = x; return this; }
        Drive air(double height, double speed, double power) { this.height = height; this.speed = speed; this.power = (float) power; this.engineOn = power > 0; return this; }
        Drive nose(double nose) { this.nose = nose; return this; }
        Drive ticks(int ticks) { this.ticks = ticks; return this; }
        Drive keys(Key... keys) { this.keys.addAll(List.of(keys)); return this; }
        Drive driver(Driver driver) { this.driver = driver; return this; }
        Drive loiter() { this.loiter = true; return this; }
        Drive water() { this.water = true; return this; }
        Drive chatty() { this.chatty = true; return this; }
        Drive reverseAt(int tick) { this.reverseAt = tick; return this; }
        Drive towedBy(String tower) { this.tower = "superbwarfare:" + tower; return this; }
        Drive expect(String expectation, Predicate<Run> expected) { this.expectation = expectation; this.expected = expected; return this; }
    }

    /** A drive under way and what happened in it. */
    static final class Run {
        final Drive drive;
        final int lane;
        final ServerLevel level;
        final VehicleEntity vehicle;
        final Entity driver;
        VehicleEntity tower;
        final double startX;
        final double startY;
        final float startHealth;
        final List<String> told = new ArrayList<>();
        int tick;
        double highest;
        double lateHighest;
        /** First tick on the ground after the start in the air, or -1. */
        int touchdown = -1;
        double touchdownSink;
        double lastY;
        double sink;
        double sinkBefore;
        float lowestPower = Float.MAX_VALUE;
        /** Highest climb over a second once two rule warnings' time has passed. */
        double lateClimb = -99;
        double yOneSecondAgo;
        double fastest;
        float lowestHealth = Float.MAX_VALUE;
        boolean gone;

        Run(Drive drive, int lane, ServerLevel level) {
            this.drive = drive;
            this.lane = lane;
            this.level = level;
            double z = laneZ(lane);
            if (drive.water) {
                canal(level, z, Blocks.WATER);
            }
            double ground = level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(drive.x), Mth.floor(z));
            vehicle = create(drive.vehicle, level, drive.x, ground + drive.height, z);
            vehicle.setPower(drive.power);
            vehicle.setGearUp(drive.height > 60);
            vehicle.setDeltaMovement(drive.speed / TICKS_PER_SECOND, 0.0, 0.0);
            if (drive.engineOn) {
                vehicle.setEngineStart(true);
                vehicle.setEngineStartOver(true);
            }
            if (drive.loiter) {
                vehicle.setLoiterParams(new org.joml.Quaternionf(400.0F, (float) vehicle.getY(), (float) z, 200.0F));
                vehicle.setLoiterActive(true);
            }
            driver = switch (drive.driver) {
                case NONE -> null;
                case MOB -> mob(level, vehicle);
                case PLAYER -> new Listener(level, this);
            };
            if (driver != null && !driver.startRiding(vehicle, true)) {
                LOGGER.warn("{}: nobody could board", drive.name);
            }
            if (drive.tower != null) {
                tower = create(drive.tower, level, drive.x + 24, ground, z);
                mob(level, tower).startRiding(tower, true);
                tower.setTowingUUIDs(new ArrayList<>(List.of(vehicle.getStringUUID())));
                vehicle.setTowedByUUID(tower.getStringUUID());
            }
            startX = vehicle.getX();
            startY = ground;
            lastY = vehicle.getY();
            yOneSecondAgo = lastY;
            startHealth = vehicle.getHealth();
        }

        double along() { return vehicle.getX() - startX; }
        double height() { return vehicle.getY() - startY; }
        /** The most it ever lacked: Superb Warfare repairs vehicles over time. */
        double hurt() { return startHealth - lowestHealth; }
        /** Down and in one piece. An airship is down when it floats just over the ground. */
        boolean landedSoftly() { return (touchdown >= 0 || height() < 4.6) && !gone && !vehicle.isWreck() && hurt() < 0.1 * startHealth; }
        boolean stayedDown() { return highest < (vehicle.getEngineInfo() instanceof EngineInfo.AirShip ? 4.6 : 0.6); }
    }

    /** A pilot who writes down what they are told. */
    private static final class Listener extends FakePlayer {
        private final Run run;

        Listener(ServerLevel level, Run run) {
            super(level, new GameProfile(UUID.nameUUIDFromBytes(run.drive.name.getBytes()), "Pilot" + run.lane));
            this.run = run;
            setPos(run.vehicle.position());
            setYRot(-90.0F);
            setYHeadRot(-90.0F);
            setXRot(Double.isNaN(run.drive.nose) ? 0.0F : (float) -run.drive.nose);
        }

        @Override
        public void displayClientMessage(Component message, boolean actionBar) {
            String said = message.getString() + (actionBar ? "" : " IN CHAT");
            // Superb Warfare says every second that there is no ammo
            if (said.startsWith("Not Enough Ammo")) {
                return;
            }
            String at = String.format(Locale.ROOT, "%.1fs", run.tick / TICKS_PER_SECOND);
            int last = run.told.size() - 1;
            if (last >= 0 && run.told.get(last).endsWith(" " + said)) {
                run.told.set(last, run.told.get(last).split(" to | ", 2)[0] + " to " + at + " " + said);
            } else {
                run.told.add(at + " " + said);
            }
        }
    }

    private static final Deque<Drive> QUEUE = new ArrayDeque<>();
    private static final List<Run> RUNNING = new ArrayList<>();
    private static MinecraftServer server;
    private static String rulesInForce;
    private static PrintWriter trace;
    private static int asExpected;
    private static int unexpected;
    private static int settling;

    private RuleFlights() {
    }

    static void start(MinecraftServer in, String mode) throws IOException {
        server = in;
        QUEUE.clear();
        RUNNING.clear();
        rulesInForce = "";
        asExpected = 0;
        unexpected = 0;
        prepare(in.overworld());
        if (in.getLevel(MOON) != null) {
            prepare(in.getLevel(MOON));
        }
        if (mode.equals("trace")) {
            trace = new PrintWriter(Files.newBufferedWriter(Path.of("flights.csv")));
            RuleDrives.trace(QUEUE);
        } else {
            desert(in);
            RuleDrives.rules(QUEUE);
        }
        String only = System.getProperty("sbwfix.only", "");
        QUEUE.removeIf(drive -> !java.util.regex.Pattern.compile(only).matcher(drive.name).find());
        settling = 40;
    }

    /** What the rules cost a vehicle in each tick, on a parked helicopter. */
    static void cost(MinecraftServer in) {
        VehicleEntity vehicle = create("superbwarfare:ah_6", in.overworld(), 8.5, 100, 8.5);
        String elsewhere = "[[rule]]\nvehicles = \"*\"\ndimensions = \"minecraft:the_end\"\noff = \"flight\"\n";
        String biome = "[[rule]]\nvehicles = \"*\"\nbiomes = \"minecraft:desert\"\noff = \"flight\"\n";
        String here = "[[rule]]\nvehicles = \"*\"\ndimensions = \"*\"\noff = \"flight\"\n";
        String[][] cases = {{"no rules", ""}, {"20 rules for elsewhere", elsewhere.repeat(20)}, {"20 rules for other biomes", biome.repeat(20)}, {"held back by a rule", here}};
        for (String[] one : cases) {
            RuleFile.use(in, one[1]);
            VehicleLimits limits = null;
            long nanos = 0;
            int calls = 400_000;
            for (int round = 0; round < 3; round++) {
                long start = System.nanoTime();
                for (int i = 0; i < calls; i++) {
                    limits = VehicleLimits.beforeEngine(vehicle, limits);
                    VehicleLimits.afterEngine(vehicle, limits);
                }
                nanos = System.nanoTime() - start;
            }
            LOGGER.info(String.format(Locale.ROOT, "Cost with %s: %.0f ns per vehicle and tick", one[0], nanos / (double) calls));
        }
        vehicle.discard();
        RuleFile.load(in);
    }

    private static void prepare(ServerLevel level) {
        for (int x = -2; x <= CHUNKS_AHEAD; x++) {
            for (int z = -2; z <= LANES * LANE_WIDTH / 16 + 1; z++) {
                level.setChunkForced(x, z, true);
            }
        }
    }

    /** Lays the desert behind the border, in slices: a command takes only so many blocks. */
    private static void desert(MinecraftServer in) {
        in.getGameRules().getRule(GameRules.RULE_COMMAND_MODIFICATION_BLOCK_LIMIT).set(Integer.MAX_VALUE, in);
        for (int x = BORDER; x < CHUNKS_AHEAD * 16; x += 64) {
            in.getCommands().performPrefixedCommand(in.createCommandSourceStack().withSuppressedOutput(),
                    "fillbiome " + x + " -64 -32 " + (x + 63) + " 319 " + (LANES * LANE_WIDTH + 16) + " minecraft:desert");
        }
        LOGGER.info("Biomes at the border: {} | {}", biome(in, BORDER - 8), biome(in, BORDER + 8));
    }

    private static String biome(MinecraftServer in, int x) {
        return in.overworld().getBiome(new BlockPos(x, 0, 64)).unwrapKey().map(key -> key.location().toString()).orElse("?");
    }

    static void tick() {
        if (server == null || settling-- > 0) {
            return;
        }
        for (Run run : List.copyOf(RUNNING)) {
            watch(run);
            if (run.tick++ >= run.drive.ticks || run.vehicle.isRemoved()) {
                finish(run);
            } else {
                steer(run);
            }
        }
        // Drives with the same rules run side by side
        while (!QUEUE.isEmpty() && RUNNING.size() < LANES && (RUNNING.isEmpty() || QUEUE.peek().rules.equals(rulesInForce))) {
            Drive drive = QUEUE.remove();
            if (!drive.rules.equals(rulesInForce)) {
                rulesInForce = drive.rules;
                RuleFile.use(server, drive.rules);
            }
            Run run = new Run(drive, freeLane(), server.getLevel(drive.dimension));
            RUNNING.add(run);
            steer(run);
        }
        if (RUNNING.isEmpty() && QUEUE.isEmpty()) {
            if (trace != null) {
                trace.close();
                trace = null;
            } else {
                RuleFile.load(server);
            }
            server = null;
            LOGGER.info("Rule flights done: {} as expected, {} NOT.", asExpected, unexpected);
        }
    }

    private static void steer(Run run) {
        Drive drive = run.drive;
        VehicleEntity vehicle = run.vehicle;
        boolean back = run.tick >= drive.reverseAt;
        vehicle.setForwardInputDown(drive.keys.contains(Key.FORWARD) && !back);
        vehicle.setBackInputDown(drive.keys.contains(Key.BACK) || back && !drive.engineOn);
        vehicle.setLeftInputDown(drive.keys.contains(Key.LEFT));
        vehicle.setRightInputDown(drive.keys.contains(Key.RIGHT));
        vehicle.setUpInputDown(drive.keys.contains(Key.UP));
        vehicle.setDownInputDown(drive.keys.contains(Key.DOWN));
        vehicle.setSprintInputDown(drive.keys.contains(Key.SPRINT));
        vehicle.setEnergy(vehicle.getMaxEnergy());
        if (!Double.isNaN(drive.nose)) {
            double nose = back ? -drive.nose : drive.nose;
            vehicle.setMouseMoveSpeedY((float) Mth.clamp((-nose - vehicle.getXRot()) * 4.0, -15.0, 15.0));
        }
        if (run.tick < 4 && drive.speed > 0) {
            // Superb Warfare stops some planes right after they appear
            vehicle.setDeltaMovement(drive.speed / TICKS_PER_SECOND, 0.0, 0.0);
        }
        if (run.tower != null) {
            run.tower.setForwardInputDown(true);
            run.tower.setEnergy(run.tower.getMaxEnergy());
        }
    }

    private static void watch(Run run) {
        VehicleEntity vehicle = run.vehicle;
        double y = vehicle.getY();
        run.sinkBefore = run.sink;
        run.sink = run.lastY - y;
        run.highest = Math.max(run.highest, y - run.startY);
        run.lowestHealth = Math.min(run.lowestHealth, vehicle.getHealth());
        run.lowestPower = Math.min(run.lowestPower, vehicle.getPower());
        run.fastest = Math.max(run.fastest, vehicle.getDeltaMovement().horizontalDistance() * TICKS_PER_SECOND);
        if (run.drive.height > 0 && run.touchdown < 0 && run.tick > 5 && vehicle.onGround()) {
            run.touchdown = run.tick;
            run.touchdownSink = Math.max(run.sink, run.sinkBefore) * TICKS_PER_SECOND;
        }
        if (run.tick % 20 == 0) {
            if (run.tick > 420) {
                run.lateClimb = Math.max(run.lateClimb, y - run.yOneSecondAgo);
            }
            run.yOneSecondAgo = y;
            if (run.drive.chatty) {
                LOGGER.info(String.format(Locale.ROOT, "   %s %5.1fs  x %6.1f  height %6.1f  %5.1f b/s  climbs %5.1f  nose %4.0f  power %.3f  health %.0f",
                        run.drive.name, run.tick / TICKS_PER_SECOND, vehicle.getX(), run.height(), vehicle.getDeltaMovement().horizontalDistance() * TICKS_PER_SECOND,
                        -run.sink * TICKS_PER_SECOND, -vehicle.getXRot(), vehicle.getPower(), vehicle.getHealth()));
            }
        }
        run.lastY = y;
        if (trace != null) {
            trace.println(String.join(",", run.drive.name, Integer.toString(run.tick), Double.toString(vehicle.getX()), Double.toString(y),
                    Double.toString(vehicle.getZ()), Double.toString(vehicle.getDeltaMovement().x), Double.toString(vehicle.getDeltaMovement().y),
                    Double.toString(vehicle.getDeltaMovement().z), Float.toString(vehicle.getYRot()), Float.toString(vehicle.getXRot()),
                    Float.toString(vehicle.getRoll()), Float.toString(vehicle.getPower()), Float.toString(vehicle.getHealth()),
                    Integer.toString(vehicle.getEnergy()), Boolean.toString(vehicle.onGround())));
        }
    }

    private static void finish(Run run) {
        run.gone = run.vehicle.isRemoved();
        boolean right = run.drive.expected.test(run);
        if (right) {
            asExpected++;
        } else {
            unexpected++;
        }
        LOGGER.info(String.format(Locale.ROOT, "%s %s [%s, %s]: along %.1f, highest %.1f, ends at height %.1f, fastest %.1f b/s, power %.3f to end%s, hurt %.0f%s%s%s",
                right ? "OK   " : "WRONG", run.drive.name, run.drive.vehicle.replace("superbwarfare:", ""), run.drive.dimension.location().getPath(),
                run.along(), run.highest, run.height(), run.fastest, run.vehicle.getPower(),
                run.drive.height > 0 ? run.touchdown < 0 ? ", never down" : String.format(Locale.ROOT, ", down after %.1fs at %.1f b/s", run.touchdown / TICKS_PER_SECOND, run.touchdownSink) : "",
                run.hurt(), run.gone ? ", GONE" : "", run.vehicle.isWreck() ? ", WRECK" : "", run.drive.expectation.isEmpty() ? "" : " (should: " + run.drive.expectation + ")"));
        run.told.forEach(line -> LOGGER.info("         told at {}", line));
        if (run.driver != null) {
            run.driver.stopRiding();
            run.driver.discard();
        }
        run.vehicle.discard();
        if (run.tower != null) {
            run.tower.getPassengers().forEach(Entity::discard);
            run.tower.discard();
        }
        if (run.drive.water) {
            canal(run.level, laneZ(run.lane), Blocks.DIRT);
        }
        RUNNING.remove(run);
    }

    /** Two deep, under the ground's top layer. */
    private static void canal(ServerLevel level, double z, Block block) {
        int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, 0, 0);
        for (BlockPos at : BlockPos.betweenClosed(0, top - 2, Mth.floor(z) - 6, 200, top - 1, Mth.floor(z) + 6)) {
            level.setBlock(at, block.defaultBlockState(), 2);
        }
    }

    private static int freeLane() {
        for (int lane = 0; ; lane++) {
            int candidate = lane;
            if (RUNNING.stream().noneMatch(run -> run.lane == candidate)) {
                return lane;
            }
        }
    }

    private static double laneZ(int lane) {
        return lane * LANE_WIDTH + 8.5;
    }

    private static VehicleEntity create(String id, ServerLevel level, double x, double y, double z) {
        VehicleEntity vehicle = (VehicleEntity) ForgeRegistries.ENTITY_TYPES.getValue(new ResourceLocation(id)).create(level);
        // Minecraft's yaw -90 looks along +x
        vehicle.moveTo(x, y, z, -90.0F, 0.0F);
        level.addFreshEntity(vehicle);
        vehicle.setEnergy(vehicle.getMaxEnergy());
        return vehicle;
    }

    private static Mob mob(ServerLevel level, VehicleEntity vehicle) {
        Mob mob = EntityType.ZOMBIE.create(level);
        mob.setNoAi(true);
        mob.setPersistenceRequired();
        mob.moveTo(vehicle.position());
        level.addFreshEntity(mob);
        return mob;
    }
}
