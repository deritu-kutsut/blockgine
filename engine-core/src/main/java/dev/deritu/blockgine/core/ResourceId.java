package dev.deritu.blockgine.core;

import java.util.regex.Pattern;

/** Stable name of a resource, written {@code namespace:path}. Paths can never climb out of their folder. */
public record ResourceId(String namespace, String path) implements Comparable<ResourceId> {
    private static final Pattern NAMESPACE = Pattern.compile("[a-z0-9_-]{1,64}");
    private static final Pattern PATH = Pattern.compile("[A-Za-z0-9_-][A-Za-z0-9_.-]*(/[A-Za-z0-9_-][A-Za-z0-9_.-]*)*");

    public ResourceId {
        if (!NAMESPACE.matcher(namespace).matches() || path.length() > 200 || !PATH.matcher(path).matches()) {
            throw new IllegalArgumentException("Invalid resource id " + namespace + ":" + path);
        }
    }

    public static ResourceId parse(String text) {
        int colon = text.indexOf(':');
        if (colon < 0) throw new IllegalArgumentException("Expected namespace:path, got " + text);
        return new ResourceId(text.substring(0, colon), text.substring(colon + 1));
    }

    @Override
    public int compareTo(ResourceId other) {
        return toString().compareTo(other.toString());
    }

    @Override
    public String toString() {
        return namespace + ":" + path;
    }
}
