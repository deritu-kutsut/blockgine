package dev.deritu.blockgine.fabric;

import com.mojang.blaze3d.platform.InputConstants;
import dev.deritu.crystaldepths.GameAbility;
import dev.deritu.blockgine.editor.EditorView;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameClient;
import dev.deritu.blockgine.scene.Entity;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** The part of {@link SelfTest} that makes some abilities for the heroes and tries each one, almost all with the bot, with a picture of what it does. */
final class AbilitiesTour extends Tour {
    private static final List<String> PIECES = List.of("Explosion", "Healing circle", "Frost ray", "Call of the wolves", "Volley", "Leap");
    /** Steps to make one, and to try it. */
    private static final int MADE = 110, TRIED = 420;
    /** Steps after the first time that it is used, the second and the third: on the way, where it lands and what it leaves. */
    private static final int[] AFTER = {3, 7, 14};
    private int step, piece, used, uses;
    private boolean warned, rested;
    private final Set<String> helped = new HashSet<>();

    AbilitiesTour(BuildingTour.Hands hands) {
        super(hands);
    }

    @Override
    boolean next() {
        EditorView editor = hands.app().editor();
        String name = PIECES.get(piece), picture = "abilities-" + name.toLowerCase(Locale.ROOT).replace(' ', '-');
        switch (step++) {
            case 0 -> {
                hands.doing("abilities of the game: " + name);
                if (piece == 0) {
                    editor.editor().select(null);
                    press("Levels");
                }
            }
            case 4 -> {
                if (piece == 0) press("New free level");
            }
            case 10 -> {
                if (piece == 0) press("Levels");
            }
            case 14 -> {
                if (piece == 0) press("Abilities of the game");
            }
            case 18 -> write("Search", name);
            case 22 -> press("+ " + name);
            case 28 -> {
                Entity made = editor.editor().selected();
                if (made == null || made.get(GameAbility.class) == null) {
                    hands.wrong("the ability " + name + " was not made");
                    return false;
                }
                // Whoever watches wants to see it soon and often, but wolves have to walk first.
                editor.editor().change(() -> made.get(GameAbility.class).rest = name.startsWith("Call") ? 9 : 2);
                press("Effect 1");
            }
            // The middle of the window shows it again and again, so one of these has it at work.
            case 60, 75, 90, 105 -> hands.picture(picture + "-made-" + (step - 46) / 15);
            case MADE -> press("Try");
            case MADE + 30 -> {
                if (hands.app().session() == null) {
                    hands.wrong("the trial of " + name + " does not start");
                    return false;
                }
                // The bot heals only who needs it, and here nobody may be hurt.
                if (!heals(name)) hands.app().autoplay();
            }
            case MADE + TRIED -> {
                if (uses == 0) hands.wrong(name + " was never used");
                if (name.startsWith("Call") && !helped.contains("attack")) hands.wrong("no wolf ever bit");
                hands.app().action("leave");
            }
            case MADE + TRIED + 20 -> {
                if (piece + 1 == PIECES.size()) {
                    key(InputConstants.KEY_S, InputConstants.MOD_CONTROL);
                    press("Back");
                    return false;
                }
                piece++;
                step = used = uses = 0;
                warned = rested = false;
                helped.clear();
            }
            default -> {
                if (step > MADE + 30 && step < MADE + TRIED) {
                    if (heals(name) && step > MADE + 90) aim(step % 50);
                    watch(picture);
                }
            }
        }
        return true;
    }

    private static boolean heals(String name) {
        return name.startsWith("Healing");
    }

    /** What a player does: points next to the hero and presses the key. */
    private void aim(int beat) {
        if (beat == 0) hands.move(hands.width() * 0.55f, hands.height() * 0.5f);
        if (beat == 5 || beat == 8) hands.key(InputConstants.KEY_Q, 0, beat == 5);
    }

    /** A picture when it is about to happen, others some steps after each time that it did, and those of a helper that walks and that bites. */
    private void watch(String picture) {
        GameClient client = hands.app().session().client();
        Map<String, Float> stats = client.stats();
        if (stats.containsKey("preparing") && !warned) {
            warned = true;
            hands.picture(picture + "-before");
        }
        boolean rests = stats.containsKey("rest1") && !stats.containsKey("preparing");
        if (rests && !rested && uses < AFTER.length) used = step;
        rested = rests;
        if (used > 0 && step == used + AFTER[uses]) {
            used = 0;
            hands.picture(picture + "-" + ++uses);
        }
        for (EntityState state : client.entities().values()) {
            if (state.type().startsWith("ally:") && !state.animation().equals("idle") && helped.add(state.animation())) hands.picture(picture + "-" + state.animation());
        }
    }
}
