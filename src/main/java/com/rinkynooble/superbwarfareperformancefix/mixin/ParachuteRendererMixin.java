package com.rinkynooble.superbwarfareperformancefix.mixin;

import com.atsuishio.superbwarfare.client.renderer.curio.ParachuteRenderer;
import com.rinkynooble.superbwarfareperformancefix.client.ShadowPass;
import net.minecraftforge.client.event.RenderLevelStageEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * In first person Superb Warfare draws the open parachute over your head itself, at AFTER_TRANSLUCENT_BLOCKS. With a
 * shader pack that listener also runs in the shadow pass, and that drawing lands in the picture as a small second
 * parachute beside the crosshair (see {@link ShadowPass}). This skips the shadow pass run. The parachute's shadow is
 * unchanged: it comes from the player's body, which the shadow pass draws with its curios. The drawing for other
 * entities (onRenderLiving) is left as it is.
 */
@Mixin(value = ParachuteRenderer.Companion.class, remap = false)
public abstract class ParachuteRendererMixin {
    @Inject(method = "onRenderLevelStage", at = @At("HEAD"), cancellable = true)
    private void superbwarfareperformancefix$skipShadowPass(RenderLevelStageEvent event, CallbackInfo ci) {
        if (ShadowPass.afterTranslucentBlocks(event)) {
            ci.cancel();
        }
    }
}
