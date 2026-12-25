package dev.deritu.crystaldepths;

import dev.deritu.blockgine.core.Language;
import dev.deritu.blockgine.net.GameClient;
import dev.deritu.blockgine.net.Message;
import dev.deritu.blockgine.ui.GuiColors;
import dev.deritu.blockgine.ui.UiPainter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

/** Before a match of teams, who is in each one and who is ready. When it is over, who won and what each player did. The server decides all of it, see {@link Contest}. */
final class TeamWindow {
    private static final int WIDTH = 256, PAD = 7, BAND = 18, ROW = 13, BUTTON = 18, SIDE = 14, COLUMN = 48;

    final Board board = new Board();
    private final ClientBag bag;
    private final Language language;
    private final Supplier<Map<String, Float>> stats;
    /** All of them are of the match. */
    Supplier<GameClient> client = () -> null;
    Supplier<Goal> goal = () -> null;
    private Goal from;
    private UiPainter painter;
    private List<Sides.Side> sides = List.of();
    Sight sight = new Sight();
    /** What the buttons of the end do, and whether they are there. */
    Runnable leave = () -> {}, again = () -> {}, next = () -> {};
    BooleanSupplier canAgain = () -> false, canNext = () -> false;

    TeamWindow(ClientBag bag, Language language, Supplier<Map<String, Float>> stats) {
        this.bag = bag;
        this.language = language;
        this.stats = stats;
    }

    private String tr(String text, Object... values) {
        return language.tr(text, values);
    }

    private int stat(String name, int fallback) {
        Float value = stats.get().get(name);
        return value == null ? fallback : value.intValue();
    }

    /** Whether the players still choose. */
    boolean gathers() {
        return stats.get().containsKey("gather");
    }

    boolean over() {
        return stat("teams", 0) > 0 && (stats.get().containsKey("winner") || stat("won", 0) > 0 || stat("lost", 0) > 0);
    }

    boolean on() {
        return gathers() || over();
    }

    private int me() {
        return client.get() == null ? 0 : client.get().player();
    }

    private boolean host() {
        return me() != 0 && stat("host", 0) == me();
    }

    private boolean ready() {
        return stat("ready" + me(), 0) > 0;
    }

    /** Enter: what is most likely wanted. */
    void enter() {
        board.sounds.accept("click");
        if (over()) leave.run();
        else bag.ready(!ready());
    }

    /** The number of a team was pressed. */
    boolean choose(int team) {
        if (!gathers() || team > stat("teams", 0)) return false;
        board.sounds.accept("click");
        bag.team(team, me());
        return true;
    }

    private List<Message.Member> of(int team) {
        List<Message.Member> found = new ArrayList<>();
        if (over()) for (Played one : played.values()) {
            if (one.team == team) found.add(one.member);
        } else if (client.get() != null) for (Message.Member member : client.get().members()) if (stat("team" + member.player(), 0) == team) found.add(member);
        return found;
    }

    /** Who played until the end, with their numbers. The match forgets whoever leaves, and they are still part of how it ended. */
    private record Played(Message.Member member, int team, int made, int fell, int beat) {}

    private final Map<Integer, Played> played = new LinkedHashMap<>();

    private void remember() {
        if (!over()) played.clear();
        if (!over() || client.get() == null) return;
        played.replaceAll((id, one) -> new Played(new Message.Member(id, one.member.name(), -1, one.member.host()), one.team, one.made, one.fell, one.beat));
        for (Message.Member member : client.get().members()) {
            int id = member.player(), team = stat("team" + id, 0);
            if (team > 0) played.put(id, new Played(member, team, stat("made" + id, 0), stat("fell" + id, 0), stat("beat" + id, 0)));
        }
    }

    void draw(UiPainter painter, float width, float height, float pixel, float x, float y) {
        this.painter = painter;
        Goal now = goal.get();
        if (now != from) {
            from = now;
            sides = Sides.of(now);
        }
        remember();
        if (now == null || !on()) {
            board.forget();
            return;
        }
        boolean over = over();
        int players = 0;
        for (Sides.Side side : sides) players += Math.max(1, of(side.number()).size());
        int high = PAD + 11 + 11 + sides.size() * (BAND + 3) + players * ROW + (over ? 0 : 21) + BUTTON + PAD + 2;
        // With all of them and large letters it still has to fit.
        board.begin(painter, width, height, Math.min(pixel, height / (high + 2)), WIDTH, high, x, y);
        board.window(0, 0, WIDTH, high);
        painter.shadow(false);
        board.text(fit(over ? ended() : tr("Choose your team"), WIDTH - 2 * PAD), PAD, PAD, WIDTH - 2 * PAD, 8, GuiColors.LABEL, 1);
        if (!over) {
            // Two lines are enough for the usual ones in any language.
            List<String> lines = board.wrap(task(now), WIDTH - 2 * PAD);
            float top = PAD + (lines.size() == 1 ? 16 : 11);
            for (int i = 0; i < Math.min(2, lines.size()); i++) board.text(i == 1 && lines.size() > 2 ? fit(lines.get(1) + "...", WIDTH - 2 * PAD) : lines.get(i), PAD, top + 10 * i, WIDTH - 2 * PAD, 8, GuiColors.LABEL, 1);
        }
        String made = switch (now.kind()) {
            case Goal.FLAGS -> tr("Flags");
            case Goal.COLLECT -> tr("Collected");
            case Goal.RACE -> tr("Passed");
            default -> "";
        };
        if (over) {
            column(0, made);
            column(1, tr("Falls"));
            column(2, tr("Rivals"));
        }
        painter.shadow(true);
        float at = PAD + (over ? 22 : 32);
        for (Sides.Side side : sides) at = team(side, at, over, !made.isEmpty());
        if (over) end(at);
        else begin(at);
    }

    private void column(int place, String text) {
        board.text(text, WIDTH - PAD - 2 - (place + 1) * COLUMN, PAD + 11, COLUMN - 2, 8, GuiColors.LABEL, 2);
    }

    private String task(Goal goal) {
        return goal.text != null && !goal.text.isBlank() ? tr(goal.text.strip()) : ContestPanel.task(goal, language);
    }

    /** Who won. */
    String ended() {
        int winner = stat("winner", -1);
        if (winner < 0) return tr("The level was lost");
        if (winner == 0 || winner > sides.size()) return tr("It is a draw: nobody won");
        String who = sides.get(winner - 1).shown(language);
        return winner == stat("team", 0) ? tr("{0} won: your team!", who) : tr("{0} won", who);
    }

    private float team(Sides.Side side, float y, boolean over, boolean made) {
        boolean mine = stat("team", 0) == side.number();
        board.rect(PAD, y, WIDTH - 2 * PAD, BAND, mine ? GuiColors.WHITE : GuiColors.SLOT_EDGE);
        board.rect(PAD + 1, y + 1, WIDTH - 2 * PAD - 2, BAND - 2, GuiColors.BLACK);
        board.icon(Goods.of(side.banner()), PAD + 2, y + 1);
        String name = side.letter() + "  " + side.shown(language);
        if (over) {
            boolean won = stat("winner", 0) == side.number();
            if (won) board.picture("gui:icon/checkmark", PAD + 20, y + 5, 9, 8);
            board.text(fit(name, 130), PAD + (won ? 32 : 20), y + 1, 130, BAND - 2, side.paint(sight), 0);
            board.text(tr("Points: {0}", stat("points" + side.number(), 0)), WIDTH - PAD - 84, y + 1, 80, BAND - 2, GuiColors.WHITE, 2);
        } else {
            board.text(fit(name, 150), PAD + 20, y + 1, 150, BAND - 2, side.paint(sight), 0);
            if (mine) board.text(tr("Your team"), WIDTH - PAD - 74, y + 1, 70, BAND - 2, GuiColors.WHITE, 2);
            else button("Join " + side.number(), tr("Join"), WIDTH - PAD - 62, y + 1, 60, BAND - 2, () -> bag.team(side.number(), me()));
        }
        y += BAND + 1;
        List<Message.Member> all = of(side.number());
        if (all.isEmpty()) label(tr("Nobody"), PAD + 6, y, 120, ROW, 0);
        for (Message.Member member : all) {
            player(side, member, y, over, made);
            y += ROW;
        }
        return y + (all.isEmpty() ? ROW : 0) + 2;
    }

    private void player(Sides.Side side, Message.Member member, float y, boolean over, boolean made) {
        int id = member.player();
        String name = member.name() + (id == me() ? "  " + tr("(you)") : member.ping() < 0 ? "  " + tr("Away") : "");
        board.rect(PAD, y, WIDTH - 2 * PAD, ROW - 1, GuiColors.SLOT_EDGE);
        board.text(fit(name, over ? 94 : 130), PAD + 6, y, over ? 94 : 130, ROW - 1, GuiColors.WHITE, 0);
        if (over) {
            Played one = played.get(id);
            if (made) value(0, one.made, y);
            value(1, one.fell, y);
            value(2, one.beat, y);
            return;
        }
        boolean moves = host() && id != me();
        float right = WIDTH - PAD - (moves ? SIDE + 3 : 0);
        if (stat("ready" + id, 0) > 0) {
            board.picture("gui:icon/checkmark", right - 12, y + 2, 9, 8);
            board.text(tr("Ready"), right - 84, y, 68, ROW - 1, GuiColors.GREEN, 2);
        } else board.text(tr("Choosing"), right - 84, y, 80, ROW - 1, GuiColors.GRAY, 2);
        if (moves) button("Move " + id, ">", WIDTH - PAD - SIDE, y, SIDE, ROW - 1, () -> bag.team(side.number() % sides.size() + 1, id));
    }

    /** On the window itself, where Minecraft writes without a shadow. */
    private void label(String text, float x, float y, float w, float h, int align) {
        painter.shadow(false);
        board.text(text, x, y, w, h, GuiColors.LABEL, align);
        painter.shadow(true);
    }

    private void value(int place, int number, float y) {
        board.text("" + number, WIDTH - PAD - 2 - (place + 1) * COLUMN, y, COLUMN - 2, ROW - 1, GuiColors.WHITE, 2);
    }

    private void begin(float y) {
        int count = stat("gather", 0);
        boolean alone = sides.stream().filter(side -> !of(side.number()).isEmpty()).count() < 2;
        String said = count > 0 ? tr("It begins in {0}", count) : alone ? tr("A team without players cannot score") : ready() ? tr("Waiting for the others") : host() ? tr("With > you move a player to the next team") : "";
        label(fit(said, WIDTH - 2 * PAD), PAD, y, WIDTH - 2 * PAD, 9, 1);
        y += 11;
        float wide = host() ? (WIDTH - 2 * PAD - 4) / 2f : WIDTH - 2 * PAD;
        button("Ready", ready() ? tr("Not ready yet") : tr("I am ready"), PAD, y, wide, BUTTON, () -> bag.ready(!ready()));
        if (host()) button("Begin", tr("Begin now"), PAD + wide + 4, y, wide, BUTTON, bag::begin);
    }

    private void end(float y) {
        List<Runnable> does = new ArrayList<>(List.of(leave));
        List<String> names = new ArrayList<>(List.of(tr("Leave")));
        if (canAgain.getAsBoolean()) {
            does.add(again);
            names.add(tr("Play again"));
        }
        if (canNext.getAsBoolean()) {
            does.add(next);
            names.add(tr("Next level"));
        }
        float wide = (WIDTH - 2 * PAD - 4 * (names.size() - 1)) / (float) names.size();
        for (int i = 0; i < names.size(); i++) button(names.get(i), names.get(i), PAD + i * (wide + 4), y + 2, wide, BUTTON, does.get(i));
    }

    private void button(String label, String text, float x, float y, float w, float h, Runnable action) {
        boolean over = board.hot(label, x, y, w, h, "click", action);
        board.plain(x, y, w, h, true, over);
        board.text(fit(text, w - 6), x + 3, y, w - 6, h, over ? GuiColors.YELLOW : GuiColors.WHITE, 1);
    }

    /** The painter would make the letters of a longer one smaller. */
    private String fit(String text, float wide) {
        if (board.wide(text) <= wide) return text;
        String cut = text;
        while (!cut.isEmpty() && board.wide(cut + "...") > wide) cut = cut.substring(0, cut.offsetByCodePoints(cut.length(), -1));
        return cut.strip() + "...";
    }
}
