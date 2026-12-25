package dev.deritu.crystaldepths;

import dev.deritu.blockgine.core.SaveStore;
import java.util.BitSet;

/**
 * Every item that this player ever had, in any game and also in the matches of others. It has its own save on this computer, so
 * neither a new game nor a host that forgets takes anything away.
 */
final class Collection {
    private static final String SLOT = "collection";

    private static final class File {
        /** Written as in {@link Progress}. */
        String found = "";
    }

    private final SaveStore saves;
    private final BitSet found;

    Collection(SaveStore saves) {
        this.saves = saves;
        File file = saves.load(SLOT, File.class);
        found = Progress.bits(file == null ? null : file.found);
    }

    boolean has(Goods goods) {
        return found.get(goods.number);
    }

    int count() {
        return found.cardinality();
    }

    /** Returns whether it was new. */
    boolean add(Goods goods) {
        if (has(goods)) return false;
        found.set(goods.number);
        save();
        return true;
    }

    /** Both get what the other one lacks. */
    void share(Progress progress) {
        int before = count();
        found.or(Progress.bits(progress.found));
        progress.found = Progress.text(found);
        if (count() > before) save();
    }

    private void save() {
        File file = new File();
        file.found = Progress.text(found);
        saves.saveLater(SLOT, file);
    }
}
