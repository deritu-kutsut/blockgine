package dev.deritu.blockgine.logic;

import dev.deritu.blockgine.scene.Component;
import java.util.List;
import java.util.Map;

/** A text for every player. Without a signal it shows at the start. */
public final class Message extends Component implements SignalUser {
    public String text = "", on = "";
    public float seconds = 4;

    @Override
    public List<String> hears() {
        return SignalUser.names(on);
    }

    @Override
    public void rename(Map<String, String> names) {
        on = SignalUser.renamed(on, names);
    }
}
