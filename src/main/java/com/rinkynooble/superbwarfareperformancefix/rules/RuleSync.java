package com.rinkynooble.superbwarfareperformancefix.rules;

import com.rinkynooble.superbwarfareperformancefix.SuperbWarfarePerformanceFix;
import net.minecraft.network.Connection;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

import java.util.Optional;
import java.util.function.Supplier;

/**
 * Sends the server's rules to the clients that have this mod, so they move the vehicles the way the server does. The
 * channel is optional on both sides: either side may be without the mod.
 */
final class RuleSync {
    static final int MAX_LENGTH = 1 << 17;
    private static final String VERSION = "1";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(
            new ResourceLocation(SuperbWarfarePerformanceFix.MODID, "vehicle_rules"), () -> VERSION, version -> true, version -> true);

    private RuleSync() {
    }

    /** The rules file's text. The client reads it the way the server did. */
    record Message(String text) {
        void write(FriendlyByteBuf buffer) {
            buffer.writeUtf(text, MAX_LENGTH);
        }

        static Message read(FriendlyByteBuf buffer) {
            return new Message(buffer.readUtf(MAX_LENGTH));
        }

        void handle(Supplier<NetworkEvent.Context> context) {
            // The server has already logged what is wrong with it
            context.get().enqueueWork(() -> VehicleRules.use(VehicleRules.read(text, problem -> {
            })));
            context.get().setPacketHandled(true);
        }
    }

    static void register() {
        CHANNEL.registerMessage(0, Message.class, Message::write, Message::read, Message::handle, Optional.of(NetworkDirection.PLAY_TO_CLIENT));
    }

    static void sendTo(ServerPlayer player) {
        Connection connection = player.connection.connection;
        // The player who hosts the world shares the rules with it
        if (!connection.isMemoryConnection() && CHANNEL.isRemotePresent(connection)) {
            CHANNEL.sendTo(new Message(VehicleRules.current().text()), connection, NetworkDirection.PLAY_TO_CLIENT);
        }
    }

    static void sendToAll(MinecraftServer server) {
        server.getPlayerList().getPlayers().forEach(RuleSync::sendTo);
    }
}
