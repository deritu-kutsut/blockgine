package dev.deritu.blockgine.asset;

/** A resource that is missing, damaged or uses something the engine does not support. */
public class AssetException extends RuntimeException {
    public AssetException(String message) {
        super(message);
    }

    public AssetException(String message, Throwable cause) {
        super(message, cause);
    }
}
