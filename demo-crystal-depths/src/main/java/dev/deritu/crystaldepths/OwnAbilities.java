package dev.deritu.crystaldepths;

import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.scene.SceneSerializer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * The abilities of one game: the closed list of {@link Ability} and those that somebody made. Whatever turns a name or a number into an ability asks here.
 * An own one has a number from {@link #FIRST}, its place in the level, which only means something in that match.
 */
final class OwnAbilities {
    static final int MOST = 60, FIRST = 100;
    /** Those of a game that has none of its own. */
    static final OwnAbilities USUAL = new OwnAbilities(List.of());

    private final List<GameAbility> own = new ArrayList<>();
    private final Map<String, GameAbility> byKey = new HashMap<>();

    private OwnAbilities(List<GameAbility> made) {
        for (GameAbility each : made) {
            GameAbility ability = each.checked();
            String key = Items.key(ability.name);
            // Of two with the same name the first one counts, and those of always go before. The check says so.
            if (key.isEmpty() || usual(key) || byKey.containsKey(key) || own.size() == MOST) continue;
            ability.number = FIRST + own.size();
            own.add(ability);
            byKey.put(key, ability);
        }
    }

    static OwnAbilities of(List<GameAbility> made) {
        return made.isEmpty() ? USUAL : new OwnAbilities(made);
    }

    /** Those of a level that is played, or of the document of a game. */
    static OwnAbilities of(Scene level) {
        return level == null ? USUAL : of(level.all(GameAbility.class));
    }

    /** Whether one of always is called like that. */
    static boolean usual(String name) {
        return Ability.of(Items.key(name)) != null;
    }

    /** Null when there is none. */
    Skill find(String name) {
        Ability usual = Ability.of(name);
        return usual != null || own.isEmpty() ? usual : byKey.get(Items.key(name));
    }

    /** From a number of the server, or null. */
    Skill at(int number) {
        return number < FIRST ? Ability.at(number) : number - FIRST < own.size() ? own.get(number - FIRST) : null;
    }

    /** One that a game made, from a number of the server, or null. */
    GameAbility own(int number) {
        return at(number) instanceof GameAbility ability ? ability : null;
    }

    List<GameAbility> own() {
        return List.copyOf(own);
    }

    /** What a hero may name, for the editor, with nothing first. */
    List<String> names() {
        return Stream.concat(Ability.IDS.stream(), own.stream().map(ability -> ability.name)).toList();
    }

    /** The level with the abilities of a game in it, which is how they reach the match, whoever joins it and its saves. */
    static String play(SceneSerializer serializer, String level, List<GameAbility> made) {
        if (made.isEmpty()) return level;
        Scene scene = serializer.read(level);
        for (GameAbility ability : made) scene.create("game ability " + Items.key(ability.name)).add(serializer.copy(ability));
        return serializer.write(scene);
    }
}
