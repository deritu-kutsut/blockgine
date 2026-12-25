package dev.deritu.blockgine.fabric;

import com.mojang.blaze3d.platform.NativeImage;
import dev.deritu.crystaldepths.Things;
import dev.deritu.blockgine.fabric.mixin.SkinTextureDownloaderAccessor;
import dev.deritu.blockgine.minecraft.MinecraftModels;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import javax.imageio.ImageIO;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelTargetBundle;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.PackType;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.util.Util;
import net.minecraft.world.entity.player.PlayerModelType;
import net.minecraft.world.entity.player.PlayerSkin;

/** The resources of the Minecraft that is running, the shapes of its mobs and the skin of who plays. The skin comes from Minecraft itself, which has it already or gets it as it always does. */
public final class MinecraftSource implements Things.Source, MinecraftModels {
    /** Where Minecraft keeps the file of each skin that it has asked for. */
    private static final Map<Identifier, Path> SKINS = new ConcurrentHashMap<>();
    private static volatile int reloads;
    private final Minecraft client;
    private volatile Things.Skin skin;

    MinecraftSource(Minecraft client) {
        this.client = client;
        // The profile may still be on its way when Minecraft has just opened.
        CompletableFuture.supplyAsync(client::getGameProfile, Util.nonCriticalIoPool())
                .thenComposeAsync(profile -> client.getSkinManager().get(profile).thenApply(found -> found.orElseGet(() -> DefaultPlayerSkin.get(profile))), client)
                .thenAcceptAsync(found -> skin = read(found), Util.nonCriticalIoPool())
                .exceptionally(e -> {
                    BlockgineClient.LOG.warn("The skin of the player cannot be read, so the hero gets one of those of Minecraft", e);
                    return null;
                });
    }

    static void listen() {
        ResourceLoader.get(PackType.CLIENT_RESOURCES).registerReloadListener(Identifier.fromNamespaceAndPath("blockgine", "models"), (ResourceManagerReloadListener) manager -> {
            reloads++;
            warm();
        });
    }

    /** The blur behind the menus is compiled in the first frame that shows it, unless somebody asks for it before. Here Minecraft has its own loading screen. */
    private static void warm() {
        Minecraft.getInstance().getShaderManager().getPostChain(Identifier.withDefaultNamespace("blur"), LevelTargetBundle.MAIN_TARGETS);
    }

    /** Called when Minecraft is going to read a skin, or to download it into that file. */
    public static void remember(Identifier skin, Path file) {
        SKINS.put(skin, file);
    }

    private Things.Skin read(PlayerSkin found) {
        boolean slim = found.model() == PlayerModelType.SLIM;
        if (!(found.body() instanceof ClientAsset.DownloadedTexture body)) return new Things.Skin(resource(found.body().texturePath()), slim);
        Path file = SKINS.get(body.texturePath());
        if (file == null) throw new IllegalStateException("Minecraft did not say where the skin is");
        // Old skins have half of the picture. Minecraft completes them, and takes the holes out of the body.
        try (InputStream in = Files.newInputStream(file); NativeImage image = SkinTextureDownloaderAccessor.blockgine$complete(NativeImage.read(in), body.url())) {
            BufferedImage out = new BufferedImage(image.getWidth(), image.getHeight(), BufferedImage.TYPE_INT_ARGB);
            out.setRGB(0, 0, out.getWidth(), out.getHeight(), image.getPixels(), 0, out.getWidth());
            ByteArrayOutputStream png = new ByteArrayOutputStream();
            ImageIO.write(out, "png", png);
            return new Things.Skin(png.toByteArray(), slim);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private byte[] resource(Identifier id) {
        var resource = client.getResourceManager().getResource(id);
        if (resource.isEmpty()) return null;
        try (InputStream in = resource.get().open()) {
            return in.readAllBytes();
        } catch (IOException e) {
            BlockgineClient.LOG.warn("Cannot read {}", id, e);
            return null;
        }
    }

    @Override
    public MinecraftModels files() {
        return this;
    }

    @Override
    public byte[] read(String path) {
        Identifier id = Identifier.tryBuild("minecraft", path);
        return id == null ? null : resource(id);
    }

    @Override
    public Part mob(String layer) {
        return MobShapes.read(client.getEntityModels(), layer);
    }

    @Override
    public Things.Skin skin() {
        return skin;
    }

    @Override
    public int version() {
        return reloads;
    }
}
