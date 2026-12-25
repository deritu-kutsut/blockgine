package dev.deritu.crystaldepths;

import dev.deritu.blockgine.scene.Component;

/** What the players have to defend: the enemies go for it, and with it the level is lost. It looks like the model of its entity, and a solid box makes it something to go around. */
public final class Guarded extends Component {
    /** The most that a level may have: there is a bar on the screen for each one. */
    static final int MOST = 4;

    /** What the players read over its health. */
    public String name = "";
    public float health = 300;
    /** The room that it takes for whoever hits it. */
    public float width = 2, height = 2;

    Guarded checked() {
        Guarded all = new Guarded();
        all.name = Foe.text(name).strip();
        all.health = Foe.limit(health, 1, 100_000, 300);
        all.width = Foe.limit(width, 0.4f, 12, 2);
        all.height = Foe.limit(height, 0.4f, 12, 2);
        return all;
    }
}
