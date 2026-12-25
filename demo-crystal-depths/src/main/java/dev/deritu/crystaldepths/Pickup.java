package dev.deritu.crystaldepths;

import dev.deritu.blockgine.logic.SignalUser;
import dev.deritu.blockgine.scene.Component;
import java.util.List;
import java.util.Map;

/** Something to pick up by walking over it, made in the editor. It looks like the model of its entity. */
public final class Pickup extends Component implements SignalUser {
    /** The same as {@link Foe#TYPE}, for items. */
    static final String TYPE = "item:";

    /** What it gives to whoever takes it. */
    public int coins, potions;
    /** An item of Minecraft, such as {@code diamond_sword}, or one of the game, and how many. Without a model of its own, this is what is seen. */
    public String item = "";
    public int count = 1;
    /** Health that it gives back. */
    public float health;
    /** Metres from which it is taken. */
    public float radius = 1.2f;
    /** Seconds until it is there again, or 0 to be taken only once. */
    public float again;
    /** Turns on itself. */
    public boolean spin = true;
    /** With a signal here it does not exist until it goes out. */
    public String on = "";
    /** Sent when it is taken: a key opens a gate with this. */
    public String signal = "";

    /** Null without an item, or with one that does not exist. */
    Goods goods(Items items) {
        return items.find(item);
    }

    /** A copy with values that a match can stand, because the file may say anything. */
    Pickup checked(Items items) {
        Pickup item = new Pickup();
        item.coins = Math.clamp(coins, 0, 10_000);
        item.potions = Math.clamp(potions, 0, CrystalDepthsGame.MAX_POTIONS);
        item.health = Foe.limit(health, 0, 1000, 0);
        Goods goods = goods(items);
        item.item = goods == null ? "" : goods.id;
        item.count = goods == null ? 1 : Math.clamp(count, 1, goods.stack);
        // Less than this could be crossed between two ticks of a dodge.
        item.radius = Foe.limit(radius, 0.5f, 10, 1.2f);
        // Something that comes back at every tick would flood the players with events.
        item.again = again > 0 ? Math.clamp(again, 1, 3600) : 0;
        item.spin = spin;
        item.on = Foe.text(on);
        item.signal = Foe.text(signal);
        return item;
    }

    @Override
    public List<String> hears() {
        return SignalUser.names(on);
    }

    @Override
    public List<String> sends() {
        return SignalUser.names(signal);
    }

    @Override
    public void rename(Map<String, String> names) {
        on = SignalUser.renamed(on, names);
        signal = SignalUser.renamed(signal, names);
    }
}
