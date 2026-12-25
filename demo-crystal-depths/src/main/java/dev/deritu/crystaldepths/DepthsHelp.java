package dev.deritu.crystaldepths;

import dev.deritu.blockgine.editor.Help;
import java.util.HashMap;
import java.util.Map;

/** What the editor says of the components of Crystal Depths, as {@link Help} does of those of the engine, and which component a piece of the palette is about. */
final class DepthsHelp {
    private static final String LATER = "With a signal here it is not there until the signal arrives.", GIVES = "Items with commas and how many of each, such as bread 3.", OFFERS = "Another number gives other offers.",
            USUAL = "Next to a usual hero: 1 is the same, and 2 is double.", ABILITY = "One of the abilities of a hero. Empty for none.", CLIP = "What the model plays then. Empty: it only moves as a whole.", TEAM = "The number of its team: 1 is the first one of the goal.";
    private static final Map<String, String> TEXTS = new HashMap<>(), ITEMS = new HashMap<>();

    private DepthsHelp() {}

    /** Null when there is none. */
    static String of(String key) {
        String own = TEXTS.get(key);
        return own != null ? own : Help.of(key);
    }

    /** What a piece of the palette is, or null. */
    static String item(String name) {
        return ITEMS.containsKey(name) ? of(ITEMS.get(name)) : null;
    }

    static Map<String, String> texts() {
        return Map.copyOf(TEXTS);
    }

    private static void put(String type, String... texts) {
        Help.put(TEXTS, type, texts);
    }

    static {
        put("spawner", "The place where an enemy, a door, the chest, the altar or the players appear.", "kind", "What appears here: an enemy, or a word such as door, chest, altar or start.", "on", LATER, "gives", GIVES);
        put("goal", "How the level is won and lost, and what the players begin with. A level has one at most.", "win", "The signal that wins the level. Empty: whoever takes the crystal of the altar wins.", "lose", "The signal that loses the level.",
                "text", "What the players read as their task. Empty: the usual text.", "lives", "How many times the team can fall. With 0 there is no end.", "potions", "How many each player has at the start.",
                "sword", "With Yes they begin with the sword of the chest.", "experience", "With Yes the enemies give experience, and with it the players choose improvements.",
                "kind", "What has to be done. Empty: to take the crystal, or what the signals say.", "seconds", "How long to hold out, or how long there is for the rest. With 0 there is no limit.", "item", "What to collect: an item, coins or potions. Empty: everything that the level has to pick up.", "count", "How many of them. With 0, all that the level has.", "rest", "Seconds before each wave.", "view", "From where the level is seen: from above, from behind the hero, where the pointer turns the camera, or from the side, for levels that go from west to east and up.", "jump", "How many metres the players jump, up to 4. With 0 they do not. Space jumps then, and Shift dodges.", "noFighting", "With Yes nobody attacks. Enemies are only in the way, and the rooms open without defeating them.", "friendlyFire", "With Yes the players hurt each other too, half as much as they hurt an enemy.",
                "points", "How many points a team needs to win. With 0, the one that has more when the time ends.",
                "difficulty", "Which difficulties the players may choose. Empty: all of them. With only one, it is always that one.");
        put("goal.carries", "", "item", "An item that each player has at the start, besides the usual ones.", "howMany", "How many of it.");
        put("goal.waves", "", "wave", "Those with the same number come together. The lowest number is the first.", "enemy", "One of your own enemies, minion, warrior, mage, or the name of an enemy of the level.", "howMany", "How many of them come.");
        put("goal.teams", "", "name", "What the players read. Empty: its colour.", "color", "The colour of its players, its flag and its points.");
        put("team place", "Where the players of a team begin, and where they come back after a fall. With several of them, each one comes back far from the rivals.", "team", TEAM);
        put("team flag", "The flag of a team. The others carry it to theirs, and whoever falls drops it.", "team", TEAM, "item", "What it looks like. Empty: a banner with the colour of the team.", "back", "How many seconds it lies on the floor until it goes back by itself.");
        put("hold place", "A place that gives a point in each second to the only team that is in it.", "name", "What the players read. Empty: the usual name.", "offsetX offsetY offsetZ", Help.OFFSET, "followTurn", Help.TURNS);
        put("wave place", "The enemies of the waves come from here. The waves are in the goal of the level.", "wave", "Only the wave with this number comes from here. With 0, all of them.");
        put("game rules", "What the whole game is like, in all its levels.", "health", "How much damage a hero can take. The damage of what hurts is next to a usual hero, with 100.", "hearts", "How many hearts all the health is on the screen. With 0, ten.",
                "eachWound", "What any wound takes, whatever made it. With 0 it depends on what hurts. With 3 of health and 1 here, the third one is the last.", "oneHit", "With Yes any wound is the last one.",
                "healthEachSecond", "How much health comes back alone in each second, three seconds after the last wound. With 0, none.", "energy", "With No the abilities cost nothing, and nobody sees it.",
                "energyName", "What the players read instead of mana.", "energyColor", "The colour of its bar. Empty for the bar of the experience of Minecraft.", "mostEnergy", "How much a usual hero has at most.", "energyEachSecond", "How much of it comes back in each second.",
                "speed", USUAL, "weight", "How fast the heroes come down: with less than 1 they float, and with more they drop. A jump gets as high with any.", "jump", "How many metres they jump in the levels that do not say it. With 0 they do not.",
                "dodge", "With No there is no dodge.", "fighting", "With No nobody can strike, in any level.", "abilities", "With No the heroes have none, not even the spin.", "experience", "Whether the enemies give experience, and with it the players choose improvements. Empty: what each level says.",
                "drops", "With No the enemies and the barrels leave nothing, besides what an enemy of yours is said to leave.", "slots", "How many places the bag has. With 0 there is none.", "carries", GIVES, "coins", "With No there are no coins, and nobody who sells anything.",
                "coinName", "What the players read instead of coins.", "coinItem", "The item of Minecraft that a coin looks like.", "potions", "With No there are none to drink with their key.",
                "lives", "How many times the team can fall in the levels that do not say it. With 0 there is no end.", "comesBack", "Where whoever fell appears again. Empty: at the last checkpoint, or where the room begins.", "secondsDown", "How many seconds they lie on the floor.",
                "companionsRaise", "With Yes another player can raise whoever fell.", "collection", "With No there is no window with the items that were found, and nothing says that one is new.", "advancements", "With No there is no window with them, and no notice.");
        put("checkpoint", "A place to go through. Whoever falls comes back to the last one, and in a race the last one is the end.", "order", "The players go through them from the lowest number to the highest. With the same number, any of them will do.", "seconds", "How much time the players get for the rest of the race.",
                "offsetX offsetY offsetZ", Help.OFFSET, "followTurn", Help.TURNS);
        put("guarded", "The enemies go for this, and without it the level is lost. The goal of the level has to be to defend.", "name", "What the players read over its health.", "health", "How much damage it can take.");
        put("hero", "A kind of hero. The players choose one of those that the level has.", "name", "What the players read when they choose.", "item", "The item that is its picture.", "health mana", "How much it has when it is full.",
                "recovery", "How much mana comes back in each second.", "speed blows shots", USUAL, "first second", ABILITY, "carries", GIVES);
        put("advancement", "A prize with a notice, as those of Minecraft.", "item", "The item that is its picture.", "frame", "The shape of its frame: task, goal or challenge.", "after", "The title of the one that comes before it. Empty for the first one.", "on", "The signal that gives it.");
        put("area", "A room, as a box over its floor. A level with these has only the rooms that they say.", "order", "The number of the room. The players start in 0, and the largest number is the room of the goal.");
        put("enemy", "Makes an enemy of any model.", "kind", "One of the enemies of the game: it takes everything from there.", "health", "How much damage it can take.", "speed", "How fast it walks, in metres in each second.", "range", "From how many metres it attacks. One that shoots needs more.",
                "jump", "How many metres up it jumps to get to somebody, also over a gap. With 0 it does not.", "drop", "From how many metres it lets itself fall. With 0 it never does.", "climbs", "What it goes up by: ladders, any wall as a spider, or nothing.", "water", "What it does with water: Floats goes over it, Swims also dives, Sinks walks on the bottom and Avoids goes around.",
                "windup", "Seconds from raising the weapon to the blow: the time to get away.", "cooldown", "Seconds of rest after a blow.", "shoots", "With Yes it attacks from far away.", "boss", "With Yes its health is seen at the top of the screen.",
                "moves", "The special attacks of a boss, with commas, such as slam or charge.", "ammo", "The item that it shoots. Empty for a spark.", "holds", "The item in its hand.", "drops", GIVES, "chance", "How often it leaves its items: 0 never, 1 always.",
                "angry", "The signal that it sends when it has lost half of its health.", "on", LATER, "signal", "The signal that it sends when it is defeated.", "idle run attack death", CLIP);
        put("item", "Something that the players pick up.", "item", "An item of Minecraft or one of your own. Empty: only coins, potions or health.", "potions count", "How many it gives.", "health", "How much health it gives back.",
                "radius", "From how many metres it is picked up.", "again", "Seconds until it is there again. With 0 it is there only once.", "spin", "With Yes it turns around itself.", "on", LATER, "signal", "The signal that it sends when it is picked up. That is how a key opens a gate.");
        put("merchant", "A villager who buys and sells.", "level", "From 1, a novice, to 5, a master with more and better things.", "seed", OFFERS, "sells", "Items of your own that are for sale too, with commas.");
        put("enchanter", "It makes this an enchanting table.", "power", "From 1 to 5: the higher, the better and the dearer.", "seed", OFFERS);
        put("scenery", "The light, the fog and the music of the whole level.", "theme", "The kind of place, such as ice_caves. A generated level already has it.");
        put("game item", "An item of your own, for all the levels of the game.", "name", "What the players read, and how levels and scripts call it.", "kind", "What it is for. Other values are here for each kind.", "look", "The item of Minecraft that is its picture.",
                "model", "A model for the hand and the floor, instead of the picture.", "price", "The coins that a villager asks for it.", "stack", "How many fit in one place of the bag.", "speed", "How many blows or shots in each second.",
                "reach", "How many metres a blow reaches.", "arc", "How wide a blow is, in degrees. With 360 it goes all around.", "push", "How far it throws back whoever is hit.", "projectile", "What flies out of it.", "flies", "How fast that flies, in metres in each second.",
                "spread", "How many degrees a shot may go to a side.", "radius", "How many metres around it reaches where it falls. With 0, only what it touches.", "ammo", "The item that each shot uses up. Empty for none.", "cost", "How much mana each shot takes.",
                "health mana", "How much it gives to whoever eats or drinks it, or adds while it is worn.", "effect", "What it leaves on whoever is hit, or eats or drinks it.", "level", "How strong the effect is.", "seconds", "How long the effect lasts.",
                "pace", "How fast whoever wears it walks. With 1, as always.", "enchants", "With Yes an enchanting table takes it.", "signal", "The signal that it sends when it is used.", "near", "The name of an object. The item is only used next to it.", "spent", "With Yes one is gone each time that it is used.");
        put("game enemy", "An enemy of your own, for all the levels of the game.", "name", "What the players read. Levels, scripts and other enemies call it by this name.", "look", "Its model: a mob of Minecraft or one of your own.", "health", "How much damage it can take.", "speed", "How fast it walks, in metres in each second.",
                "jump", "How many metres up it jumps to get to somebody, also over a gap. With 0 it does not.", "drop", "From how many metres it lets itself fall. With 0 it never does.", "climbs", "What it goes up by: ladders, any wall as a spider, or nothing.", "water", "What it does with water: Floats goes over it, Swims also dives, Sinks walks on the bottom and Avoids goes around.",
                "boss", "With Yes its health is seen at the top of the screen.", "holds", "The item in its hand.", "drops", GIVES, "chance", "How often it leaves them, from 0, never, to 1, always.");
        put("game enemy.moves", "", "kind", "What it does. The values under it are only those that count for this one.", "windup", "Seconds from raising the weapon to the blow: the time to get away.", "rest", "Seconds until its next attack.",
                "range", "From how many metres it uses it, and how far it gets.", "radius", "How many metres each circle on the floor takes.", "howMany", "How many shots, circles or helpers at once.", "ammo", "The item that it shoots. Empty for a spark.",
                "calls", "The enemy that comes: one of your own, or minion, warrior or mage.", "limit", "How many of its helpers may be there at once, or how many times it can do this.", "health", "How much health it gets back.",
                "effect", "What it leaves on whoever is hit, such as fire or poison. Empty for nothing.", "seconds", "How many seconds the effect or the shield lasts.", "sincePhase", "The number of the phase in which it begins to use it. With 0, from the start.",
                "untilPhase", "The number of the phase in which it stops using it. With 0, never.");
        put("game enemy.phases", "", "below", "It begins when this part of its health is left: 0.5 is half.", "speed", "How fast it is from then on, next to its usual speed: 2 is double.", "signal", "The signal that it sends when the phase begins.");
        put("game enemy.weaknesses", "", "against", "How it is hit, or what lasts on it.", "takes", "How much of it hurts: 0.5 is half, 1 the usual and 2 double.");
        put("game ability", "An ability of your own for the heroes. A hero of a level names it in First or Second.", "name", "What the players read. The heroes call it by this name.", "text", "What it does, in a few words. It is read where the hero is chosen.", "item", "The item that is its picture.",
                "cost", "How much mana it takes.", "rest", "Seconds until it can be used again.", "prepare", "Seconds before it happens. The hero walks slowly meanwhile, and dodging breaks it off.", "shape", "Whom it reaches, and whether it takes the hero somewhere. The values under it are only those that count for this one.",
                "range", "How many metres it gets.", "radius", "Metres from the middle of the circle to its edge. With 0, what is thrown only reaches whoever it hits.", "width", "How many metres wide it is.", "howMany", "How many fly at once.", "throwsItem", "What it looks like while it flies.",
                "speed", "How many metres it flies in each second.", "height", "How many metres up the hero jumps.", "back", "With Yes the hero goes away from the pointer.", "safe", "With Yes nothing hurts the hero on the way.", "stays", "Seconds that the circle stays there. Its effects happen again each second. With 0, only once.",
                "agile", "With Yes its helpers jump, climb and swim as their mobs do.", "particles", "The particles of Minecraft that are seen. Empty for the usual ones.", "sound", "What is heard. Empty for the usual sound of its shape.");
        put("game ability.does", "", "kind", "What happens. The values under it are only those that count for this one.", "amount", "How much health it takes, gives or stops. For a helper, how much each of its blows hurts.", "metres", "How far they go.",
                "status", "What lasts on them. A bad one, such as poison, is for the enemies, and a good one for the hero and the companions near.", "level", "How strong it is, from 1.", "seconds", "How many seconds it lasts.", "onlyMe", "With Yes it is only for the hero, and not for the companions.",
                "calls", "The mob that comes to fight on your side.", "howMany", "How many come. A hero has three at most.", "signal", "The signal that it sends to the level each time that the ability is used.");
        String[][] items = {{"trigger", "button"}, {"mover", "gate", "turning wall", "platform", "carousel"}, {"hazard", "spikes"}, {"liquid", "water", "lava"}, {"push", "wind", "jump pad"}, {"pushable", "box to push"}, {"message", "message zone"},
                {"talker", "somebody to talk to"}, {"relay", "relay"}, {"timer", "timer"}, {"counter", "counter"}, {"script", "script"}, {"cutscene", "scene"}, {"teleporter", "teleporter"}, {"goal", "goal"}, {"wave place", "place for waves"}, {"checkpoint", "checkpoint"}, {"guarded", "something to defend"}, {"team place", "place of a team"}, {"team flag", "flag of a team"}, {"hold place", "place to hold"}, {"advancement", "advancement"}, {"area", "room"}, {"collider", "solid box"}, {"sky", "sky"}, {"sky change", "sky change"}};
        for (String[] item : items) for (int i = 1; i < item.length; i++) ITEMS.put(item[i], item[0]);
        put("piece", "", "door", "It opens by itself when all the enemies of the room before it are defeated.", "start", "Where the players appear.", "altar", "Whoever takes its crystal wins the level.", "chest", "It opens when all the enemies of its room are defeated.");
        for (String piece : new String[] {"door", "start", "altar", "chest"}) ITEMS.put(piece, "piece." + piece);
    }
}
