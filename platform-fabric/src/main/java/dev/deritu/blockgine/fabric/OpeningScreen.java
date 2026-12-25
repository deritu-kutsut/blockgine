package dev.deritu.blockgine.fabric;

import dev.deritu.blockgine.ui.GuiSprites;
import dev.deritu.blockgine.ui.LoadingBar;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;

/** What is seen while another thread opens the engine: usually nothing but the panorama, because it takes less than half a second. */
final class OpeningScreen extends Screen {
    /** Milliseconds until the bar appears. */
    private static final int PATIENCE = 300;
    private final Screen parent;
    private final long since = Util.getMillis();
    private final CompletableFuture<EngineScreen> engine;
    private boolean taken;
    /** The self test hears when each frame begins. */
    Runnable frameBegins = () -> {};

    OpeningScreen(Screen parent) {
        super(Component.literal("Blockgine"));
        this.parent = parent;
        EarlyClasses.begin();
        engine = CompletableFuture.supplyAsync(() -> new EngineScreen(parent), Util.backgroundExecutor());
    }

    /** The engine once it is there, or null. */
    EngineScreen engine() {
        return engine.isDone() ? engine.join() : null;
    }

    @Override
    public void tick() {
        if (!engine.isDone()) return;
        taken = true;
        // What fails here fails as it always did: with the report of Minecraft.
        minecraft.gui.setScreen(engine.join());
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics) {
        extractPanorama(graphics);
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        frameBegins.run();
        if (Util.getMillis() - since < PATIENCE) return;
        int width = minecraft.getWindow().getWidth(), height = minecraft.getWindow().getHeight();
        float scale = minecraft.getWindow().getGuiScale();
        graphics.pose().pushMatrix();
        graphics.pose().scale(1 / scale, 1 / scale);
        LoadingBar.draw(new GuiPainter(graphics, font, null, null, new GuiPainter.Ready(), GuiSprites.unit(width, height), () -> extractBlurredBackground(graphics)), Component.translatable("narrator.loading", "Blockgine").getString(),
                0.5f, width, height, GuiSprites.unit(width, height));
        graphics.pose().popMatrix();
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }

    @Override
    public void removed() {
        // Whoever goes back before it is ready does not leave its files open.
        if (!taken) engine.thenAcceptAsync(EngineScreen::removed, minecraft);
    }
}
