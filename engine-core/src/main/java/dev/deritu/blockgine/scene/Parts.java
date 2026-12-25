package dev.deritu.blockgine.scene;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * A list of a component whose elements are plain objects with public fields and a constructor without parameters, such as the attacks of an enemy. The
 * editor shows each one with its fields under those of the component, and a file with more than {@link #most} of them is not read.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
public @interface Parts {
    /** What one of them is called on screen, such as {@code Attack}: a key for {@link dev.deritu.blockgine.core.Language#tr}. */
    String name();

    Class<?> of();

    int most();
}
