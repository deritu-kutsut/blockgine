package dev.deritu.blockgine.fabric;

import com.mojang.blaze3d.platform.InputConstants;
import dev.deritu.crystaldepths.DepthsBot;
import dev.deritu.crystaldepths.Foe;
import dev.deritu.crystaldepths.Samples;
import dev.deritu.blockgine.net.EntityState;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** The part of {@link SelfTest} that plays the example with enemies that get everywhere, and takes a picture of one that jumps, one that climbs and one that swims. The hero only goes to look. */
final class MovesTour extends Tour {
    private static final List<String> MOVES = List.of("jump", "climb", "swim");
    /** Steps before the match has to be there, and those that they have to come. */
    private static final int BEGINS = 80, MOST = 500;
    private int step;
    private boolean stands = true;
    private final Set<String> seen = new HashSet<>();

    MovesTour(BuildingTour.Hands hands) {
        super(hands);
    }

    @Override
    boolean next() {
        String title = Samples.NOWHERE_TO_HIDE.title;
        switch (step++) {
            case 0 -> {
                hands.doing("enemies that jump, climb and swim");
                if (!there("New level")) press("Levels");
            }
            // The one that was chosen stays, so it goes back to the first one for whoever comes next.
            case 4 -> turn("Example >");
            case 6 -> press("Start from this example");
            case 12 -> {
                if (hands.app().editor().editor().scene().all(Foe.class).stream().noneMatch(foe -> "Walls".equals(foe.climbs))) {
                    hands.wrong("it is not the example " + title);
                    return false;
                }
                hands.picture("moves-level");
                turn("Example <");
            }
            case 14 -> press("Play");
            default -> {
                if (step < BEGINS) return true;
                if (hands.app().session() == null) {
                    hands.wrong("the example does not start: " + title);
                    return false;
                }
                // From closer to the wall they are seen on it.
                EntityState hero = hands.app().session().client().entities().get(hands.app().session().client().player());
                boolean near = hero != null && hero.z() > 2.5f;
                if (near != stands) {
                    hands.key(InputConstants.KEY_S, 0, !near);
                    stands = near;
                }
                for (EntityState each : hands.app().session().client().entities().values()) {
                    if (!DepthsBot.enemy(each) || !MOVES.contains(each.animation()) || seen.contains(each.animation())) continue;
                    // Not while it only bends for the jump, nor on the first steps of a ladder, which are out of the picture.
                    if (each.animation().equals("jump") && each.y() < 0.4f || each.animation().equals("climb") && each.y() < -1.8f) continue;
                    seen.add(each.animation());
                    hands.picture("moves-" + each.animation());
                }
                if (seen.size() < MOVES.size() && step < BEGINS + MOST) return true;
                hands.key(InputConstants.KEY_S, 0, false);
                if (seen.size() < MOVES.size()) hands.wrong("the enemies only did " + seen);
                hands.app().action("leave");
                return false;
            }
        }
        return true;
    }

    private void turn(String arrow) {
        for (int i = 0; i < Samples.NOWHERE_TO_HIDE.ordinal(); i++) press(arrow);
    }
}
