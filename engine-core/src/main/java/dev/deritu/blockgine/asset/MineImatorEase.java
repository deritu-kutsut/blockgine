package dev.deritu.blockgine.asset;

/** The transitions that a Mine-imator keyframe can name, with the usual easing formulas. */
final class MineImatorEase {
    private MineImatorEase() {}

    /** How far from one keyframe to the next, for the part {@code x} of the time between them. An unknown name is a straight line. */
    static float at(String name, float x) {
        if (x <= 0) return 0;
        if (x >= 1) return 1;
        if (name.equals("instant")) return 0;
        boolean both = name.startsWith("easeinout"), in = !both && name.startsWith("easein"), out = !both && name.startsWith("easeout");
        if (!both && !in && !out) return x;
        String kind = name.substring(both ? 9 : in ? 6 : 7);
        if (in) return (float) in(kind, x);
        if (out) return (float) (1 - in(kind, 1 - x));
        return (float) (x < 0.5f ? in(kind, 2 * x) / 2 : 1 - in(kind, 2 - 2 * x) / 2);
    }

    private static double in(String kind, double x) {
        return switch (kind) {
            case "quad" -> x * x;
            case "cubic" -> x * x * x;
            case "quart" -> x * x * x * x;
            case "quint" -> x * x * x * x * x;
            case "sine" -> 1 - Math.cos(x * Math.PI / 2);
            case "expo" -> x <= 0 ? 0 : Math.pow(2, 10 * (x - 1));
            case "circ" -> 1 - Math.sqrt(Math.max(0, 1 - x * x));
            case "back" -> x * x * (2.70158 * x - 1.70158);
            case "elastic" -> x <= 0 || x >= 1 ? x : -Math.pow(2, 10 * (x - 1)) * Math.sin((x - 1.075) * 2 * Math.PI / 0.3);
            case "bounce" -> 1 - bounce(1 - x);
            default -> x;
        };
    }

    private static double bounce(double x) {
        double k = 7.5625;
        if (x < 1 / 2.75) return k * x * x;
        if (x < 2 / 2.75) return k * (x - 1.5 / 2.75) * (x - 1.5 / 2.75) + 0.75;
        if (x < 2.5 / 2.75) return k * (x - 2.25 / 2.75) * (x - 2.25 / 2.75) + 0.9375;
        return k * (x - 2.625 / 2.75) * (x - 2.625 / 2.75) + 0.984375;
    }
}
