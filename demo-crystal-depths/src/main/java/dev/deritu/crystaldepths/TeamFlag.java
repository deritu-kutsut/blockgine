package dev.deritu.crystaldepths;

import dev.deritu.blockgine.scene.Component;

/** The flag of a team, for the others to take to their own. It is an item: the banner of its colour, or another one. */
public final class TeamFlag extends Component {
    static final String TYPE = "flag:";

    /** Whose it is: one of the teams of the {@link Goal}, from 1. */
    public int team = 1;
    /** What is seen, or nothing for a banner with the colour of the team. */
    public String item = "";
    /** Seconds that it stays where it fell until it goes back by itself. */
    public float back = 20;

    float seconds() {
        return Foe.limit(back, 1, 600, 20);
    }

    /** Null when there is no item with that name. */
    Goods goods(Items items, Sides.Side side) {
        String name = Foe.text(item).strip();
        return name.isEmpty() ? Goods.of(side.banner()) : items.find(name);
    }
}
