package dev.deritu.blockgine.scene;

import com.google.gson.JsonObject;
import java.util.Map;
import java.util.TreeMap;

/** A blueprint that was placed in a level. In the file it is all there is of it, and in the editor its parts hang from it. See {@link Blueprints}. */
public final class Placed extends Component {
    public String blueprint = "";
    /** The number that each part has in the level, by its number in the blueprint: {@code 5/3} is the 3 of the one that is placed as 5 in it. */
    Map<String, Integer> parts = new TreeMap<>();
    /** What is not as in the blueprint, by the number of the part. Only in the file: in the editor it is already in the parts. */
    JsonObject changes;
}
