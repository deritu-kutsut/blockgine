package dev.deritu.blockgine.fabric;

import com.mojang.blaze3d.platform.InputConstants;
import dev.deritu.crystaldepths.Samples;
import dev.deritu.blockgine.net.EntityState;

/** The part of {@link SelfTest} that starts a level from each example, looks at it with its camera, walks and jumps with the keys, and lets the bot go on: in the race to the end. */
final class SamplesTour extends Tour {
    /** Steps that the bot has in the race, where it needs about sixteen seconds, and in the others. */
    private static final int PATIENCE = 900, LOOK = 160;
    private int step, sample, gathered;
    private float highest;

    SamplesTour(BuildingTour.Hands hands) {
        super(hands);
    }

    @Override
    boolean next() {
        Samples now = Samples.values()[sample];
        String name = "example-" + now.name().toLowerCase(java.util.Locale.ROOT);
        EntityState hero = hero();
        if (hero != null) highest = Math.max(highest, hero.y());
        switch (step++) {
            case 0 -> {
                hands.doing("the example " + now.title);
                // It stays open when the match ends.
                if (!there("New level")) press("Levels");
            }
            // The arrows over it go through the examples, and the last one that was chosen stays.
            case 4 -> {
                if (sample > 0) press("Example >");
            }
            case 6 -> {
                hands.picture(name + "-editor");
                press("Start from this example");
            }
            // It asks once more when the rules of the game change.
            case 10 -> {
                if (now.ruled()) press("Start from this example");
            }
            case 14 -> {
                hands.picture(name + "-level");
                press("Play");
            }
            case 60 -> {
                // A match of teams waits until everybody says that they are ready.
                if (stat("gather") > 0) {
                    if (gathered++ == 0) hands.picture(name + "-teams");
                    if (gathered == 10) key(InputConstants.KEY_RETURN);
                    if (gathered > 200) hands.wrong("the match of " + now.title + " does not begin");
                    if (gathered > 200) return false;
                    step--;
                    return true;
                }
                gathered = 0;
                if (hero == null) {
                    hands.wrong("the example does not start: " + now.title);
                    return false;
                }
                hands.move(hands.width() / 2, hands.height() * 0.45f);
                hands.picture(name + "-start");
                highest = hero.y();
                hands.key(InputConstants.KEY_SPACE, 0, true);
            }
            case 64 -> hands.picture(name + "-jump");
            case 78 -> {
                hands.key(InputConstants.KEY_SPACE, 0, false);
                boolean jumps = now != Samples.LAST_STAND && now != Samples.TWO_BANNERS && now != Samples.NOWHERE_TO_HIDE;
                if (jumps != highest > 0.8f) hands.wrong("in " + now.title + " the hero went up to " + highest);
                hands.app().autoplay();
            }
            default -> {
                if (step < 80) return true;
                int played = step - 80;
                boolean won = stat("won") > 0, race = now == Samples.LONG_RUN;
                if (played % 40 == 20 && played < 400) hands.picture(name + "-bot-" + played / 40);
                if (race && played > PATIENCE || stat("lost") > 0) hands.wrong("the bot does not get to the end of " + now.title);
                if (!won && stat("lost") == 0 && played <= (race ? PATIENCE : LOOK)) return true;
                if (won) hands.picture(name + "-won");
                hands.app().action("leave");
                step = -14;
                highest = 0;
                return ++sample < Samples.values().length;
            }
        }
        return true;
    }

    private float stat(String name) {
        var session = hands.app().session();
        return session == null ? 0 : session.client().stats().getOrDefault(name, 0f);
    }

    private EntityState hero() {
        var session = hands.app().session();
        return session == null ? null : session.client().entities().get(session.client().player());
    }
}
