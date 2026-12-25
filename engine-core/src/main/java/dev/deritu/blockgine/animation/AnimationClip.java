package dev.deritu.blockgine.animation;

import java.util.List;

/** Keyframes by bone name, so one clip works on every model that shares the skeleton. */
public final class AnimationClip {
    public enum Target { TRANSLATION, ROTATION, SCALE, SHAPES }

    /** {@code tangents} is null, or for each key of a cubic curve the tangent that arrives and the one that leaves. */
    public record Channel(String node, Target target, float[] times, float[] values, boolean step, float[] tangents) {
        public Channel(String node, Target target, float[] times, float[] values, boolean step) {
            this(node, target, times, values, step, null);
        }

        /** Numbers for each key. For shape keys, one for each shape. */
        public int width() {
            return target == Target.ROTATION ? 4 : target == Target.SHAPES ? times.length == 0 ? 0 : values.length / times.length : 3;
        }
    }

    private final String name;
    private final List<Channel> channels;
    private final float duration;

    public AnimationClip(String name, List<Channel> channels) {
        this.name = name;
        this.channels = List.copyOf(channels);
        float end = 0;
        for (Channel channel : channels) if (channel.times().length > 0) end = Math.max(end, channel.times()[channel.times().length - 1]);
        duration = end;
    }

    public String name() {
        return name;
    }

    public List<Channel> channels() {
        return channels;
    }

    public float duration() {
        return duration;
    }
}
