package dev.deritu.blockgine.net;

/** What players write to each other. Both ends clean it, because either of them may be a stranger. */
public final class Chat {
    /** Letters in a line. */
    public static final int MAX = 200;
    /** Accents over one letter. Some languages need three, and more only climb over the lines above. */
    private static final int MARKS = 3;
    /** Letters that show nothing but are not spaces, with which a name or a line would look empty. */
    private static final String BLANKS = "\u115F\u1160\u2800\u3164\uFFA0";

    private Chat() {}

    /**
     * One line with nothing that changes how it or its neighbours look: no colour codes of Minecraft, control characters, changes of direction
     * or invisible letters. Spaces come one at a time and never at the ends. The rest is only text, and nobody opens what looks like a link.
     */
    public static String clean(String text, int max) {
        StringBuilder out = new StringBuilder();
        int letters = 0, marks = 0;
        boolean space = false;
        for (int i = 0, c; i < text.length() && letters < max; i += Character.charCount(c)) {
            c = text.codePointAt(i);
            if (c == '\u00A7' || BLANKS.indexOf(c) >= 0) continue;
            switch (Character.getType(c)) {
                case Character.CONTROL, Character.SPACE_SEPARATOR, Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR -> {
                    space = true;
                    continue;
                }
                case Character.FORMAT, Character.SURROGATE, Character.PRIVATE_USE, Character.UNASSIGNED -> {
                    continue;
                }
                case Character.NON_SPACING_MARK, Character.ENCLOSING_MARK, Character.COMBINING_SPACING_MARK -> {
                    if (out.isEmpty() || space || ++marks > MARKS) continue;
                }
                default -> marks = 0;
            }
            if (space && !out.isEmpty()) {
                if (++letters == max) break;
                out.append(' ');
            }
            space = false;
            out.appendCodePoint(c);
            letters++;
        }
        return out.toString();
    }

    /** Whether a name can be told apart from what is around it in a line. */
    static boolean name(String name) {
        return !name.isEmpty() && name.length() <= 24 && name.indexOf('<') < 0 && name.indexOf('>') < 0 && clean(name, 24).equals(name);
    }

    /** How often somebody may do something: some at once, and then as many as come back with the time. */
    static final class Allowance {
        private final int most;
        private final float perTick;
        private float left;

        Allowance(int most, float perTick) {
            this.most = most;
            this.perTick = perTick;
            left = most;
        }

        void tick() {
            left = Math.min(most, left + perTick);
        }

        boolean take() {
            if (left < 1) return false;
            left--;
            return true;
        }
    }
}
