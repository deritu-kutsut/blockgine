package dev.deritu.blockgine.render;

import java.util.Arrays;
import java.util.List;
import org.joml.Vector3f;

/**
 * Which lamps cast a shadow without ray tracing and where in the picture of the renderer each one is. The closest {@link LightRig#MAX_SHADOWS} are drawn
 * again in each frame. The others, if the card is worth it, take turns: one of them in each frame, so that they cost as much as one more lamp.
 */
public final class ShadowSlots {
    /** How far a lamp may go from where its shadow was drawn. Further away it has none until its turn. */
    private static final float MOVED = 0.05f, SAME = 0.6f, RISE = 0.15f;

    private static final class Slot {
        final Vector3f at = new Vector3f(), drawn = new Vector3f();
        boolean taken, made;
        float shown;
        long when;
    }

    /** How many lamps there may be. */
    public final int many;
    private final Slot[] slots;
    /** For each of the first lamps, its place and how much of its shadow is seen, from 0 to 1. */
    public final int[] place;
    public final float[] shown;
    /** The numbers of the lamps to draw now, and how many of them there are. */
    public final int[] draw = new int[LightRig.MAX_SHADOWS + 1];
    public int draws;
    private long frame;

    public ShadowSlots(int many) {
        this.many = many;
        slots = new Slot[many];
        for (int i = 0; i < many; i++) slots[i] = new Slot();
        place = new int[many];
        shown = new float[many];
    }

    /** {@code nearest} and {@code strengths} come from {@link LightRig}, for as many lamps as here. */
    public void next(List<LightRig.Point> nearest, float[] strengths) {
        frame++;
        draws = 0;
        int count = Math.min(many, nearest.size());
        for (Slot slot : slots) slot.taken = false;
        Arrays.fill(place, -1);
        Arrays.fill(shown, 0);
        // Each lamp stays where it was, so that its shadow is still good. The closest ones choose first.
        for (int i = 0; i < count; i++) {
            LightRig.Point p = nearest.get(i);
            float least = SAME * SAME;
            for (int s = 0; s < many; s++) {
                float far = slots[s].at.distanceSquared(p.x(), p.y(), p.z());
                if (slots[s].taken || !slots[s].made || far >= least) continue;
                least = far;
                place[i] = s;
            }
            if (place[i] >= 0) slots[place[i]].taken = true;
        }
        int turn = -1;
        for (int i = 0; i < count; i++) {
            LightRig.Point p = nearest.get(i);
            if (place[i] < 0) {
                int free = 0;
                while (slots[free].taken) free++;
                place[i] = free;
                slots[free].taken = true;
                slots[free].made = false;
                slots[free].when = 0;
                slots[free].shown = 0;
            }
            Slot slot = slots[place[i]];
            slot.at.set(p.x(), p.y(), p.z());
            if (strengths[i] <= 0) continue;
            if (i < LightRig.MAX_SHADOWS) draw(i, slot);
            else if (turn < 0 || slot.when < slots[place[turn]].when) turn = i;
        }
        if (turn >= 0) draw(turn, slots[place[turn]]);
        for (int i = 0; i < count; i++) {
            Slot slot = slots[place[i]];
            float wanted = slot.made && slot.at.distance(slot.drawn) <= MOVED ? strengths[i] : 0;
            // Those in front never wait. The rest come in little by little, and leave at once if they have to.
            slot.shown = i < LightRig.MAX_SHADOWS ? wanted : Math.min(wanted, slot.shown + RISE);
            shown[i] = slot.shown;
        }
    }

    private void draw(int lamp, Slot slot) {
        draw[draws++] = lamp;
        slot.drawn.set(slot.at);
        slot.made = true;
        slot.when = frame;
    }
}
