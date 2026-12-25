package dev.deritu.blockgine.core;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/** Typed events. Listeners receive exactly the class they subscribed to. */
public final class EventBus {
    private final Map<Class<?>, List<Consumer<Object>>> listeners = new ConcurrentHashMap<>();

    /** Returns the action that removes the listener. */
    public <T> Runnable on(Class<T> type, Consumer<? super T> listener) {
        Consumer<Object> wrapper = event -> listener.accept(type.cast(event));
        List<Consumer<Object>> list = listeners.computeIfAbsent(type, key -> new CopyOnWriteArrayList<>());
        list.add(wrapper);
        return () -> list.remove(wrapper);
    }

    public void post(Object event) {
        for (Consumer<Object> listener : listeners.getOrDefault(event.getClass(), List.of())) listener.accept(event);
    }
}
