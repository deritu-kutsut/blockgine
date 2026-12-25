package dev.deritu.blockgine.fabric;

import dev.deritu.blockgine.core.Engine;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.screen.v1.ScreenEvents;
import net.fabricmc.fabric.api.client.screen.v1.Screens;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public final class BlockgineClient implements ClientModInitializer {
    static final Logger LOG = LoggerFactory.getLogger("Blockgine");

    @Override
    public void onInitializeClient() {
        Machine.listen();
        LOG.info("Blockgine {}", Engine.VERSION);
        ScreenEvents.AFTER_INIT.register((client, screen, width, height) -> {
            if (!(screen instanceof TitleScreen)) return;
            String items = System.getProperty("blockgine.items");
            if (items != null) {
                try {
                    ItemList.write(java.nio.file.Path.of(items));
                } catch (java.io.IOException e) {
                    throw new java.io.UncheckedIOException(e);
                } finally {
                    client.stop();
                }
                return;
            }
            Screens.getWidgets(screen).add(Button.builder(Component.literal("Blockgine"), button -> client.gui.setScreen(new OpeningScreen(screen)))
                    .bounds(width - 86, 6, 80, 20).build());
        });
        MinecraftSource.listen();
        SelfTest.registerIfAsked();
    }
}
