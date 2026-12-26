package com.rinkynooble.superbwarfareperformancefix.verify;

import com.rinkynooble.superbwarfareperformancefix.verify.RuleFlights.Drive;
import com.rinkynooble.superbwarfareperformancefix.verify.RuleFlights.Driver;

import java.util.Deque;
import java.util.HashMap;
import java.util.Map;

import static com.rinkynooble.superbwarfareperformancefix.verify.RuleFlights.BORDER;
import static com.rinkynooble.superbwarfareperformancefix.verify.RuleFlights.Key.BACK;
import static com.rinkynooble.superbwarfareperformancefix.verify.RuleFlights.Key.FORWARD;
import static com.rinkynooble.superbwarfareperformancefix.verify.RuleFlights.Key.LEFT;
import static com.rinkynooble.superbwarfareperformancefix.verify.RuleFlights.Key.SPRINT;
import static com.rinkynooble.superbwarfareperformancefix.verify.RuleFlights.Key.UP;
import static com.rinkynooble.superbwarfareperformancefix.verify.RuleFlights.MOON;

/** What RuleFlights drives. Heights in blocks, speeds in blocks per second. */
final class RuleDrives {
    private static final String[] PLANES = {"a_10a", "ju_87", "ac_130h", "j_16", "kv_16", "tom_6"};
    private static final String[] HELICOPTERS = {"ah_6", "mi_28"};
    private static final String[] AIRSHIPS = {"air_sheep", "kirov", "happiest_ghast"};
    private static final String[] GROUND = {"truck", "lav_150", "m_1a_2", "wheel_chair"};
    private static final Map<String, Double> DROVE = new HashMap<>();

    private RuleDrives() {
    }

    private static String rule(String vehicles, String where, String off) {
        return "[[rule]]\nvehicles = " + vehicles + "\n" + where + "\noff = [\"" + off + "\"]\n";
    }

    /** Fits what is at the controls: Superb Warfare flies the Tom 6 and the wheelchair by where a player looks. */
    private static Driver driver(String vehicle) {
        return vehicle.equals("tom_6") || vehicle.equals("wheel_chair") ? Driver.PLAYER : vehicle.equals("drone") ? Driver.NONE : Driver.MOB;
    }

    private static Drive takeOff(String name, String vehicle) {
        Drive drive = new Drive(name + " " + vehicle, vehicle).ticks(600).driver(driver(vehicle));
        return switch (vehicle) {
            case "ah_6", "mi_28" -> drive.keys(FORWARD);
            case "air_sheep", "kirov", "happiest_ghast", "drone" -> drive.keys(FORWARD, UP);
            default -> drive.keys(FORWARD, SPRINT).nose(12);
        };
    }

    /** In the air, with a pilot who does all they can to stay there. */
    private static Drive stayUp(String name, String vehicle, double height) {
        Drive drive = new Drive(name + " " + vehicle, vehicle).ticks(1500).driver(driver(vehicle));
        return switch (vehicle) {
            case "ah_6", "mi_28" -> drive.air(height, 0, 0.09).keys(FORWARD).nose(0);
            case "air_sheep", "kirov", "happiest_ghast", "drone" -> drive.air(height, 0, 0.05).keys(FORWARD, UP);
            case "a_10a", "j_16" -> drive.air(height, 59, 1).keys(FORWARD, SPRINT).nose(8);
            case "tom_6", "kv_16" -> drive.air(height, 30, 1).keys(FORWARD, SPRINT).nose(8);
            default -> drive.air(height, 47, 1).keys(FORWARD, SPRINT).nose(8);
        };
    }

    static void trace(Deque<Drive> queue) {
        for (String[] kind : new String[][]{PLANES, HELICOPTERS, AIRSHIPS, {"drone"}}) {
            for (String vehicle : kind) {
                queue.add(takeOff("take off", vehicle));
                queue.add(stayUp("fly", vehicle, 60).ticks(300));
            }
        }
        queue.add(new Drive("riderless ah_6", "ah_6").air(60, 0, 0.09).driver(Driver.NONE));
        queue.add(new Drive("riderless kirov", "kirov").air(60, 0, 0).driver(Driver.NONE));
        queue.add(new Drive("riderless a_10a", "a_10a").air(60, 59, 1).driver(Driver.NONE));
        queue.add(new Drive("loiter ac_130h", "ac_130h").air(120, 46, 1).loiter());
        for (String vehicle : GROUND) {
            queue.add(new Drive("drive " + vehicle, vehicle).keys(FORWARD, LEFT).driver(driver(vehicle)));
        }
        queue.add(new Drive("sail speedboat", "speedboat").keys(FORWARD).water());
    }

    static void rules(Deque<Drive> queue) {
        String noFlight = rule("[\"flying\"]", "dimensions = [\"sbwfix:moon\"]", "flight");
        // Nothing takes off there, and everything still does at home, under the same rule
        for (String[] kind : new String[][]{PLANES, HELICOPTERS, AIRSHIPS, {"drone"}}) {
            for (String vehicle : kind) {
                boolean plane = kind == PLANES;
                queue.add(takeOff("banned", vehicle).rules(noFlight).in(MOON).driver(Driver.PLAYER)
                        .expect(plane ? "stays down, rolls" : "stays down", run -> run.stayedDown() && !run.gone && (!plane || run.along() > 20)));
                queue.add(takeOff("home", vehicle).rules(noFlight).expect("flies", run -> run.highest > 8));
            }
        }
        // In the air when the rule starts to apply: comes down and stays down, unhurt
        for (String[] kind : new String[][]{PLANES, HELICOPTERS, AIRSHIPS, {"drone"}}) {
            for (String vehicle : kind) {
                // A drone's climb key takes it up faster and faster, so its way down is long
                queue.add(stayUp("loaded in the air", vehicle, 30).rules(noFlight).in(MOON).driver(Driver.PLAYER).ticks(vehicle.equals("drone") ? 2600 : 1500)
                        .expect("comes down softly for good", run -> run.landedSoftly() && run.lateClimb < 0.5));
            }
        }
        for (String vehicle : new String[]{"ah_6", "kirov", "drone", "a_10a"}) {
            queue.add(new Drive("riderless " + vehicle, vehicle).rules(noFlight).in(MOON).driver(Driver.NONE).ticks(900)
                    .air(40, vehicle.equals("a_10a") ? 59 : 0, vehicle.equals("ah_6") ? 0.09 : vehicle.equals("a_10a") ? 1 : 0)
                    .expect("comes down", RuleFlights.Run::landedSoftly));
        }
        queue.add(new Drive("loitering ac_130h", "ac_130h").rules(noFlight).in(MOON).air(60, 46, 1).loiter().ticks(1500).driver(Driver.PLAYER)
                .expect("comes down, autopilot off", run -> run.touchdown >= 0 && !run.vehicle.getLoiterActive()));

        // What doesn't fly doesn't notice a flight rule
        for (String vehicle : GROUND) {
            queue.add(new Drive("free " + vehicle, vehicle).in(MOON).keys(FORWARD).driver(driver(vehicle)).ticks(300)
                    .expect("drives", run -> DROVE.put(vehicle, run.along()) == null && run.along() > 5));
        }
        String nothingFlies = rule("[\"*\"]", "dimensions = [\"sbwfix:moon\"]", "flight");
        for (String vehicle : GROUND) {
            queue.add(new Drive("flight off " + vehicle, vehicle).rules(nothingFlies).in(MOON).keys(FORWARD).driver(driver(vehicle)).ticks(300)
                    .expect("drives exactly as far", run -> run.along() == DROVE.get(vehicle)));
        }

        String nothingRuns = rule("[\"*\", \"!superbwarfare:lav_150\"]", "dimensions = [\"sbwfix:moon\"]", "operation");
        for (String vehicle : new String[]{"truck", "m_1a_2", "wheel_chair", "a_10a", "ah_6", "kirov", "drone"}) {
            queue.add(takeOff("operation off", vehicle).rules(nothingRuns).in(MOON).driver(Driver.PLAYER).keys(LEFT).ticks(300)
                    .expect("doesn't move", run -> run.stayedDown() && Math.abs(run.along()) < 0.6 && run.vehicle.getPower() == 0));
        }
        queue.add(new Drive("operation off speedboat", "speedboat").rules(nothingRuns).in(MOON).driver(Driver.PLAYER).keys(FORWARD).ticks(300).water()
                .expect("doesn't move", run -> Math.abs(run.along()) < 1 && run.vehicle.getPower() == 0));
        queue.add(new Drive("excepted lav_150", "lav_150").rules(nothingRuns).in(MOON).keys(FORWARD).ticks(300).expect("drives", run -> run.along() > 5));
        queue.add(new Drive("operation off, towed truck", "truck").rules(nothingRuns).in(MOON).ticks(400).towedBy("lav_150")
                .expect("is pulled along", run -> run.along() > 10));
        for (String vehicle : new String[]{"ah_6", "ju_87"}) {
            queue.add(stayUp("operation off in the air", vehicle, 30).rules(nothingRuns).in(MOON).driver(Driver.PLAYER)
                    .expect("comes down softly, stands", run -> run.landedSoftly() && run.vehicle.getPower() == 0));
        }

        String desert = rule("[\"flying\"]", "dimensions = [\"minecraft:overworld\"]\nbiomes = [\"minecraft:desert\"]\nmessage = \"Sand gets into everything here.\"", "flight")
                + rule("[\"cars\"]", "biomes = [\"minecraft:desert\"]", "operation");
        queue.add(new Drive("across the border a_10a", "a_10a").rules(desert).air(60, 59, 1).keys(FORWARD).nose(0).ticks(1500).driver(Driver.PLAYER).chatty()
                .expect("comes down softly past the border", run -> run.landedSoftly() && run.vehicle.getX() > BORDER));
        queue.add(new Drive("across the border above the world j_16", "j_16").rules(desert).air(450, 59, 1).keys(FORWARD).nose(0).ticks(500).driver(Driver.PLAYER)
                .expect("loses its power there too", run -> run.vehicle.getPower() < 0.03F && run.height() < 440 && !run.told.isEmpty()));
        queue.add(new Drive("across the border mi_28", "mi_28").rules(desert).from(BORDER - 130).air(40, 30, 0.095).keys(FORWARD).nose(-12).ticks(1500).driver(Driver.PLAYER).chatty()
                .expect("comes down softly past the border", run -> run.landedSoftly() && run.vehicle.getX() > BORDER));
        queue.add(new Drive("turns back in time ah_6", "ah_6").rules(desert).from(BORDER - 40).air(40, 20, 0.095).keys(FORWARD).nose(-15).reverseAt(60).ticks(500).driver(Driver.PLAYER).chatty()
                .expect("flies on", run -> run.highest > 40 && run.touchdown < 0 && run.vehicle.getX() < BORDER && run.height() > 10));
        queue.add(new Drive("across the border truck", "truck").rules(desert).from(BORDER - 60).keys(FORWARD).ticks(900).driver(Driver.PLAYER).chatty()
                .expect("stops past the border", run -> run.vehicle.getX() > BORDER && run.vehicle.getPower() == 0 && run.vehicle.getDeltaMovement().horizontalDistance() < 0.01));
        queue.add(new Drive("turns back in time truck", "truck").rules(desert).from(BORDER - 20).keys(FORWARD).reverseAt(120).ticks(500).driver(Driver.PLAYER).chatty()
                .expect("gets back", run -> run.vehicle.getX() < BORDER - 10));
        queue.add(takeOff("in the desert", "ah_6").rules(desert).from(BORDER + 200).driver(Driver.PLAYER).expect("stays down", RuleFlights.Run::stayedDown));
        queue.add(takeOff("before the desert", "ah_6").rules(desert).from(BORDER - 100).driver(Driver.PLAYER).expect("flies", run -> run.highest > 8));
        queue.add(new Drive("other kinds in the desert m_1a_2", "m_1a_2").rules(desert).from(BORDER + 100).keys(FORWARD).ticks(300).expect("drives", run -> run.along() > 5));

        String onlyHome = rule("[\"flying\", \"!superbwarfare:ah_6\"]", "dimensions = [\"*\", \"!minecraft:overworld\"]", "flight");
        queue.add(takeOff("everywhere except home", "mi_28").rules(onlyHome).in(MOON).expect("stays down", RuleFlights.Run::stayedDown));
        queue.add(takeOff("at home", "mi_28").rules(onlyHome).expect("flies", run -> run.highest > 8));
        queue.add(takeOff("left out of the rule", "ah_6").rules(onlyHome).in(MOON).expect("flies", run -> run.highest > 8));

        // Taking the rules away in between gives everything back
        queue.add(takeOff("no rules again", "a_10a").in(MOON).expect("flies", run -> run.highest > 8));
        queue.add(new Drive("no rules again backwards", "truck").in(MOON).keys(BACK).ticks(200).expect("drives", run -> run.along() < -3));
    }
}
