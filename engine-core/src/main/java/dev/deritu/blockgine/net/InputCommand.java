package dev.deritu.blockgine.net;

/** What a player wants to do during one tick. The meaning of each button bit belongs to the game. */
public record InputCommand(int sequence, float moveX, float moveZ, float aim, int buttons) {
    private static final float MOST_AIM = 1000;

    /** The same command with nothing a cheating client could abuse: finite numbers, no more turns than anybody gives, and a stick no longer than 1. */
    public InputCommand sanitized() {
        float x = Float.isFinite(moveX) ? moveX : 0, z = Float.isFinite(moveZ) ? moveZ : 0;
        float length = (float) Math.sqrt(x * x + z * z);
        // Written so that an overflow to infinity also ends up as zero.
        float scale = length <= 1 ? 1 : 1 / length;
        return new InputCommand(sequence, x * scale, z * scale, Math.abs(aim) <= MOST_AIM ? aim : 0, buttons);
    }

    public boolean button(int bit) {
        return (buttons & bit) != 0;
    }
}
