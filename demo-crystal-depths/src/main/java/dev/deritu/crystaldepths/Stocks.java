package dev.deritu.crystaldepths;

import java.util.Map;
import java.util.TreeMap;

/** How many times each offer of each villager of a level was taken. The villagers are called by their entity. */
final class Stocks {
    private static final int MOST = 1000;
    private final Map<Integer, int[]> taken = new TreeMap<>();

    int taken(int entity, int offer) {
        int[] all = taken.get(entity);
        return all == null || offer < 0 || offer >= Trades.MOST ? 0 : all[offer];
    }

    void take(int entity, int offer) {
        taken.computeIfAbsent(entity, key -> new int[Trades.MOST])[offer]++;
    }

    /** Null when nobody traded. */
    String text() {
        StringBuilder text = new StringBuilder();
        taken.forEach((entity, all) -> {
            text.append(text.isEmpty() ? "" : ";").append(entity);
            for (int many : all) text.append(' ').append(many);
        });
        return text.isEmpty() ? null : text.toString();
    }

    /** From a file that anybody may have edited: what cannot be is left out. */
    static Stocks read(String text) {
        Stocks stocks = new Stocks();
        if (text == null) return stocks;
        for (String part : text.substring(0, Math.min(text.length(), 10_000)).split(";")) {
            String[] words = part.split(" ");
            int entity = words.length == 0 ? -1 : Ware.number(words[0]);
            if (entity < 0 || stocks.taken.size() >= Orders.MERCHANTS) continue;
            int[] all = new int[Trades.MOST];
            for (int i = 0; i < all.length && i + 1 < words.length; i++) all[i] = Math.clamp(Ware.number(words[i + 1]), 0, MOST);
            stocks.taken.put(entity, all);
        }
        return stocks;
    }
}
