package com.rinkynooble.superbwarfareperformancefix.mixin;

import com.atsuishio.superbwarfare.entity.vehicle.base.VehicleEntity;
import com.rinkynooble.superbwarfareperformancefix.rules.VehicleLimits;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Lets the vehicle rules act before and after a vehicle's engine, in every tick on both sides. Around the call to travel()
 * and not in the engines, so it also covers vehicles that move themselves (the drone), and comes after what other mods add
 * to an engine. The method is Minecraft's own, so it has two names. Applied only while Superb Warfare's tick still works the
 * way this was written for (see VehicleTickShape).
 */
@Mixin(value = VehicleEntity.class, remap = false)
public abstract class VehicleEntityMixin {
    /** Null while there are no rules. */
    @Unique
    private VehicleLimits superbwarfareperformancefix$limits;

    @Inject(method = {"baseTick", "m_6075_"},
            at = @At(value = "INVOKE", target = "Lcom/atsuishio/superbwarfare/entity/vehicle/base/VehicleEntity;travel()V"))
    private void superbwarfareperformancefix$beforeEngine(CallbackInfo ci) {
        superbwarfareperformancefix$limits = VehicleLimits.beforeEngine((VehicleEntity) (Object) this, superbwarfareperformancefix$limits);
    }

    @Inject(method = {"baseTick", "m_6075_"},
            at = @At(value = "INVOKE", target = "Lcom/atsuishio/superbwarfare/entity/vehicle/base/VehicleEntity;travel()V", shift = At.Shift.AFTER))
    private void superbwarfareperformancefix$afterEngine(CallbackInfo ci) {
        VehicleLimits.afterEngine((VehicleEntity) (Object) this, superbwarfareperformancefix$limits);
    }
}
