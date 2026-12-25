package dev.deritu.blockgine.editor;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * What the editor says of a component, of a value or of a button when the pointer rests on it. The keys are the type of a component, such as {@code mover},
 * a value of it, {@code mover.moveY}, a value that every object has, {@code object.parent}, and a button, {@code button.Snap}. A game adds its own ones
 * with {@link EditorHost#help}. The texts are keys for {@link dev.deritu.blockgine.core.Language#tr}.
 */
public final class Help {
    /** The values that say all with their name, or that mean something else in each object. A test asks for a text of any other. */
    public static final Set<String> PLAIN = Set.of("width", "height", "depth", "red", "green", "blue", "text", "title", "coins", "damage", "armor", "size", "slot", "rarity", "profession");

    /** What the zones of a game say too. */
    public static final String OFFSET = "How far it is from the place of the object, in metres.", TURNS = "With Yes it turns with its object.";
    private static final String START = "The signal that starts it. Empty: it works from the start.", STOP = "The signal that stops it.", SENT = "The signal that it sends. Whatever waits for the same name answers.",
            PLACE = "Where it is, in metres. X is the red arrow, Y the green one and Z the blue one.";
    private static final Map<String, String> TEXTS = new HashMap<>();

    private Help() {}

    /** Null when there is none. */
    public static String of(String key) {
        return TEXTS.get(key);
    }

    /** All of them, for the tests. */
    public static Map<String, String> texts() {
        return Map.copyOf(TEXTS);
    }

    private static void put(String type, String... texts) {
        put(TEXTS, type, texts);
    }

    /** The text of the type, and then the name of each value and its text. */
    public static void put(Map<String, String> all, String type, String... texts) {
        if (!texts[0].isEmpty()) all.put(type, texts[0]);
        for (int i = 1; i < texts.length; i += 2) for (String field : texts[i].split(" ")) if (all.put(type + "." + field, texts[i + 1]) != null) throw new IllegalArgumentException("Twice: " + type + "." + field);
    }

    static {
        put("object", "", "name", "How you find it here, and how teleporters and scripts call it.",
                "parent", "The object that carries this one: when that one moves, this one goes with it. Write its name or its number, such as #12.",
                "p0 p1 p2", PLACE, "r1", "Degrees around itself, as seen from above. The key R adds 15.", "s0 s1 s2", "How large it is. With 1 it has its own size.");
        put("design", "", "name", "How you find it in the list. The players never see it. The game looks for Hotbar, Item name and Abilities by their name.", "text", "What the players read. The list below adds what the game knows, between braces.", "add", "Puts something that the game knows, such as the coins, at the end of the text.",
                "look", "A picture of Minecraft, with the resource pack of each player. Without one it has the colours that you choose.", "image", "A PNG or JPEG of the folder ui of the game.", "bind", "What fills the bar, or what marks the box.", "value", "How full it is always. Choose a value of the game above to make it move.",
                "action", "What happens when a player presses it.", "visible", "When the players see it, and all that is inside of it.", "fade", "The text fades away as this goes down.", "tip", "What a small box says while the pointer is on it.", "held", "The part of the window that it stays next to when the window is larger or smaller.",
                "across", "How far it is from where it is held, in pixels of Minecraft.", "down", "How far it is from where it is held, in pixels of Minecraft.", "inside", "What it moves and hides with.", "size", "With 1 they are as large as those of Minecraft, and with 2 twice as large.", "align", "Where the text goes when its box is wider than it.", "bold", "With Yes the letters are thicker.", "opacity", "How solid it is. With 0 nobody sees it.");
        put("model", "What is seen of the object. Without it nobody sees it.", "model", "A model of the game, or one of your own from the folder models of the game.", "animation", "What the model plays again and again. Empty for nothing.",
                "roughness", "From 0, polished like a mirror, to 1, dull. Below 0 the model decides.", "metallic", "From 0 to 1, a metal. Below 0 the model decides.");
        put("collider", "What stops the players. Without it they walk through the object.", "offsetX offsetY offsetZ", OFFSET, "followTurn", TURNS, "lean", "With Yes the box leans as its object does, to walk up a ramp.");
        put("light", "It lights what is around, in every direction. A colour over 1 is stronger.", "radius", "How many metres the light reaches.", "offsetY", OFFSET, "flicker", "From 0, a steady light, to 1, a dying torch.", "atNight", "With Yes it only shines while the sky of the level is dark. In a level without a sky it always does.");
        put("sky", "The hour, the weather, the clouds and the wind of the whole level. A level has one at most, and without it the light is the one of its place.", "hour", "The hour when the level begins. At 6 the sun comes up, at 12 it is highest, at 18 it goes down and at 0 it is midnight.",
                "dayMinutes", "How many minutes a whole day takes. With 0 the hour stays.", "weather", "What falls from the sky when the level begins. Nothing falls under a roof.", "wind", "How strong it is, from 0 to 1. It moves leaves, grass and crops, and takes the clouds along.",
                "clouds", "With Yes there are the clouds of Minecraft.", "dawn", "The signal that it sends when the sun comes up.", "dusk", "The signal that it sends when the sun goes down.");
        put("sky change", "It changes the hour or the weather when a signal arrives, little by little.", "on", "The signal that starts it: the same name that a button, an enemy or an item sends.", "weather", "The weather that comes. Empty: it stays as it is.",
                "toHour", "The hour that comes, from 0 to 24. Time only goes forward, so an hour that is past comes with the next day. Below 0 it stays as it is.", "seconds", "How long the change takes.");
        put("blocks", "Blocks of Minecraft. Change them with Build.", "swimAndClimb", "With Yes players swim in its water, burn in its lava and climb its ladders and vines. With No all that is only to look at.");
        String[] zone = {"offsetX offsetY offsetZ", OFFSET, "followTurn", TURNS};
        put("trigger", "A zone that nobody sees. It sends a signal when a player or a pushed box goes in.", "signal", SENT, "leave", "The signal that it sends when the last one goes out.",
                "use", "With Yes the players have to press the key to open, and going in does nothing.", "repeat", "With Yes it works every time. With No, only the first one.", "delay", "Seconds that the signal waits before it goes out.", "team", "Only the players of this team, from 1, count for it. With 0, all of them.");
        put("mover", "It moves the object when a signal arrives: a gate, a lift, a button that goes down.", "on", "The signal that starts it: the same name that a button, an enemy or an item sends. Empty: it starts by itself.",
                "off", "The signal that takes it back.", "then", "The signal that it sends when it arrives.", "moveX moveY moveZ", "How many metres it goes this way. Below 0 it goes the other way.", "turn", "How many degrees it turns on the way.",
                "seconds", "How long the way takes.", "loop", "With Yes it goes and comes back without end.", "passable", "With Yes players can walk through it once it has moved, as with an open door.");
        put("hazard", "A zone that hurts the players inside.", "every", "Seconds between two wounds.", "burns", "With Yes it is fire, and what protects from fire helps.", "team", "Only the players of this team, from 1, count for it. With 0, all of them.");
        put("relay", "It waits for several signals, in any order, and then sends its own.", "on", "The signals that it waits for, with commas. All of them have to arrive.", "signal", SENT, "delay", "Seconds that the signal waits before it goes out.");
        put("message", "A text that all the players read.", "on", "The signal that shows it. Empty: at the start.", "seconds", "How long it stays on the screen.");
        put("particles", "Sparks, smoke or other particles that come out of the object.", "on", START, "off", STOP, "sprite", "A particle of Minecraft. Empty for plain sparks.", "offsetX offsetY offsetZ", OFFSET,
                "rate", "How many come out in each second.", "burst", "How many come out at once, each time that the signal of the start arrives.", "speed", "How fast they fly out.", "life", "How many seconds each one lasts.",
                "rise", "How fast they go up. Below 0 they fall.", "spread", "How many metres around the middle they come out.");
        put("sound", "A sound that comes from the place of the object.", "on", START, "off", STOP, "sound", "One of the game, or one of Minecraft with its full name.", "offsetX offsetY offsetZ", OFFSET,
                "every", "Seconds from one time to the next. With 0 it sounds once, each time that the signal arrives.", "volume", "How loud it is. With 1 it is as it was recorded.", "pitch", "Over 1 it is higher, and under 1 it is lower.", "radius", "Farther than this many metres nobody hears it.");
        put("timer", "It sends its signal again and again.", "on", START, "off", STOP, "signal", SENT, "every", "Seconds from one time to the next.", "times", "How many times it sends it. With 0 it never ends.");
        put("counter", "It counts signals, and sends its own when enough have arrived.", "on", "The signals that it counts, with commas.", "count", "How many it waits for.", "reset", "The signal that takes it back to 0.", "signal", SENT);
        put("teleporter", "It takes whoever goes in to another object.", "to", "The name of the object where it leads, or its number, such as #12.", "on", START, "off", STOP, "team", "Only the players of this team, from 1, count for it. With 0, all of them.");
        put("liquid", "Water or lava in a box. Players swim in it, and what is light floats.", "on", START, "off", "The signal that takes it away.", "lava", "With Yes it is lava, which burns.", "currentX currentY currentZ", "How many metres in each second it carries what is inside, this way.");
        put("push", "A wind that carries whoever is inside, or a pad that throws them.", "on", START, "off", STOP, "pushX pushY pushZ", "How strong it is this way, in metres in each second.", "pad", "With Yes it throws whoever touches it, once. With No it blows all the time.",
                "sprite", "The particle of Minecraft that shows it. Empty for nothing.");
        put("pushable", "A solid box that players push by walking against it.", "speed", "How fast it can be pushed, in metres in each second.", "sinks", "With Yes it goes to the bottom of the water. With No it floats.",
                "reset", "The signal that puts it back in its first place. Without one, a box that is stuck in a corner stays there.", "then", "The signal that it sends when it is back in its place.");
        put("script", "Rules that you write, for what the other components cannot do.");
        put("cutscene", "The camera leaves the players for a moment, and people speak. Change it with Edit scene.", "on", "The signals that start it, with commas. Empty: only a script does.", "atEnd", "The signal that it sends when it is over, also when the players skip it.",
                "once", "With Yes it is seen only the first time.");
        put("talker", "Somebody to talk to. Change what is said with Edit conversation.", "name", "The name that the players read. Empty: the one of the object.", "picture", "An item that is seen instead of the face.");
        put("tasks", "What the players are asked to do in the whole game.");
        for (String type : new String[] {"trigger", "hazard", "teleporter", "liquid", "push"}) for (int i = 0; i < zone.length; i += 2) put(type, "", zone[i], zone[i + 1]);
        put("button", "", "Save", "Writes the level on the disk. The keys Ctrl and S do the same. With a star there is something to save.", "Undo", "Takes back the last change. The keys are Ctrl and Z.", "Redo", "Makes again what Undo took back. The keys are Ctrl and Y.",
                "Delete", "Takes away what is selected. The key Delete does the same, and Undo brings it back.", "Exit", "Leaves the editor.", "Back", "Goes back to the level.", "Object", "What is selected, with all its values.",
                "Signals", "Every signal of the level: who sends it, who waits for it, and those that have nobody at the other end.", "Snap", "What you move and place goes in steps of this many metres. The key G changes it.", "Solids", "Shows the boxes that stop the players.", "Build", "Places blocks as in Minecraft. The key B does the same.",
                "Levels", "The levels of this game: new ones, copies, and which one you are editing.", "Check", "Looks for what does not work and for places that nobody can reach.", "Duplicate", "Makes another one like what is selected. The keys are Ctrl and D.",
                "Play", "Saves the level and starts it. Leave the match to come back here.", "Play_co-op", "The same, and others can join you.", "Try", "Saves all of them and starts a place to use the one that you chose. Leave the match to come back here.", "Save_as_piece", "Keeps a copy of this under My pieces, to place it again in any level.",
                "Make_blueprint", "Keeps this with a name to place it many times. When you change the blueprint, all the placed ones change.", "Cut_loose", "From now on it is on its own, and does not change with the blueprint.",
                "Group", "Ties what is selected together, so that it moves as one thing.", "New_level", "Starts an empty level: some rooms in a row, with doors.", "New_free_level", "Starts a level whose rooms can be anywhere.",
                "Generate_level", "Makes a whole dungeon to start from. The same seed always gives the same one.", "Original_level", "Puts the level of the game in the place of this one. Undo takes it back.",
                "Start_from_this_example", "Makes a level like the example that is chosen over it, which is yours to change.", "Copy_level", "Makes another level like this one, with what is not saved yet.",
                "Screens_of_the_game", "The HUD and the title that the players see, to change them with the mouse.", "Warnings", "What a player would suffer in a large window, in a small one and in each moment of the game.",
                "Try_it", "The HUD is tried in the level, which starts after saving. The title is tried here, with examples.", "Closer", "Makes the window larger here, to work on small things. The wheel does the same, and the right button moves it.", "All_of_it", "The whole window again.",
                "Share_game", "Puts the whole game in one file that you can give to others.");
    }
}
