package dev.deritu.blockgine.logic;

import dev.deritu.blockgine.scene.Component;
import java.util.List;
import java.util.Map;

/** Changes the {@link Sky} of the level when a signal arrives, little by little. */
public final class SkyChange extends Component implements SignalUser {
    /** The longest change, in seconds. */
    public static final float LONGEST = 3600;

    public String on = "";
    /** One of {@link Weather#NAMES}, or empty to leave it as it is. */
    public String weather = "";
    /** The hour that comes, from 0 to 24. Below 0 it stays as it is. Time only goes forward. */
    public float toHour = -1;
    /** How long the change takes. */
    public float seconds = 10;

    @Override
    public List<String> hears() {
        return SignalUser.names(on);
    }

    @Override
    public void rename(Map<String, String> names) {
        on = SignalUser.renamed(on, names);
    }
}
