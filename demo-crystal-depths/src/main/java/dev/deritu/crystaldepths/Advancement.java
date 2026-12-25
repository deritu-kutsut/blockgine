package dev.deritu.crystaldepths;

import dev.deritu.blockgine.logic.SignalUser;
import dev.deritu.blockgine.scene.Component;
import dev.deritu.blockgine.scene.Scene;
import java.util.List;
import java.util.Map;

/**
 * One that a level of the editor gives to all its players when a signal goes out. Each player keeps it on their own computer, see {@link FeatBook}.
 * The server only says that the signal went out.
 */
public final class Advancement extends Component implements SignalUser {
    /** The event that gives it. Its entity is the one of the level. */
    static final String EVENT = "advancement";
    static final List<String> FRAMES = List.of("task", "goal", "challenge");
    static final int MOST = 32;

    public String title = "", text = "";
    /** The item of Minecraft on its frame. */
    public String item = "minecraft:amethyst_shard";
    /** One of {@link #FRAMES}. */
    public String frame = "task";
    /** The title of the one before it in the tree, or nothing. */
    public String after = "";
    /** Any of these signals gives it. */
    public String on = "";

    static List<Advancement> of(Scene level) {
        List<Advancement> all = level.all(Advancement.class);
        if (all.size() > MOST) throw new IllegalArgumentException("More than " + MOST + " advancements");
        return List.copyOf(all);
    }

    @Override
    public List<String> hears() {
        return SignalUser.names(on);
    }

    @Override
    public void rename(Map<String, String> names) {
        on = SignalUser.renamed(on, names);
    }
}
