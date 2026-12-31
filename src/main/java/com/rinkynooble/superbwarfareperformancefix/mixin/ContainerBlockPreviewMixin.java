package com.rinkynooble.superbwarfareperformancefix.mixin;

import com.atsuishio.superbwarfare.client.renderer.special.ContainerBlockPreview;
import com.rinkynooble.superbwarfareperformancefix.client.ShadowPass;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * While you hold a crowbar at a vehicle container, Superb Warfare draws a red or green box around the space the
 * vehicle needs, at AFTER_TRANSLUCENT_BLOCKS. With a shader pack that listener also runs in the shadow pass, and that
 * drawing lands in the picture as a small second box near the crosshair (see {@link ShadowPass}). This skips the
 * shadow pass run; the box never had a shadow.
 */
@Mixin(value = ContainerBlockPreview.class, remap = false)
public abstract class ContainerBlockPreviewMixin {
    @Inject(method = "render", at = @At("HEAD"), cancellable = true)
    private void superbwarfareperformancefix$skipShadowPass(RenderLevelStageEvent event, CallbackInfo ci) {
        if (ShadowPass.afterTranslucentBlocks(event)) {
            ci.cancel();
        }
    }
}
