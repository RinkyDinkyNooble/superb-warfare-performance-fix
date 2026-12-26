package com.rinkynooble.superbwarfareperformancefix;

import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;

import java.util.HashSet;
import java.util.Set;

/**
 * The vehicle rules hold a vehicle back between its engine and its move, through Superb Warfare's own keys and power. They
 * only work while a vehicle's tick runs the engine once, then takes gravity off, then moves it, and while everything the
 * rules call is still there. A Superb Warfare version that changes that is left alone instead of patched.
 */
public final class VehicleTickShape {
    public static final String VEHICLE_ENTITY = "com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity";
    /** Every method of Superb Warfare's vehicle that the rules call (gradlew verifyRules compares it with the code). */
    public static final Set<String> CALLED = Set.of(
            "computed()Lcom/atsuishio/superbwarfare/data/vehicle/DefaultVehicleData;",
            "getEngineInfo()Lcom/atsuishio/superbwarfare/data/vehicle/subdata/EngineInfo;",
            "getPower()F", "setPower(F)V", "getHealth()F", "getMaxHealth()F", "isWreck()Z", "getLoiterActive()Z", "setLoiterActive(Z)V",
            "forwardInputDown()Z", "backInputDown()Z", "leftInputDown()Z", "rightInputDown()Z", "upInputDown()Z", "downInputDown()Z",
            "setForwardInputDown(Z)V", "setBackInputDown(Z)V", "setLeftInputDown(Z)V", "setRightInputDown(Z)V",
            "setUpInputDown(Z)V", "setDownInputDown(Z)V", "setSprintInputDown(Z)V");

    private static final String OWNER = VEHICLE_ENTITY.replace('.', '/');
    private static final Set<String> TICK = Set.of("baseTick", "m_6075_");
    private static final Set<String> MOVE = Set.of("move", "m_6478_");

    private VehicleTickShape() {
    }

    public static boolean matches(ClassNode vehicleEntity) {
        Set<String> methods = new HashSet<>();
        MethodNode tick = null;
        for (MethodNode method : vehicleEntity.methods) {
            methods.add(method.name + method.desc);
            if (TICK.contains(method.name) && method.desc.equals("()V")) {
                tick = method;
            }
        }
        return tick != null && methods.containsAll(CALLED) && engineThenGravityThenMove(tick);
    }

    private static boolean engineThenGravityThenMove(MethodNode tick) {
        StringBuilder order = new StringBuilder();
        for (AbstractInsnNode insn : tick.instructions) {
            if (insn instanceof MethodInsnNode call && call.getOpcode() == Opcodes.INVOKEVIRTUAL) {
                if (call.owner.equals(OWNER) && call.name.equals("travel") && call.desc.equals("()V")) {
                    order.append("engine ");
                } else if (call.name.equals("getGravity") && call.desc.equals("()D")) {
                    order.append("gravity ");
                } else if (call.owner.equals(OWNER) && MOVE.contains(call.name)) {
                    order.append("move ");
                }
            }
        }
        return order.toString().equals("engine gravity move ");
    }
}
