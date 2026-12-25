package dev.deritu.crystaldepths;

import dev.deritu.blockgine.logic.SignalUser;
import dev.deritu.blockgine.scene.Component;
import dev.deritu.blockgine.scene.Later;
import java.util.List;
import java.util.Map;

/** An enemy made in the editor. It looks like the model of its entity, whose animations are named here, and belongs to the room where it is. */
public final class Foe extends Component implements SignalUser {
    /** What the server calls it in the match, followed by the id of its entity. The clients take its looks from their own copy of the level. */
    static final String TYPE = "enemy:";
    private static final float MAX_HEALTH = 10_000;

    /** The name of a {@link GameFoe}, or empty. Then all but its signals is what that one says, see {@link OwnFoes}. */
    @Later
    public String kind = "";
    public float health = 40, damage = 8, speed = 3.2f;
    /** Metres from which it attacks. One that shoots needs more. */
    public float range = 1.6f;
    /** Seconds between raising the weapon and hitting, and from there to the next blow. */
    public float windup = 0.4f, cooldown = 1.3f;
    public boolean shoots;
    /** Shows its health at the top of the screen. */
    public boolean boss;
    public float width = 0.8f, height = 1.8f;
    /** Metres that it jumps, and metres that it lets itself fall, to get to somebody. With 0 in both, and the first word in the others, it goes as they all did before. See {@link Gait}. */
    @Later
    public float jump, drop;
    /** One of {@link Gait#CLIMBS} and one of {@link Gait#WATERS}. */
    @Later
    public String climbs = "Ladders", water = "Floats";
    /** What it leaves when it falls. */
    public int coins = 5;
    /** The attacks of a boss besides its blow, see {@link Move}: their names with commas. */
    public String moves = "";
    /** The item that it shoots, or empty for a spark. */
    public String ammo = "";
    /** The item in its hand, if its model has one. What an own item leaves on who is hit, its blows and shots leave too. */
    @Later
    public String holds = "";
    /** Items that it leaves when it falls, as {@code own sword, bread 3}, and how often, from 0 to 1. */
    @Later
    public String drops = "";
    @Later
    public float chance = 1;
    /** Sent when it has lost half of its health. */
    public String angry = "";
    /** With a signal here it does not exist until it goes out. */
    public String on = "";
    /** Sent when it is defeated. */
    public String signal = "";
    /** Clips of its model. With an empty or unknown name the model only moves as a whole. */
    public String idle = "", run = "", attack = "", death = "";

    /** A copy with values that a match can stand, because the file may say anything. */
    Foe checked() {
        Foe usual = new Foe(), foe = new Foe();
        foe.kind = text(kind);
        // In the deepest dungeon and with four players it is a hundred times more, still less than what a fall into the abyss takes.
        foe.health = limit(health, 1, MAX_HEALTH, usual.health);
        foe.damage = limit(damage, 0, 1000, usual.damage);
        foe.speed = limit(speed, 0, 15, usual.speed);
        // A shot does not live long enough to go much further.
        foe.range = limit(range, 0.5f, 20, usual.range);
        foe.windup = limit(windup, 0, 10, usual.windup);
        foe.cooldown = limit(cooldown, 0, 60, usual.cooldown);
        foe.shoots = shoots;
        foe.boss = boss;
        foe.width = limit(width, 0.2f, 6, usual.width);
        foe.height = limit(height, 0.2f, 10, usual.height);
        foe.jump = limit(jump, 0, Gait.MOST_JUMP, usual.jump);
        foe.drop = limit(drop, 0, Gait.MOST_DROP, usual.drop);
        foe.climbs = Gait.word(Gait.CLIMBS, climbs);
        foe.water = Gait.word(Gait.WATERS, water);
        foe.coins = Math.clamp(coins, 0, 10_000);
        foe.moves = text(moves);
        foe.ammo = text(ammo);
        foe.holds = text(holds);
        foe.drops = text(drops);
        foe.chance = limit(chance, 0, 1, usual.chance);
        foe.angry = text(angry);
        foe.on = text(on);
        foe.signal = text(signal);
        foe.idle = text(idle);
        foe.run = text(run);
        foe.attack = text(attack);
        foe.death = text(death);
        return foe;
    }

    static float limit(float value, float min, float max, float usual) {
        return Float.isNaN(value) ? usual : Math.clamp(value, min, max);
    }

    static String text(String text) {
        return text == null ? "" : text;
    }

    @Override
    public List<String> hears() {
        return SignalUser.names(on);
    }

    @Override
    public List<String> sends() {
        return SignalUser.names(signal, angry);
    }

    @Override
    public void rename(Map<String, String> names) {
        on = SignalUser.renamed(on, names);
        signal = SignalUser.renamed(signal, names);
        angry = SignalUser.renamed(angry, names);
    }
}
