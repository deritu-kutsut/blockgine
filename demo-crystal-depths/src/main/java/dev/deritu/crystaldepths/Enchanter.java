package dev.deritu.crystaldepths;

import dev.deritu.blockgine.scene.Component;

/** An enchanting table, which gives an item what {@link Enchanting} says for coins and lapis lazuli. */
public final class Enchanter extends Component {
    /** What the type of its entity begins with for the clients. Its number in the level goes after it. */
    static final String TYPE = "enchanter:";
    static final int STRONGEST = 5;

    /** From 1 to 5: the stronger, the better and the dearer. */
    public int power = 1;
    /** Another number, other offers. */
    public int seed = 1;

    /** The same with values that make sense, whatever its file says. */
    Enchanter checked() {
        Enchanter copy = new Enchanter();
        copy.power = Math.clamp(power, 1, STRONGEST);
        copy.seed = seed;
        return copy;
    }
}
