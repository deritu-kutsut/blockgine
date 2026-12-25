package dev.deritu.crystaldepths;

import dev.deritu.blockgine.core.Language;
import dev.deritu.blockgine.net.EntityState;
import dev.deritu.blockgine.net.GameClient;
import dev.deritu.blockgine.net.GameEvent;
import dev.deritu.blockgine.net.Message;
import dev.deritu.blockgine.net.PlayerSkin;
import dev.deritu.blockgine.render.Camera;
import dev.deritu.blockgine.ui.GuiColors;
import dev.deritu.blockgine.ui.Skin;
import dev.deritu.blockgine.ui.UiPainter;
import dev.deritu.blockgine.ui.UiView;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import java.util.function.Predicate;
import org.joml.Vector3f;

/**
 * What players see of each other: the chat, the list of who is here, their names, where they are and what they mark. The game of a plugin has
 * the chat and the list. What others write is only drawn: nothing in it can be clicked. Places are in pixels of Minecraft until they are drawn.
 */
final class Company {
    /** Lines that are kept, that are seen while nobody writes, and the seconds that they stay and fade, as in Minecraft. */
    private UiView.Rect written;
    private static final int HISTORY = 100, SHOWN = 10;
    private static final float STAYS = 10, FADES = 1;
    private static final int LINE = 9, WIDE = 160;
    /** How far the last line is from the bottom, over what the hero has at hand, and the place that the top of the screen keeps. */
    private static final int BOTTOM = 88, TOP = 34;
    /** Seconds that a mark is seen, and that the button to remove somebody waits for the second click. */
    static final float MARKED = 6, SURE = 3;
    /** What a line for the own team begins with, as in Minecraft. */
    private static final String TEAM = "/tm ";
    private static final int ROW = 22, LIST_TOP = 20, LIST_WIDE = 296;
    /** Pixels around an enemy that are still a click on it. */
    private static final int NEAR = 20;

    private static final class Line {
        final String text;
        final int color;
        final float born;
        /** Cut for a width of the screen. */
        List<String> rows = List.of();
        float width;

        Line(String text, int color, float born) {
            this.text = text;
            this.color = color;
            this.born = born;
        }
    }

    /** {@code entity} is 0 for a place. */
    record Marked(int player, int entity, Vector3f at, float born) {}

    /** A button of the list on screen. */
    private record Hot(float x, float y, float side, int player, boolean removes) {
        boolean has(float px, float py) {
            return px >= x && px < x + side && py >= y && py < y + side;
        }
    }

    private final Language language;
    private final Things things;
    private final Consumer<String> sound;
    private final Deque<Line> lines = new ArrayDeque<>();
    /** The last mark of each player. */
    private final Map<Integer, Marked> marks = new HashMap<>();
    /** The names that this player does not want to read, in small letters. Nobody else knows. */
    private final Set<String> muted = new HashSet<>();
    private final List<Hot> hots = new ArrayList<>();
    /** This end of a match with others, or null. */
    private GameClient client;
    /** Takes a player out of the match, or null for who cannot. */
    private IntConsumer remove;
    /** The own one that was sent through this connection, and those of the others as they are drawn. */
    private Things.Skin sent;
    private final Map<Integer, Things.Skin> skins = new HashMap<>();
    private boolean writing;
    /** The colours of the players. */
    Sight sight = new Sight();
    private int scrolled, sure;
    private float sureSeconds, time;

    /** Those of the match on screen. */
    List<HeroKind> kinds = List.of();
    /** Its teams, or none. */
    List<Sides.Side> sides = List.of();
    /** Whether what is being written is only for the own team. */
    private boolean secret;

    Company(Language language, Things things, Consumer<String> sound) {
        this.language = language;
        this.things = things;
        this.sound = sound;
    }

    /** {@code client} is null when nobody else can come. Whoever comes back to a match keeps what was said. */
    void begin(GameClient client, IntConsumer remove, boolean back) {
        this.client = client;
        this.remove = remove;
        writing = false;
        scrolled = sure = 0;
        marks.clear();
        hots.clear();
        skins.clear();
        sides = List.of();
        sent = null;
        if (!back) lines.clear();
        if (client == null) return;
        client.onTalk(this::heard);
        client.onMark(this::marked);
    }

    void end() {
        begin(null, null, false);
    }

    /** Whether there is a match with others on screen. */
    boolean here() {
        return client != null && client.phase() == GameClient.Phase.PLAYING;
    }

    private String tr(String english, Object... values) {
        return language.tr(english, values);
    }

    private int color(int player) {
        Sides.Side side = side(player);
        return side == null ? sight.player(player) : side.paint(sight);
    }

    /** The team of a player, or null. */
    Sides.Side side(int player) {
        int team = sides.isEmpty() || client == null ? 0 : Sides.team(client.stats(), player);
        return team < 1 || team > sides.size() ? null : sides.get(team - 1);
    }

    /** With the letter of their team, because a colour is not enough for everybody. */
    private String called(Message.Member member) {
        Sides.Side side = side(member.player());
        return side == null ? member.name() : "[" + side.letter() + "] " + member.name();
    }

    private boolean rival(int player) {
        return client != null && side(player) != side(client.player());
    }

    private void add(String text, int color) {
        lines.addFirst(new Line(text, color, time));
        if (lines.size() > HISTORY) lines.removeLast();
        // Whoever reads what was said before goes on in the same place.
        if (scrolled > 0) scrolled = Math.min(scrolled + 1, lines.size() - 1);
    }

    private boolean muted(String name) {
        return muted.contains(name.toLowerCase(Locale.ROOT));
    }

    private void heard(Message.Talk talk) {
        String name = talk.name();
        switch (talk.news()) {
            case SAID -> {
                if (!muted(name) && !talk.text().isEmpty()) add("<" + name + "> " + talk.text(), GuiColors.WHITE);
            }
            case TEAM -> {
                if (!muted(name) && !talk.text().isEmpty()) add("[" + (side(talk.player()) == null ? tr("Team") : side(talk.player()).shown(language)) + "] <" + name + "> " + talk.text(), color(talk.player()));
            }
            case JOINED -> add(tr("{0} joined the match", name), GuiColors.YELLOW);
            case LEFT -> add(tr("{0} left the match", name), GuiColors.YELLOW);
            case LOST -> add(tr("{0} lost the connection", name), GuiColors.YELLOW);
            case BACK -> add(tr("{0} is back", name), GuiColors.YELLOW);
            case REMOVED -> add(tr("The host removed {0} from the match", name), GuiColors.YELLOW);
            case SLOW -> add(tr("You write too fast: the last line was not sent"), GuiColors.RED);
        }
    }

    private void marked(Message.Mark mark) {
        Message.Member who = client.member(mark.player());
        if (who == null || muted(who.name())) return;
        marks.put(mark.player(), new Marked(mark.player(), mark.entity(), new Vector3f(mark.x(), mark.y(), mark.z()), time));
        sound.accept("mark");
    }

    /** What happened in Crystal Depths to one of the heroes. */
    void happened(GameEvent event) {
        if (client == null || !event.name().equals("fallen") && !event.name().equals("raised") && !event.name().equals("respawn")) return;
        Message.Member who = client.member(event.entity()), helper = client.member((int) event.amount());
        if (who == null) return;
        switch (event.name()) {
            case "fallen" -> add(helper == null || sides.isEmpty() ? tr("{0} fell", who.name()) : tr("{0} made {1} fall", called(helper), called(who)), GuiColors.WHITE);
            case "respawn" -> add(tr("{0} came back to life", who.name()), GuiColors.WHITE);
            default -> add(helper == null ? tr("{0} came back to life", who.name()) : tr("{0} raised {1}", helper.name(), who.name()), GuiColors.WHITE);
        }
    }

    /** What this player looks like here, or null for the one that Minecraft gives by the number. With others it is what they see too, and a muted one has none. */
    Things.Skin skin(int player) {
        if (client == null) return things.own();
        if (player == client.player()) return things.shared();
        Message.Member who = client.member(player);
        PlayerSkin got = who == null || muted(who.name()) ? null : client.skin(player);
        if (got == null) return null;
        Things.Skin made = skins.get(player);
        // The same object while it is the same picture, or its model would be made again.
        if (made == null || made.png() != got.png()) skins.put(player, made = new Things.Skin(got.png(), got.slim()));
        return made;
    }

    /** {@code seconds} is 0 while a scene covers everything, so that what was said meanwhile is read afterwards. */
    void update(float seconds) {
        Things.Skin mine = here() ? things.shared() : null;
        if (mine != null && mine != sent) {
            sent = mine;
            client.skin(new PlayerSkin(mine.png(), mine.slim()));
        }
        time += seconds;
        sureSeconds -= seconds;
        if (sureSeconds <= 0) sure = 0;
        if (!marks.isEmpty()) marks.values().removeIf(mark -> time - mark.born > MARKED || mark.entity != 0 && !client.entities().containsKey(mark.entity));
        if (writing && !here()) writing = false;
    }

    // ---- The chat ----

    boolean writing() {
        return writing;
    }

    void write(boolean open) {
        writing = open && here();
        secret = false;
        scrolled = 0;
    }

    /** The same for a line that only the own team gets. Without teams it is for all. */
    void whisper() {
        write(true);
        secret = !sides.isEmpty();
    }

    /** Sends what the player wrote and closes the chat. A line that begins with {@code /tm} is for the own team too, as in Minecraft. */
    void send(String text) {
        boolean team = secret || !sides.isEmpty() && text.stripLeading().startsWith(TEAM);
        if (here()) client.say(text.stripLeading().startsWith(TEAM) && team ? text.stripLeading().substring(TEAM.length()) : text, team);
        write(false);
    }

    void scroll(float amount) {
        scrolled = Math.clamp(scrolled + (int) Math.signum(amount), 0, Math.max(0, lines.size() - 1));
    }

    /** Where the player writes: the lowest line of the screen. */
    UiView.Rect box(float width, float height, float pixel) {
        return writing ? new UiView.Rect(4 * pixel, height - 12 * pixel, width - 8 * pixel, 12 * pixel) : null;
    }

    /** Where the last lines are, or null. */
    UiView.Rect written() {
        return written;
    }

    /** {@code letters} is the pixel of the lines, which may be larger than the others. */
    void drawChat(UiPainter painter, float width, float height, float pixel, float letters) {
        written = null;
        if (client == null) return;
        if (writing) painter.rect(2 * pixel, height - 14 * pixel, width - 4 * pixel, 12 * pixel, 0, GuiColors.CAPTION);
        if (writing && !sides.isEmpty()) {
            Sides.Side mine = side(client.player());
            String whom = secret && mine != null ? tr("Only to your team: {0}", mine.shown(language)) : tr("To all. Begin with {0} to write only to your team", TEAM.strip());
            float across = Math.min(painter.textWidth(whom, 10 * letters, false), width - 8 * pixel);
            painter.rect(2 * pixel, height - 15 * pixel - 10 * letters, across + 4 * pixel, 10 * letters, 0, GuiColors.BLACK);
            painter.text(whom, 4 * pixel, height - 15 * pixel - 9 * letters, across, 8 * letters, 10 * letters, secret && mine != null ? mine.paint(sight) : GuiColors.GRAY, false, 0, 0);
        }
        float wide = Math.min(WIDE, (int) (width / pixel * 0.42f)) * letters, y = height - BOTTOM * pixel;
        int left = writing ? (int) ((y - TOP * pixel) / (LINE * letters)) : SHOWN, skip = scrolled;
        for (Line line : lines) {
            float age = time - line.born;
            if (!writing && age > STAYS) return;
            if (skip-- > 0) continue;
            if (line.width != wide) {
                line.width = wide;
                line.rows = Skin.wrap(painter, line.text, 10 * letters, wide);
            }
            float seen = writing ? 1 : Math.min(1, (STAYS - age) / FADES);
            for (int i = line.rows.size() - 1; i >= 0; i--) {
                if (left-- <= 0) return;
                y -= LINE * letters;
                written = new UiView.Rect(0, y, wide + 8 * letters, height - BOTTOM * pixel - y);
                painter.rect(0, y, wide + 8 * letters, LINE * letters, 0, GuiColors.alpha(GuiColors.BLACK, Math.round(128 * seen)));
                // Minecraft does not draw letters that are almost gone.
                if (seen > 0.03f) painter.text(line.rows.get(i), 4 * letters, y + letters, wide, 8 * letters, 10 * letters, GuiColors.alpha(line.color, Math.round(255 * seen)), false, 0, 0);
            }
        }
    }

    // ---- The list ----

    /** Who is here, with the buttons to mute them and, for the host, to remove them. */
    void drawList(UiPainter painter, String status, float width, float height, float pixel, float mouseX, float mouseY) {
        hots.clear();
        if (!here()) return;
        List<Message.Member> members = client.members();
        int fits = Math.max(1, (int) ((height / pixel - LIST_TOP - BOTTOM) / ROW)), rows = Math.min(members.size(), fits);
        float x = Math.round((width - LIST_WIDE * pixel) / 2), y = LIST_TOP * pixel;
        painter.rect(x, y, LIST_WIDE * pixel, (13 + rows * ROW) * pixel, 0, GuiColors.CAPTION);
        painter.text(tr("Players: {0}", members.size()), x + 3 * pixel, y + 3 * pixel, 94 * pixel, 8 * pixel, 10 * pixel, GuiColors.WHITE, false, 0, 0);
        painter.text(status, x + 100 * pixel, y + 3 * pixel, (LIST_WIDE - 103) * pixel, 8 * pixel, 10 * pixel, GuiColors.GRAY, false, 2, 0);
        y += 13 * pixel;
        String tip = null;
        for (Message.Member member : members.subList(0, rows)) {
            boolean mine = member.player() == client.player();
            painter.rect(x + pixel, y, (LIST_WIDE - 2) * pixel, (ROW - 1) * pixel, 0, GuiColors.alpha(GuiColors.WHITE, 0x20));
            face(painter, things.face(member.player(), skin(member.player())), x + 3 * pixel, y + 2 * pixel, 16 * pixel);
            painter.text(called(member), x + 24 * pixel, y + 6 * pixel, 96 * pixel, 8 * pixel, 10 * pixel, mine && sides.isEmpty() ? GuiColors.WHITE : color(member.player()), false, 0, 0);
            EntityState hero = client.entities().get(member.player());
            HeroKind kind = kind(hero);
            if (kind != null) painter.image("item:" + HeroScreens.picture(kind), x + 122 * pixel, y + 3 * pixel, 16 * pixel, 16 * pixel, GuiColors.WHITE);
            if (hero != null) {
                Skin.draw(painter, "gui:hud/heart/full", x + 140 * pixel, y + 6 * pixel, 9 * pixel, 9 * pixel);
                painter.text((int) Math.ceil(hero.health() * 100) + "%", x + 151 * pixel, y + 6 * pixel, 28 * pixel, 8 * pixel, 10 * pixel, hero.health() > 0 ? GuiColors.WHITE : sight.danger(), false, 0, 0);
            }
            Skin.draw(painter, "gui:icon/ping_" + bars(member.ping()), x + 182 * pixel, y + 6 * pixel, 10 * pixel, 8 * pixel);
            painter.text(member.ping() < 0 ? tr("Away") : member.host() ? tr("Host") : tr("{0} ms", member.ping()), x + 195 * pixel, y + 6 * pixel, 52 * pixel, 8 * pixel, 10 * pixel, GuiColors.GRAY, false, 0, 0);
            if (!mine) {
                String said = button(painter, member, false, x + 249 * pixel, y, pixel, mouseX, mouseY);
                if (said != null) tip = said;
                if (remove != null && !member.host()) said = button(painter, member, true, x + 271 * pixel, y, pixel, mouseX, mouseY);
                if (said != null) tip = said;
            }
            y += ROW * pixel;
        }
        if (tip != null) Skin.tooltip(painter, List.of(new Skin.Line(tip, GuiColors.WHITE)), mouseX, mouseY, width, height, pixel);
    }

    /** Nothing while all of them are the first one, as in the games that have no kinds. */
    private HeroKind kind(EntityState hero) {
        Look look = hero == null ? null : Look.of(hero.type());
        if (look == null || look.kind() >= kinds.size() || client.stats().containsKey("choosing" + hero.id())) return null;
        for (Message.Member member : client.members()) {
            EntityState other = client.entities().get(member.player());
            Look theirs = other == null ? null : Look.of(other.type());
            if (theirs != null && theirs.kind() > 0) return kinds.get(look.kind());
        }
        return null;
    }

    /** Returns what it does when the pointer is on it. */
    private String button(UiPainter painter, Message.Member member, boolean removes, float x, float y, float pixel, float mouseX, float mouseY) {
        Hot hot = new Hot(x, y + pixel / 2, 20 * pixel, member.player(), removes);
        hots.add(hot);
        boolean over = hot.has(mouseX, mouseY), quiet = muted(member.name());
        String look = "gui:social_interactions/" + (quiet ? "unmute" : "mute") + "_button" + (over ? "_highlighted" : "");
        if (removes) {
            Skin.button(painter, x, y, 20 * pixel, 20 * pixel, pixel, true, over || sure == member.player());
            Skin.draw(painter, "gui:player_list/remove_player", x + 6 * pixel, y + 6 * pixel, 8 * pixel, 7 * pixel);
        } else if (!Skin.draw(painter, look, x, y, 20 * pixel, 20 * pixel)) {
            Skin.button(painter, x, y, 20 * pixel, 20 * pixel, pixel, true, over);
        }
        if (!over) return null;
        if (!removes) return quiet ? tr("Read {0} again", member.name()) : tr("Mute {0}: only you stop seeing what they write and mark", member.name());
        return sure == member.player() ? tr("Click again to remove {0}", member.name()) : tr("Remove {0}: they cannot come back to this match", member.name());
    }

    /** Returns true when the click was for the list. */
    boolean click(float x, float y) {
        Hot hot = hots.stream().filter(one -> one.has(x, y)).findFirst().orElse(null);
        Message.Member member = hot == null || client == null ? null : client.member(hot.player);
        if (member == null) return false;
        sound.accept("click");
        if (!hot.removes) {
            String name = member.name().toLowerCase(Locale.ROOT);
            if (!muted.remove(name)) {
                muted.add(name);
                marks.remove(member.player());
            }
        } else if (remove != null && sure == member.player()) {
            sure = 0;
            remove.accept(member.player());
        } else {
            sure = member.player();
            sureSeconds = SURE;
        }
        return true;
    }

    /** The buttons of the list, for who has no mouse. */
    void spots(List<Focus.Spot> found) {
        for (Hot hot : hots) found.add(new Focus.Spot("player " + hot.player + " " + hot.removes, hot.x, hot.y, hot.side, hot.side, null, null, null, false));
    }

    /** The middle of a button of the list on screen, for tests, or null. */
    float[] button(int player, boolean removes) {
        return hots.stream().filter(hot -> hot.player == player && hot.removes == removes).findFirst().map(hot -> new float[] {hot.x + hot.side / 2, hot.y + hot.side / 2}).orElse(null);
    }

    /** The bars that Minecraft shows for so many milliseconds. */
    private static String bars(int ping) {
        return ping < 0 ? "unknown" : ping < 150 ? "5" : ping < 300 ? "4" : ping < 600 ? "3" : ping < 1000 ? "2" : "1";
    }

    /** The head of a skin from the front, with its hat. */
    static void face(UiPainter painter, Things.Face face, float x, float y, float side) {
        if (face == null) return;
        List<UiPainter.Triangle> all = new ArrayList<>(4);
        for (int u : face.hat() ? new int[] {8, 40} : new int[] {8}) {
            float left = u / 64f, right = (u + 8) / 64f, top = 8f / face.height(), bottom = 16f / face.height();
            all.add(new UiPainter.Triangle(face.skin(), new float[] {x, y, left, top, x, y + side, left, bottom, x + side, y + side, right, bottom}, GuiColors.WHITE));
            all.add(new UiPainter.Triangle(face.skin(), new float[] {x, y, left, top, x + side, y + side, right, bottom, x + side, y, right, top}, GuiColors.WHITE));
        }
        painter.model(all, x, y, side, side);
    }

    // ---- In the world ----

    /** Shows the others what is under the pointer: an enemy, or the floor where the hero is. */
    void mark(Angle angle, Camera camera, float mouseX, float mouseY, float width, float height, float pixel, Predicate<EntityState> enemy) {
        EntityState me = here() ? client.entities().get(client.player()) : null;
        if (me == null) return;
        EntityState chosen = null;
        float best = NEAR * pixel;
        for (EntityState e : client.entities().values()) {
            if (!enemy.test(e)) continue;
            Vector3f at = camera.project(new Vector3f(e.x(), e.y() + 1, e.z()), width, height);
            float away = at == null ? best : (float) Math.hypot(at.x - mouseX, at.y - mouseY);
            if (away >= best) continue;
            best = away;
            chosen = e;
        }
        Vector3f floor = chosen != null ? new Vector3f(chosen.x(), chosen.y(), chosen.z()) : angle.place(camera, mouseX, mouseY, width, height, me, 0);
        if (floor != null) client.mark(chosen == null ? 0 : chosen.id(), floor.x, floor.y, floor.z);
    }

    /** Where a mark is now, because an enemy walks. */
    private Vector3f place(Marked mark) {
        EntityState e = mark.entity == 0 ? null : client.entities().get(mark.entity);
        return e == null ? mark.at : new Vector3f(e.x(), e.y(), e.z());
    }

    /** What each mark on the map shows: its colour and its place. */
    void marks(MiniMap.Dots dots) {
        for (Marked mark : marks.values()) {
            Vector3f at = place(mark);
            // It beats, so it is not taken for a player.
            if ((int) ((time - mark.born) * 4) % 2 == 0) dots.dot(at.x, at.z, color(mark.player));
        }
    }

    /** The names over the companions, the arrows towards those that are not seen, and the marks. */
    void drawWorld(UiPainter painter, Arrows arrows, Camera camera, float width, float height, float pixel) {
        if (!here()) return;
        EntityState me = client.entities().get(client.player());
        if (me == null) return;
        for (Message.Member member : client.members()) {
            EntityState hero = member.player() == client.player() ? null : client.entities().get(member.player());
            if (hero == null) continue;
            boolean down = hero.health() <= 0;
            int color = down ? sight.danger() : color(member.player());
            Vector3f at = camera.project(new Vector3f(hero.x(), hero.y() + (down ? 1.2f : 2.7f), hero.z()), width, height);
            String name = called(member);
            if (!seen(at, width, height)) {
                // Where a rival is has to be found out.
                if (!rival(member.player())) arrows.to(camera, language, me, hero.x(), hero.y(), hero.z(), color, name);
                continue;
            }
            float w = painter.textWidth(name, 10 * pixel, false), x = Math.round(at.x - w / 2), y = Math.round(at.y) - 12 * pixel;
            painter.rect(x - pixel, y - pixel, w + 2 * pixel, 10 * pixel, 0, GuiColors.alpha(GuiColors.BLACK, 0x40));
            painter.text(name, x, y, w, 8 * pixel, 10 * pixel, member.ping() < 0 ? GuiColors.GRAY : color, false, 0, 0);
            float raised = client.stats().getOrDefault("raise" + member.player(), 0f);
            if (raised > 0) progress(painter, at.x, Math.round(at.y), pixel, raised);
        }
        for (Marked mark : marks.values()) draw(painter, arrows, camera, me, mark, width, height, pixel);
    }

    /** How much of raising somebody is done. */
    static void progress(UiPainter painter, float middle, float y, float pixel, float done) {
        float x = Math.round(middle - 20 * pixel);
        painter.rect(x, y, 40 * pixel, 4 * pixel, 0, GuiColors.BLACK);
        painter.rect(x + pixel, y + pixel, Math.round(38 * Math.clamp(done, 0, 1)) * pixel, 2 * pixel, 0, GuiColors.YELLOW);
    }

    static boolean seen(Vector3f at, float width, float height) {
        return at != null && at.x >= 0 && at.x <= width && at.y >= 0 && at.y <= height;
    }

    private void draw(UiPainter painter, Arrows arrows, Camera camera, EntityState me, Marked mark, float width, float height, float pixel) {
        Message.Member who = client.member(mark.player);
        Vector3f at = place(mark), screen = camera.project(new Vector3f(at).add(0, mark.entity == 0 ? 0.6f : 2.4f, 0), width, height);
        float age = time - mark.born;
        int color = GuiColors.alpha(color(mark.player), Math.round(255 * Math.clamp((MARKED - age) / FADES, 0, 1)));
        String name = who == null ? "" : who.name();
        if (!seen(screen, width, height)) {
            arrows.to(camera, language, me, at.x, at.y, at.z, color, name);
            return;
        }
        // A ring on the floor that opens at once and then stays.
        List<UiPainter.Line> ring = new ArrayList<>();
        float radius = 0.7f + Math.max(0, 0.4f - age) * 4;
        Vector3f before = null;
        for (int i = 0; i <= 16; i++) {
            float turn = (float) Math.PI * i / 8;
            Vector3f point = camera.project(new Vector3f(at).add((float) Math.sin(turn) * radius, 0.05f, (float) Math.cos(turn) * radius), width, height);
            if (point != null && before != null) ring.add(new UiPainter.Line(before.x, before.y, point.x, point.y, 2 * pixel, color));
            before = point;
        }
        painter.lines(ring, 0, 0, width, height);
        arrows.over(screen.x, screen.y - (3 + (float) Math.abs(Math.sin(age * 4)) * 4) * pixel, color, name);
    }

    /** The lines of the chat, the last one first, for tests. */
    List<String> said() {
        return lines.stream().map(line -> line.text).toList();
    }

    Map<Integer, Marked> shownMarks() {
        return marks;
    }
}
