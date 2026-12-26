package com.rinkynooble.superbwarfareperformancefix.verify;

import com.rinkynooble.superbwarfareperformancefix.VehicleTickShape;
import com.rinkynooble.superbwarfareperformancefix.rules.VehicleKind;
import com.rinkynooble.superbwarfareperformancefix.rules.VehicleRule;
import com.rinkynooble.superbwarfareperformancefix.rules.VehicleRules;
import net.minecraft.resources.ResourceLocation;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.jar.JarFile;

/**
 * gradlew verifyRules: how the rules file is read, mistakes included, and whether Superb Warfare's vehicle tick is still
 * the one the rules were written for. What the rules do to a vehicle is checked on a server (RuleFlights).
 */
public final class RuleCheck {
    private static final String VEHICLE = "com/atsuishio/superbwarfare/entity/vehicle/base/VehicleEntity";
    private static final Set<VehicleKind> HELICOPTER = EnumSet.of(VehicleKind.FLYING, VehicleKind.HELICOPTERS);
    private static final Set<VehicleKind> TANK = EnumSet.of(VehicleKind.TANKS);
    private static int failures;
    private static int checks;

    public static void main(String[] args) throws IOException {
        reading();
        mistakes();
        choosing();
        shape();
        System.out.println(failures == 0 ? "All " + checks + " checks passed." : failures + " of " + checks + " checks FAILED.");
        if (failures > 0) {
            System.exit(1);
        }
    }

    private static void reading() throws IOException {
        expect("an empty file", "", 0);
        expect("only comments", "# nothing\r\n\r\n   # here\r\n", 0);
        expect("one rule", rule("vehicles = [\"planes\"]", "dimensions = [\"a:b\"]", "off = [\"flight\"]"), 1);
        expect("single texts instead of lists", rule("vehicles = \"plane\"", "dimensions = \"a:b\"", "off = \"operation\"", "message = \"No 100% air\""), 1);
        expect("two rules, comments, Windows lines", ("# one\n" + rule("vehicles = [\"*\"] # all", "biomes = [\"#minecraft:is_ocean\"]", "off = [\"flight\", \"operation\"]")
                + "# two\n" + rule("vehicles = [", "  \"flying\", # each on its line", "  \"!a:b\"", "]", "dimensions = [\"*\", \"!a:b\"]", "off = [\"flight\"]")).replace("\n", "\r\n"), 2);
        expect("[rule] and [[rules]] for [[rule]]", rule("vehicles = \"*\"", "dimensions = \"a:b\"", "off = \"flight\"").replace("[[rule]]", "[rule]")
                + rule("vehicles = \"*\"", "dimensions = \"a:b\"", "off = \"flight\"").replace("[[rule]]", " [[ rules ]] # x"), 2);
        String template = new String(RuleCheck.class.getResourceAsStream("/superbwarfareperformancefix-vehicle-rules.toml").readAllBytes(), StandardCharsets.UTF_8);
        expect("the file as it ships", template, 0);
        StringBuilder examples = new StringBuilder();
        for (String line : template.split("\\R")) {
            if (line.matches("#   \\S.*")) {
                examples.append(line.substring(4)).append('\n');
            }
        }
        expect("the examples in it", examples.toString(), 2);
    }

    private static void mistakes() {
        String good = rule("vehicles = [\"planes\"]", "dimensions = [\"a:b\"]", "off = [\"flight\"]");
        String[][] wrong = {
                {"a missing quote", "vehicles = [\"planes]\ndimensions = [\"a:b\"]\noff = [\"flight\"]", "can't be read"},
                {"a missing bracket", "vehicles = [\"planes\"\ndimensions = [\"a:b\"]\noff = [\"flight\"]", "can't be read"},
                {"no quotes", "vehicles = planes\ndimensions = [\"a:b\"]\noff = [\"flight\"]", "can't be read"},
                {"a setting twice", "vehicles = \"*\"\nvehicles = \"planes\"\ndimensions = \"a:b\"\noff = \"flight\"", "can't be read"},
                {"a mistyped setting", "vehicles = \"*\"\ndimension = \"a:b\"\nbiomes = \"a:b\"\noff = \"flight\"", "no setting \"dimension\""},
                {"a mistyped kind", "vehicles = [\"plains\"]\ndimensions = \"a:b\"\noff = \"flight\"", "\"plains\" in vehicles isn't known"},
                {"aircraft", "vehicles = [\"aircraft\"]\ndimensions = \"a:b\"\noff = \"flight\"", "Write \"planes\", or \"flying\""},
                {"an id without its namespace", "vehicles = \"*\"\ndimensions = [\"the_nether\"]\noff = \"flight\"", "\"the_nether\" in dimensions isn't known"},
                {"a kind for a dimension", "vehicles = \"*\"\ndimensions = [\"planes\"]\noff = \"flight\"", "\"planes\" in dimensions isn't known"},
                {"an id with capitals", "vehicles = \"*\"\ndimensions = [\"ad_astra:Moon\"]\noff = \"flight\"", "isn't an id"},
                {"no vehicles", "dimensions = \"a:b\"\noff = \"flight\"", "which vehicles"},
                {"an empty list of vehicles", "vehicles = []\ndimensions = \"a:b\"\noff = \"flight\"", "vehicles is empty"},
                {"nowhere", "vehicles = \"*\"\noff = \"flight\"", "doesn't say where"},
                {"an empty list of dimensions", "vehicles = \"*\"\ndimensions = []\noff = \"flight\"", "dimensions is empty"},
                {"only exceptions", "vehicles = \"*\"\ndimensions = [\"!a:b\"]\noff = \"flight\"", "start it with \"*\""},
                {"nothing off", "vehicles = \"*\"\ndimensions = \"a:b\"", "what is off"},
                {"off mistyped", "vehicles = \"*\"\ndimensions = \"a:b\"\noff = [\"fly\"]", "\"fly\" in off isn't known"},
                {"a number", "vehicles = 5\ndimensions = \"a:b\"\noff = \"flight\"", "vehicles takes texts in quotes"},
                {"an empty entry", "vehicles = [\"\"]\ndimensions = \"a:b\"\noff = \"flight\"", "isn't known"},
                {"no everything exception", "vehicles = [\"*\", \"!*\"]\ndimensions = \"a:b\"\noff = \"flight\"", "isn't known"},
        };
        for (String[] mistake : wrong) {
            // Between two good rules, which both have to survive it
            expect(mistake[0], good + rule(mistake[1]) + good, 2, "line 5 is skipped: ", mistake[2]);
        }
        expect("something before the first rule", "vehicles = \"*\"\n" + good, 1, "line 1 is skipped", "[[rule]]");
        expect("another table in a rule", good + "[other]\nx = 1\n", 0, "no setting \"other\"");
    }

    private static void choosing() {
        VehicleRule rule = single(rule("vehicles = [\"flying\", \"#a:tag\", \"!a:special\"]", "dimensions = [\"*\", \"!a:home\", \"!#a:safe\"]",
                "biomes = [\"#a:wet\", \"a:lake\"]", "off = \"flight\""));
        check("a kind", rule.vehicles().matches(id("a:any"), HELICOPTER, tag -> false));
        check("another kind", !rule.vehicles().matches(id("a:any"), TANK, tag -> false));
        check("a tag", rule.vehicles().matches(id("a:any"), TANK, id("a:tag")::equals));
        check("an exception by id", !rule.vehicles().matches(id("a:special"), HELICOPTER, tag -> true));
        check("everywhere", rule.dimensions().matches(id("a:away"), tag -> false));
        check("everywhere except an id", !rule.dimensions().matches(id("a:home"), tag -> false));
        check("everywhere except a tag", !rule.dimensions().matches(id("a:away"), id("a:safe")::equals));
        check("a biome by id", rule.biomes().matches(id("a:lake"), tag -> false));
        check("a biome by tag", rule.biomes().matches(id("a:sea"), id("a:wet")::equals));
        check("another biome", !rule.biomes().matches(id("a:sea"), tag -> false));
        check("a biome without an id", !rule.biomes().matches(null, tag -> false));
        check("only flight is off", rule.flightOff() && !rule.operationOff() && rule.message() == null);
    }

    private static void shape() throws IOException {
        ClassNode dev = read(RuleCheck.class.getResourceAsStream("/" + VEHICLE + ".class"));
        check("the vehicle tick in the dev jar", VehicleTickShape.matches(dev));
        try (JarFile jar = new JarFile(System.getProperty("sbwfix.productionJar"))) {
            check("the vehicle tick in the production jar", VehicleTickShape.matches(read(jar.getInputStream(jar.getEntry(VEHICLE + ".class")))));
        }
        dev.methods.removeIf(method -> method.name.equals("setLoiterActive"));
        check("refused without a method the rules call", !VehicleTickShape.matches(dev));
        ClassNode moved = read(RuleCheck.class.getResourceAsStream("/" + VEHICLE + ".class"));
        for (MethodNode method : moved.methods) {
            for (AbstractInsnNode insn : method.instructions) {
                if (insn instanceof MethodInsnNode call && call.name.equals("travel")) {
                    call.name = "drive";
                }
            }
        }
        check("refused without the engine in the tick", !VehicleTickShape.matches(moved));

        // The methods the shape asks for are the ones the rules really call
        Set<String> superbWarfares = new TreeSet<>();
        for (MethodNode method : read(RuleCheck.class.getResourceAsStream("/" + VEHICLE + ".class")).methods) {
            superbWarfares.add(method.name + method.desc);
        }
        Set<String> called = new TreeSet<>();
        for (String name : List.of("VehicleLimits", "VehicleKind", "VehicleRule")) {
            for (MethodNode method : read(VehicleRules.class.getResourceAsStream(name + ".class")).methods) {
                for (AbstractInsnNode insn : method.instructions) {
                    if (insn instanceof MethodInsnNode call && call.owner.equals(VEHICLE) && superbWarfares.contains(call.name + call.desc)) {
                        called.add(call.name + call.desc);
                    }
                }
            }
        }
        // Minecraft's own methods that Superb Warfare overrides are always there
        called.removeAll(Set.of("setDeltaMovement(Lnet/minecraft/world/phys/Vec3;)V", "getFirstPassenger()Lnet/minecraft/world/entity/Entity;"));
        check("the shape lists what the rules call " + called, called.equals(new TreeSet<>(VehicleTickShape.CALLED)));
    }

    private static ClassNode read(InputStream in) throws IOException {
        try (in) {
            ClassNode node = new ClassNode();
            new ClassReader(in.readAllBytes()).accept(node, 0);
            return node;
        }
    }

    private static ResourceLocation id(String id) {
        return new ResourceLocation(id);
    }

    private static String rule(String... lines) {
        return "[[rule]]\n" + String.join("\n", lines) + "\n";
    }

    private static VehicleRule single(String text) {
        return VehicleRules.read(text, problem -> {
            throw new AssertionError(problem);
        }).list().get(0);
    }

    /** @param problem what the one problem has to say; none when there is nothing here */
    private static void expect(String what, String text, int rules, String... problem) {
        List<String> problems = new ArrayList<>();
        int read = VehicleRules.read(text, problems::add).list().size();
        boolean right = read == rules && problems.size() == (problem.length > 0 ? 1 : 0);
        for (String part : problem) {
            right &= !problems.isEmpty() && problems.get(0).contains(part);
        }
        check(what + ": " + read + " rules " + problems, right);
    }

    private static void check(String what, boolean right) {
        checks++;
        if (!right) {
            failures++;
        }
        System.out.println((right ? "ok    " : "WRONG ") + what);
    }
}
