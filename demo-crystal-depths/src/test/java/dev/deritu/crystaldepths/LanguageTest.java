package dev.deritu.crystaldepths;

import dev.deritu.blockgine.input.Pad;
import dev.deritu.blockgine.input.Keys;
import dev.deritu.blockgine.input.InputMap;
import static org.junit.jupiter.api.Assertions.*;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import dev.deritu.blockgine.core.Language;
import dev.deritu.blockgine.editor.EditorHost;
import java.io.IOException;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class LanguageTest {
    @TempDir
    Path folder;

    @SuppressWarnings("unchecked")
    private static Map<String, String> words(Class<?> owner, String path) throws IOException {
        return new Gson().fromJson(new String(owner.getResourceAsStream(path).readAllBytes(), StandardCharsets.UTF_8), Map.class);
    }

    private static Language all() {
        return new Language().addShipped(Language.class, "/blockgine/lang", DepthsApp.LANGUAGES).addShipped(DepthsAssets.class, "/crystal-depths/lang", DepthsApp.LANGUAGES);
    }

    @Test
    void everyTranslationIsCompleteAndKeepsItsHoles() throws IOException {
        for (String part : List.of("/blockgine/lang/", "/crystal-depths/lang/", DepthsTutorials.LANG + "/")) {
            Set<String> expected = new TreeSet<>(words(Language.class, part + "es.json").keySet());
            for (String code : DepthsApp.LANGUAGES) {
                Map<String, String> read = words(Language.class, part + code + ".json");
                assertEquals(expected, new TreeSet<>(read.keySet()), part + code);
                assertEquals(List.of(), new Language().add(code, new Gson().toJson(read)), part + code);
                read.forEach((text, translated) -> assertEquals(gaps(text), gaps(translated), code + ": " + translated));
            }
        }
    }

    /** The wide spaces that separate a key from its action. */
    private static List<Integer> gaps(String text) {
        return Pattern.compile(" {2,}").matcher(text).results().map(m -> m.end() - m.start()).toList();
    }

    @Test
    void everythingOnScreenHasATranslation() throws IOException {
        Set<String> known = new TreeSet<>(words(Language.class, "/blockgine/lang/es.json").keySet());
        known.addAll(words(Language.class, "/crystal-depths/lang/es.json").keySet());
        known.addAll(words(Language.class, DepthsTutorials.LANG + "/es.json").keySet());
        Set<String> used = new TreeSet<>();
        // Under its title a button of the panel only says the first word.
        for (String common : List.of(DepthsEditor.GAME_ITEMS, DepthsEditor.GAME_FOES, DepthsEditor.GAME_ABILITIES)) used.addAll(List.of(common, common.replace(" of the game", "")));
        Pattern call = Pattern.compile("tr\\((?:[a-z]+ \\? )?\"([^\"]+)\"(?: : \"([^\"]+)\")?");
        for (Path root : List.of(Path.of("../engine-core/src/main/java"), Path.of("src/main/java"))) {
            try (Stream<Path> files = Files.walk(root)) {
                for (Path file : files.filter(f -> f.toString().endsWith(".java")).toList()) {
                    Matcher matcher = call.matcher(Files.readString(file));
                    while (matcher.find()) {
                        used.add(matcher.group(1));
                        if (matcher.group(2) != null) used.add(matcher.group(2));
                    }
                }
            }
        }
        for (String ui : List.of("ui/menu.editorgui.json", "ui/hud.editorgui.json", "ui/title.editorgui.json", "ui/windows.editorgui.json")) {
            for (var element : new Gson().fromJson(DepthsAssets.text(DepthsAssets.open(), ui), JsonObject.class).getAsJsonArray("elements")) {
                JsonObject e = element.getAsJsonObject(), target = e.has("targets") ? e.getAsJsonObject("targets").getAsJsonObject("blockgine") : null;
                used.add(target != null && target.has("text") ? target.get("text").getAsString() : e.get("text").getAsString());
            }
        }
        DepthsEditor editor = new DepthsEditor(folder, null, new Language(), open -> {}, level -> {}, () -> {});
        for (EditorHost.Item item : editor.palette()) {
            used.add(item.group());
            // Minecraft gives their names to its blocks, its mobs and the professions of its villagers.
            if (!item.group().startsWith("Models") && !item.group().equals("Blocks") && !item.group().contains("obs") && !item.group().equals("Villagers")) used.add(item.name());
        }
        for (String type : editor.serializer().types()) {
            used.add(label(type));
            for (var field : editor.serializer().create(type).getClass().getFields()) if (!Modifier.isStatic(field.getModifiers()) && !Modifier.isTransient(field.getModifiers()) && field.getType() != List.class) used.add(label(field.getName()));
        }
        used.addAll(List.of("Levels", "New level", "Copy level", "The main level keeps its name. Copy it to give it another",
                "Names have up to 32 letters, numbers, spaces and - or _", "There is already a level with that name", "There is already a game with that name", "The first game cannot be deleted", "The game has too many files", "A file is too large to share: {0}",
                "The game is too large to share", "The file is not a game of Blockgine", "The game needs a newer version of Blockgine", "The game has a file that is not allowed: {0}", "A level cannot be read: {0}", "A piece cannot be read: {0}", "Move this model to the folder models: {0}",
                "The game has no levels", "The file is damaged", "The game is too large",
                "A plugin reads this model, so it cannot be shared: {0}", "It needs a plugin that is not on, for the component {0}",
                "The design cannot be read: {0}", "The design is too large: {0}", "The design has an action that is not allowed: {0}", "The design has data that does not exist or is of another kind: {0}", "The design has a number that is not possible: {0}", "The design has too many round corners and ellipses: {0}", "The design needs a picture that is not in the folder ui: {0}", "The pictures of the design are too large: {0}", "The picture is too large: {0}", "The picture is damaged, or it is not PNG or JPEG: {0}", "Pictures are PNG or JPEG, with letters, digits, _, - and . in the name: {0}",
                "There are too many plugins", "The jar cannot be read", "The jar is too large", "The jar is damaged", "The jar has just changed. Open the plugins again", "The jar has changed since you answered", "What plugins can do has changed since you answered",
                "The jar does not have its main class: {0}", "It uses something that a contained plugin cannot: {0}", "It ran without end, so it was stopped", "It asked for too much memory, so it was stopped", "Contained", "Not contained",
                "It is not a plugin: it has no blockgine-plugin.json", "Its blockgine-plugin.json has an error: {0}", "It needs another version of Blockgine: {0}", "Another jar has the same id: {0}",
                "It needs another plugin to be on: {0}", "It failed to start: {0}"));
        used.addAll(List.of("My blueprints", "A script of this blueprint makes up the name of a signal while it runs, so that signal is not private", "It has no signals of its own", "Signals shared with the level. The others are private to each placed one", "There is no blueprint with the name {0}", "The blueprint contains itself: {0}",
                "Too many blueprints one inside another: {0}", "Damaged blueprint: {0}", "The blueprint is too large", "A blueprint needs exactly one object that the others hang from", "The level is too large with everything that its blueprints have", "A blueprint cannot be read: {0}"));
        used.addAll(LevelCheck.texts());
        for (String which : editor.commons()) for (EditorHost.Item item : editor.commonPalette(which)) used.addAll(List.of(item.group(), item.name()));
        used.addAll(List.of("My items", "My enemies"));
        for (Class<?> part : List.of(GameAbility.Effect.class, GameFoe.Attack.class, GameFoe.Phase.class, GameFoe.Weakness.class)) for (var field : part.getFields()) used.add(label(field.getName()));
        for (Class<?> with : List.of(GameAbility.class, GameFoe.class, Goal.class)) for (var field : with.getFields()) if (field.getAnnotation(dev.deritu.blockgine.scene.Parts.class) instanceof dev.deritu.blockgine.scene.Parts parts) used.add(parts.name());
        // What is said of every component and value, and the first steps of the editor.
        used.addAll(dev.deritu.blockgine.editor.Help.texts().values());
        used.addAll(DepthsHelp.texts().values());
        for (var step : DepthsSteps.ALL) used.add(step.title());
        used.addAll(List.of("First steps", "Previous", "Next step", "Skip step", "Close", "No, thanks", "Start", "Share game"));
        for (String word : DepthsEditor.WORDS) if (Status.of(word) == null) used.add(word);
        used.addAll(List.of("Try", "The abilities of the game are too many", "The abilities of the game cannot be read", "The enemies of the game are too many", "The enemies of the game cannot be read", "The items of the game are too many", "The items of the game cannot be read", "This does not work:", "The level does not work:", "Perhaps a mistake:"));
        used.addAll(editor.commons());
        used.addAll(DepthsEditor.readable());
        used.addAll(List.of(EditorHost.GAME, EditorHost.TASKS, EditorHost.RULES, "Rules", "The rules of the game are damaged"));
        for (EditorHost.RulePart part : editor.ruleParts()) used.addAll(List.of(part.title(), part.text()));
        used.addAll(GameRules.STARTS);
        used.addAll(ItemTexts.COINS.values());
        used.addAll(ItemTexts.MANA.values());
        for (Samples sample : Samples.values()) if (sample.rules() != null) used.addAll(List.of(sample.rules().coinName, sample.rules().energyName));
        used.addAll(List.of(EditorHost.GAME, EditorHost.TASKS));
        // The buttons of the tab of levels leave out what their title says.
        for (String whole : List.of("Screens of the game", EditorHost.TASKS)) used.addAll(List.of(whole, whole.replace(" of the game", "")));
        for (String whole : editor.commons()) used.add(whole.replace(" of the game", ""));
        used.add("Share");
        InputMap input = DepthsApp.bind(new InputMap());
        for (String action : input.actions()) used.addAll(List.of(input.title(action), input.group(action)));
        for (Pad.Button button : Pad.Button.values()) for (Keys.Style style : Keys.Style.values()) if (Keys.written(button.input, style) == null) used.add(Keys.word(button.input, style));
        for (String name : List.of("stick.up", "stick.down", "stick.left", "stick.right", "mouse.left", "mouse.right", "mouse.middle")) used.add(Keys.word(name, Keys.Style.LETTERS));
        for (Feat.Page page : Feat.PAGES) used.add(page.title());
        for (Feat feat : Feat.ALL) used.addAll(List.of(feat.title(), feat.text()));
        used.addAll(mistakes());
        for (HeroKind kind : HeroKind.ALL) used.addAll(List.of(kind.name, kind.text));
        for (Ability ability : Ability.values()) used.addAll(List.of(ability.title, ability.text));
        for (Boon boon : Boon.values()) used.addAll(List.of(boon.title, boon.text));
        used.addAll(BossScenes.texts());
        for (var scene : Level.build().all(dev.deritu.blockgine.logic.Cutscene.class)) for (var step : scene.steps) if (step.kind == dev.deritu.blockgine.logic.Cutscene.Kind.TEXT) used.add(step.text);
        // The panel of a scene has the words of its buttons and values where they are drawn.
        String panel = Files.readString(Path.of("../engine-core/src/main/java/dev/deritu/blockgine/editor/CutsceneView.java"));
        Pattern.compile("(?:button\\(painter, (?:[a-z]+ \\? )?|far\\([^,]+, |EditorView\\.(?:text|number|Property)\\([^,]+, |\\{|\", | : )\"((?:\\+ )?[A-Z][^\"]+)(?=\")").matcher(panel).results().forEach(match -> used.add(match.group(1).replaceFirst("^\\+ ", "")));
        assertTrue(used.containsAll(List.of("Take this view", "Looks at Z", "Said by", "Look through", "Slow end", "Fade")));
        // Those of a conversation and of the tasks have them anywhere, and so do the travellers. What ends in a space only is for the tests.
        Path pages = Path.of("../engine-core/src/main/java/dev/deritu/blockgine/editor");
        for (Path page : List.of(pages.resolve("Page.java"), pages.resolve("TalkView.java"), pages.resolve("TaskView.java"), pages.resolve("ScreenView.java"), pages.resolve("ScreenCheck.java"), pages.resolve("Signals.java"), Path.of("src/main/java/dev/deritu/crystaldepths/Travellers.java"))) {
            String text = Files.readString(page);
            Pattern.compile("\"(?:\\+ )?([A-Z][^\"]*[^\" ])\"").matcher(text).results().forEach(match -> used.add(match.group(1)));
        }
        // What Lienzo UI calls its elements, and the buttons that only have an arrow.
        used.removeAll(List.of("Empty", "Slider", "Toggle", "Image", "Ellipse", "Window", "Moment", "Trial", "SHARE"));
        used.addAll(DepthsScreens.texts());
        assertTrue(used.containsAll(List.of("Usual window", "Stone of the buttons", "All along the top", "Name of the boss", "Start from an empty one", "Disc")));
        assertTrue(used.containsAll(List.of("Has an item", "Answer {0}", "Answer", "Reach a place", "Goes to", "Not now")));
        used.addAll(List.of("Edit conversation", "Nobody asked for anything yet", "All the tasks are done"));
        used.addAll(Samples.titles());
        for (String color : Sides.COLORS) used.add(Sides.title(color));
        for (var field : Goal.Team.class.getFields()) used.add(label(field.getName()));
        used.addAll(DepthsApp.SAID);
        for (Samples sample : Samples.values()) for (Goal goal : sample.make().all(Goal.class)) used.add(goal.text);
        for (var message : Level.build().all(dev.deritu.blockgine.logic.Message.class)) used.add(message.text);
        // Texts made only of data, and the name of the game.
        used.removeIf(text -> !text.replaceAll("\\{[^}]*}", "").matches("(?s).*\\p{L}.*") || text.equals("Crystal Depths") || text.equals("100 / 100"));
        assertTrue(used.size() > 100, "only " + used.size() + " texts found");
        List<String> missing = new ArrayList<>(used);
        missing.removeAll(known);
        assertEquals(List.of(), missing);
    }

    /** Why a script stops, as it is written where it happens. */
    private static Set<String> mistakes() throws IOException {
        Set<String> found = new TreeSet<>();
        Pattern text = Pattern.compile("(?:new ScriptException\\((?:[^\"(;]|\\([^\"()]*\\))*|ScriptException\\.of\\(|wrong\\()\"([^\"]+)\"");
        for (String file : List.of("../engine-core/src/main/java/dev/deritu/blockgine/script", "../engine-core/src/main/java/dev/deritu/blockgine/logic", "src/main/java")) {
            try (Stream<Path> files = Files.walk(Path.of(file))) {
                for (Path one : files.filter(f -> f.toString().endsWith(".java")).toList()) text.matcher(Files.readString(one)).results().forEach(match -> {
                    if (!match.group().startsWith("wrong") || file.endsWith("script")) found.add(match.group(1));
                });
            }
        }
        assertTrue(found.size() > 55, "only " + found.size());
        return found;
    }

    private static String label(String name) {
        String spaced = name.replaceAll("([a-z])([A-Z])", "$1 $2");
        return Character.toUpperCase(spaced.charAt(0)) + spaced.substring(1).toLowerCase(java.util.Locale.ROOT);
    }

    @Test
    void findsTheClosestLanguage() {
        Language language = all();
        assertEquals("es", language.closest("es_mx"));
        assertEquals("pt_br", language.closest("pt_pt"));
        assertEquals("pt_br", language.closest("pt-BR"));
        assertEquals("en", language.closest("xx_yy"));
        assertEquals("en", language.closest(null));
        language.use("es_ar");
        assertEquals("Sala 2 de 5  -  Enemigos 3", language.tr("Room {0} of {1}  -  Enemies {2}", 2, 5, 3));
        assertEquals("Versión distinta: el servidor usa 0.3 beta", language.sentence("Different version: the server runs 0.3 beta"));
        assertEquals("Not translated", language.tr("Not translated"));
        assertEquals("$1 {0}", language.tr("{0}", "$1 {0}"));
    }

    @Test
    void aFileAddsALanguageAndABadOneIsSkipped() throws IOException {
        Files.writeString(folder.resolve("it.json"), "{\"@name\":\"Italiano\",\"Save\":\"Salva\",\"Hosting on port {0}\":\"Porta\"}");
        Files.writeString(folder.resolve("ko.json"), "{broken");
        Files.writeString(folder.resolve("Not a code.json"), "{}");
        Language language = all().addFolder(folder);
        language.use("it_it");
        assertEquals("Italiano", language.name(language.code()));
        assertEquals("Salva", language.tr("Save"));
        assertEquals("Hosting on port 7", language.tr("Hosting on port {0}", 7), "a translation that loses its hole is not used");
        assertFalse(language.codes().contains("ko"));
    }

    @Test
    void afterAFailureTheButtonTriesRaysAgain() {
        try (DepthsApp app = new DepthsApp(DepthsAssets.open(), (name, volume, pitch, pan) -> {}, folder, "Ana", "en", () -> {})) {
            app.canTrace(true);
            app.action("rays");
            assertTrue(app.rayTracing());
            app.raysFailed();
            assertFalse(app.rayTracing());
            app.canTrace(true);
            assertFalse(app.rayTracing(), "it waits for the player");
            app.action("rays");
            assertTrue(app.rayTracing());
            double high = app.rayPixels();
            app.action("ray quality");
            assertTrue(app.rayPixels() < high);
        }
    }

    @Test
    void theMenuChangesLanguageAndRemembersIt() {
        for (String expected : List.of("es", "fr")) {
            try (DepthsApp app = new DepthsApp(DepthsAssets.open(), (name, volume, pitch, pan) -> {}, folder, "Ana", "es_mx", () -> {})) {
                assertEquals(expected, app.language().code());
                app.action("language");
                app.canTrace(true);
                assertEquals(expected.equals("fr"), app.rayTracing());
                app.action("rays");
                app.canTrace(false);
                assertFalse(app.rayTracing());
            }
        }
    }
}
