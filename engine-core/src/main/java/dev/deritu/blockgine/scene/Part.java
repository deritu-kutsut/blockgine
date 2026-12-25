package dev.deritu.blockgine.scene;

/** Something that is there because of a {@link Placed}. Only in the editor. */
public final class Part extends Component {
    /** Its number in the blueprint. */
    String key = "";
    /** The number of the placed one in the level. */
    int of;

    /** The object that it belongs to, or null in a damaged scene. */
    public Entity owner() {
        Entity owner = entity().scene().entity(of);
        return owner == null || owner.get(Placed.class) == null ? null : owner;
    }
}
