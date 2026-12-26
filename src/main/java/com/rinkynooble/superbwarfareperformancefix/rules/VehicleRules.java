package com.rinkynooble.superbwarfareperformancefix.rules;

import com.electronwill.nightconfig.core.CommentedConfig;
import com.electronwill.nightconfig.toml.TomlParser;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.regex.Pattern;

/**
 * The rules in force. A vehicle works out which of them concern it when it first meets this object and keeps the answer,
 * so whenever rules or tags change there is a new object, even with the same rules.
 *
 * <p>In single player the server and the client share it. On a client of another server it holds what that server sent, or
 * nothing.
 */
public final class VehicleRules {
    public static final VehicleRules NONE = new VehicleRules("", List.of());

    private static final Pattern RULE_HEADER = Pattern.compile("\\s*\\[{1,2}\\s*rules?\\s*]{1,2}\\s*(#.*)?");
    private static volatile VehicleRules current = NONE;

    private final String text;
    private final List<VehicleRule> rules;

    private VehicleRules(String text, List<VehicleRule> rules) {
        this.text = text;
        this.rules = rules;
    }

    public static VehicleRules current() {
        return current;
    }

    static void use(VehicleRules rules) {
        current = rules;
    }

    /** On a client that leaves a server: the next one may not have this mod, and then wouldn't replace its rules. */
    public static void forget() {
        current = NONE;
    }

    /** Makes every vehicle look its rules up again, because the tags they name may have changed. */
    static void tagsChanged() {
        VehicleRules rules = current;
        if (!rules.isEmpty()) {
            current = new VehicleRules(rules.text, rules.rules);
        }
    }

    boolean isEmpty() {
        return rules.isEmpty();
    }

    public List<VehicleRule> list() {
        return rules;
    }

    /** The file's text these rules came from. */
    String text() {
        return text;
    }

    /**
     * Reads the rules file. Each rule is read on its own, so a mistake in one, even a missing quote, costs only that rule.
     *
     * @param problems takes one line for every rule that is skipped
     */
    public static VehicleRules read(String text, Consumer<String> problems) {
        List<VehicleRule> rules = new ArrayList<>();
        String[] lines = text.split("\\R", -1);
        int start = nextHeader(lines, 0);
        readRest(lines, start, problems);
        while (start < lines.length) {
            int end = nextHeader(lines, start + 1);
            try {
                rules.add(VehicleRule.read(start + 1, parse(lines, start + 1, end)));
            } catch (RuleException e) {
                problems.accept("the rule at line " + (start + 1) + " is skipped: " + e.getMessage() + ".");
            }
            start = end;
        }
        return new VehicleRules(text, List.copyOf(rules));
    }

    /** Before the first rule there is only room for comments. */
    private static void readRest(String[] lines, int end, Consumer<String> problems) {
        for (int i = 0; i < end; i++) {
            String line = lines[i].trim();
            if (!line.isEmpty() && !line.startsWith("#")) {
                problems.accept("line " + (i + 1) + " is skipped: every rule starts with a line that says [[rule]].");
                return;
            }
        }
    }

    private static int nextHeader(String[] lines, int from) {
        for (int i = from; i < lines.length; i++) {
            if (RULE_HEADER.matcher(lines[i]).matches()) {
                return i;
            }
        }
        return lines.length;
    }

    private static CommentedConfig parse(String[] lines, int from, int to) throws RuleException {
        StringBuilder table = new StringBuilder();
        for (int i = from; i < to; i++) {
            table.append(lines[i]).append('\n');
        }
        try {
            return new TomlParser().parse(table.toString());
        } catch (RuntimeException e) {
            throw new RuleException("it can't be read, look for a missing quote, comma or bracket (" + e.getMessage() + ")");
        }
    }
}
