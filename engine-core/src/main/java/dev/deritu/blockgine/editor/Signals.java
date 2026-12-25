package dev.deritu.blockgine.editor;

import dev.deritu.blockgine.logic.LevelLogic;
import dev.deritu.blockgine.logic.Script;
import dev.deritu.blockgine.logic.SignalUser;
import dev.deritu.blockgine.logic.Talker;
import dev.deritu.blockgine.logic.Tasks;
import dev.deritu.blockgine.scene.Blueprint;
import dev.deritu.blockgine.scene.Blueprints;
import dev.deritu.blockgine.scene.Component;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Part;
import dev.deritu.blockgine.scene.Parts;
import dev.deritu.blockgine.scene.Placed;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.ui.GuiColors;
import dev.deritu.blockgine.ui.Skin;
import dev.deritu.blockgine.ui.UiPainter;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import org.joml.Vector3f;

/** What the editor shows of the signals: who sends each one, who hears it, and how it gets another name. */
final class Signals {
    /** What a field does with the signals that it says. */
    enum Way { SENDS, HEARS }

    /** An object, or something outside of the level when that is null. */
    record Who(Entity entity, String outside) {}

    static final String RENAME = "rename signal ";
    /** Letters of a name, signals of an object and objects under each one, objects in the list of all, lines in the scene and names on them. */
    private static final String LEVELS = "The levels that use it";
    private static final int MAX_NAME = 60, MAX_SIGNALS = 6, MAX_WHO = 4, MAX_LISTED = 200, MAX_LINES = 80, MAX_LABELS = 24;
    private static final float TEXT = 30, ROW = 36, GAP = 6;
    private static final String PROBE = "a signal to find out what a field does";

    private final EditorView view;
    private final EditorHost host;
    /** From what this was made. The lists of the host change by themselves. */
    private SceneEditor of;
    private int revision = -1, stamp, stamped;
    private Page page;
    private Map<String, List<Who>> senders = new TreeMap<>(), hearers = new TreeMap<>();
    private final Map<Way, List<String>> choices = new HashMap<>();
    private String choicesOf;
    /** What {@link #like} and the list of all of them found for the scene as it is, because both are asked in every frame. */
    private final Map<String, java.util.Optional<String>> likes = new HashMap<>();
    private List<String> listed, unused;
    /** What each field of each component does, found by trying it once. Those that say no signal have an empty one. */
    private final Map<String, java.util.Optional<Way>> ways = new HashMap<>();
    private float scroll;
    /** The signal of the list whose objects are seen. */
    private String open = "";
    /** Whether the list still has to go to it. */
    private boolean look;

    Signals(EditorView view, EditorHost host) {
        this.view = view;
        this.host = host;
    }

    // ---- Who sends and who hears ----

    /** The host may know others now. */
    void again() {
        stamp++;
    }

    private void look() {
        SceneEditor editor = view.editor();
        String own = mine();
        if (!java.util.Objects.equals(own, choicesOf)) {
            choices.clear();
            likes.clear();
        }
        choicesOf = own;
        // To move something changes no signal, and it does so in every frame.
        if (of == editor && page == view.page() && stamped == stamp && (revision == editor.revision() || view.dragging())) return;
        of = editor;
        page = view.page();
        stamped = stamp;
        revision = editor.revision();
        senders = new TreeMap<>();
        hearers = new TreeMap<>();
        choices.clear();
        likes.clear();
        listed = null;
        add(editor.scene());
        Scene level = view.levelScene();
        if (level != editor.scene()) add(level);
        String here = view.document();
        Set<String> shared = shared(level);
        // Whoever uses the blueprint may send or hear them.
        if (view.blueprint() != null) for (String name : shared) {
            put(senders, name, new Who(null, LEVELS));
            put(hearers, name, new Who(null, LEVELS));
        }
        for (EditorHost.Outside other : host.outside(level)) {
            // What a blueprint does not share is not what the others call so.
            if (view.blueprint() != null && !other.who().equals(EditorHost.GAME) && !shared.contains(other.signal())) continue;
            if (!other.who().equals(here)) put(other.sends() ? senders : hearers, other.signal().toLowerCase(Locale.ROOT), new Who(null, other.who()));
        }
    }

    private static Set<String> shared(Scene scene) {
        Set<String> shared = new HashSet<>();
        for (Blueprint about : scene.all(Blueprint.class)) shared.addAll(SignalUser.names(about.shared));
        return shared;
    }

    private void add(Scene scene) {
        for (Entity entity : scene.entities()) {
            for (String name : SignalUser.sentBy(entity)) put(senders, name, new Who(entity, null));
            for (String name : SignalUser.heardBy(entity)) put(hearers, name, new Who(entity, null));
        }
    }

    private static void put(Map<String, List<Who>> all, String name, Who who) {
        List<Who> list = all.computeIfAbsent(name, key -> new ArrayList<>());
        if (!list.contains(who)) list.add(who);
    }

    private List<Who> others(String name, Way way) {
        return (way == Way.HEARS ? senders : hearers).getOrDefault(name, List.of());
    }

    private Set<String> names() {
        look();
        Set<String> names = new TreeSet<>(senders.keySet());
        names.addAll(hearers.keySet());
        return names;
    }

    /** What the private signals of the placed blueprint that is selected, or that this is a part of, end with, or null. */
    private String mine() {
        Entity entity = view.editor().selected();
        Entity owner = entity == null ? null : entity.get(Part.class) instanceof Part part && part.owner() != null ? part.owner() : entity;
        return owner == null || owner.get(Placed.class) == null ? null : " @" + owner.id();
    }

    /** What a field may say, first those that somebody answers to, and last those that are private to some other placed blueprint. */
    List<String> choices(Way way) {
        look();
        return choices.computeIfAbsent(way, asked -> {
            String own = mine();
            List<String> all = new ArrayList<>(names());
            all.removeIf(name -> name.equals(LevelLogic.START) && asked == Way.SENDS);
            all.sort(java.util.Comparator.<String, Boolean>comparing(name -> Blueprints.isPrivate(of.scene(), name) && (own == null || !name.endsWith(own))).thenComparing(name -> others(name, asked).isEmpty()));
            return List.copyOf(all);
        });
    }

    /** Without the number of the one that it is private to, for whoever is in it. The others need it. */
    String shown(String name) {
        String own = mine();
        return own != null && name.endsWith(own) && Blueprints.isPrivate(view.editor().scene(), name) ? name.substring(0, name.lastIndexOf(" @")) : name;
    }

    String label(Who who) {
        return who.entity == null ? view.tr(who.outside) : host.called(who.entity) + "  #" + who.entity.id();
    }

    /** Who answers to one of the {@link #choices}, for the list where it is chosen. */
    String answers(String name, Way way) {
        look();
        List<Who> all = others(name, way);
        if (all.isEmpty()) return view.tr(way == Way.HEARS ? "Nobody sends it" : "Nobody waits for it");
        return label(all.getFirst()) + (all.size() > 1 ? "  +" + (all.size() - 1) : "");
    }

    boolean lonely(String name, Way way) {
        look();
        return others(name, way).isEmpty();
    }

    boolean known(String name) {
        look();
        return senders.containsKey(name) || hearers.containsKey(name);
    }

    /** What to say of the signals of a field that nobody had before, or null. */
    String notice(String before, String now, Way way) {
        List<String> old = SignalUser.names(before);
        for (String name : SignalUser.names(now)) {
            if (old.contains(name) || !lonely(name, way)) continue;
            String like = like(name, way);
            String said = view.tr(way == Way.HEARS ? "Nobody sends {0} yet" : "Nobody waits for {0} yet", shown(name));
            return like == null ? said : said + ".  " + view.tr("Did you mean {0}?", like);
        }
        return null;
    }

    /** The signal that somebody who made a mistake with a key or two probably meant, or null. */
    private String like(String name, Way way) {
        look();
        return likes.computeIfAbsent(way + " " + name, key -> java.util.Optional.ofNullable(SignalUser.like(name, choices(way).stream().filter(other -> !others(other, way).isEmpty()).toList()))).orElse(null);
    }

    /** What is in a field after choosing: in the place of what is there, or of the last name that was being written. With {@code more} it comes or goes among the others. */
    static String put(String before, String typing, String choice, boolean more) {
        if (!typing.equals(before)) {
            int comma = typing.lastIndexOf(',');
            return comma < 0 ? choice : typing.substring(0, comma).strip() + ", " + choice;
        }
        if (!more) return choice;
        List<String> all = new ArrayList<>(SignalUser.names(before));
        if (!all.remove(choice)) all.add(choice);
        return String.join(", ", all);
    }

    /** Whether a field of a component says signals, and what for, or null. It is tried with a copy, so that those of any plugin are found too. */
    Way way(Component component, Object part, Field field) {
        if (!(component instanceof SignalUser) || field.getType() != String.class) return null;
        return ways.computeIfAbsent(component.getClass().getName() + "/" + (part == null ? "" : part.getClass().getName()) + "/" + field.getName(), key -> java.util.Optional.ofNullable(find(component, part, field))).orElse(null);
    }

    private Way find(Component component, Object part, Field field) {
        try {
            Component copy = host.serializer().copy(component);
            Object target = part == null ? copy : same(component, copy, part);
            if (target == null) return null;
            field.set(target, PROBE);
            SignalUser user = (SignalUser) copy;
            return SignalUser.sent(user).contains(PROBE) ? Way.SENDS : SignalUser.heard(user).contains(PROBE) ? Way.HEARS : null;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    private static Object same(Component component, Component copy, Object part) throws IllegalAccessException {
        for (Field field : component.getClass().getFields()) {
            if (field.getAnnotation(Parts.class) == null || !(field.get(component) instanceof List<?> all) || !(field.get(copy) instanceof List<?> others)) continue;
            for (int i = 0; i < all.size(); i++) if (all.get(i) == part) return others.get(i);
        }
        return null;
    }

    // ---- In the panels ----

    private float row() {
        return ROW * view.unit();
    }

    private void text(UiPainter painter, String text, float x, float y, float w, int color) {
        painter.text(text, x, y, w, row(), TEXT * view.unit(), color, false, 0, 1);
    }

    /** At the top of an object: each of its signals with who is at the other end. */
    float links(UiPainter painter, Entity entity, float x, float y, float w, float start, float limit) {
        look();
        float before = y;
        int left = MAX_SIGNALS;
        for (Way way : new Way[] {Way.HEARS, Way.SENDS}) for (String name : new LinkedHashSet<>(way == Way.HEARS ? SignalUser.heardBy(entity) : SignalUser.sentBy(entity))) {
            // What only talks to itself is already said where it sends it.
            if (way == Way.HEARS && others(name, way).stream().allMatch(who -> who.entity == entity) && !lonely(name, way)) continue;
            if (left-- == 0) return more(painter, name, null, x, y, w, start, limit) + GAP * view.unit();
            if (left < 0) return y;
            y = head(painter, "Signal " + name, view.tr(way == Way.HEARS ? "Waits for {0}" : "Sends {0}", shown(name)), way == Way.HEARS ? GuiColors.LIGHT_PURPLE : GuiColors.AQUA, false, () -> show(name), x, y, w, start, limit);
            y = who(painter, entity, name, way, x, y, w, start, limit);
        }
        return y > before ? y + GAP * view.unit() : y;
    }

    /** What does not have room here is in the list of all of them. */
    private float more(UiPainter painter, String name, String shown, float x, float y, float w, float start, float limit) {
        if (EditorView.inside(y, row(), start, limit)) view.line(painter, "More of " + name, shown == null ? view.tr("Signals") + "..." : shown, x, y, w, row(), 0, false, () -> show(name));
        return y + row();
    }

    /** Opens it in the list of all of them. */
    private void show(String name) {
        open = name;
        look = true;
        view.showSignals();
    }

    /** The name of a signal, which is a line that does something. */
    private float head(UiPainter painter, String label, String shown, int color, boolean chosen, Runnable action, float x, float y, float w, float start, float limit) {
        float row = row();
        if (EditorView.inside(y, row, start, limit)) view.line(painter, label, shown, x, y, w, row, 0, chosen, color, action);
        return y + row;
    }

    /** The one that is open in the list can get another name. */
    private float rename(UiPainter painter, String name, float x, float y, float w, float start, float limit) {
        float row = row();
        if (fixed(name) || !view.inLevel() && view.blueprint() == null) return y;
        if (EditorView.inside(y, row, start, limit)) {
            if (view.writes(RENAME + name)) view.writing(painter, renaming(name), x, y, w, row);
            else view.button(painter, "Rename " + name, view.tr("Rename"), x, y, w, row, false, () -> view.write(renaming(name)));
        }
        return y + row + GAP * view.unit();
    }

    private EditorView.Property renaming(String name) {
        return new EditorView.Property(RENAME + name, "New name", () -> name, text -> true, 0);
    }

    /** Whoever is at the other end of a signal, one under the other. A click goes there. {@code mine} is null in the list of all of them. */
    private float who(UiPainter painter, Entity mine, String name, Way way, float x, float y, float w, float start, float limit) {
        float row = row(), in = 18 * view.unit();
        List<Who> all = others(name, way);
        x += in;
        w -= in;
        if (all.isEmpty()) {
            if (EditorView.inside(y, row, start, limit)) text(painter, view.tr(way == Way.HEARS ? "Nobody sends it" : "Nobody waits for it"), x, y, w, GuiColors.YELLOW);
            y += row;
            String like = mine == null ? null : like(name, way);
            if (like == null) return y;
            if (EditorView.inside(y, row, start, limit)) view.button(painter, "Did you mean " + like, view.tr("Did you mean {0}?", like), x, y, w, row, false, () -> view.editor().change(() -> {
                for (Component component : mine.components()) if (component instanceof SignalUser user) SignalUser.rename(user, Map.of(name, like));
            }));
            return y + row;
        }
        String arrow = way == Way.HEARS ? "< " : "> ";
        int most = mine == null ? MAX_LISTED : MAX_WHO;
        for (Who other : all.subList(0, Math.min(most, all.size()))) {
            if (EditorView.inside(y, row, start, limit)) {
                if (other.entity != null && other.entity == mine) text(painter, arrow + view.tr("This object"), x + 6 * view.unit(), y, w, GuiColors.GRAY);
                else if (other.entity == null && !view.opens(other.outside)) text(painter, arrow + label(other), x + 6 * view.unit(), y, w, GuiColors.GRAY);
                else view.line(painter, arrow + (other.entity == null ? other.outside : other.entity.name + "  #" + other.entity.id()), arrow + label(other), x, y, w, row, 0, false, () -> go(other));
            }
            y += row;
        }
        if (all.size() <= most) return y;
        String rest = view.tr("and {0} more", all.size() - most);
        if (mine != null) return more(painter, name, rest, x, y, w, start, limit);
        if (EditorView.inside(y, row, start, limit)) text(painter, rest, x + 6 * view.unit(), y, w, GuiColors.GRAY);
        return y + row;
    }

    private void go(Who who) {
        if (who.entity == null) view.openOutside(who.outside);
        else view.goTo(who.entity.id());
    }

    void scroll(float amount) {
        scroll -= amount;
    }

    /** Every signal of the scene. The ones without somebody at an end are yellow, and the one that was pressed shows both ends. */
    void list(UiPainter painter, float x, float y, float w, float limit) {
        float row = row(), unit = view.unit();
        look();
        if (listed == null) {
            Set<String> names = names();
            Scene scene = view.editor().scene();
            // They would be the same ones over and over, and nobody else uses them.
            if (scene.scoped()) names.removeIf(name -> Blueprints.isPrivate(scene, name));
            unused = names.stream().filter(name -> host(name) && !hearers.containsKey(name)).toList();
            names.removeAll(new HashSet<>(unused));
            listed = List.copyOf(names);
        }
        List<String> names = listed;
        view.heading(painter, view.tr("Signals"), x, y, w);
        y += row + 3 * unit;
        float start = y;
        y -= scroll;
        if (names.isEmpty()) y = note(painter, view.tr("None yet. Add a button and a gate"), GuiColors.GRAY, x, y, w, start, limit);
        for (String name : names) {
            boolean sent = senders.containsKey(name), heard = hearers.containsKey(name);
            y = head(painter, name, name, sent && heard ? GuiColors.WHITE : GuiColors.YELLOW, name.equals(open), () -> open = name.equals(open) ? "" : name, x, y, w, start, limit);
            if (!name.equals(open)) {
                if (sent && heard) continue;
                if (EditorView.inside(y, row, start, limit)) text(painter, view.tr(sent ? "Nobody waits for it" : "Nobody sends it"), x + 24 * unit, y, w - 24 * unit, GuiColors.GRAY);
                y += row;
                continue;
            }
            if (look) scroll = y - 2 * row + scroll - start;
            look = false;
            y = rename(painter, name, x + 18 * unit, y, w - 18 * unit, start, limit);
            y = who(painter, null, name, Way.HEARS, x, y, w, start, limit);
            y = who(painter, null, name, Way.SENDS, x, y, w, start, limit) + GAP * unit;
        }
        if (!unused.isEmpty()) {
            y = note(painter, view.tr("Sent by the game:"), GuiColors.GRAY, x, y + row / 2, w, start, limit);
            for (String name : unused) y = note(painter, name, GuiColors.GRAY, x + 6 * unit, y, w, start, limit);
        }
        float whole = y + scroll - start, seen = limit - start;
        scroll = Math.clamp(scroll, 0, Math.max(0, whole - seen));
        if (whole > seen) Skin.scroller(painter, x + w + 3 * unit, start, 6 * unit, seen, scroll / whole, seen / whole);
    }

    /** Whether only somebody outside of the level sends it. */
    private boolean host(String name) {
        return senders.getOrDefault(name, List.of()).stream().allMatch(who -> who.entity == null) && senders.containsKey(name);
    }

    private float note(UiPainter painter, String text, int color, float x, float y, float w, float start, float limit) {
        for (String part : Skin.wrap(painter, text, TEXT * view.unit(), w)) {
            if (EditorView.inside(y, row(), start, limit)) text(painter, part, x, y, w, color);
            y += row();
        }
        return y;
    }

    // ---- In the scene ----

    private record Mark(String text, float x, float y, int color) {}

    private final List<Mark> marks = new ArrayList<>();

    /** Lines from who sends to who hears what is selected, for {@link EditorView#flush}. Nothing is looked for without a selection. */
    void lines(Entity entity) {
        marks.clear();
        look();
        Map<Entity, Set<String>> to = new LinkedHashMap<>(), from = new LinkedHashMap<>();
        Set<String> lost = new LinkedHashSet<>();
        ends(entity, SignalUser.sentBy(entity), Way.SENDS, to, lost);
        ends(entity, SignalUser.heardBy(entity), Way.HEARS, from, lost);
        int[] left = {MAX_LINES};
        to.forEach((other, names) -> join(entity, other, names, from.containsKey(other) ? 0.35f : 0.5f, GuiColors.AQUA, left));
        from.forEach((other, names) -> join(other, entity, names, 0.5f, GuiColors.LIGHT_PURPLE, left));
        Vector3f at = lost.isEmpty() ? null : view.seen(SceneEditor.position(entity));
        float line = TEXT * view.unit(), y = at == null ? 0 : at.y + 2 * line;
        for (String name : lost) {
            if (at != null) marks.add(new Mark(name, at.x, y, GuiColors.YELLOW));
            y += line;
        }
    }

    private void ends(Entity entity, List<String> names, Way way, Map<Entity, Set<String>> all, Set<String> lost) {
        for (String name : names) {
            List<Who> others = others(name, way);
            if (others.isEmpty()) lost.add(shown(name) + "  " + view.tr(way == Way.HEARS ? "(nobody sends it)" : "(nobody waits for it)"));
            String shown = shown(name);
            for (Who who : others) {
                if (who.entity == null || who.entity == entity || who.entity.scene() != entity.scene()) continue;
                Set<String> known = all.get(who.entity);
                // It is asked in every frame, and more lines than these are not drawn.
                if (known == null && all.size() >= MAX_LINES) continue;
                if (known == null) all.put(who.entity, known = new TreeSet<>());
                known.add(shown);
            }
        }
    }

    private void join(Entity from, Entity to, Set<String> names, float where, int color, int[] left) {
        if (left[0]-- <= 0) return;
        Vector3f a = view.seen(SceneEditor.position(from).add(0, 0.5f, 0)), b = view.seen(SceneEditor.position(to).add(0, 0.5f, 0));
        if (a == null || b == null) return;
        view.arrow(a, b, color);
        if (marks.size() < MAX_LABELS) marks.add(new Mark(String.join(", ", names), a.x + (b.x - a.x) * where, a.y + (b.y - a.y) * where, color));
    }

    /** The names on those lines. One that would cover another is left out: the panel has them all. */
    void marks(UiPainter painter) {
        float size = TEXT * view.unit(), pad = 6 * view.unit();
        List<float[]> taken = new ArrayList<>();
        for (Mark mark : marks) {
            float w = painter.textWidth(mark.text, size, false) + 2 * pad, x = mark.x - w / 2, y = mark.y - size / 2;
            if (!view.over(x, y) || !view.over(x + w, y + size) || taken.stream().anyMatch(each -> x < each[0] + each[2] && each[0] < x + w && y < each[1] + size && each[1] < y + size)) continue;
            taken.add(new float[] {x, y, w});
            painter.rect(x, y, w, size, 0, GuiColors.SHADE);
            painter.text(mark.text, x + pad, y, w - 2 * pad, size, size, mark.color, false, 1, 1);
        }
        marks.clear();
    }

    // ---- Other names ----

    /** The names that nobody can change here: those of the game itself, and what is private to a placed blueprint, which has them in its file. */
    private boolean fixed(String name) {
        return of.blueprints().ofGame(name) || senders.getOrDefault(name, List.of()).stream().anyMatch(who -> EditorHost.GAME.equals(who.outside)) || Blueprints.isPrivate(of.scene(), name);
    }

    /** What the other files said, for the name that was asked for. */
    private record Asked(SceneEditor editor, String from, String to, CompletableFuture<Found> found) {}

    /** {@code wrong} is why it cannot be, already in the language of the player, or null. {@code files} is how many others use it, and {@code damaged} those that may do and nobody can change. */
    private record Found(String wrong, int files, List<String> damaged) {
        Found(String wrong) {
            this(wrong, 0, List.of());
        }
    }

    private Asked asked;

    /** Gives another name to a signal wherever it is: here, and in the other files when one of them has it too. */
    void rename(String from, String wanted) {
        look();
        String to = wanted.strip(), key = to.toLowerCase(Locale.ROOT);
        if (asked != null || to.isEmpty() || key.equals(from) || fixed(from) || !known(from)) return;
        String wrong = wrong(from, key);
        if (wrong != null) {
            view.message(wrong);
            return;
        }
        Scene scene = view.editor().scene();
        Set<String> shared = shared(scene);
        boolean everywhere = shared.contains(from) || others(from).stream().anyMatch(who -> who.entity == null) || !view.inLevel()
                || scene.all(Placed.class).stream().anyMatch(placed -> of.blueprints().shared(placed.blueprint).contains(from));
        if (!everywhere || view.blueprint() != null && !shared.contains(from)) {
            of.rename(from, to, false);
            view.message(view.tr("The signal {0} is now {1}", shown(from), to) + unsure(scene));
            return;
        }
        if (!view.inLevel()) {
            view.message(view.tr("Other files of the game use {0} too. Change its name in a level that has it", from));
            return;
        }
        String level = host.level();
        asked = new Asked(of, from, to, CompletableFuture.supplyAsync(() -> find(level, from, key), host.worker()));
        view.message(view.tr("Looking for {0} in the other files...", from));
    }

    private List<Who> others(String name) {
        List<Who> all = new ArrayList<>(others(name, Way.HEARS));
        all.addAll(others(name, Way.SENDS));
        return all;
    }

    /** Why it cannot have that name, as far as this scene knows. */
    private String wrong(String from, String to) {
        if (to.length() > MAX_NAME || to.matches(".*[,\"\\\\\\p{Cntrl}].*") || to.matches(".* @[\\d/]+")) return view.tr("The name of a signal has up to {0} letters, without commas nor quotes", MAX_NAME);
        if (known(to) || of.blueprints().ofGame(to)) return view.tr("There is already a signal called {0}. To use that one, choose it where the other one is", to);
        for (Script script : of.scene().all(Script.class)) {
            if (script.mistake() != null && script.text.toLowerCase(Locale.ROOT).contains(from)) return view.tr("The script of {0} has a mistake, so its signals cannot change. Correct it first", host.called(script.entity()) + " #" + script.entity().id());
        }
        for (Component component : of.scene().entities().stream().flatMap(entity -> entity.components().stream()).toList()) if (component instanceof SignalUser user && !fits(user, Map.of(from, to))) return tooLong();
        return null;
    }

    private String tooLong() {
        return view.tr("A conversation or a task has several signals together, and with this name they would not fit");
    }

    /** What is longer than its box loses its end when it is read, and that would be a signal. */
    private static boolean fits(SignalUser user, Map<String, String> names) {
        List<String> all = new ArrayList<>();
        if (user instanceof Talker talker) for (Talker.Line line : talker.lines) {
            for (Talker.When when : line.when) if (when.kind == Talker.When.Kind.SIGNAL) all.add(when.text);
            for (Talker.Deed deed : line.does) if (deed.kind == Talker.Deed.Kind.SIGNAL) all.add(deed.text);
        }
        if (user instanceof Tasks tasks) for (Tasks.Task task : tasks.tasks) {
            all.addAll(List.of(task.on, task.signal));
            for (Tasks.Step step : task.steps) if (step.kind == Tasks.Kind.SIGNAL) all.add(step.what);
        }
        return all.stream().allMatch(text -> SignalUser.renamed(text, names).length() <= Math.max(text.length(), Talker.MAX_WORD));
    }

    private String unsure(Scene scene) {
        return scene.all(Script.class).stream().anyMatch(script -> script.program() != null && script.program().sendsUnknown()) ? ".  " + view.tr("A script puts names of signals together while it runs: look at it too") : "";
    }

    /** Looks at all the files, in another thread. */
    private Found find(String level, String from, String to) {
        // Those of the editor are for its own thread.
        Blueprints blueprints = host.blueprints();
        int files = 0;
        List<String> damaged = new ArrayList<>();
        Map<String, Blueprints.Uses> drawn = new HashMap<>();
        List<String> renamed = new ArrayList<>();
        for (EditorHost.Document document : host.documents()) {
            // The one that is open is as in the editor, whatever its file says.
            if (document.kind() == EditorHost.Document.Kind.LEVEL && document.name().equals(level)) continue;
            Blueprints.Uses uses;
            try {
                uses = blueprints.uses(document.text(), from);
            } catch (RuntimeException e) {
                // It cannot be played either, but somebody may mend it later.
                if (document.text().toLowerCase(Locale.ROOT).contains(from)) damaged.add(view.tr(document.name()));
                continue;
            }
            boolean blueprint = document.kind() == EditorHost.Document.Kind.BLUEPRINT, has = (blueprint ? uses.shared() : uses.names()).contains(from);
            if (blueprint) {
                drawn.put(document.name(), uses);
                if (!has) continue;
                renamed.add(document.name());
            }
            if (has) files++;
            if (uses.names().contains(to)) return new Found(view.tr("{0} already has a signal called {1}", view.tr(document.name()), to));
            if (uses.users().stream().anyMatch(user -> !fits(user, Map.of(from, to)))) return new Found(tooLong());
            if (uses.lost()) return new Found(view.tr("The script of {0} has a mistake, so its signals cannot change. Correct it first", view.tr(document.name())));
        }
        // One that has another inside and keeps the signal for itself would lose it.
        for (Map.Entry<String, Blueprints.Uses> each : drawn.entrySet()) {
            if (renamed.contains(each.getKey()) || !each.getValue().names().contains(from) && !each.getValue().names().contains(to)) continue;
            if (renamed.stream().anyMatch(name -> blueprints.contains(each.getKey(), name))) return new Found(view.tr("The blueprint {0} uses this signal only inside. Share it there first", each.getKey()));
        }
        return new Found(null, files, damaged);
    }

    void update() {
        if (asked == null || !asked.found.isDone() || view.dragging()) return;
        Asked done = asked;
        asked = null;
        // Another level is open by now.
        if (done.editor != view.editor()) return;
        Found found;
        try {
            found = done.found.join();
        } catch (CompletionException e) {
            view.message(view.sentence(String.valueOf(e.getCause().getMessage())));
            return;
        }
        look();
        String wrong = found.wrong != null ? found.wrong : wrong(done.from, done.to.toLowerCase(Locale.ROOT));
        if (wrong != null) {
            view.message(wrong);
            return;
        }
        of.rename(done.from, done.to, true);
        view.names(view.tr("The signal {0} is now {1}", done.from, done.to) + (found.files > 0 ? ".  " + view.tr("Other files that changed: {0}", found.files) : "") + (found.damaged.isEmpty() ? "" : ".  " + view.tr("Damaged files that keep the old name: {0}", String.join(", ", found.damaged))) + unsure(of.scene()));
    }
}
