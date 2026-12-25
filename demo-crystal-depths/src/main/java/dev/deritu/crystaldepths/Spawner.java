package dev.deritu.crystaldepths;

import dev.deritu.blockgine.logic.SignalUser;
import dev.deritu.blockgine.scene.Component;
import dev.deritu.blockgine.scene.Later;
import java.util.List;
import java.util.Map;

/** Marks where the server puts an enemy, a door, the chest, the altar or the players. Its room depends on where it is: see {@link Rooms}. */
public final class Spawner extends Component implements SignalUser {
    public String kind = "";
    /** Enemies with a signal here do not exist until it goes out. */
    public String on = "";
    /** Items as {@code own sword, bread 3}. Those of a chest are for each player, instead of the usual ones. Those of a treasure go with its coins. */
    @Later
    public String gives = "";

    public Spawner() {}

    public Spawner(String kind) {
        this.kind = kind;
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
