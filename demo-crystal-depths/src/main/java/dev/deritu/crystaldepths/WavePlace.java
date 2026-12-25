package dev.deritu.crystaldepths;

import dev.deritu.blockgine.scene.Component;

/** Where the enemies of the waves of a {@link Goal} come from. */
public final class WavePlace extends Component {
    /** The most that a level may have. */
    static final int MOST = 50;

    /** Only the wave with this number comes from here, or all of them with 0. */
    public int wave;
}
