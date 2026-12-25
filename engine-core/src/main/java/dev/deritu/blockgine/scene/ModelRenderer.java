package dev.deritu.blockgine.scene;

/** Draws a model at the transform of its entity. {@code model} is a resource id. */
public final class ModelRenderer extends Component {
    public String model = "";
    /** The animation of the model that plays again and again, or none. */
    public String animation = "";
    /** From 0, polished, to 1. Below 0 it is the one of the model. */
    public float roughness = -1;
    /** From 0 to 1, a metal. Below 0 it is the one of the model. */
    public float metallic = -1;

    public ModelRenderer() {}

    public ModelRenderer(String model) {
        this.model = model;
    }
}
