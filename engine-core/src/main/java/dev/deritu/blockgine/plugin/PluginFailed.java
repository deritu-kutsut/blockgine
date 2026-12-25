package dev.deritu.blockgine.plugin;

/** What a contained plugin threw, or why it was stopped, with nothing left in it that could run code of the plugin. */
public final class PluginFailed extends IllegalStateException {
    private final String kind;
    private final boolean stopped;

    PluginFailed(String kind, String message, boolean stopped, StackTraceElement[] where, Throwable cause) {
        super(message, cause);
        this.kind = kind;
        this.stopped = stopped;
        setStackTrace(where);
    }

    /** The name of the class that was thrown. */
    public String kind() {
        return kind;
    }

    /** Whether it took too long or too much memory. */
    public boolean stopped() {
        return stopped;
    }

    @Override
    public String toString() {
        return getMessage() == null ? kind : kind + ": " + getMessage();
    }
}
