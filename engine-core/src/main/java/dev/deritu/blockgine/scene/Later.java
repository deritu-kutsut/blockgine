package dev.deritu.blockgine.scene;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * A field that a component got after there were files without it. As long as it says what a new one says it is not written, so that those files stay as they
 * are. That value can never change.
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
public @interface Later {}
