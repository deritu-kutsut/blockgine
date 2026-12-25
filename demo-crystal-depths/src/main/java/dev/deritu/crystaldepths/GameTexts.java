package dev.deritu.crystaldepths;

import com.google.gson.GsonBuilder;
import dev.deritu.blockgine.core.Language;
import dev.deritu.blockgine.logic.Cutscene;
import dev.deritu.blockgine.logic.Message;
import dev.deritu.blockgine.logic.Script;
import dev.deritu.blockgine.logic.Talker;
import dev.deritu.blockgine.logic.Tasks;
import dev.deritu.blockgine.plugin.Extensions;
import dev.deritu.blockgine.project.Projects;
import dev.deritu.blockgine.scene.Scene;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The texts of a game that people read, and the files where its author translates them: {@code lang/<code>.json}. */
final class GameTexts {
    /** What a script shows as it is written. One that is put together while it runs has no translation. */
    private static final Pattern SHOW = Pattern.compile("\\bshow\\s*\\(\\s*\"((?:[^\"\\\\]|\\\\.)*)\"\\s*[,)]");

    private GameTexts() {}

    /** All that the levels, the items and the tasks of a game say, in their order. */
    static Set<String> of(Projects.Game game, Extensions extensions) {
        Set<String> texts = new LinkedHashSet<>();
        Path folder = game.folder();
        for (String level : DepthsEditor.saved(folder)) {
            if (!level.equals(DepthsAssets.MAIN)) texts.add(level);
            // As it is played, with what its blueprints, the items and the tasks add.
            texts(DepthsAssets.level(DepthsAssets.open(folder, () -> level, extensions)), texts);
        }
        texts.removeIf(text -> text == null || text.isBlank());
        return texts;
    }

    static void texts(Scene scene, Set<String> into) {
        scene.all(Goal.class).forEach(goal -> into.add(clean(goal.text)));
        for (GameRules rules : scene.all(GameRules.class)) {
            if (rules.coins) into.add(clean(rules.coinName));
            if (rules.energy) into.add(clean(rules.energyName));
        }
        for (Goal goal : scene.all(Goal.class)) for (Goal.Team team : goal.teams) if (team != null) into.add(clean(team.name));
        scene.all(HoldPlace.class).forEach(place -> into.add(clean(place.name)));
        scene.all(Guarded.class).forEach(guarded -> into.add(clean(guarded.name)));
        for (Tasks tasks : scene.all(Tasks.class)) for (Tasks.Task task : tasks.tasks) {
            into.add(task.title.isBlank() ? task.name : task.title);
            into.add(task.text);
            task.steps.forEach(step -> into.add(step.text));
        }
        for (Talker talker : scene.all(Talker.class)) {
            into.add(talker.called());
            talker.lines.forEach(line -> {
                into.add(line.text);
                line.answers.forEach(answer -> into.add(answer.text));
            });
        }
        for (Cutscene cutscene : scene.all(Cutscene.class)) for (Cutscene.Step step : cutscene.steps) {
            if (step.kind != Cutscene.Kind.TEXT) continue;
            into.add(step.who);
            into.add(step.text);
        }
        scene.all(Message.class).forEach(message -> into.add(message.text));
        for (Script script : scene.all(Script.class)) {
            Matcher found = SHOW.matcher(script.text);
            while (found.find()) into.add(found.group(1).replaceAll("\\\\(.)", "$1"));
        }
        for (GameAbility ability : OwnAbilities.of(scene).own()) {
            into.add(ability.name);
            into.add(ability.text);
        }
        OwnFoes foes = OwnFoes.of(scene);
        for (Foe foe : scene.all(Foe.class)) if (foe.boss && foes.find(foe.kind) == null && !OwnFoes.onlySays(foe.entity())) into.add(foe.entity().name);
        for (GameFoe foe : foes.all()) {
            // Only a boss and whoever speaks have their name on screen.
            if (foe.boss || foe.phases.stream().anyMatch(phase -> !clean(phase.text).isEmpty())) into.add(clean(foe.name));
            for (GameFoe.Phase phase : foe.phases) into.add(clean(phase.text));
        }
        for (HeroKind kind : scene.all(HeroKind.class)) {
            into.add(kind.name);
            into.add(kind.text);
        }
        for (GameItem item : scene.all(GameItem.class)) {
            into.add(item.name);
            into.add(item.text);
        }
        for (Advancement advancement : scene.all(Advancement.class)) {
            into.add(advancement.title);
            into.add(advancement.text);
        }
    }

    private static String clean(String text) {
        return text == null ? "" : text.strip();
    }

    /**
     * Writes the file of a language with every text of the game, those without a translation blank. The translations that are there
     * stay. Returns how many are still blank.
     */
    static int write(Path file, Collection<String> texts, Language language) {
        try {
            Map<String, String> all = new LinkedHashMap<>();
            if (Files.isRegularFile(file)) {
                if (Files.size(file) > Language.MAX_FILE) throw new IllegalArgumentException("Damaged translation");
                all.putAll(Language.read(Files.readString(file)));
            }
            // What the engine says already in that language is not asked for.
            for (String text : texts) if (language.tr(text).equals(text)) all.putIfAbsent(text, "");
            Files.createDirectories(file.getParent());
            Path temporary = Files.createTempFile(file.getParent(), "texts", ".tmp");
            Files.writeString(temporary, new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().serializeNulls().create().toJson(all) + "\n", StandardCharsets.UTF_8);
            Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
            return (int) all.values().stream().filter(text -> text == null || text.isBlank()).count();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
