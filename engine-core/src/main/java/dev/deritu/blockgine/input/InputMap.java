package dev.deritu.blockgine.input;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.UnaryOperator;

/**
 * Named actions on top of physical inputs. An input is any text the platform reports: {@code key.w}, {@code mouse.left}, {@code pad.a} or
 * {@code stick.left}, which is a direction of the left stick. An action that names none of a gamepad gets one that goes with its keys, so games
 * need not know that there are gamepads, nor that the player chose other keys.
 */
public final class InputMap {
    /** What the keys that most games use are on a gamepad, the best first. */
    private static final Map<String, List<String>> LIKE = Map.ofEntries(Map.entry("key.a", List.of("stick.left")), Map.entry("key.d", List.of("stick.right")), Map.entry("key.w", List.of("stick.up")), Map.entry("key.s", List.of("stick.down")),
            Map.entry("key.left", List.of("stick.left", "pad.left")), Map.entry("key.right", List.of("stick.right", "pad.right")), Map.entry("key.up", List.of("stick.up", "pad.up")), Map.entry("key.down", List.of("stick.down", "pad.down")),
            Map.entry("mouse.left", List.of("pad.rt")), Map.entry("mouse.right", List.of("pad.lt")), Map.entry("mouse.middle", List.of("pad.r3")), Map.entry("key.space", List.of("pad.a")), Map.entry("key.shift", List.of("pad.b")),
            Map.entry("key.e", List.of("pad.x")), Map.entry("key.f", List.of("pad.y")), Map.entry("key.q", List.of("pad.lt")), Map.entry("key.r", List.of("pad.r3")), Map.entry("key.c", List.of("pad.l3")),
            Map.entry("key.i", List.of("pad.back")), Map.entry("key.tab", List.of("pad.back")), Map.entry("key.g", List.of("pad.up")));
    /** For an action whose keys say nothing. When there are more than these, the last ones have no button until the player chooses. */
    private static final List<String> FREE = List.of("pad.a", "pad.x", "pad.b", "pad.y", "pad.rb", "pad.lb", "pad.rt", "pad.lt", "pad.down", "pad.up", "pad.left", "pad.right", "pad.r3", "pad.l3", "pad.back");
    private static final float PRESSED = 0.5f;
    public static final String NONE = "pad.none";

    private static final class Action {
        final String name;
        String context, title, group = "";
        /** What the game asked for, and what the player has now. The ones of a gamepad go apart. */
        final Set<String> keysAtFirst = new LinkedHashSet<>(), padsAtFirst = new LinkedHashSet<>();
        Set<String> keys = Set.of(), pads = Set.of();
        /** Whether the game said a button of a gamepad, and whether a press lasts until the next one. */
        boolean says, toggles, on;

        Action(String name) {
            this.name = name;
        }
    }

    private final Map<String, Action> actions = new LinkedHashMap<>();
    /** What the player chose, by the name of the action. An empty text is nothing at all. It may be there before the action. */
    private final Map<String, String> chosenKeys = new HashMap<>(), chosenPads = new HashMap<>();
    private final Set<String> held = new HashSet<>();
    private final Set<String> pressed = new HashSet<>();
    /** How far each direction of a stick is. */
    private final Map<String, float[]> levels = new HashMap<>();
    private final Map<String, String> labels = new HashMap<>();
    private UnaryOperator<String> names = Keys::plain;
    private String context = "game";
    private boolean stale, pad;

    /** {@code inputs} are any of the platform. With {@link #NONE} an action has no button of a gamepad until the player gives it one. */
    public InputMap bind(String actionContext, String action, String... inputs) {
        Action known = actions.computeIfAbsent(action, Action::new);
        known.context = actionContext;
        known.keysAtFirst.clear();
        known.padsAtFirst.clear();
        known.says = false;
        for (String input : inputs) {
            known.says |= Keys.ofPad(input);
            if (input.equals(NONE)) continue;
            (Keys.ofPad(input) ? known.padsAtFirst : known.keysAtFirst).add(input);
        }
        stale = true;
        return this;
    }

    /** How the window of the controls calls an action. Without it, it is its own name. */
    public InputMap title(String action, String title) {
        known(action).title = title;
        return this;
    }

    /** The actions that go together in the window of the controls, under a title. */
    public InputMap group(String title, String... together) {
        for (String action : together) known(action).group = title;
        return this;
    }

    private Action known(String action) {
        Action known = actions.get(action);
        if (known == null) throw new IllegalArgumentException("Unknown action " + action);
        fill();
        return known;
    }

    /** Gives a button of the gamepad to who has none. The choices of the player do not change what others get. */
    private void fill() {
        if (!stale) return;
        stale = false;
        labels.clear();
        Set<String> used = new HashSet<>();
        for (Action action : actions.values()) {
            if (!action.says) action.padsAtFirst.clear();
            for (String input : action.padsAtFirst) used.add(action.context + " " + input);
        }
        for (Action action : actions.values()) {
            if (!action.says) for (String key : action.keysAtFirst) take(action, LIKE.getOrDefault(key, List.of()), used);
        }
        for (Action action : actions.values()) {
            if (action.padsAtFirst.isEmpty() && !action.says) take(action, FREE, used);
            action.keys = now(chosenKeys.get(action.name), action.keysAtFirst);
            action.pads = now(chosenPads.get(action.name), action.padsAtFirst);
        }
    }

    private static void take(Action action, List<String> wanted, Set<String> used) {
        for (String input : wanted) {
            if (!used.add(action.context + " " + input)) continue;
            action.padsAtFirst.add(input);
            return;
        }
    }

    private static Set<String> now(String chosen, Set<String> first) {
        return new LinkedHashSet<>(chosen == null ? first : chosen.isEmpty() ? Set.of() : Set.of(chosen));
    }

    /** Replaces the inputs of an action. The new input stops driving any other action of the same context. */
    public void rebind(String action, String input) {
        Action known = known(action);
        choose(action, Keys.ofPad(input), input);
        fill();
        for (Action other : actions.values()) {
            if (other == known || !other.context.equals(known.context)) continue;
            other.keys.remove(input);
            other.pads.remove(input);
        }
    }

    /**
     * What the player wants for an action, on the gamepad or on the keyboard and the mouse. Others may have the same: see {@link #rivals}. An empty
     * text leaves it without any, and null gives back what the game asked for. The action may come later.
     */
    public void choose(String action, boolean ofPad, String input) {
        Map<String, String> chosen = ofPad ? chosenPads : chosenKeys;
        if (input == null) chosen.remove(action);
        else chosen.put(action, input);
        stale = true;
        releaseAll();
    }

    /** What the player chose, or null for what the game asked for. */
    public String chosen(String action, boolean ofPad) {
        return (ofPad ? chosenPads : chosenKeys).get(action);
    }

    /** All the actions, in the order of the game. */
    public List<String> actions() {
        return List.copyOf(actions.keySet());
    }

    public String title(String action) {
        String title = known(action).title;
        return title != null ? title : action.isEmpty() ? "" : Character.toUpperCase(action.charAt(0)) + action.substring(1);
    }

    /** The title over this action, or empty. */
    public String group(String action) {
        return known(action).group;
    }

    /** The other actions that one of its inputs would also do. */
    public List<String> rivals(String action, boolean ofPad) {
        Action known = known(action);
        List<String> rivals = new ArrayList<>();
        for (Action other : actions.values()) {
            if (other == known || !other.context.equals(known.context)) continue;
            for (String input : ofPad ? other.pads : other.keys) {
                if (!(ofPad ? known.pads : known.keys).contains(input)) continue;
                rivals.add(other.name);
                break;
            }
        }
        return rivals;
    }

    /** The keys and the buttons of the mouse of an action. */
    public Set<String> inputs(String action) {
        return actions.containsKey(action) ? Set.copyOf(known(action).keys) : Set.of();
    }

    /** The buttons of the gamepad and the directions of its stick. */
    public Set<String> pads(String action) {
        return actions.containsKey(action) ? Set.copyOf(known(action).pads) : Set.of();
    }

    /** What an input does now, in any context. */
    public Set<String> actions(String input) {
        fill();
        Set<String> found = new HashSet<>();
        for (Action action : actions.values()) if (action.keys.contains(input) || action.pads.contains(input)) found.add(action.name);
        return found;
    }

    /** Whether this input is one of the action, in any context. */
    public boolean is(String action, String input) {
        if (!actions.containsKey(action)) return false;
        Action known = known(action);
        return known.keys.contains(input) || known.pads.contains(input);
    }

    /** Whether this input is one of the action and does nothing else in the same context. */
    public boolean only(String action, String input) {
        if (!is(action, input)) return false;
        Action known = actions.get(action);
        for (Action other : actions.values()) if (other != known && other.context.equals(known.context) && (other.keys.contains(input) || other.pads.contains(input))) return false;
        return true;
    }

    // ---- What they are called ----

    /** {@code names} says what an input is called on this keyboard or gamepad, and what is written for nothing, an empty text. */
    public void names(UnaryOperator<String> names) {
        this.names = names;
        labels.clear();
    }

    /** They are asked for again, because the language or the layout of the keyboard changed. */
    public void renamed() {
        labels.clear();
    }

    /** Whether the player used the gamepad last. What {@link #label} says follows it. */
    public void pad(boolean used) {
        if (pad != used) labels.clear();
        pad = used;
    }

    public boolean pad() {
        return pad;
    }

    /** The key or the button that does this now, to show it to the player: never write one in a text. */
    public String label(String action) {
        String known = labels.get(action);
        if (known != null && !stale) return known;
        if (!actions.containsKey(action)) return "";
        Action of = known(action);
        Set<String> inputs = pad ? of.pads : of.keys;
        String label = names.apply(inputs.isEmpty() ? "" : inputs.iterator().next());
        labels.put(action, label);
        return label;
    }

    /** All of them, for the window of the controls. */
    public String label(String action, boolean ofPad) {
        Action known = known(action);
        Set<String> inputs = ofPad ? known.pads : known.keys;
        if (inputs.isEmpty()) return names.apply("");
        return String.join(" / ", inputs.stream().map(names).toList());
    }

    // ---- What is held ----

    /** Only the actions of the active context respond, so a menu never moves the character. */
    public void context(String newContext) {
        context = newContext;
        releaseAll();
    }

    /** With it a press lasts until the next one, for who cannot hold a key. */
    public void toggles(String action, boolean on) {
        Action known = known(action);
        if (known.toggles != on) known.on = false;
        known.toggles = on;
    }

    /** Ends what a press started. */
    public void stop(String action) {
        known(action).on = false;
    }

    public void press(String input) {
        if (!held.add(input)) return;
        pressed.add(input);
        fill();
        for (Action action : actions.values()) {
            if (action.toggles && context.equals(action.context) && (action.keys.contains(input) || action.pads.contains(input))) action.on = !action.on;
        }
    }

    public void release(String input) {
        held.remove(input);
    }

    /** How far a stick goes in one direction, from 0 to 1. {@link #axis} is as fine as this. */
    public void level(String input, float value) {
        float[] level = levels.get(input);
        if (level == null) levels.put(input, level = new float[1]);
        level[0] = value;
    }

    public void releaseAll() {
        held.clear();
        pressed.clear();
        for (float[] level : levels.values()) level[0] = 0;
        for (Action action : actions.values()) action.on = false;
    }

    public boolean down(String action) {
        Action known = active(action);
        return known != null && (known.toggles ? known.on : value(known) >= PRESSED);
    }

    /** True until {@link #endFrame()}, even if the key was already let go. */
    public boolean pressed(String action) {
        Action known = active(action);
        if (known == null || pressed.isEmpty()) return false;
        for (String input : known.keys) if (pressed.contains(input)) return true;
        for (String input : known.pads) if (pressed.contains(input)) return true;
        return false;
    }

    /** From -1 to 1. A stick may be anywhere between. */
    public float axis(String negative, String positive) {
        Action less = active(negative), more = active(positive);
        return (more == null ? 0 : value(more)) - (less == null ? 0 : value(less));
    }

    public void endFrame() {
        pressed.clear();
    }

    /** Null when it is of another context. */
    private Action active(String action) {
        fill();
        Action known = actions.get(action);
        return known != null && context.equals(known.context) ? known : null;
    }

    private float value(Action action) {
        float most = 0;
        for (String input : action.keys) if (held.contains(input)) return 1;
        for (String input : action.pads) {
            float[] level = levels.get(input);
            most = Math.max(most, level != null ? level[0] : held.contains(input) ? 1 : 0);
        }
        return Math.min(1, most);
    }
}
