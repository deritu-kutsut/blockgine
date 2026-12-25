package dev.deritu.crystaldepths;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.google.gson.TypeAdapter;
import com.google.gson.TypeAdapterFactory;
import com.google.gson.reflect.TypeToken;
import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonWriter;
import dev.deritu.blockgine.logic.LevelLogic;
import java.io.IOException;
import java.util.List;
import java.util.Objects;

/**
 * A level half way, next to the {@link Progress} of the same instant. {@code signals} are those that went out, or null in a save from before, {@code quest} how far the {@link Goal} is, or null, and {@code difficulty} the one that the health of the enemies is of, or null for normal. {@code contest} is the match between teams, or null. {@code level} is the hash of its file: things are called by
 * their entity, so with another level it means nothing. It never changes once made, because another thread writes it.
 */
record Moment(String version, String level, int cleared, List<String> announced, List<Waiting> waiting, List<Enemy> enemies, List<Item> items,
              List<Loot> loot, List<Integer> barrels, List<Hero> heroes, LevelLogic.State logic, int called, List<String> signals, Quest.Was quest, String difficulty, Contest.Was contest) {
    Moment(String version, String level, int cleared, List<String> announced, List<Waiting> waiting, List<Enemy> enemies, List<Item> items,
           List<Loot> loot, List<Integer> barrels, List<Hero> heroes, LevelLogic.State logic, int called, List<String> signals) {
        this(version, level, cleared, announced, waiting, enemies, items, loot, barrels, heroes, logic, called, signals, null, null, null);
    }

    /** An enemy, a treasure or an item that its signal did not bring yet. {@code left}: its room was behind when the match began. */
    record Waiting(int entity, boolean left) {}

    /**
     * {@code entity} is 0 for those that the golem or a script calls. Then {@code key} is its number among them, and {@code kind} its name when it
     * is one of those of the game, or the {@code #} and the entity that it is like. {@code dead} are the seconds since it fell, or less than 0. {@code statuses} is the text
     * of its {@link Statuses}, or null. {@code own} is null for all but those that a game made.
     */
    record Enemy(int entity, int room, float x, float y, float z, float yaw, float health, float maxHealth, float cooldown, float asleep, boolean active,
                 boolean enraged, float dead, String key, String kind, String statuses, Own own) {
        Enemy(int entity, int room, float x, float y, float z, float yaw, float health, float maxHealth, float cooldown, float asleep, boolean active,
                 boolean enraged, float dead, String key, String kind, String statuses) {
            this(entity, room, x, y, z, yaw, health, maxHealth, cooldown, asleep, active, enraged, dead, key, kind, statuses, null);
        }
    }

    /** Of an enemy of {@link GameFoe}: the phases that began, the key of who called it or null, how many times it used each attack, and the seconds left of a shield. */
    record Own(int phase, String caller, List<Integer> used, float shield) {}

    /** {@code away} are the seconds until it is there again. {@code empty}: it only has its signal to give. */
    record Item(int entity, float away, boolean empty) {}

    /** {@code coins} are how many items there are when it is one of {@link Look#DROP}, and {@code old} how many of them a player had before, or null. */
    record Loot(String type, int coins, float x, float y, float z, Integer old) {}

    /**
     * A player. Without health, they were waiting to come back. {@code standing}: on something, which has to be there too. {@code bag} is the text of a {@link Bag} and {@code found} as in {@link Progress}, {@code statuses} as in an enemy. {@code key} is who it is, as in {@link dev.deritu.blockgine.net.NetGame#join(int, String, String)}, or null in a save from before. {@code hero} is the name of its
     * {@link HeroKind}: null is the first one, and with nothing in it the player has not chosen yet. {@code growth} is the text of its {@link Growth}, or null. {@code air} are the seconds that they may still be under water, or null with all of them. {@code heard} are the lines of the level that they heard, see {@link Story}, or null.
     * {@code skilled} is null for all but those with an ability that a game made, and {@code did} where there are no teams.
     */
    record Hero(String name, float x, float y, float z, float yaw, float health, float mana, int coins, int potions, boolean standing, String bag, String found, String statuses, String key, String hero, String growth, Float air, List<String> heard, Skilled skilled, Contest.Did did) {
        Hero(String name, float x, float y, float z, float yaw, float health, float mana, int coins, int potions, boolean standing, String bag, String found) {
            this(name, x, y, z, yaw, health, mana, coins, potions, standing, bag, found, null, null, null, null, null, null, null, null);
        }

        Hero(String name, float x, float y, float z, float yaw, float health, float mana, int coins, int potions, boolean standing, String bag, String found, String statuses, String key, String hero, String growth) {
            this(name, x, y, z, yaw, health, mana, coins, potions, standing, bag, found, statuses, key, hero, growth, null, null, null, null);
        }

        Hero(String name, float x, float y, float z, float yaw, float health, float mana, int coins, int potions, boolean standing, String bag, String found, String statuses, String key, String hero, String growth, Float air, List<String> heard) {
            this(name, x, y, z, yaw, health, mana, coins, potions, standing, bag, found, statuses, key, hero, growth, air, heard, null, null);
        }

        /** Only what they have, for another level or after a door: without health they begin at the entrance. */
        Hero belongings() {
            return new Hero(name, 0, 0, 0, 0, 0, 0, coins, potions, false, bag, found, null, key, hero, growth, null, heard, null, null);
        }

        /** For another level, where nobody was heard yet. */
        Hero fresh() {
            return new Hero(name, x, y, z, yaw, health, mana, coins, potions, standing, bag, found, statuses, key, hero, growth, null, null, null, null);
        }

        /** For the one who plays on the computer of the match, who proves nothing. */
        Hero called(String other) {
            return new Hero(other, x, y, z, yaw, health, mana, coins, potions, standing, bag, found, statuses, null, hero, growth, air, heard, skilled, did);
        }

        /** Whether this is what this player left. A name is not enough when it was somebody else's. */
        boolean of(String player, String theirs) {
            return name.equals(player) && (key == null || key.isEmpty() || key.equals(theirs));
        }
    }

    /** What goes on of the abilities of a hero: the seconds until each one can be done again, what a shield still stops and for how long, and what they left. */
    record Skilled(List<Float> rests, float guard, float guardLeft, List<Left> left) {}

    /** What an ability of a game left somewhere for a while: its circle, or with an {@code effect} from 0 somebody that it called. */
    record Left(String ability, int effect, float x, float y, float z, float seconds) {}

    /** More than this in one list is not from this game. */
    private static final int MAX_LIST = 2000;

    boolean of(String file) {
        return file != null && file.equals(level) && CrystalDepthsGame.VERSION.equals(version) && logic != null;
    }

    /** What a list of an edited file has of use. */
    static <T> List<T> some(List<T> list) {
        return list == null ? List.of() : list.stream().limit(MAX_LIST).filter(Objects::nonNull).toList();
    }

    /** Reads a damaged one as if there was none, or the progress beside it would be lost too. */
    static final class Reader implements TypeAdapterFactory {
        @Override
        public <T> TypeAdapter<T> create(Gson gson, TypeToken<T> type) {
            TypeAdapter<T> usual = gson.getDelegateAdapter(this, type);
            return new TypeAdapter<>() {
                @Override
                public void write(JsonWriter out, T value) throws IOException {
                    usual.write(out, value);
                }

                @Override
                public T read(JsonReader in) {
                    JsonElement json = gson.fromJson(in, JsonElement.class);
                    try {
                        return usual.fromJsonTree(json);
                    } catch (JsonParseException | NumberFormatException e) {
                        return null;
                    }
                }
            };
        }
    }
}
