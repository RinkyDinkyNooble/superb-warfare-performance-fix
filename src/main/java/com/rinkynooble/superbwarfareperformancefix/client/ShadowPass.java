package com.rinkynooble.superbwarfareperformancefix.client;

import com.atsuishio.superbwarfare.compat.oculus.OculusCompat;
import net.minecraftforge.client.event.RenderLevelStageEvent;

/**
 * Tells Superb Warfare's level stage drawings apart from the shadow map's.
 *
 * <p>Embeddium fires Forge's level stage event after each chunk layer it draws, and Oculus draws the shadow map's
 * chunk layers through the same method, with the sun's matrix. So a listener at AFTER_TRANSLUCENT_BLOCKS runs twice
 * a frame with a shader pack whose shadows include water and glass (Oculus' default). Superb Warfare's listeners then
 * write into Minecraft's own buffers, which the shadow pass doesn't use (Oculus swaps only the level renderer's), so
 * the first drawing never reaches the shadow map: it waits in the main buffers and shows up in the picture, placed
 * by the sun's matrix, as a small copy near the crosshair.
 */
public final class ShadowPass {
    private ShadowPass() {
    }

    /**
     * True for the shadow map's AFTER_TRANSLUCENT_BLOCKS event. The stage is checked first, since Superb Warfare's
     * shadow pass question goes through reflection: then it is asked twice a frame. False without Oculus.
     */
    public static boolean afterTranslucentBlocks(RenderLevelStageEvent event) {
        return event.getStage() == RenderLevelStageEvent.Stage.AFTER_TRANSLUCENT_BLOCKS
                && OculusCompat.INSTANCE.isRenderingShadowPass();
    }
}
