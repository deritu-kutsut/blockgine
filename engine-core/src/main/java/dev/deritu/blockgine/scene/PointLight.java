package dev.deritu.blockgine.scene;

/** Light in every direction. The colour may go over 1 for strong lights. */
public final class PointLight extends Component {
    public float red = 1, green = 1, blue = 1, radius = 8, offsetY;
    /** From 0, steady, to 1, a dying torch. */
    public float flicker;
    /** Whether it is only lit while it is dark in the {@link dev.deritu.blockgine.logic.Sky} of the level. */
    @Later
    public boolean atNight;

    public PointLight() {}

    public PointLight(float red, float green, float blue, float radius, float offsetY, float flicker) {
        this.red = red;
        this.green = green;
        this.blue = blue;
        this.radius = radius;
        this.offsetY = offsetY;
        this.flicker = flicker;
    }
}
