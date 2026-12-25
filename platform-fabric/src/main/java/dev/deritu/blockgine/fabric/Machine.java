package dev.deritu.blockgine.fabric;

import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.device.DeviceInfo;
import dev.deritu.crystaldepths.DepthsApp;
import dev.deritu.blockgine.core.Troubles;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.metadata.ModMetadata;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.PreferredGraphicsApi;
import org.apache.logging.log4j.Level;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.core.LogEvent;
import org.apache.logging.log4j.core.Logger;
import org.apache.logging.log4j.core.appender.AbstractAppender;
import org.apache.logging.log4j.core.config.Property;

/** What is known of the computer, its Minecraft and its graphics card, for the report that a player saves. */
final class Machine {
    /** Of a very long list of mods the rest is only counted. */
    private static final int MODS = 80;

    private Machine() {}

    /** The warnings of this module, which go to the log of Minecraft. Those of the others come by the one of Java. */
    static void listen() {
        Troubles.listen();
        try {
            AbstractAppender ours = new AbstractAppender("Blockgine report", null, null, true, Property.EMPTY_ARRAY) {
                @Override
                public void append(LogEvent event) {
                    if (event.getLevel().isMoreSpecificThan(Level.WARN)) Troubles.add(event.getLevel().isMoreSpecificThan(Level.ERROR), event.getLoggerName(), event.getMessage().getFormattedMessage(), event.getThrown());
                }
            };
            ours.start();
            ((Logger) LogManager.getRootLogger()).addAppender(ours);
        } catch (RuntimeException | LinkageError e) {
            // Another mod may bring another log. Then the report has fewer warnings.
            BlockgineClient.LOG.warn("The report of a player will lack some warnings", e);
        }
    }

    /** On the thread that draws. */
    static Map<String, String> describe(SdlPad pad) {
        Map<String, String> all = new LinkedHashMap<>();
        all.put("Minecraft", SharedConstants.getCurrentVersion().name());
        List<String> mods = new ArrayList<>();
        FabricLoader.getInstance().getAllMods().stream().map(mod -> mod.getMetadata()).sorted((a, b) -> a.getId().compareTo(b.getId())).forEach(mod -> {
            String version = mod.getVersion().getFriendlyString();
            switch (mod.getId()) {
                case "fabricloader" -> all.put("Fabric Loader", version);
                case "fabric-api" -> all.put("Fabric API", version);
                case "minecraft", "java", "blockgine", "mixinextras" -> {}
                default -> {
                    if (!mod.getId().startsWith("fabric-")) mods.add(name(mod) + " " + version);
                }
            }
        });
        all.put("Other mods", mods.isEmpty() ? "none" : mods.stream().limit(MODS).collect(Collectors.joining(", ")) + (mods.size() > MODS ? " and " + (mods.size() - MODS) + " more" : ""));
        Minecraft minecraft = Minecraft.getInstance();
        DeviceInfo card = RenderSystem.getDevice().getDeviceInfo();
        all.put("Graphics card", card.name() + ", " + card.vendorName() + ", " + card.type().name().toLowerCase(Locale.ROOT));
        all.put("Driver", card.driverInfo());
        all.put("Drawn with", card.backendName() + ", chosen in the options: " + minecraft.options.preferredGraphicsBackend().get().name().toLowerCase(Locale.ROOT));
        Window window = minecraft.getWindow();
        all.put("Window", window.getWidth() + " x " + window.getHeight() + (minecraft.options.fullscreen().get() ? ", full screen" : "") + ", scale of the interface " + window.getGuiScale() + ", chosen " + minecraft.options.guiScale().get());
        all.put("Frames at most", minecraft.options.framerateLimit().get() + ", vertical synchronisation " + minecraft.options.enableVsync().get());
        all.put("Language of Minecraft", minecraft.options.languageCode);
        List<String> pads = pad.connected();
        all.put("Gamepads", pads.isEmpty() ? "none" : String.join(", ", pads));
        return all;
    }

    /** Its id, because a name may be anything. */
    private static String name(ModMetadata mod) {
        return mod.getId();
    }

    /** What the player can do about it, if there is something. */
    static String noRays() {
        if (RenderSystem.getDevice().getDeviceInfo().backendName().toLowerCase(Locale.ROOT).contains("vulkan")) return DepthsApp.RAYS_OF_CARD;
        return Minecraft.getInstance().options.preferredGraphicsBackend().get() == PreferredGraphicsApi.VULKAN ? DepthsApp.RAYS_WITHOUT_VULKAN : DepthsApp.RAYS_OF_VULKAN;
    }
}
