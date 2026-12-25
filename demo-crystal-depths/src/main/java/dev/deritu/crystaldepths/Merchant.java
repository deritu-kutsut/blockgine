package dev.deritu.crystaldepths;

import dev.deritu.blockgine.scene.Component;
import dev.deritu.blockgine.scene.Later;

/** A villager who trades. What it has comes from {@link Trades}. */
public final class Merchant extends Component {
    /** What the type of its entity begins with for the clients. Its number in the level goes after it. */
    static final String TYPE = "merchant:";
    static final int MASTER = 5;

    /** One of {@link Trades#PROFESSIONS}. */
    public String profession = "weaponsmith";
    /** From 1, a novice, to 5, a master, who has more and better things. */
    public int level = 1;
    /** Another number, other offers. */
    public int seed = 1;
    /** Items of the game that it sells too, for the price that each one has. */
    @Later
    public String sells = "";

    /** The same with values that make sense, whatever its file says. */
    Merchant checked() {
        Merchant copy = new Merchant();
        copy.profession = profession != null && Trades.PROFESSIONS.contains(profession.strip()) ? profession.strip() : Trades.PROFESSIONS.getFirst();
        copy.level = Math.clamp(level, 1, MASTER);
        copy.seed = seed;
        copy.sells = Foe.text(sells);
        return copy;
    }

    /** The mob of Minecraft with the clothes of its profession. */
    String mob() {
        return "villager_" + checked().profession;
    }
}
