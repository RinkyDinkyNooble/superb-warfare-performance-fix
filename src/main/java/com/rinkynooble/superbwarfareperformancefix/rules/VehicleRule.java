package com.rinkynooble.superbwarfareperformancefix.rules;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.electronwill.nightconfig.core.UnmodifiableConfig;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * One [[rule]]: which vehicles, where, and what is off there.
 *
 * @param line       where it starts in the file, for the log
 * @param dimensions null: any
 * @param biomes     null: any
 * @param message    the pack's own words for the driver, as text or a lang key, or null
 */
public record VehicleRule(int line, Selector vehicles, Selector dimensions, Selector biomes, boolean flightOff, boolean operationOff,
                   String message) {
    private static final Set<String> SETTINGS = Set.of("vehicles", "dimensions", "biomes", "off", "message");

    static VehicleRule read(int line, UnmodifiableConfig table) throws RuleException {
        for (String setting : table.valueMap().keySet()) {
            if (!SETTINGS.contains(setting)) {
                throw new RuleException("there is no setting \"" + setting + "\" (vehicles, dimensions, biomes, off, message)");
            }
        }
        List<String> vehicles = strings(table, "vehicles");
        if (vehicles == null) {
            throw new RuleException("it doesn't say which vehicles");
        }
        List<String> dimensions = strings(table, "dimensions");
        List<String> biomes = strings(table, "biomes");
        if (dimensions == null && biomes == null) {
            throw new RuleException("it doesn't say where: it needs dimensions, biomes or both (dimensions = [\"*\"] for everywhere)");
        }
        List<String> off = strings(table, "off");
        if (off == null || off.isEmpty()) {
            throw new RuleException("it doesn't say what is off: \"flight\" or \"operation\"");
        }
        boolean flight = false;
        boolean operation = false;
        for (String what : off) {
            switch (what.toLowerCase(Locale.ROOT)) {
                case "flight" -> flight = true;
                case "operation" -> operation = true;
                default -> throw new RuleException("\"" + what + "\" in off isn't known. It takes \"flight\" and \"operation\"");
            }
        }
        List<String> message = strings(table, "message");
        if (message != null && message.size() != 1) {
            throw new RuleException("message takes one text");
        }
        return new VehicleRule(line, Selector.read("vehicles", vehicles, true),
                dimensions == null ? null : Selector.read("dimensions", dimensions, false),
                biomes == null ? null : Selector.read("biomes", biomes, false),
                flight, operation, message == null || message.get(0).isEmpty() ? null : message.get(0));
    }

    /** A list of texts, also when it's written as a single text; null when it isn't there. */
    private static List<String> strings(UnmodifiableConfig table, String setting) throws RuleException {
        Object value = table.valueMap().get(setting);
        if (value == null) {
            return null;
        }
        List<String> strings = new ArrayList<>();
        for (Object entry : value instanceof List<?> list ? list : List.of(value)) {
            if (!(entry instanceof String string)) {
                throw new RuleException(setting + " takes texts in quotes, not " + entry);
            }
            strings.add(string.trim());
        }
        return strings;
    }

    boolean appliesTo(EntityType<?> type, ResourceLocation id, Set<VehicleKind> kinds) {
        return vehicles.matches(id, kinds, tag -> type.is(TagKey.create(Registries.ENTITY_TYPE, tag)));
    }

    /** Tags of a dimension are the tags of its dimension type; dimensions themselves have none. */
    boolean appliesIn(Level level) {
        return dimensions == null || dimensions.matches(level.dimension().location(),
                tag -> level.dimensionTypeRegistration().is(TagKey.create(Registries.DIMENSION_TYPE, tag)));
    }

    boolean appliesIn(Holder<Biome> biome) {
        return biomes == null || biomes.matches(biome.unwrapKey().map(ResourceKey::location).orElse(null),
                tag -> biome.is(TagKey.create(Registries.BIOME, tag)));
    }
}
