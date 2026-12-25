package dev.deritu.crystaldepths;

import dev.deritu.blockgine.ui.UiDocument;
import dev.deritu.blockgine.ui.UiDocument.Element;
import dev.deritu.blockgine.ui.UiDocument.Kind;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/** Makes a HUD one of a game with {@link GameRules}: without what the game does not have, and with its own bar and coins. It is done once, while a match loads. */
final class RuleHud {
    /** What the HUD of the engine looks like, which is what changes. Another look is a choice of the author. */
    private static final String MANA = "gui:hud/experience_bar", COIN = "item:gold_nugget", POTION = "item:potion";

    /** The number over the experience bar of Minecraft. */
    private static final int LEVEL = 0xFF80FF20;

    private RuleHud() {}

    static UiDocument fit(UiDocument design, GameRules rules) {
        if (rules.usual()) return design;
        UiDocument document = UiDocument.read(design.write());
        Set<Integer> out = new HashSet<>();
        List<Element> rows = new ArrayList<>();
        for (Element e : document.elements) {
            if (e.text.equals(DepthsApp.CLEARED)) e.text = "{victory.text}";
            // Whatever is inside goes with it.
            if (!out.contains(e.parent) && !gone(e, rules)) continue;
            out.add(e.id);
            if (e.kind == Kind.TEXT && e.text.contains("{key.") && !out.contains(e.parent)) rows.add(e);
        }
        for (Element row : rows.reversed()) close(document, row);
        document.elements.removeIf(e -> out.contains(e.id));
        for (Element e : document.elements) {
            if (rules.bar() != null && e.look.equals(MANA) && e.bindValue.equals("player.mana")) e.look = rules.bar();
            if (rules.bar() != null && e.text.contains("{player.manaText}") && e.textColor == LEVEL) e.textColor = rules.energyText();
            if (!rules.coinItem.isEmpty() && e.look.equals(COIN)) e.look = ItemTexts.icon(rules.coin());
            if (rules.hearts > 0 && e.bindValue.equals("player.health")) e.icons = rules.hearts;
        }
        return document;
    }

    /** Something that a game may not have, with what the author reads then, the data about it, by how it begins, and the looks of the HUD of the engine for it. */
    private record Lack(Predicate<GameRules> gone, String why, List<String> data, List<String> looks) {}

    private static final List<Lack> LACKS = List.of(
            new Lack(r -> r.oneHit, "In this game one wound is enough, so there is no health.", List.of("player.health"), List.of()),
            new Lack(r -> !r.energy, "This game has no energy.", List.of("player.mana", "energy."), List.of()),
            new Lack(r -> !r.coins, "This game has no coins.", List.of("player.coins", "coins."), List.of(COIN)),
            new Lack(r -> !r.potions, "This game has no potions.", List.of("player.potions", "key.potion"), List.of(POTION)),
            new Lack(r -> !r.dodge, "In this game nobody dodges.", List.of("player.dodge", "key.dodge"), List.of()),
            new Lack(r -> !r.abilities, "The heroes of this game have no abilities.", List.of("key.spin", "key.ability2", "ability."), List.of()),
            new Lack(r -> !r.bag(), "This game has no bag.", List.of("key.bag", "key.item_", "player.weapon", "player.arm"), List.of()),
            new Lack(r -> !r.bag() && !r.fighting, "In this game nobody strikes, and there are no items to use.", List.of("key.attack"), List.of()),
            new Lack(r -> r.experience.equals(GameRules.NEVER), "In this game nobody gets experience.", List.of("growth.", "key.improve"), List.of()));

    private static boolean gone(Element e, GameRules rules) {
        return lack(e, rules) != null;
    }

    /** Why a game with these rules does not show something, or null when it does. */
    static String lack(Element e, GameRules rules) {
        for (Lack lack : LACKS) if (lack.gone.test(rules) && (lack.looks.contains(e.look) || lack.data.stream().anyMatch(data -> shows(e, data)))) return lack.why;
        return null;
    }

    /** The same for some data by itself. */
    static String lack(String path, GameRules rules) {
        for (Lack lack : LACKS) if (lack.gone.test(rules) && lack.data.stream().anyMatch(path::startsWith)) return lack.why;
        return null;
    }

    /** What is said of everything that {@link #fit} takes out, by its number. What is inside of something goes with it. */
    static Map<Integer, String> lost(UiDocument design, GameRules rules) {
        Map<Integer, String> lost = new HashMap<>();
        if (rules.usual()) return lost;
        for (Element e : design.elements) {
            String why = lost.containsKey(e.parent) ? lost.get(e.parent) : lack(e, rules);
            if (why != null) lost.put(e.id, why);
        }
        return lost;
    }

    static List<String> texts() {
        return LACKS.stream().map(Lack::why).toList();
    }

    /** Whether anything in a design is about data that begins like that. */
    static boolean about(UiDocument design, String... data) {
        for (Element e : design.elements) for (String one : data) if (shows(e, one)) return true;
        return false;
    }

    /** Whether it is about some data. */
    private static boolean shows(Element e, String data) {
        return e.bindValue.startsWith(data) || e.bindVisible.startsWith(data) || e.text.contains("{" + data);
    }

    /** The rows under one that goes come up, and what is around them gets smaller. */
    private static void close(UiDocument document, Element row) {
        float step = 0;
        List<Element> under = new ArrayList<>();
        for (Element e : document.elements) {
            if (e.parent != row.parent || e.kind != Kind.TEXT || e.anchorTop != row.anchorTop || Math.abs(e.left - row.left) > 1 || e.top <= row.top) continue;
            under.add(e);
            if (step == 0 || e.top - row.top < step) step = e.top - row.top;
        }
        if (step == 0) step = row.bottom - row.top;
        for (Element e : under) {
            e.top -= step;
            e.bottom -= step;
        }
        for (Element e : document.elements) if (e.id == row.parent && e.kind == Kind.PANEL && e.anchorTop == e.anchorBottom && e.bottom - e.top > step) e.bottom -= step;
    }
}
