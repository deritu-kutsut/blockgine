package dev.deritu.blockgine.fabric;

import com.mojang.blaze3d.Blaze3D;
import org.lwjgl.sdl.SDLMouse;
import dev.deritu.blockgine.input.Keys;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import dev.deritu.crystaldepths.DepthsApp;
import dev.deritu.crystaldepths.DepthsAssets;
import dev.deritu.crystaldepths.Things;
import dev.deritu.blockgine.asset.AssetDatabase;
import dev.deritu.blockgine.asset.ModelData;
import dev.deritu.blockgine.editor.EditorView;
import dev.deritu.blockgine.game.PluginMatch;
import dev.deritu.blockgine.minecraft.Glint;
import dev.deritu.blockgine.minecraft.Lettering;
import dev.deritu.blockgine.minecraft.MinecraftFiles;
import dev.deritu.blockgine.net.Chat;
import dev.deritu.blockgine.render.RenderQueue;
import dev.deritu.blockgine.render.RenderView;
import dev.deritu.blockgine.ui.GuiColors;
import dev.deritu.blockgine.ui.GuiSprites;
import dev.deritu.blockgine.ui.UiView;
import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.function.UnaryOperator;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.client.resources.language.ClientLanguage;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.sounds.Music;
import net.minecraft.util.Util;

/** The window of the engine inside Minecraft: it gives the demo a clock, input, sound and a place to draw. */
public final class EngineScreen extends Screen {
    private static final Map<Integer, String> KEYS = Map.ofEntries(Map.entry(InputConstants.KEY_W, "key.w"), Map.entry(InputConstants.KEY_A, "key.a"),
            Map.entry(InputConstants.KEY_S, "key.s"), Map.entry(InputConstants.KEY_D, "key.d"), Map.entry(InputConstants.KEY_UP, "key.up"),
            Map.entry(InputConstants.KEY_LEFT, "key.left"), Map.entry(InputConstants.KEY_DOWN, "key.down"), Map.entry(InputConstants.KEY_RIGHT, "key.right"),
            Map.entry(InputConstants.KEY_SPACE, "key.space"), Map.entry(InputConstants.KEY_E, "key.e"), Map.entry(InputConstants.KEY_F, "key.f"),
            Map.entry(InputConstants.KEY_Q, "key.q"), Map.entry(InputConstants.KEY_LSHIFT, "key.shift"));
    private static final Map<Integer, String> EDITOR_KEYS = Map.ofEntries(Map.entry(InputConstants.KEY_ESCAPE, "key.escape"), Map.entry(InputConstants.KEY_RETURN, "key.enter"),
            Map.entry(InputConstants.KEY_BACKSPACE, "key.backspace"), Map.entry(InputConstants.KEY_TAB, "key.tab"), Map.entry(InputConstants.KEY_DELETE, "key.delete"),
            Map.entry(InputConstants.KEY_Z, "key.z"), Map.entry(InputConstants.KEY_Y, "key.y"), Map.entry(InputConstants.KEY_R, "key.r"), Map.entry(InputConstants.KEY_G, "key.g"),
            Map.entry(InputConstants.KEY_C, "key.c"), Map.entry(InputConstants.KEY_V, "key.v"),
            Map.entry(InputConstants.KEY_NUMPADENTER, "key.enter"), Map.entry(InputConstants.KEY_HOME, "key.home"), Map.entry(InputConstants.KEY_END, "key.end"),
            Map.entry(InputConstants.KEY_PAGEUP, "key.pageup"), Map.entry(InputConstants.KEY_PAGEDOWN, "key.pagedown"), Map.entry(InputConstants.KEY_F1, "key.f1"));

    /** Every key of a match. Those that Crystal Depths does not bind do nothing in it, but the game of a plugin may want them. */
    private static final Map<Integer, String> GAME_KEYS = new HashMap<>(KEYS);
    private static final Map<String, Integer> CODES = new HashMap<>();
    private static final String KEYBOARD = "key.keyboard.";

    static {
        // The codes of the letters go in a row, and so do those of the numbers, with 0 after 9.
        for (int i = 0; i < 26; i++) GAME_KEYS.put(InputConstants.KEY_A + i, "key." + (char) ('a' + i));
        for (int i = 0; i < 10; i++) GAME_KEYS.put(InputConstants.KEY_1 + i, "key." + (i + 1) % 10);
        GAME_KEYS.put(InputConstants.KEY_TAB, "key.tab");
        GAME_KEYS.put(InputConstants.KEY_BACKSPACE, "key.backspace");
        GAME_KEYS.put(InputConstants.KEY_RETURN, "key.enter");
        // The others are called as Minecraft calls them, such as key.left.control for its key.keyboard.left.control.
        for (int code = 1; code < 512; code++) {
            String name = InputConstants.Type.KEYBOARD.getOrCreate(code).getName();
            if (GAME_KEYS.containsKey(code) || !name.startsWith(KEYBOARD)) continue;
            String input = "key." + name.substring(KEYBOARD.length());
            if (Keys.valid(input) && !GAME_KEYS.containsValue(input)) GAME_KEYS.put(code, input);
        }
        GAME_KEYS.forEach((code, name) -> CODES.putIfAbsent(name, code));
        CODES.put("key.enter", InputConstants.KEY_RETURN);
        GAME_KEYS.put(InputConstants.KEY_NUMPADENTER, "key.enter");
    }

    /** What a key is called on the keyboard of this computer, or null. */
    private static String keyName(String input) {
        Integer code = CODES.get(input);
        return code == null ? null : InputConstants.Type.KEYBOARD.getOrCreate(code).getDisplayName().getString();
    }

    private static String gameButton(MouseButtonEvent event) {
        return "mouse." + (event.isLeftMouse() ? "left" : event.isRightMouse() ? "right" : event.isMiddleMouse() ? "middle" : event.button());
    }

    static String editorKey(int key) {
        return EDITOR_KEYS.getOrDefault(key, GAME_KEYS.getOrDefault(key, ""));
    }

    private static int editorButton(MouseButtonEvent event) {
        return event.isLeftMouse() ? 0 : event.isRightMouse() ? 1 : 2;
    }

    private static final double RAY_PIXELS = 3.7e6;
    /** Pictures of items: how many stay in the graphics card, and how many go there in one frame. */
    private static final int ICONS = 600, NEW_ICONS = 8;
    /** Frames between two looks at the textures that nothing shows any more. */
    private static final int TIDY = 600;

    private final Screen parent;
    private final AssetDatabase assets;
    private final Things things;
    private final Names names;
    private final MinecraftFiles files;
    private GuiSprites sprites;
    private final MinecraftAudio audio = new MinecraftAudio();
    private final DepthsApp app;
    private SceneRenderer renderer;
    /** The static geometry of what is drawn, and of what will be as soon as all of it is on the graphics card. */
    private StillParts parts, coming;
    private Music music;
    private EditBox address, gameName, seed, chat;
    private boolean naming;
    /** The gamepads of this computer. */
    private final SdlPad pad = new SdlPad();
    private boolean noCursor;
    private String box;
    /** The pictures of the game on screen when the last frame was drawn. */
    private Set<String> pictures = Set.of();
    /** The pictures of items that are in the graphics card, the last one used at the end. */
    private final Map<String, Boolean> icons = new LinkedHashMap<>(16, 0.75f, true);
    private GuiPainter.Ready written = new GuiPainter.Ready();
    /** Those of {@link #icons} that are of other resource packs. They are seen until the new ones are made. */
    private final Set<String> oldIcons = new HashSet<>();
    private Lettering lettering;
    /** What is enchanted shines. Those that a frame shows stay until the next look at the icons. */
    private Glint glint;
    private final Map<String, Shining> shining = new HashMap<>();
    private int thingsVersion;
    private PluginMatch pluginMatch;
    private long lastFrame;
    /** The self test moves the pointer itself. */
    boolean scripted;
    /** The self test shows this instead of the game. It gets the seconds of each frame. */
    Function<Float, RenderView> shown;
    /** The self test hears when each frame begins. */
    Runnable frameBegins = () -> {}, frameEnds = () -> {};
    /** Frames since it opened. */
    int drawn;
    /** Longest and average milliseconds of the engine since the last report. */
    private double worst, total;
    private int frames, newIcons;

    /** The icon without its shine, and when the one on the card was made. */
    private static final class Shining {
        int[] icon;
        int size;
        long made;
    }

    /** Another thread may make it, because it reads many files. {@link OpeningScreen} does it. */
    EngineScreen(Screen parent) {
        super(Component.literal("Blockgine"));
        this.parent = parent;
        MinecraftSource source = new MinecraftSource(minecraft);
        assets = DepthsAssets.open(source);
        things = new Things(source);
        thingsVersion = things.version();
        files = source.files();
        sprites = sprites();
        lettering = new Lettering(files);
        app = new DepthsApp(assets, audio, OldFolder.moved(FabricLoader.getInstance().getGameDir()), minecraft.getUser().getName(), minecraft.options.languageCode, this::onClose, things);
        names = new Names(() -> app.language().code(), () -> minecraft.options.languageCode, source::version, app.language()::closest, key -> Language.getInstance().getOrDefault(key, ""), this::words, Util.backgroundExecutor());
        app.itemNames(this::nameOf);
        app.soundNames(() -> minecraft.getSoundManager().getAvailableSounds().stream().map(Identifier::toString).sorted().toList());
        app.lookNames(this::looks);
        app.clipboard(() -> minecraft.keyboardHandler.getClipboard(), text -> minecraft.keyboardHandler.setClipboard(text));
        app.ready(this::ready);
        app.keyNames(EngineScreen::keyName);
        app.pad(pad);
        app.machine(() -> Machine.describe(pad));
        app.opener(Blaze3D::openPath);
        app.boxes(this::write);
        app.clipboard(minecraft.keyboardHandler::setClipboard);
        // The first picture of the menu reads the files of its sprites, and Java its classes.
        app.frame(0, 1280, 720);
        app.drawInterface(new QuietPainter(sprites));
    }

    /** The pictures of the interface and of the blocks that this Minecraft has, for whoever designs a screen. */
    private List<String> looks() {
        List<String> all = new ArrayList<>();
        for (var from : Map.of("textures/gui/sprites", GuiSprites.GUI, "textures/block", "block:").entrySet()) {
            minecraft.getResourceManager().listResources(from.getKey(), file -> file.getNamespace().equals("minecraft") && file.getPath().endsWith(".png")).keySet()
                    .forEach(file -> all.add(from.getValue() + file.getPath().substring(from.getKey().length() + 1, file.getPath().length() - 4)));
        }
        all.sort(null);
        return all;
    }

    /** The shapes of the interface. Another thread reads the files of those that a match may show. */
    private GuiSprites sprites() {
        GuiSprites made = new GuiSprites(files);
        Util.backgroundExecutor().execute(() -> minecraft.getResourceManager().listResources("textures/gui/sprites", file -> file.getNamespace().equals("minecraft") && file.getPath().endsWith(".png")).keySet()
                .forEach(file -> made.shape(GuiSprites.GUI + file.getPath().substring("textures/gui/sprites/".length(), file.getPath().length() - 4))));
        return made;
    }

    /** {@code MusicManager} of Minecraft plays it, so there is never another one at the same time, and its slider and how often it plays count here too. */
    @Override
    public Music getBackgroundMusic() {
        String name = app.music();
        return music = music != null && music.sound().is(Identifier.parse(name)) ? music : music(name);
    }

    static Music music(String name) {
        // In ticks. A fight begins with its music, and in the dungeon silence is part of it.
        int least = name.endsWith("dragon") ? 0 : name.endsWith("menu") ? 20 : 200, most = name.endsWith("dragon") ? 0 : name.endsWith("menu") ? 600 : 2400;
        return new Music(BuiltInRegistries.SOUND_EVENT.get(Identifier.parse(name)).orElseGet(() -> BuiltInRegistries.SOUND_EVENT.get(Identifier.parse("minecraft:music.game")).orElseThrow()), least, most, true);
    }

    /** What the player chose for the music, from 0 to 1. */
    public float musicVolume() {
        return app.musicVolume();
    }

    String nameOf(String id) {
        // Without a namespace it is already a key of its language, such as those of the mobs.
        if (id.indexOf(':') < 0) return names.of(id);
        return BuiltInRegistries.ITEM.getOptional(Identifier.parse(id)).map(item -> names.of(item.getDescriptionId())).orElse(null);
    }

    /** What Minecraft says in one of the languages of the engine, and in English what that one does not have. Null when Minecraft does not know it. */
    private UnaryOperator<String> words(String language) {
        String file = Names.file(language, minecraft.getLanguageManager().getLanguages().keySet());
        if (file == null) return null;
        Language words = ClientLanguage.loadFrom(minecraft.getResourceManager(), List.of(Language.DEFAULT, file), false);
        return key -> words.getOrDefault(key, "");
    }

    DepthsApp app() {
        return app;
    }

    AssetDatabase assets() {
        return assets;
    }

    Things things() {
        return things;
    }

    private float guiScale() {
        return minecraft.getWindow().getGuiScale();
    }

    @Override
    protected void init() {
        String old = address == null ? "" : address.getValue();
        address = addRenderableWidget(new EditBox(font, 0, 0, 100, 20, Component.literal("Invitation of the host")));
        // The longest name of a computer, a port and a secret.
        address.setMaxLength(300);
        address.setValue(old);
        address.setResponder(app::address);
        seed = addRenderableWidget(new EditBox(font, 0, 0, 100, 20, Component.literal("Seed for the dungeons")));
        seed.setMaxLength(32);
        seed.setResponder(app::seed);
        app.seed("");
        gameName = addRenderableWidget(new EditBox(font, 0, 0, 100, 20, Component.literal("Name of the game")));
        gameName.setMaxLength(32);
        gameName.setResponder(app::gameName);
        gameName.setVisible(false);
        naming = false;
        String said = chat == null ? "" : chat.getValue();
        // As the one of the chat of Minecraft: no edge, over the strip that the demo draws.
        chat = addRenderableWidget(new EditBox(font, 0, 0, 100, 12, Component.literal("Line for the chat")));
        chat.setMaxLength(Chat.MAX);
        chat.setBordered(false);
        chat.setValue(said);
        chat.setVisible(false);
    }

    @Override
    protected void setInitialFocus() {
        // Nothing starts focused, so the keys go to the game.
    }

    @Override
    public void extractBackground(GuiGraphicsExtractor graphics) {
        // The scene covers the whole screen.
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics) {
        frameBegins.run();
        long now = System.nanoTime();
        float seconds = lastFrame == 0 ? 0 : Math.min(0.25f, (now - lastFrame) / 1e9f);
        lastFrame = now;
        int pixelWidth = minecraft.getWindow().getWidth(), pixelHeight = minecraft.getWindow().getHeight();
        if (pixelWidth < 1 || pixelHeight < 1) return;
        float scale = guiScale();
        float mouseX = (float) minecraft.mouseHandler.getScaledXPos(minecraft.getWindow()) * scale;
        float mouseY = (float) minecraft.mouseHandler.getScaledYPos(minecraft.getWindow()) * scale;
        app.guiScale(minecraft.options.guiScale().get());
        if (!scripted) app.pointer(mouseX, mouseY);
        if (app.editor() != null && !scripted) app.editor().pointer(mouseX, mouseY);
        app.frame(seconds, pixelWidth, pixelHeight);
        if (minecraft.gui.screen() != this) return;
        if (renderer == null) {
            renderer = new SceneRenderer();
            renderer.glints(files);
            if (!renderer.canTrace()) app.noRays(Machine.noRays());
        }
        renderer.frame();
        renderer.glint(Util.getMillis(), minecraft.options.glintSpeed().get(), minecraft.options.glintStrength().get());
        if (renderer.raysFailed()) app.raysFailed();
        app.canTrace(renderer.canTrace());
        // Its shaders are compiled while the menu is on screen.
        if (app.rayTracing() && app.inMenu()) renderer.prepareRays(List.of());
        if (pictures != app.pictures()) {
            pictures = app.pictures();
            renderer.forget(key -> key.startsWith("ui/" + DepthsApp.PICTURE) && !pictures.contains(key.substring(3)));
        }

        if (pluginMatch != app.pluginMatch()) {
            pluginMatch = app.pluginMatch();
            // The jar may be another one the next time.
            renderer.forget(key -> key.startsWith("ui/") && key.contains(":"));
        }

        tidyIcons();

        RenderView view = shown == null ? app.scene() : shown.apply(seconds);
        // Behind the menus, what Minecraft has behind its own.
        if (view == null) extractPanorama(graphics);
        graphics.pose().pushMatrix();
        graphics.pose().scale(1 / scale, 1 / scale);
        GpuTextureView[] drawnScene = new GpuTextureView[1];
        if (view != null) app.guard(() -> drawnScene[0] = drawScene(view, pixelWidth, pixelHeight));
        GpuTextureView image = drawnScene[0];
        if (image != null) {
            graphics.blit(image, RenderSystem.getSamplerCache().getClampToEdge(FilterMode.LINEAR), 0, 0, pixelWidth, pixelHeight, 0, 1, 1, 0);
        } else {
            if (parts != null) parts.close();
            parts = null;
            if (view != null) graphics.fill(0, 0, pixelWidth, pixelHeight, GuiColors.BLACK);
        }
        if (shown == null) app.drawInterface(new GuiPainter(graphics, font, images(), sprites, written, GuiSprites.unit(pixelWidth, pixelHeight), () -> {
            // Only what is in the layers before is out of focus, and the match and its HUD are in this one.
            graphics.nextStratum();
            extractBlurredBackground(graphics);
        }));
        graphics.pose().popMatrix();

        UiView.Rect asked = app.addressBox();
        address.setVisible(asked != null);
        if (asked != null) {
            address.setHint(Component.literal(app.addressHint()));
            place(address, asked);
        }
        asked = app.seedBox();
        if (seed.isVisible() != (asked != null)) {
            seed.setVisible(asked != null);
            seed.setValue("");
            setFocused(asked != null ? seed : null);
        }
        if (asked != null) place(seed, asked);
        asked = app.chatBox();
        if (asked != null) place(chat, asked);
        // From the next frame on: the letter of the key that opened it is not for it.
        if (chat.isVisible() != (asked != null)) {
            chat.setVisible(asked != null);
            chat.setValue("");
            setFocused(asked != null ? chat : null);
        }
        // First its width, or a long name would show its end.
        place(gameName, app.menu().box("Game name slot"));
        if (naming != app.naming()) {
            naming = app.naming();
            gameName.setVisible(naming);
            gameName.setValue(app.gameName());
            setFocused(naming ? gameName : null);
        }
        // The boxes are widgets of Minecraft, in pixels that may not be the ones of its options.
        graphics.pose().pushMatrix();
        graphics.pose().scale(app.pixel() / scale, app.pixel() / scale);
        // Under the letters of who has no keyboard they would be over them.
        if (!app.overlaid()) super.extractRenderState(graphics);
        graphics.pose().popMatrix();
        goToBox();
        cursor(!app.usesPad() || app.editor() != null);
        double millis = (System.nanoTime() - now) / 1e6;
        worst = Math.max(worst, millis);
        total += millis;
        frames++;
        drawn++;
        frameEnds.run();
    }

    /** Before drawing, because what is drawn needs its images until the end of the frame. */
    private void tidyIcons() {
        newIcons = 0;
        boolean old = thingsVersion != things.version();
        thingsVersion = things.version();
        if (old) {
            sprites = sprites();
            lettering = null;
            glint = null;
            shining.clear();
            renderer.glints(files);
            written = new GuiPainter.Ready();
            oldIcons.addAll(icons.keySet());
            // Titles are written at once, and models bring their own pictures.
            icons.keySet().removeIf(key -> !key.startsWith("ui/" + GuiPainter.Images.ITEM));
            oldIcons.retainAll(icons.keySet());
            renderer.forget(key -> key.startsWith("ui/letters:") || key.startsWith("ui/model:"));
        }
        while (icons.size() > ICONS) {
            String first = icons.keySet().iterator().next();
            icons.remove(first);
            oldIcons.remove(first);
            renderer.forget(first::equals);
            shining.remove(first);
        }
    }

    /** Twenty times each second is as smooth as the eye needs for something so slow. */
    private GpuTextureView shining(String name, int size) {
        String plain = name.substring(0, name.length() - GuiPainter.Images.SHINES.length()), key = "ui/" + name + "@" + size;
        Shining item = shining.get(key);
        long now = Util.getMillis();
        if (item == null) {
            byte[] png = newIcons == NEW_ICONS ? null : things.icon(plain.substring(GuiPainter.Images.ITEM.length()), size);
            if (png == null) return renderer.hasImage(key) ? renderer.image(key, null) : null;
            newIcons++;
            item = new Shining();
            try (NativeImage image = NativeImage.read(png)) {
                item.size = Math.min(image.getWidth(), image.getHeight());
                item.icon = new int[item.size * item.size];
                for (int y = 0; y < item.size; y++) for (int x = 0; x < item.size; x++) item.icon[y * item.size + x] = image.getPixel(x, y);
            } catch (IOException e) {
                return null;
            }
            shining.put(key, item);
        }
        icons.put(key, true);
        if (renderer.hasImage(key) && now - item.made < 50) return renderer.image(key, null);
        item.made = now;
        if (glint == null) glint = new Glint(files);
        return renderer.pixels(key, item.size, glint.over(item.icon, item.size, now, minecraft.options.glintSpeed().get(), minecraft.options.glintStrength().get()));
    }

    private GpuTextureView image(String name, int size) {
        if (!name.startsWith(GuiPainter.Images.ITEM)) return renderer.image("ui/" + name, () -> app.picture(name));
        int pixels = Math.clamp(size, 8, 256);
        if (name.endsWith(GuiPainter.Images.SHINES)) return shining(name, pixels);
        String key = "ui/" + name + "@" + pixels;
        if (!renderer.hasImage(key) || oldIcons.contains(key)) {
            byte[] png = newIcons == NEW_ICONS ? null : things.icon(name.substring(GuiPainter.Images.ITEM.length()), pixels);
            if (png != null) {
                newIcons++;
                oldIcons.remove(key);
                renderer.replace(key, png);
            } else if (!renderer.hasImage(key)) return null;
        }
        icons.put(key, true);
        return renderer.image(key, null);
    }

    private GuiPainter.Images images() {
        return new GuiPainter.Images() {
            @Override
            public GpuTextureView get(String name, int size) {
                return image(name, size);
            }

            @Override
            public GpuTextureView get(ModelData.Texture texture) {
                String key = "ui/model:" + System.identityHashCode(texture);
                icons.put(key, true);
                return renderer.image(key, texture::bytes);
            }

            @Override
            public GpuTextureView letters(String text, String block, int width, int height) {
                String key = "ui/letters:" + block + "@" + width + "x" + height + ":" + text;
                // Those that cannot be written are remembered too, because they are asked for in each frame.
                if (icons.putIfAbsent(key, true) == null && !renderer.hasImage(key)) {
                    if (lettering == null) lettering = new Lettering(files);
                    byte[] png = lettering.write(files, text, block, width, height);
                    if (png != null) renderer.image(key, () -> png);
                }
                return renderer.hasImage(key) ? renderer.image(key, null) : null;
            }
        };
    }

    /** What was written without a keyboard. */
    private void write(String box, String text) {
        (box.equals("address") ? address : box.equals("seed") ? seed : gameName).setValue(text);
    }

    /** The arrows of the keyboard and the gamepad also go to the boxes, which are widgets of Minecraft. */
    private void goToBox() {
        String now = app.box();
        if (Objects.equals(now, box)) return;
        if (now != null) setFocused(now.equals("address") ? address : now.equals("seed") ? seed : gameName);
        else if (getFocused() != chat) setFocused(null);
        box = now;
    }

    /** The pointer of the computer is not there while a gamepad is used. */
    private void cursor(boolean on) {
        if (noCursor == !on) return;
        noCursor = !on;
        if (on) SDLMouse.SDL_ShowCursor();
        else SDLMouse.SDL_HideCursor();
    }

    private void place(EditBox box, UiView.Rect slot) {
        float pixel = app.pixel();
        box.setX(Math.round(slot.x() / pixel));
        box.setY(Math.round(slot.y() / pixel));
        box.setWidth(Math.round(slot.width() / pixel));
        box.setHeight(Math.round(slot.height() / pixel));
    }

    @Override
    public void onFilesDrop(List<Path> files) {
        app.drop(files);
    }

    /** Takes to the graphics card what a new view shows, a little in each frame. Returns whether all of it is there. */
    private boolean ready(RenderView view) {
        if (renderer == null) return false;
        if (parts != null && parts.view == view) return true;
        if (coming == null || coming.view != view) {
            if (coming != null) coming.close();
            coming = new StillParts(renderer, view);
        }
        long end = System.nanoTime() + StillParts.LOADING;
        boolean still = coming.update(StillParts.LOADING) && (!app.rayTracing() || renderer.prepareRays(coming.all()));
        RenderQueue moving = view.draw();
        return coming.images(moving, moving.batches().keySet(), end) & coming.images(moving, moving.expected().keySet(), end) && still;
    }

    private GpuTextureView drawScene(RenderView view, int width, int height) {
        if (parts == null || parts.view != view) {
            if (parts != null) parts.close();
            parts = coming != null && coming.view == view ? coming : new StillParts(renderer, view);
            if (coming == parts) coming = null;
        }
        boolean was = parts.whole();
        boolean changed = parts.update(StillParts.PLAYING) && !was;
        // Drawing at twice the size and shrinking it smooths the edges. Large screens do not need it.
        // Rays cost by the pixel, so they get a fixed amount of them.
        boolean rays = app.rayTracing() && renderer.canTrace();
        double detail = rays ? Math.clamp(Math.sqrt(RAY_PIXELS * app.rayPixels() / ((double) width * height)), 0.5, 2) : height <= 1200 ? 2 : 1;
        RenderQueue moving = Objects.requireNonNull(view.draw(), "nothing to draw");
        view.camera().pixels = height;
        // For the next frame, because this one is already in the queue.
        moving.seenFrom(view.camera());
        // Hundreds of different items may be seen in one match.
        if (changed || drawn % TIDY == 0) renderer.forget(key -> !key.isEmpty() && !key.startsWith("ui/") && !SceneRenderer.own(key) && moving.texture(key) == null && !parts.uses(key) && (coming == null || !coming.uses(key)));
        return renderer.render(rays, (int) (width * detail), (int) (height * detail), view.camera(), view.lights(), view.time(), view.cutaway(), parts.visible(), moving);
    }

    boolean raysReady() {
        return renderer != null && renderer.raysReady();
    }

    /** What the engine has on the graphics card, for the self test. */
    String holds() {
        return renderer == null ? "nothing" : renderer.holds();
    }

    /** Average and worst milliseconds per frame since the last call. */
    String timing() {
        String text = String.format(java.util.Locale.ROOT, "%d frames, average %.2f ms, worst %.2f ms", frames, frames == 0 ? 0 : total / frames, worst)
                + ", " + SceneRenderer.sent() / Math.max(1, frames) + " triangles each" + (renderer == null ? "" : renderer.rayTiming());
        frames = 0;
        worst = total = 0;
        return text;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        EditorView editor = app.editor();
        if (editor != null) {
            editor.key(editorKey(event.key()), event.hasControlDown(), event.hasShiftDown());
            return true;
        }
        if (event.key() == InputConstants.KEY_ESCAPE) {
            if (!app.back()) onClose();
            return true;
        }
        if (app.overlaid()) return app.key(gameKey(event), event.repeat());
        // One of the buttons is chosen, so Enter is for it.
        if (app.choosesButton()) return app.key(gameKey(event), event.repeat());
        if (app.naming() && (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER)) {
            app.action("game name save");
            return true;
        }
        if (app.seedBox() != null && (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER)) {
            app.action("new");
            return true;
        }
        if (app.chatBox() != null) {
            if (event.key() == InputConstants.KEY_RETURN || event.key() == InputConstants.KEY_NUMPADENTER) app.say(chat.getValue());
            else chat.keyPressed(event);
            return true;
        }
        // Whoever writes in a box needs these for it.
        if (getFocused() instanceof EditBox && app.inMenu() && event.key() != InputConstants.KEY_UP && event.key() != InputConstants.KEY_DOWN && event.key() != InputConstants.KEY_TAB) return super.keyPressed(event);
        String key = GAME_KEYS.get(event.key());
        // An open window takes all of them, also those without a name here.
        if (app.key(gameKey(event), event.repeat())) return true;
        if (app.inMenu()) return super.keyPressed(event);
        if (key != null && !event.repeat()) app.input().press(key);
        return true;
    }

    private static String gameKey(KeyEvent event) {
        String key = GAME_KEYS.getOrDefault(event.key(), "");
        return key.equals("key.tab") && event.hasShiftDown() ? DepthsApp.BACK_TAB : key;
    }

    @Override
    public boolean keyReleased(KeyEvent event) {
        if (app.editor() != null) app.editor().keyUp(editorKey(event.key()));
        String key = GAME_KEYS.get(event.key());
        if (key != null) app.input().release(key);
        return true;
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        float scale = guiScale();
        EditorView editor = app.editor();
        if (editor != null) {
            editor.pointer((float) event.x() * scale, (float) event.y() * scale);
            editor.press(editorButton(event), event.hasShiftDown());
            return true;
        }
        if (app.asks(gameButton(event))) return true;
        if (app.inMenu() && !app.overlaid()) {
            double to = scale / app.pixel();
            if (super.mouseClicked(new MouseButtonEvent(event.x() * to, event.y() * to, event.buttonInfo()), doubleClick)) return true;
            setFocused(null);
        }
        if (event.isLeftMouse() && app.click((float) event.x() * scale, (float) event.y() * scale, event.hasShiftDown(), doubleClick)) {
            // The name was not good, so the player goes on writing.
            if (naming && app.naming()) setFocused(gameName);
            return true;
        }
        if (!app.key(gameButton(event), false)) app.input().press(gameButton(event));
        return true;
    }

    @Override
    public boolean mouseReleased(MouseButtonEvent event) {
        if (app.editor() != null) app.editor().release(editorButton(event));
        app.released();
        app.input().release(gameButton(event));
        return super.mouseReleased(event);
    }

    @Override
    public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
        if (app.editor() == null) return app.scroll((float) scrollY) || super.mouseScrolled(x, y, scrollX, scrollY);
        app.editor().scroll((float) scrollY);
        return true;
    }

    @Override
    public boolean charTyped(CharacterEvent event) {
        if (app.editor() == null) return event.isAllowedChatCharacter() && app.typed(event.codepointAsString()) || super.charTyped(event);
        if (event.isAllowedChatCharacter()) app.editor().typed(event.codepointAsString());
        return true;
    }

    @Override
    public void onClose() {
        minecraft.gui.setScreen(parent);
    }

    @Override
    public void removed() {
        try {
            app.close();
        } finally {
            audio.stop();
            cursor(true);
            pad.close();
            for (StillParts each : new StillParts[] {parts, coming}) if (each != null) each.close();
            parts = coming = null;
            if (renderer != null) renderer.close();
            renderer = null;
        }
    }
}
