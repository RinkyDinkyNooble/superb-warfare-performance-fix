package com.rinkynooble.superbwarfareperformancefix.rules;

import net.minecraft.resources.ResourceLocation;

import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;

/**
 * One list of a rule, such as {@code ["*", "#minecraft:is_ocean", "!minecraft:river"]}: everything it names, except what
 * it names with a "!".
 */
public final class Selector {
    /** What the entries with or without a "!" name. */
    static final class Names {
        private boolean all;
        private final Set<VehicleKind> kinds = EnumSet.noneOf(VehicleKind.class);
        final Set<ResourceLocation> ids = new HashSet<>();
        final Set<ResourceLocation> tags = new HashSet<>();

        private boolean isEmpty() {
            return !all && kinds.isEmpty() && ids.isEmpty() && tags.isEmpty();
        }

        private boolean match(ResourceLocation id, Set<VehicleKind> itsKinds, Predicate<ResourceLocation> hasTag) {
            if (all || ids.contains(id)) {
                return true;
            }
            for (VehicleKind kind : kinds) {
                if (itsKinds.contains(kind)) {
                    return true;
                }
            }
            for (ResourceLocation tag : tags) {
                if (hasTag.test(tag)) {
                    return true;
                }
            }
            return false;
        }
    }

    final Names named = new Names();
    final Names except = new Names();

    private Selector() {
    }

    /**
     * @param setting the name of the list, for the message when an entry makes no sense
     * @param kinds   whether it may also name kinds of vehicles
     */
    static Selector read(String setting, List<String> entries, boolean kinds) throws RuleException {
        Selector selector = new Selector();
        for (String entry : entries) {
            boolean exception = entry.startsWith("!");
            Names names = exception ? selector.except : selector.named;
            String name = (exception ? entry.substring(1) : entry).trim();
            if (name.equals("*") && !exception) {
                names.all = true;
            } else if (name.contains(":")) {
                boolean tag = name.startsWith("#");
                ResourceLocation id = ResourceLocation.tryParse(tag ? name.substring(1) : name);
                if (id == null) {
                    throw new RuleException("\"" + entry + "\" in " + setting + " isn't an id (lowercase letters, digits and _ - . / only)");
                }
                (tag ? names.tags : names.ids).add(id);
            } else {
                VehicleKind kind = kinds ? VehicleKind.named(name) : null;
                if (kind == null) {
                    throw new RuleException("\"" + entry + "\" in " + setting + " isn't known. "
                            + (name.equalsIgnoreCase("aircraft") ? "Write \"planes\", or \"flying\" for everything that flies" : kinds
                            ? "Write an id with its namespace (superbwarfare:ah_6), a tag (#namespace:name), \"*\", or one of: " + VehicleKind.allNames()
                            : "Write an id with its namespace (minecraft:the_nether), a tag (#namespace:name) or \"*\""));
                }
                names.kinds.add(kind);
            }
        }
        if (selector.named.isEmpty()) {
            throw new RuleException(setting + (entries.isEmpty() ? " is empty"
                    : " only says what to leave out. For everything except those, start it with \"*\""));
        }
        return selector;
    }

    public boolean matches(ResourceLocation id, Set<VehicleKind> kinds, Predicate<ResourceLocation> hasTag) {
        return named.match(id, kinds, hasTag) && !except.match(id, kinds, hasTag);
    }

    public boolean matches(ResourceLocation id, Predicate<ResourceLocation> hasTag) {
        return matches(id, Set.of(), hasTag);
    }
}
