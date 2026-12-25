package dev.deritu.blockgine.fabric;

import com.mojang.blaze3d.platform.InputConstants;

/** The part of {@link SelfTest} that goes through the rules of the game: the page, a match without what they take away, and those of always again. It comes after {@link SamplesTour}, whose last example leaves its own. */
final class RulesTour extends Tour {
    private int step;

    RulesTour(BuildingTour.Hands hands) {
        super(hands);
    }

    @Override
    boolean next() {
        switch (step++) {
            case 0 -> {
                hands.doing("the rules of the game");
                if (!there("New level")) press("Levels");
            }
            case 2 -> press("Rules of the game");
            case 6 -> hands.picture("rules-of-an-example");
            case 7 -> press("One hit");
            case 8, 12, 16 -> key(InputConstants.KEY_DOWN);
            case 20 -> hands.picture("rules-one-hit");
            case 22 -> press("Save *");
            case 26 -> press("Back");
            case 30 -> press("Play");
            case 90 -> {
                var session = hands.app().session();
                if (session == null || !session.client().stats().containsKey("health")) hands.wrong("a match with other rules does not start");
                hands.picture("rules-match");
            }
            case 94 -> hands.app().action("leave");
            // The rest of the test is about the game as it is without them.
            case 104 -> press("Rules of the game");
            case 108 -> press("Adventure");
            case 112 -> press("Save *");
            case 116 -> {
                hands.picture("rules-usual");
                press("Back");
            }
            case 120 -> {
                return false;
            }
            default -> { }
        }
        return true;
    }
}
