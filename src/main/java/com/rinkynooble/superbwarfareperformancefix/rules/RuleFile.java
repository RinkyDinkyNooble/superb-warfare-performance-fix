package com.rinkynooble.superbwarfareperformancefix.rules;

import net.minecraft.core.Registry;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.tags.TagKey;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.OnDatapackSyncEvent;
import net.minecraftforge.event.TagsUpdatedEvent;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.event.server.ServerStartedEvent;
import net.minecraftforge.event.server.ServerStoppedEvent;
import net.minecraftforge.fml.loading.FMLPaths;
import net.minecraftforge.registries.ForgeRegistries;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.function.Consumer;
import java.util.function.Predicate;

/**
 * The rules file of the server (in single player, of the game). Read when a world starts, on /reload and when it is saved.
 *
 * <p>A plain file and not one of Forge's configs: Forge copies a server config into each world, where a pack's update never
 * reaches it, writes it back without its comments, stops the world from loading over a missing quote, and doesn't tell
 * players who are already connected about a change.
 */
public final class RuleFile {
    public static final Path PATH = FMLPaths.CONFIGDIR.get().resolve("superbwarfareperformancefix-vehicle-rules.toml");
    private static final Logger LOGGER = LogManager.getLogger("Superb Warfare Performance Fix");
    /** Ticks between two looks at whether the file was saved. */
    private static final int CHECK_INTERVAL = 40;

    /** When the file that was read last had been saved, 0 without a file. */
    private static long savedAt;

    private RuleFile() {
    }

    public static void register() {
        RuleSync.register();
        MinecraftForge.EVENT_BUS.addListener(RuleFile::onServerStarted);
        MinecraftForge.EVENT_BUS.addListener(RuleFile::onServerTick);
        MinecraftForge.EVENT_BUS.addListener(RuleFile::onDatapackSync);
        MinecraftForge.EVENT_BUS.addListener(RuleFile::onTagsUpdated);
        MinecraftForge.EVENT_BUS.addListener(RuleFile::onServerStopped);
    }

    private static void onServerStarted(ServerStartedEvent event) {
        createIfMissing();
        load(event.getServer());
    }

    private static void onServerStopped(ServerStoppedEvent event) {
        VehicleRules.forget();
    }

    /**
     * Looks at the file's date instead of using the file watcher Forge's configs share: that one misses a save that Windows
     * reports twice, and to stop watching one file in a folder stops it for all of them.
     */
    private static void onServerTick(TickEvent.ServerTickEvent event) {
        if (event.phase == TickEvent.Phase.END && event.getServer().getTickCount() % CHECK_INTERVAL == 0
                && PATH.toFile().lastModified() != savedAt) {
            load(event.getServer());
            RuleSync.sendToAll(event.getServer());
        }
    }

    /** A player who joins, or everyone after a /reload. */
    private static void onDatapackSync(OnDatapackSyncEvent event) {
        if (event.getPlayer() != null) {
            RuleSync.sendTo(event.getPlayer());
        } else {
            load(event.getPlayerList().getServer());
            RuleSync.sendToAll(event.getPlayerList().getServer());
        }
    }

    private static void onTagsUpdated(TagsUpdatedEvent event) {
        VehicleRules.tagsChanged();
    }

    private static void createIfMissing() {
        if (Files.exists(PATH)) {
            return;
        }
        try (InputStream template = RuleFile.class.getResourceAsStream("/superbwarfareperformancefix-vehicle-rules.toml")) {
            Files.copy(template, PATH);
        } catch (IOException | RuntimeException e) {
            LOGGER.warn("Can't create {}: {}", PATH, e.toString());
        }
    }

    public static void load(MinecraftServer server) {
        savedAt = PATH.toFile().lastModified();
        try {
            // Not Files.readString, which refuses a file saved in another encoding
            use(server, new String(Files.readAllBytes(PATH), StandardCharsets.UTF_8));
        } catch (IOException e) {
            LOGGER.warn("Can't read {}, so there are no vehicle rules: {}", PATH, e.toString());
            VehicleRules.use(VehicleRules.NONE);
        }
    }

    /** Puts the rules in this text in force and logs what is wrong with it. */
    public static void use(MinecraftServer server, String text) {
        String name = PATH.getFileName().toString();
        if (text.length() > RuleSync.MAX_LENGTH) {
            LOGGER.error("{} is too long ({} characters, at most {}), so there are no vehicle rules.", name, text.length(), RuleSync.MAX_LENGTH);
            VehicleRules.use(VehicleRules.NONE);
            return;
        }
        VehicleRules rules = VehicleRules.read(text.startsWith("\uFEFF") ? text.substring(1) : text,
                problem -> LOGGER.error("In {}, {}", name, problem));
        for (VehicleRule rule : rules.list()) {
            warnAboutUnknown(server, rule, unknown -> LOGGER.warn("In {}, the rule at line {} names {}, which doesn't exist here. The rest of the rule works.",
                    name, rule.line(), unknown));
        }
        if (!rules.isEmpty() || !VehicleRules.current().isEmpty()) {
            LOGGER.info("Vehicle rules in force from {}: {}", name, rules.list().size());
        }
        VehicleRules.use(rules.isEmpty() ? VehicleRules.NONE : rules);
    }

    private static void warnAboutUnknown(MinecraftServer server, VehicleRule rule, Consumer<String> report) {
        check(rule.vehicles(), "the vehicle", ForgeRegistries.ENTITY_TYPES::containsKey,
                tag -> ForgeRegistries.ENTITY_TYPES.tags().isKnownTagName(TagKey.create(Registries.ENTITY_TYPE, tag)), report);
        check(rule.dimensions(), "the dimension", id -> server.getLevel(ResourceKey.create(Registries.DIMENSION, id)) != null,
                tag -> hasTag(server, Registries.DIMENSION_TYPE, tag), report);
        check(rule.biomes(), "the biome", id -> server.registryAccess().registryOrThrow(Registries.BIOME).containsKey(id),
                tag -> hasTag(server, Registries.BIOME, tag), report);
    }

    private static void check(Selector selector, String what, Predicate<ResourceLocation> isId, Predicate<ResourceLocation> isTag,
                              Consumer<String> report) {
        if (selector == null) {
            return;
        }
        for (Selector.Names names : new Selector.Names[]{selector.named, selector.except}) {
            names.ids.stream().filter(isId.negate()).forEach(id -> report.accept(what + " " + id));
            names.tags.stream().filter(isTag.negate()).forEach(tag -> report.accept(what + " tag #" + tag));
        }
    }

    private static <T> boolean hasTag(MinecraftServer server, ResourceKey<Registry<T>> registry, ResourceLocation tag) {
        return server.registryAccess().registryOrThrow(registry).getTag(TagKey.create(registry, tag)).isPresent();
    }
}
