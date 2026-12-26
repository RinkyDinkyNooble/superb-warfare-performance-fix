package com.rinkynooble.superbwarfareperformancefix.client;

import com.rinkynooble.superbwarfareperformancefix.SuperbWarfarePerformanceFix;
import com.rinkynooble.superbwarfareperformancefix.rules.VehicleRules;
import net.minecraft.client.Minecraft;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.ClientPlayerNetworkEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

/** Drops a server's vehicle rules when the player leaves it. */
@Mod.EventBusSubscriber(modid = SuperbWarfarePerformanceFix.MODID, value = Dist.CLIENT)
public final class RuleCleanup {
    private RuleCleanup() {
    }

    @SubscribeEvent
    public static void onLogOut(ClientPlayerNetworkEvent.LoggingOut event) {
        // In single player the rules belong to the server in this same game, which still runs and drops them itself
        if (!Minecraft.getInstance().isLocalServer()) {
            VehicleRules.forget();
        }
    }
}
