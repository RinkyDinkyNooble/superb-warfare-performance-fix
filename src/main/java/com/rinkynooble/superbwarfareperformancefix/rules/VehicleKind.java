package com.rinkynooble.superbwarfareperformancefix.rules;

import com.atsuishio.superbwarfare.data.vehicle.DefaultVehicleData;
import com.atsuishio.superbwarfare.data.vehicle.subdata.EngineType;
import com.atsuishio.superbwarfare.data.vehicle.subdata.VehicleType;
import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The kinds of vehicles a rule can name, from the type and the engine in each vehicle's own Superb Warfare data, so
 * addons' vehicles have a kind too. Every kind is written in the plural or the singular.
 */
public enum VehicleKind {
    /** Everything that leaves the ground, whatever its type says. */
    FLYING("flying"),
    PLANES("planes", "plane", "airplanes", "airplane"),
    HELICOPTERS("helicopters", "helicopter"),
    AIRSHIPS("airships", "airship"),
    DRONES("drones", "drone"),
    TANKS("tanks", "tank"),
    APCS("apcs", "apc"),
    ANTI_AIR("aa"),
    CARS("cars", "car"),
    BOATS("boats", "boat"),
    ARTILLERY("artillery"),
    DEFENSES("defenses", "defense"),
    SPECIAL("special");

    /** What keeps a vehicle in the air. */
    public enum Lift {
        NONE, WINGS, ROTOR, BALLOON, DRONE,
        /** An addon's aircraft that moves itself instead of using one of Superb Warfare's engines. */
        OWN
    }

    private final List<String> names;

    VehicleKind(String... names) {
        this.names = List.of(names);
    }

    /** The kind with this name, or null. */
    static VehicleKind named(String name) {
        String lowerCase = name.toLowerCase(Locale.ROOT);
        for (VehicleKind kind : values()) {
            if (kind.names.contains(lowerCase)) {
                return kind;
            }
        }
        return null;
    }

    static String allNames() {
        return Arrays.stream(values()).map(kind -> kind.names.get(0)).collect(Collectors.joining(", "));
    }

    static Set<VehicleKind> of(VehicleEntity vehicle) {
        Set<VehicleKind> kinds = EnumSet.noneOf(VehicleKind.class);
        VehicleKind byType = ofType(vehicle.computed().getType());
        if (byType != null) {
            kinds.add(byType);
        }
        Lift lift = lift(vehicle);
        if (lift != Lift.NONE) {
            kinds.add(FLYING);
        }
        switch (lift) {
            case WINGS -> kinds.add(PLANES);
            case ROTOR -> kinds.add(HELICOPTERS);
            case BALLOON -> kinds.add(AIRSHIPS);
            case DRONE -> kinds.add(DRONES);
            default -> {
            }
        }
        return kinds;
    }

    static Lift lift(VehicleEntity vehicle) {
        DefaultVehicleData data = vehicle.computed();
        EngineType engine = data.getEngineType();
        if (engine == EngineType.AIRCRAFT || engine == EngineType.TOM6) {
            return Lift.WINGS;
        }
        if (engine == EngineType.HELICOPTER) {
            return Lift.ROTOR;
        }
        if (engine == EngineType.AIRSHIP) {
            return Lift.BALLOON;
        }
        VehicleType type = data.getType();
        if (type == VehicleType.DRONE) {
            return Lift.DRONE;
        }
        boolean aircraft = type == VehicleType.AIRPLANE || type == VehicleType.HELICOPTER || type == VehicleType.AIRSHIP;
        return aircraft ? Lift.OWN : Lift.NONE;
    }

    /** False for guns and towers, which stand where they are, and for anything without an engine of its own. */
    static boolean moves(VehicleEntity vehicle) {
        EngineType engine = vehicle.computed().getEngineType();
        return lift(vehicle) != Lift.NONE || engine != EngineType.EMPTY && engine != EngineType.FIXED;
    }

    private static VehicleKind ofType(VehicleType type) {
        if (type == null) {
            return null;
        }
        return switch (type) {
            case AIRPLANE -> PLANES;
            case HELICOPTER -> HELICOPTERS;
            case AIRSHIP -> AIRSHIPS;
            case DRONE -> DRONES;
            case TANK -> TANKS;
            case APC -> APCS;
            case AA -> ANTI_AIR;
            case CAR -> CARS;
            case BOAT -> BOATS;
            case ARTILLERY -> ARTILLERY;
            case DEFENSE -> DEFENSES;
            case SPECIAL -> SPECIAL;
            default -> null;
        };
    }
}
