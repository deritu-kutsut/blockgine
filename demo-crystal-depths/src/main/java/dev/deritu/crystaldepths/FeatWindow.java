package dev.deritu.crystaldepths;

import dev.deritu.blockgine.core.Language;
import dev.deritu.blockgine.ui.GuiColors;
import dev.deritu.blockgine.ui.UiPainter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** The advancements as trees, in the window of Minecraft: one page for each side of the depths and one for each game that was played. */
final class FeatWindow {
    private static final int WIDTH = 252, HEIGHT = 140, LEFT = 9, TOP = 18, INSIDE = 234, INSIDE_HIGH = 113;
    /** From one to the next, and the size of a frame. */
    private static final int STEP_X = 28, STEP_Y = 27, FRAME = 26;
    private static final int TAB = 28, TAB_HIGH = 32, TAB_STEP = 32, TABS = 8;
    private static final int WHEEL = 16, TITLE = 163, LEAST = 80, SHADE = 0x4C000000;

    /** One of a tree, with its place in it. */
    private static final class Node {
        Goods item;
        Feat.Frame frame = Feat.Frame.TASK;
        String title = "", text = "";
        boolean done;
        int reached, needs = 1;
        Node parent;
        final List<Node> children = new ArrayList<>();
        int column;
        float row;

        int x() {
            return column * STEP_X;
        }

        int y() {
            return Math.round(row * STEP_Y);
        }
    }

    private static final class Page {
        final String title, background;
        /** From the root to the leaves. */
        final List<Node> nodes = new ArrayList<>();
        float scrollX, scrollY;
        int wide, high;

        Page(String title, String background) {
            this.title = title;
            this.background = background;
        }
    }

    final Board board = new Board();
    private final Language language;
    private final Runnable close;
    private final FeatBook book;
    private final Records records;
    private List<Page> pages = List.of();
    private int page;
    /** The one with its text open: under the pointer, or the last one of the arrows. */
    private Node chosen;
    private boolean byKeys, dragging;
    private float mouseX, mouseY, pixel = 1;

    FeatWindow(FeatBook book, Records records, Language language, Runnable close) {
        this.book = book;
        this.records = records;
        this.language = language;
        this.close = close;
    }

    /** With the page of the game on screen when it has its own. */
    void open(boolean game) {
        pages = new ArrayList<>();
        for (Feat.Page tab : Feat.PAGES) pages.add(depths(tab));
        for (FeatBook.Game made : book.games()) if (pages.size() < 2 * TABS) pages.add(made(made));
        dragging = false;
        choose(game && pages.size() > Feat.PAGES.size() ? Feat.PAGES.size() : 0);
    }

    private void choose(int page) {
        this.page = page;
        chosen = null;
        byKeys = false;
    }

    private Page depths(Feat.Page tab) {
        Page page = new Page(language.tr(tab.title()), tab.background());
        Map<String, Node> known = new HashMap<>();
        for (Feat feat : Feat.ALL) {
            Node parent = known.get(feat.after());
            if (parent == null && !feat.id().equals(tab.root())) continue;
            Node node = new Node();
            node.item = Goods.of(feat.item());
            node.frame = feat.frame();
            node.title = language.tr(feat.title());
            node.text = language.tr(feat.text());
            node.needs = feat.needs();
            node.done = book.has(feat);
            node.reached = node.done ? node.needs : feat.reached(records);
            join(node, parent);
            known.put(feat.id(), node);
        }
        return placed(page, known.get(tab.root()));
    }

    /** All of a game hang from one that everybody has who played it. */
    private Page made(FeatBook.Game game) {
        String name = game.name.isEmpty() ? language.tr("My game") : game.name;
        Page page = new Page(name, "husbandry");
        Node root = new Node();
        root.item = Goods.of("grass_block");
        root.title = name;
        root.text = language.tr("Play this game");
        root.done = true;
        root.reached = 1;
        Map<String, Node> known = new HashMap<>();
        for (FeatBook.Made made : game.made) {
            Node node = new Node();
            node.item = Goods.of(made.item);
            node.frame = Feat.Frame.of(made.frame);
            node.title = language.tr(made.title);
            node.text = language.tr(made.text);
            node.done = made.earned;
            node.reached = made.earned ? 1 : 0;
            known.put(made.title, node);
        }
        for (FeatBook.Made made : game.made) {
            Node node = known.get(made.title), parent = known.get(made.after);
            // Two that wait for each other would hang from nothing.
            for (Node up = parent; up != null; up = up.parent) if (up == node) parent = null;
            join(node, parent == null ? root : parent);
        }
        return placed(page, root);
    }

    private static void join(Node node, Node parent) {
        node.parent = parent;
        if (parent != null) parent.children.add(node);
    }

    private static Page placed(Page page, Node root) {
        place(page, root, 0, 0);
        for (Node node : page.nodes) {
            page.wide = Math.max(page.wide, node.x() + STEP_X);
            page.high = Math.max(page.high, node.y() + STEP_Y);
        }
        // A small one is in the middle, and a large one begins with its root on the screen.
        page.scrollX = page.wide < INSIDE ? (INSIDE - page.wide) / 2 : 0;
        page.scrollY = page.high < INSIDE_HIGH ? (INSIDE_HIGH - page.high) / 2 : Math.clamp(INSIDE_HIGH / 2 - root.y() - FRAME / 2, INSIDE_HIGH - page.high, 0);
        return page;
    }

    /** Each one is at the middle of those that follow it. Returns the first free row under them. */
    private static float place(Page page, Node node, int column, float row) {
        page.nodes.add(node);
        node.column = column;
        float free = row;
        for (Node child : node.children) free = place(page, child, column + 1, free);
        node.row = node.children.isEmpty() ? row : (node.children.getFirst().row + node.children.getLast().row) / 2;
        return Math.max(free, row + 1);
    }

    private Page shown() {
        return pages.get(page);
    }

    private void move(float x, float y) {
        Page now = shown();
        if (now.wide > INSIDE) now.scrollX = Math.clamp(now.scrollX + x, INSIDE - now.wide, 0);
        if (now.high > INSIDE_HIGH) now.scrollY = Math.clamp(now.scrollY + y, INSIDE_HIGH - now.high, 0);
    }

    void scroll(float steps) {
        byKeys = false;
        move(0, steps * WHEEL);
        if (shown().high <= INSIDE_HIGH) move(steps * WHEEL, 0);
    }

    void pointer(float x, float y) {
        if (dragging) move((x - mouseX) / pixel, (y - mouseY) / pixel);
        if (x != mouseX || y != mouseY) byKeys = false;
        mouseX = x;
        mouseY = y;
    }

    void click(float x, float y) {
        board.click(x, y);
    }

    void released() {
        dragging = false;
    }

    /** The next page, or the one before. */
    void turn(int step) {
        choose(Math.floorMod(page + step, pages.size()));
        board.sounds.accept("click");
    }

    /** The arrows go along the lines and from one line to another, and Tab to the next page. Returns whether there was somewhere to go. */
    boolean key(String key) {
        if (key.equals("key.tab")) {
            turn(1);
            return true;
        }
        int x = key.equals("key.right") ? 1 : key.equals("key.left") ? -1 : 0, y = key.equals("key.down") ? 1 : key.equals("key.up") ? -1 : 0;
        if (x == 0 && y == 0) return false;
        Node from = chosen, best = null;
        if (from == null) best = shown().nodes.getFirst();
        else if (x < 0) best = from.parent;
        // To the nearest of those that follow it, and up and down to the nearest one as far from the root.
        else for (Node node : x > 0 ? from.children : shown().nodes) {
            if (y != 0 && (node.column != from.column || (node.row - from.row) * y <= 0)) continue;
            if (best == null || Math.abs(node.row - from.row) < Math.abs(best.row - from.row)) best = node;
        }
        byKeys = true;
        if (best == null) return false;
        chosen = best;
        // Whole on the screen.
        Page now = shown();
        move(Math.max(0, -now.scrollX - best.x()) - Math.max(0, best.x() + STEP_X + now.scrollX - INSIDE), Math.max(0, -now.scrollY - best.y()) - Math.max(0, best.y() + STEP_Y + now.scrollY - INSIDE_HIGH));
        return true;
    }

    /** The title of the one with its text open, or empty. */
    String chosen() {
        return chosen == null ? "" : chosen.title;
    }

    /** How many each page shows, by its title. */
    Map<String, Integer> pages() {
        Map<String, Integer> all = new java.util.LinkedHashMap<>();
        for (Page each : pages) all.merge(each.title, each.nodes.size(), Integer::sum);
        return all;
    }

    void draw(UiPainter painter, float width, float height, float pixel, float x, float y) {
        this.pixel = pixel;
        board.begin(painter, width, height, pixel, WIDTH, HEIGHT, x, y);
        Page now = shown();
        String tip = null;
        for (int i = 0; i < pages.size(); i++) if (i != page && tab(i)) tip = pages.get(i).title;
        inside(now);
        if (board.has("gui:advancements/window")) board.container("gui:advancements/window", WIDTH, HEIGHT);
        else for (int[] side : new int[][] {{0, 0, WIDTH, TOP}, {0, TOP, LEFT, INSIDE_HIGH}, {LEFT + INSIDE, TOP, LEFT, INSIDE_HIGH}, {0, TOP + INSIDE_HIGH, WIDTH, LEFT}}) board.rect(side[0], side[1], side[2], side[3], GuiColors.WINDOW);
        if (tab(page)) tip = now.title;
        long done = now.nodes.stream().filter(node -> node.done).count();
        String count = done + " / " + now.nodes.size();
        board.text(now.title, 8, 6, 224 - board.wide(count) - 6, 8, GuiColors.LABEL, 0);
        board.text(count, 140, 6, 92, 8, GuiColors.LABEL, 2);
        board.close(235, 2, close);
        if (!byKeys) {
            chosen = null;
            if (board.over(LEFT, TOP, INSIDE, INSIDE_HIGH)) for (Node node : now.nodes) if (board.over(left(now, node) + 3, top(now, node), FRAME, FRAME)) chosen = node;
        }
        if (chosen != null) {
            board.rect(LEFT, TOP, INSIDE, INSIDE_HIGH, SHADE);
            about(now, chosen, width / pixel);
        } else if (tip != null) {
            board.tooltip(tip);
        }
    }

    private static int left(Page page, Node node) {
        return LEFT + (int) Math.floor(page.scrollX) + node.x();
    }

    private static int top(Page page, Node node) {
        return TOP + (int) Math.floor(page.scrollY) + node.y();
    }

    /** One of those over the window, or under it. Returns whether the pointer is on it. */
    private boolean tab(int number) {
        boolean above = number < TABS, selected = number == page;
        int at = number % TABS, x = at * TAB_STEP, y = above ? 4 - TAB_HIGH : HEIGHT - 4;
        String look = "gui:advancements/tab_" + (above ? "above_" : "below_") + (at == 0 ? "left" : at == TABS - 1 ? "right" : "middle") + (selected ? "_selected" : "");
        if (board.has(look)) board.picture(look, x, y, TAB, TAB_HIGH);
        else board.rect(x, y + 2, TAB, TAB_HIGH - 4, selected ? GuiColors.WINDOW : GuiColors.SLOT);
        board.icon(pages.get(number).nodes.getFirst().item, x + 6, y + (above ? 9 : 6));
        return board.hot("Page " + (number + 1), x, above ? y : HEIGHT, TAB, TAB_HIGH - 4, "click", () -> choose(number));
    }

    private void inside(Page now) {
        board.clip(LEFT, TOP, INSIDE, INSIDE_HIGH);
        String background = "gui:advancements/backgrounds/" + now.background;
        float x = Math.floorMod((int) Math.floor(now.scrollX), 16), y = Math.floorMod((int) Math.floor(now.scrollY), 16);
        if (board.has(background)) board.picture(background, LEFT + x - 16, TOP + y - 16, INSIDE + 32, INSIDE_HIGH + 32);
        else board.rect(LEFT, TOP, INSIDE, INSIDE_HIGH, GuiColors.DARK_GRAY);
        // The black edge of all the lines goes under every white one.
        for (int edge = 1; edge >= 0; edge--) for (Node node : now.nodes) if (node.parent != null) line(now, node, edge, edge == 1 ? GuiColors.BLACK : GuiColors.WHITE);
        for (Node node : now.nodes) framed(node, left(now, node), top(now, node));
        board.unclip();
        board.drag("Tree", LEFT, TOP, INSIDE, INSIDE_HIGH, () -> dragging = true);
    }

    /** From the frame before it to this one, with a turn half way. */
    private void line(Page now, Node node, int edge, int color) {
        int from = left(now, node.parent) + 13, turn = left(now, node.parent) + FRAME + 4, to = left(now, node) + 13, start = top(now, node.parent) + 13, end = top(now, node) + 13;
        board.rect(from, start - edge, turn - from + 1 + edge, 1 + 2 * edge, color);
        board.rect(turn - edge, end - edge, to - turn + edge, 1 + 2 * edge, color);
        board.rect(turn - edge, Math.min(start, end) - edge, 1 + 2 * edge, Math.abs(end - start) + 1 + 2 * edge, color);
    }

    private void framed(Node node, int x, int y) {
        String look = node.frame.look() + (node.done ? "obtained" : "unobtained");
        if (board.has(look)) board.picture(look, x + 3, y, FRAME, FRAME);
        else board.rect(x + 3, y, FRAME, FRAME, node.done ? GuiColors.GOLD : GuiColors.WINDOW);
        if (node.item != null) board.icon(node.item, x + 8, y + 5);
    }

    /** Its name on a bar as full as it is far, and under it, or over it where there is no room, what to do. */
    private void about(Page now, Node node, float screen) {
        int x = left(now, node), y = top(now, node);
        List<String> title = board.wrap(node.title, TITLE);
        String progress = node.needs > 1 ? node.reached + " / " + node.needs : "";
        float wide = LEAST;
        for (String line : title) wide = Math.max(wide, board.wide(line));
        wide += 29 + (progress.isEmpty() ? 0 : board.wide(progress) + 8);
        List<String> text = node.text.isEmpty() ? List.of() : board.wrap(node.text, Math.max(wide, 120));
        for (String line : text) wide = Math.max(wide, board.wide(line));
        wide = (float) Math.ceil(wide) + 8;
        float high = 17 + 9 * title.size(), over = y + (FRAME - high) / 2, more = text.isEmpty() ? 0 : 6 + 9 * text.size();
        // To the left when it would leave the screen, but never through the other side.
        float edge = (screen - WIDTH) / 2;
        boolean left = edge + x + wide + 4 > screen && edge + x - wide + FRAME + 6 >= 0;
        float at = left ? x - wide + FRAME + 6 : Math.min(x, screen - edge - wide);
        boolean above = over + high + more > TOP + INSIDE_HIGH + LEFT;
        if (!text.isEmpty()) box("gui:advancements/title_box", at, above ? over - more : over, wide, high + more, GuiColors.POPUP);
        float part = (float) node.reached / node.needs;
        box("gui:advancements/box_" + (node.done ? "obtained" : "unobtained"), at, over, wide, high, node.done ? GuiColors.GOLD : GuiColors.BUTTON);
        if (!node.done && part * wide >= 2) {
            board.clip(at, over, Math.round(part * wide), high);
            box("gui:advancements/box_obtained", at, over, wide, high, GuiColors.GOLD);
            board.unclip();
        }
        framed(node, x, y);
        float from = left ? at + 5 : x + 32, end = left ? x : at + wide - 5;
        for (int i = 0; i < title.size(); i++) board.text(title.get(i), from, over + 9 + 9 * i, end - from, 8, GuiColors.WHITE, 0);
        if (!progress.isEmpty()) board.text(progress, from, over + 9, end - from, 8, GuiColors.WHITE, 2);
        int color = node.frame == Feat.Frame.CHALLENGE ? GuiColors.LIGHT_PURPLE : GuiColors.GREEN;
        for (int i = 0; i < text.size(); i++) board.text(text.get(i), at + 5, (above ? over - more + 5 : over + high) + 9 * i, wide - 7, 8, color, 0);
    }

    private void box(String look, float x, float y, float w, float h, int color) {
        if (board.has(look)) board.picture(look, x, y, w, h);
        else board.rect(x, y, w, h, color);
    }
}
