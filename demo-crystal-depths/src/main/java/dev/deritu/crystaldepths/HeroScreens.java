package dev.deritu.crystaldepths;

import dev.deritu.blockgine.core.Language;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameClient;
import dev.deritu.blockgine.net.Message;
import dev.deritu.blockgine.ui.Bindings;
import dev.deritu.blockgine.ui.GuiColors;
import dev.deritu.blockgine.ui.Skin;
import dev.deritu.blockgine.ui.UiPainter;
import dev.deritu.blockgine.ui.UiView;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/**
 * What a player sees about the {@link HeroKind} and the {@link Growth} of their hero: the window at the beginning where the kind is chosen, the one of the
 * improvements, and the abilities next to the slots at hand. The server says what there is to choose, and an order answers it.
 */
final class HeroScreens {
    /** Where the design of a HUD has the abilities. Without it they are at the left of the slots at hand. */
    static final String ELEMENT = "Abilities";
    static final int BOX = 24;
    private static final int STEP = 26, DIM = 0xFF606060, REST = 0x90FFFFFF, SOON = 0xB055FF55;
    /** Seconds that the server has to answer before the window is there again. */
    private static final float PATIENCE = 2;

    private final Language language;
    private final Supplier<Map<String, Float>> stats;
    private final ClientBag bag;
    private List<HeroKind> kinds = List.of(HeroKind.usual());
    /** The rows that are marked. */
    private int kind, boon;
    /** Whether the player opened the window of the improvements. */
    private boolean improving;
    private float asked;

    HeroScreens(Language language, Supplier<Map<String, Float>> stats, ClientBag bag, ItemTexts texts) {
        this.texts = texts;
        this.language = language;
        this.stats = stats;
        this.bag = bag;
    }

    private final ItemTexts texts;

    private String tr(String text, Object... values) {
        return language.tr(text, values);
    }

    private int number(String name) {
        return stats.get().getOrDefault(name, 0f).intValue();
    }

    /** Another match begins. {@code last} is the name of the kind that this player chose the last time, or null. */
    void begin(List<HeroKind> kinds, String last) {
        this.kinds = kinds;
        kind = HeroKind.index(kinds, last);
        boon = 0;
        improving = false;
        asked = 0;
    }

    List<HeroKind> kinds() {
        return kinds;
    }

    HeroKind chosen() {
        return kinds.get(kind);
    }

    /** Whether the match waits for this player to say what they are. */
    boolean choosing() {
        return number("choose") > 0 && asked <= 0;
    }

    /** Whether the window of the improvements is there. */
    boolean improving() {
        return improving && asked <= 0 && !choosing() && number("boons") > 0;
    }

    boolean isOpen() {
        return choosing() || improving();
    }

    void improve(boolean open) {
        improving = open && number("boons") > 0;
        boon = 0;
    }

    /** The answer of the window that is there. */
    void answer() {
        if (choosing()) bag.hero(kind);
        else if (improving()) bag.improve(boon, Growth.chosen(stats.get()));
        else return;
        asked = PATIENCE;
    }

    void update(float seconds) {
        // Another level may already be waiting for its own.
        if (asked > 0 && (number("choose") > 0 || improving && number("boons") > 0 && taken == Growth.chosen(stats.get()))) asked = Math.max(0, asked - seconds);
        else asked = 0;
        taken = Growth.chosen(stats.get());
        if (number("boons") == 0) improving = false;
    }

    private int taken;

    /** A key from 1 to 3 takes that improvement. Returns whether it was for this. */
    boolean key(String key) {
        if (!improving() || !key.matches("key\\.[1-3]")) return false;
        int row = key.charAt(4) - '1';
        if (row >= Growth.offered(stats.get()).size()) return true;
        boon = row;
        answer();
        return true;
    }

    // ---- The windows ----

    /** {@code under}: whether something is over the hint of the improvements. */
    void bind(Bindings bindings, BooleanSupplier shown, BooleanSupplier under, Supplier<GameClient> client, Supplier<String> key) {
        bindings.flag("hero.choosing", () -> choosing() && shown.getAsBoolean()).flag("boon.choosing", () -> improving() && shown.getAsBoolean())
                .text("hero.text", () -> tr(chosen().text(texts.rules))).text("hero.first", () -> about(chosen().first())).text("hero.second", () -> about(chosen().second()))
                .text("hero.others", () -> others(client.get()))
                .flag("boon.waiting", () -> number("boons") > 0 && !isOpen() && asked <= 0 && shown.getAsBoolean() && !under.getAsBoolean() && number("respawn") <= 0)
                .flag("boon.any", () -> number("boons") > 0).flag("boon.none", () -> number("boons") == 0)
                .text("boon.hint", () -> tr("{0}  Choose an improvement", key.get()))
                .text("boon.left", () -> number("boons") > 1 ? tr("{0} to choose", number("boons")) : tr("It lasts until the end of this run"))
                .text("ability.first", () -> stats.get().containsKey("ability1") && first() != null ? tr(first().title()) : tr("Spin"))
                .flag("growth.on", () -> stats.get().containsKey("level")).text("growth.level", () -> tr("Level {0}", number("level"))).number("growth.part", () -> stats.get().getOrDefault("experience", 0f));
    }

    private Skill first() {
        return ability(0);
    }

    /** What the hero of this player has on that button now, or null. */
    private Skill ability(int slot) {
        return PlayerMotion.Skills.ability(kinds.getFirst().abilities(), stats.get(), slot);
    }

    /** Whether the match has to know where the pointer is, with these buttons. */
    boolean pointed(int buttons) {
        for (int slot = 0; slot < 2; slot++) {
            if (!(ability(slot) instanceof GameAbility own) || own.shape() != GameAbility.Shape.POINTER) continue;
            if ((buttons & (slot == 0 ? CrystalDepthsGame.SPIN : CrystalDepthsGame.SECOND)) != 0 || number("preparing") == own.number()) return true;
        }
        return false;
    }

    private String about(Skill ability) {
        if (ability == null) return "";
        float rest = Math.round(ability.rest() * 10) / 10f;
        return tr(ability.title()) + " (" + (texts.rules.energy ? texts.mana("{0} mana", (int) ability.cost()) + ", " : "") + tr("every {0} s", rest == (int) rest ? "" + (int) rest : "" + rest) + ")" + (ability.text().isEmpty() ? "" : ": " + tr(ability.text()));
    }

    /** The pictures of the abilities of the kind that is marked, before what is said of them. */
    void drawAbilities(UiPainter painter, UiView windows, float pixel) {
        for (int slot = 0; slot < 2; slot++) {
            Skill ability = chosen().ability(slot);
            UiView.Rect box = ability == null ? null : windows.box(slot == 0 ? "Hero first" : "Hero second");
            if (box != null) painter.image("item:" + ability.item(), box.x() - 18 * pixel, box.y() + pixel, 16 * pixel, 16 * pixel, GuiColors.WHITE);
        }
    }

    private String numbers(HeroKind one) {
        int health = Math.round(one.health), speed = Math.round(one.speed * 100);
        if (texts.rules.energy && !texts.rules.oneHit) return texts.mana("Health {0}   Mana {1}   Speed {2}%", health, Math.round(one.mana), speed);
        return (texts.rules.oneHit ? "" : tr("Health {0}", health) + "   ") + (texts.rules.energy ? texts.energy() + " " + Math.round(one.mana) + "   " : "") + tr("Speed {0}%", speed);
    }

    /** What the companions are already. */
    private String others(GameClient client) {
        if (client == null) return "";
        List<String> others = new ArrayList<>();
        for (Message.Member member : client.members()) {
            EntityState state = client.entities().get(member.player());
            Look look = state == null || member.player() == client.player() ? null : Look.of(state.type());
            if (look != null && look.kind() < kinds.size()) others.add(member.name() + ": " + (number("choosing" + member.player()) > 0 ? "..." : tr(kinds.get(look.kind()).name)));
        }
        return String.join("   ", others);
    }

    UiView.Rect box(UiView windows) {
        return windows.box(choosing() ? "Hero list" : "Boon list");
    }

    int row() {
        return choosing() ? kind : boon;
    }

    void row(int at) {
        if (choosing()) kind = at;
        else boon = at;
    }

    List<MenuList.Row> rows() {
        List<MenuList.Row> rows = new ArrayList<>();
        if (choosing()) {
            for (HeroKind one : kinds) {
                Skill first = one.first(), second = one.second();
                rows.add(new MenuList.Row(picture(one), tr(one.name), numbers(one),
                        (first == null ? "" : tr(first.title())) + (first == null || second == null ? "" : "   ") + (second == null ? "" : tr(second.title()))));
            }
            return rows;
        }
        for (Boon one : Growth.offered(stats.get())) {
            int times = Growth.times(stats.get(), one);
            rows.add(new MenuList.Row(one.item, rows.size() + 1 + "  " + tr(one.title), one.text.contains("mana") ? texts.mana(one.text, one.each) : tr(one.text, one.each), times == 0 ? "" : tr("Taken {0} of {1}", times, Boon.MOST)));
        }
        return rows;
    }

    /** The name of the item without {@code minecraft:}. */
    static String picture(HeroKind kind) {
        return kind.item.substring(kind.item.indexOf(':') + 1);
    }

    // ---- In the match ----

    /** {@code first} and {@code second} are the keys. A hero that only spins has nothing to show, as always. */
    void draw(UiPainter painter, UiView hud, float height, float pixel, String first, String second) {
        Map<String, Float> now = stats.get();
        if (!now.containsKey("ability1") && !now.containsKey("ability2")) return;
        UiView.Rect own = hud.box(ELEMENT), hands = own == null ? hud.box(Hotbar.ELEMENT) : own;
        if (hands == null) return;
        float x = own != null ? own.x() : hands.x() - (2 * STEP + 2) * pixel, y = own != null ? own.y() : height - (BOX + 1) * pixel, mana = now.getOrDefault("mana", 0f);
        for (int slot = 0; slot < 2; slot++, x += STEP * pixel) {
            Skill ability = ability(slot);
            if (ability == null) continue;
            if (!Skin.draw(painter, "gui:hud/effect_background", x, y, BOX * pixel, BOX * pixel)) painter.rect(x, y, BOX * pixel, BOX * pixel, 0, 0xC0202020);
            painter.image("item:" + ability.item(), x + 4 * pixel, y + 4 * pixel, 16 * pixel, 16 * pixel, texts.rules.energy && mana < ability.cost() ? DIM : GuiColors.WHITE);
            // The rest goes down over the picture, as that of an ender pearl.
            float left = (float) Math.ceil(16 * PlayerMotion.Skills.resting(now, slot)) * pixel;
            if (left > 0) painter.rect(x + 4 * pixel, y + 20 * pixel - left, 16 * pixel, left, 0, REST);
            // What is about to happen fills it from under.
            if (ability.prepare() > 0 && now.getOrDefault("preparing", 0f) == ability.number()) {
                float done = 16 * Math.clamp(1 - now.getOrDefault("prepLeft", 0f) / ability.prepare(), 0, 1) * pixel;
                painter.rect(x + 4 * pixel, y + 20 * pixel - done, 16 * pixel, done, 0, SOON);
            }
            painter.text(slot == 0 ? first : second, x, y - 8 * pixel, BOX * pixel, 8 * pixel, 10 * pixel, GuiColors.WHITE, false, 1, 1);
        }
    }
}
