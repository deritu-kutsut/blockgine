package dev.deritu.crystaldepths;

import java.util.List;
import java.util.Locale;
import java.util.stream.Stream;

/**
 * What a hero can do besides hitting. A {@link HeroKind} has two at most, and names them by {@link #id}. The list is closed, and a game adds its own as
 * {@link GameAbility}. What each one of these does is in {@link CrystalDepthsGame}, and the way of those that move the hero in {@link PlayerMotion}, because
 * the client predicts it.
 */
enum Ability implements Skill {
    /** The one of all the heroes from before there were kinds. Its rest is the one of a blow. */
    SPIN("Spin attack", "A turn with the weapon that hits all around", "iron_sword", CrystalDepthsGame.SPIN_COST, 0.7f, 0, 0),
    LEAP("Leap", "Jumps forward and hits everything where it lands", "rabbit_foot", 30, 5, 13, 0.45f),
    CRY("War cry", "Stops the enemies near for a moment, and makes you and your companions stronger", "goat_horn", 35, 14, 0, 0),
    VOLLEY("Volley", "Five arrows at once, none of them from the bag", "spectral_arrow", 35, 4, 0, 0),
    RETREAT("Leap back", "Jumps away from the pointer, where nothing hurts, and slows the enemies near", "feather", 20, 5, 14, 0.3f),
    FIREBALL("Fireball", "Bursts where it lands and leaves everything burning", "fire_charge", 26, 1, 0, 0),
    BLINK("Blink", "Appears a few metres ahead, also on the other side of a hole", "ender_pearl", 25, 4, 0, 0),
    BASH("Shield bash", "Runs ahead and leaves whoever is in the way without breath", "shield", 25, 6, 12, 0.35f),
    STAND("Last stand", "Less hurts you and your companions for a while, and the enemies near only go for you", "iron_chestplate", 40, 15, 0, 0);

    /** For the editor, with nothing first. */
    static final List<String> IDS = Stream.concat(Stream.of(""), Stream.of(values()).map(ability -> ability.id)).toList();

    final String id = name().toLowerCase(Locale.ROOT), title, text, item;
    /** Of mana, and the seconds until it can be done again. */
    final float cost, rest;
    /** Metres per second and seconds of those that move the hero, or 0. */
    final float speed, seconds;

    Ability(String title, String text, String item, float cost, float rest, float speed, float seconds) {
        this.title = title;
        this.text = text;
        this.item = item;
        this.cost = cost;
        this.rest = rest;
        this.speed = speed;
        this.seconds = seconds;
    }

    @Override
    public int number() {
        return ordinal() + 1;
    }

    @Override
    public String id() {
        return id;
    }

    @Override
    public String title() {
        return title;
    }

    @Override
    public String text() {
        return text;
    }

    @Override
    public String item() {
        return item;
    }

    @Override
    public float cost() {
        return cost;
    }

    @Override
    public float rest() {
        return rest;
    }

    @Override
    public float speed() {
        return speed;
    }

    @Override
    public float seconds() {
        return seconds;
    }

    @Override
    public float blink() {
        return this == BLINK ? PlayerMotion.BLINK : 0;
    }

    @Override
    public boolean back() {
        return this == RETREAT;
    }

    @Override
    public boolean safe() {
        return this == RETREAT;
    }

    /** Null when there is none. */
    static Ability of(String id) {
        for (Ability ability : values()) if (id != null && ability.id.equalsIgnoreCase(id.strip())) return ability;
        return null;
    }

    /** From a number of the server, or null. */
    static Ability at(int number) {
        return number < 1 || number > values().length ? null : values()[number - 1];
    }
}
