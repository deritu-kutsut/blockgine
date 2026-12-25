package dev.deritu.crystaldepths;

import dev.deritu.blockgine.logic.Talker;
import dev.deritu.blockgine.logic.Tasks;
import dev.deritu.blockgine.scene.BoxCollider;
import dev.deritu.blockgine.scene.Component;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.ModelRenderer;
import dev.deritu.blockgine.scene.Scene;
import dev.deritu.blockgine.scene.Slide;
import dev.deritu.blockgine.ui.GuiColors;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * What a whole game is like: how much the heroes stand, what they have and what happens when they fall. A game has one at most, in its file
 * {@code rules.json}, and without it everything is as in the depths, which is what a new one of these says too.
 *
 * <p>A level gets it when it is played, see {@link #play}: the object goes into its text, so that the server, whoever joins and the saves have the same,
 * and what the rules take away is taken out of the level. What a level can say by itself is in its {@link Goal}, and there the level wins where it says
 * something, but nothing brings back what the rules took away.
 */
public final class GameRules extends Component {
    static final int MAX_NAME = 20, MOST_HEARTS = 20;
    /** What {@link #experience} may say besides nothing, which is what each level says. */
    static final String ALWAYS = "Always", NEVER = "Never";
    static final List<String> GROWTHS = List.of(ALWAYS, NEVER);
    /** What {@link #comesBack} may say besides nothing, which is the last room or checkpoint. */
    static final String START = "The start of the level", THERE = "Where they fell";
    static final List<String> BACKS = List.of(START, THERE);
    /** The bars of Minecraft that the energy may have, and the colour of its number. */
    private static final Map<String, Integer> COLORS = Map.of("blue", GuiColors.AQUA, "green", GuiColors.GREEN, "pink", GuiColors.LIGHT_PURPLE, "purple", GuiColors.DARK_PURPLE, "red", GuiColors.RED, "white", GuiColors.WHITE, "yellow", GuiColors.YELLOW);
    static final List<String> BARS = List.of("blue", "green", "pink", "purple", "red", "white", "yellow");
    /** Seconds without a wound after which {@link #healthEachSecond} begins, and in which nothing else hurts after one of those that always take the same. */
    static final float CALM = 3, MERCY = 1;
    static final GameRules USUAL = new GameRules();

    /** Of a hero. In a level with several heroes each one keeps its part: one with 120 has 120% of this. */
    @Slide(from = 1, to = 300)
    public float health = 100;
    /** How many hearts all of it is on the screen. With 0, a row of ten. */
    @Slide(from = 0, to = MOST_HEARTS)
    public int hearts;
    /** What each wound takes, whatever made it. With 0 it depends on who hurts. */
    @Slide(from = 0, to = 100)
    public float eachWound;
    /** Any wound is the last one. */
    public boolean oneHit;
    /** Health that comes back alone in each second, some time after the last wound. */
    @Slide(from = 0, to = 50)
    public float healthEachSecond;

    /** Without it, what would cost some is free. */
    public boolean energy = true;
    /** What the players read instead of mana. */
    public String energyName = "";
    public String energyColor = "";
    @Slide(from = 1, to = 300)
    public float mostEnergy = 100;
    /** In each second. */
    @Slide(from = 0, to = 50)
    public float energyEachSecond = 6;

    @Slide(from = 0.3f, to = 2)
    public float speed = 1;
    /** How fast they come down, next to the usual. A jump gets as high with any. */
    @Slide(from = 0.3f, to = 3)
    public float weight = 1;
    /** Metres, in the levels that do not say it. */
    @Slide(from = 0, to = Goal.HIGHEST)
    public float jump;
    public boolean dodge = true, abilities = true, fighting = true;

    /** Places for items. The first ones are those at hand. */
    @Slide(from = 0, to = Orders.BAG)
    public int slots = Orders.BAG;
    public String carries = "stone_sword, bread 3";
    /** Enemies and barrels leave something, besides what an enemy is said to leave. */
    public boolean drops = true;
    public boolean coins = true;
    public String coinName = "", coinItem = "";
    public boolean potions = true;

    /** Whether the enemies give experience: one of {@link #GROWTHS}. */
    public String experience = "";

    /** Falls that the team can take, in the levels that do not say it. With 0 they never end. */
    @Slide(from = 0, to = 20)
    public int lives;
    /** One of {@link #BACKS}. */
    public String comesBack = "";
    /** Seconds on the floor. */
    @Slide(from = 0.5f, to = 10)
    public float secondsDown = 3;
    /** A companion can raise who fell. */
    public boolean companionsRaise = true;

    /** The window with every item of the game, and the news of a new one. */
    public boolean collection = true;
    public boolean advancements = true;

    /** Those of a level that is played, or the usual ones. */
    static GameRules of(Scene level) {
        if (level == null) return USUAL;
        List<GameRules> all = level.all(GameRules.class);
        return all.isEmpty() ? USUAL : all.getFirst().checked();
    }

    /** With values that a match can stand, whatever the file says. */
    GameRules checked() {
        GameRules r = new GameRules();
        r.health = Foe.limit(health, 1, 1000, r.health);
        r.hearts = Math.clamp(hearts, 0, MOST_HEARTS);
        r.eachWound = Foe.limit(eachWound, 0, 1000, 0);
        r.oneHit = oneHit;
        r.healthEachSecond = Foe.limit(healthEachSecond, 0, 100, 0);
        r.energy = energy;
        r.energyName = HeroKind.shorter(energyName, MAX_NAME);
        r.energyColor = one(BARS, energyColor);
        r.mostEnergy = Foe.limit(mostEnergy, 1, 1000, r.mostEnergy);
        r.energyEachSecond = Foe.limit(energyEachSecond, 0, 100, r.energyEachSecond);
        r.speed = Foe.limit(speed, 0.3f, 2, 1);
        r.weight = Foe.limit(weight, 0.3f, 3, 1);
        r.jump = Foe.limit(jump, 0, Goal.HIGHEST, 0);
        r.dodge = dodge;
        r.abilities = abilities;
        r.fighting = fighting;
        r.slots = Math.clamp(slots, 0, Orders.BAG);
        r.carries = Foe.text(carries);
        r.drops = drops;
        r.coins = coins;
        r.coinName = HeroKind.shorter(coinName, MAX_NAME);
        Goods coin = Goods.of(Foe.text(coinItem).strip());
        r.coinItem = coin == null ? "" : coin.id;
        r.potions = potions;
        r.experience = one(GROWTHS, experience);
        r.lives = Math.clamp(lives, 0, 999);
        r.comesBack = one(BACKS, comesBack);
        r.secondsDown = Foe.limit(secondsDown, 0.5f, 30, r.secondsDown);
        r.companionsRaise = companionsRaise;
        r.collection = collection && r.slots > 0;
        r.advancements = advancements;
        return r;
    }

    private static String one(List<String> all, String said) {
        for (String each : all) if (each.equalsIgnoreCase(Foe.text(said).strip())) return each;
        return "";
    }

    /** Whether it says nothing else than a new one, which is a game without rules of its own. */
    boolean usual() {
        for (Field field : GameRules.class.getFields()) {
            try {
                if (!Modifier.isStatic(field.getModifiers()) && !Objects.equals(field.get(this), field.get(USUAL))) return false;
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        }
        return true;
    }

    /** Whether a value does something with the others as they are, so that nobody looks at one that does not. */
    boolean uses(String field) {
        return switch (field) {
            case "health", "hearts", "eachWound", "healthEachSecond" -> !oneHit;
            case "energyName", "energyColor", "mostEnergy", "energyEachSecond" -> energy;
            case "carries", "collection" -> slots > 0;
            case "coinName", "coinItem" -> coins;
            default -> true;
        };
    }

    /** Takes over everything that others say. */
    void set(GameRules other) {
        for (Field field : GameRules.class.getFields()) {
            try {
                if (!Modifier.isStatic(field.getModifiers())) field.set(this, field.get(other));
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        }
    }

    // ---- Where to start from ----

    /** Kinds of game to begin with. The names are keys for the texts. */
    static final List<String> STARTS = List.of("Adventure", "Platformer", "Puzzles without fighting", "One hit");

    static GameRules start(int which) {
        GameRules r = new GameRules();
        switch (which) {
            case 1 -> {
                r.health = r.hearts = 3;
                r.eachWound = 1;
                r.energy = r.dodge = r.abilities = r.fighting = r.drops = r.potions = r.companionsRaise = r.collection = false;
                r.jump = 1.6f;
                r.slots = 0;
                r.experience = NEVER;
                r.lives = 5;
                r.secondsDown = 1;
            }
            case 2 -> {
                r.healthEachSecond = 10;
                r.energy = r.dodge = r.abilities = r.fighting = r.drops = r.coins = r.potions = r.collection = false;
                r.slots = 9;
                r.carries = "";
                r.experience = NEVER;
                r.secondsDown = 1;
            }
            case 3 -> {
                r.oneHit = true;
                r.potions = r.companionsRaise = false;
                r.experience = NEVER;
                r.secondsDown = 1;
            }
            default -> { }
        }
        return r;
    }

    boolean bag() {
        return slots > 0;
    }

    /** Whether each wound takes the same, whoever made it. */
    boolean even() {
        return oneHit || eachWound > 0;
    }

    /** The bar of the energy, or null for the usual one. */
    String bar() {
        return energyColor.isEmpty() ? null : "gui:boss_bar/" + energyColor;
    }

    int energyText() {
        return COLORS.getOrDefault(energyColor, GuiColors.GREEN);
    }

    /** The item that a coin looks like. */
    Goods coin() {
        return coinItem.isEmpty() ? Goods.of("gold_nugget") : Goods.of(coinItem);
    }

    /** A kind of hero as it is in this game. */
    HeroKind of(HeroKind kind) {
        if (this == USUAL) return kind;
        HeroKind hero = kind.checked();
        hero.health = Math.clamp(kind.health * health / USUAL.health, 1, 1000);
        hero.mana = energy ? Math.clamp(kind.mana * mostEnergy / USUAL.mostEnergy, 0, 1000) : USUAL.mostEnergy;
        hero.recovery = energy ? Math.clamp(kind.recovery * energyEachSecond / USUAL.energyEachSecond, 0, 100) : 0;
        hero.speed = Math.clamp(kind.speed * speed, 0.3f, 2.5f);
        if (!abilities) hero.first = hero.second = "";
        if (kind.carries.equals(USUAL.carries)) hero.carries = carries;
        return hero;
    }

    /** Coins that an enchanting table asks for. In a game without them it only takes lapis lazuli. */
    int enchants(int offer, int power) {
        return coins ? Enchanting.price(offer, power) : 0;
    }

    /** Whether an improvement does something in this game. */
    boolean has(Boon boon) {
        return switch (boon) {
            case RESERVE, CLARITY -> energy;
            case MASTERY, HASTE -> abilities;
            case STEADY_HAND -> bag();
            case THICK_SKIN -> !even();
            case VITALITY, DRAIN -> !oneHit;
            default -> true;
        };
    }

    // ---- The levels of the game ----

    /**
     * Makes a level one of this game: with the rules in it, with what they say where its goal says nothing, and without what they take away. What it does
     * twice is the same as once.
     */
    void play(Scene level) {
        GameRules rules = checked();
        for (GameRules old : level.all(GameRules.class)) old.entity().remove(old);
        Goal goal = level.all(Goal.class).stream().findFirst().orElse(null);
        if (goal == null && (rules.lives > 0 || rules.jump > 0 || !rules.fighting || rules.experience.equals(ALWAYS))) goal = level.create("Goal").add(new Goal());
        for (Goal each : level.all(Goal.class)) {
            if (each.lives() == 0) each.lives = rules.lives;
            if (each.jump() == 0) each.jump = rules.jump;
            each.noFighting |= !rules.fighting;
            if (!rules.coins) each.coins = 0;
            if (!rules.potions) each.potions = 0;
            if (!rules.bag()) {
                each.sword = false;
                each.carries.clear();
            }
            if (!rules.experience.isEmpty()) each.experience = rules.experience.equals(ALWAYS);
        }
        boolean gathers = goal != null && goal.is(Goal.COLLECT) && Foe.text(goal.item).isBlank();
        for (Pickup item : level.all(Pickup.class)) {
            boolean gone = gone(item, rules);
            if (!rules.coins) item.coins = 0;
            if (!rules.potions) item.potions = 0;
            if (!rules.bag()) item.item = "";
            // One to collect stays, whatever it gave.
            if (gone && !gathers) remove(item);
        }
        for (Spawner spawner : level.all(Spawner.class)) if (gone(spawner, rules)) remove(spawner);
        for (Merchant merchant : level.all(Merchant.class)) if (gone(merchant, rules)) remove(merchant);
        for (Enchanter table : level.all(Enchanter.class)) if (gone(table, rules)) remove(table);
        for (Tasks tasks : level.all(Tasks.class)) rules.rewards(tasks);
        if (!rules.energy) for (GameItem item : level.all(GameItem.class)) item.cost = item.mana = 0;
        level.create("Rules of the game").add(rules);
    }

    private void rewards(Tasks tasks) {
        for (Tasks.Task task : tasks.tasks) {
            if (!coins) task.coins = 0;
            if (gone(task.item, this)) task.item = "";
        }
    }

    /** Those of the game as they are with these rules. The ones that it gets stay as they are. */
    Tasks tasks(Tasks all) {
        Tasks copy = (Tasks) Level.serializer().copy(all);
        checked().rewards(copy);
        return copy;
    }

    /** Whether nothing is left of something of a level, because all that it is for is what the game does not have. */
    static boolean gone(Component what, GameRules rules) {
        return switch (what) {
            case Pickup item -> item.sends().isEmpty() && (item.coins > 0 || item.potions > 0 || !Foe.text(item.item).isBlank()) && !(item.health > 0)
                    && !(item.coins > 0 && rules.coins) && !(item.potions > 0 && rules.potions) && !(!Foe.text(item.item).isBlank() && rules.bag());
            case Spawner spawner -> switch (Foe.text(spawner.kind)) {
                case "chest" -> !rules.bag();
                case "treasure" -> !rules.bag() && !rules.coins && !rules.potions;
                case "shrine_might", "shrine_vigor", "shrine_spirit" -> !rules.coins || rules.experience.equals(NEVER) || spawner.kind.equals("shrine_spirit") && !rules.energy;
                default -> false;
            };
            case Merchant merchant -> !rules.coins || !rules.bag();
            case Enchanter table -> !rules.bag();
            default -> false;
        };
    }

    /** The same for what scripts, conversations and tasks call it. */
    static boolean gone(String item, GameRules rules) {
        String common = CrystalDepthsGame.common(Foe.text(item));
        return common == null ? !rules.bag() && !Foe.text(item).isBlank() : common.equals("coin") ? !rules.coins : !rules.potions;
    }

    /** With what is seen of it, which would stay there as if it were still something. */
    private static void remove(Component what) {
        Entity entity = what.entity();
        entity.remove(what);
        if (entity.get(Talker.class) != null) return;
        for (Class<? extends Component> each : List.of(ModelRenderer.class, BoxCollider.class)) if (entity.get(each) != null) entity.remove(entity.get(each));
    }
}
