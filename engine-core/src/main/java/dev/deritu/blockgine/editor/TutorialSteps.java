package dev.deritu.blockgine.editor;

import dev.deritu.blockgine.logic.Mover;
import dev.deritu.blockgine.logic.Script;
import dev.deritu.blockgine.logic.SignalUser;
import dev.deritu.blockgine.scene.Component;
import dev.deritu.blockgine.scene.Entity;
import dev.deritu.blockgine.scene.Placed;
import dev.deritu.blockgine.tutorial.Tutorial;
import dev.deritu.blockgine.tutorial.Tutorial.Condition;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.List;
import java.util.Set;
import org.joml.Vector3f;

/** A {@link Tutorial} as steps of the {@link Guide}: what each goal means in this editor. */
public final class TutorialSteps {
    /** The checks of its own that a tutorial may ask for, with the goal {@code host}. */
    private static final Set<String> CHECKS = Set.of("camera-moved", "object-added", "object-deleted", "undone", "saved", "grouped", "blueprint-placed", "gate-connected", "scripts-ok", "panel:signals", "panel:check");

    private TutorialSteps() {}

    /** Throws {@link IllegalArgumentException} for a check that the editor does not have, at once and not in the middle of the tutorial. */
    public static List<Guide.Step> of(Tutorial tutorial) {
        return tutorial.steps().stream().map(step -> {
            check(step.goal());
            String[] places = step.highlight().isEmpty() ? new String[0] : step.highlight().split("\\|");
            return new Guide.Step(step.title(), eyes -> eyes.tr(step.description()),
                    eyes -> places.length == 0 || eyes.placing() ? null : eyes.first(places), eyes -> met(step.goal(), eyes));
        }).toList();
    }

    private static void check(Condition condition) {
        if (condition.type().equals("host") && !CHECKS.contains(condition.of())) throw new IllegalArgumentException("A check that the editor does not have: " + condition.of());
        condition.conditions().forEach(TutorialSteps::check);
    }

    private static boolean met(Condition condition, Guide.Eyes eyes) {
        return switch (condition.type()) {
            case "all" -> condition.conditions().stream().allMatch(part -> met(part, eyes));
            case "any" -> condition.conditions().stream().anyMatch(part -> met(part, eyes));
            case "not" -> !met(condition.conditions().getFirst(), eyes);
            case "event-received" -> eyes.seen(condition.of());
            case "host" -> host(condition.of(), eyes);
            case "object-exists" -> eyes.scene().entities().stream().anyMatch(entity -> entity.name.equalsIgnoreCase(condition.name()));
            case "selection-matches" -> eyes.selected() != null && eyes.selected().name.equalsIgnoreCase(condition.name());
            default -> {
                Entity entity = named(condition.name(), eyes);
                if (entity == null) yield false;
                if (condition.type().equals("component-exists")) yield component(entity, condition.of(), eyes) != null;
                Object now = value(entity, condition, eyes);
                if (now == null) yield false;
                if (condition.type().equals("property-equals")) yield same(now, condition.value());
                yield !same(now, eyes.since(entity.id() + "/" + condition.of() + "/" + condition.property(), now));
            }
        };
    }

    /** One of several with a name is never chosen by guess: only the one that the learner has selected. */
    private static Entity named(String name, Guide.Eyes eyes) {
        List<Entity> all = eyes.scene().entities().stream().filter(entity -> entity.name.equalsIgnoreCase(name)).toList();
        if (all.size() == 1) return all.getFirst();
        return all.contains(eyes.selected()) ? eyes.selected() : null;
    }

    private static Component component(Entity entity, String type, Guide.Eyes eyes) {
        for (Component component : entity.components()) if (type.equals(eyes.type(component))) return component;
        return null;
    }

    /** A value of the object, {@code name} or {@code position}, or one of a component of it. Null when there is no such value. */
    private static Object value(Entity entity, Condition condition, Guide.Eyes eyes) {
        if (condition.of().isEmpty()) return switch (condition.property()) {
            case "name" -> entity.name;
            case "position" -> SceneEditor.position(entity);
            default -> null;
        };
        Component component = component(entity, condition.of(), eyes);
        if (component == null) return null;
        try {
            Field field = component.getClass().getField(condition.property());
            if (Modifier.isStatic(field.getModifiers())) return null;
            Object value = field.get(component);
            return value instanceof Number number ? (Object) number.doubleValue() : value;
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    private static boolean same(Object now, Object wanted) {
        if (now instanceof Double a && wanted instanceof Double b) return Math.abs(a - b) < 0.001;
        if (now instanceof Vector3f a && wanted instanceof Vector3f b) return a.distance(b) < 0.01f;
        return now.equals(wanted);
    }

    private static boolean host(String check, Guide.Eyes eyes) {
        return switch (check) {
            case "camera-moved" -> eyes.turned() && eyes.went();
            case "object-added" -> eyes.placed();
            case "object-deleted" -> eyes.deleted();
            case "undone" -> eyes.undone();
            case "saved" -> eyes.saved();
            case "grouped" -> more(eyes, check, eyes.scene().entities().stream().filter(entity -> entity.parent() != null).count());
            case "blueprint-placed" -> more(eyes, check, eyes.scene().all(Placed.class).size());
            case "gate-connected" -> connected(eyes);
            case "scripts-ok" -> !eyes.scene().all(Script.class).isEmpty() && eyes.scene().all(Script.class).stream().allMatch(script -> script.mistake() == null);
            case "panel:signals" -> eyes.panel().equals("Signals");
            case "panel:check" -> eyes.panel().equals("Check");
            default -> false;
        };
    }

    private static boolean more(Guide.Eyes eyes, String what, long now) {
        return now > (Long) eyes.since(what, now);
    }

    /** Whether something moves when some other object says so. */
    private static boolean connected(Guide.Eyes eyes) {
        for (Mover mover : eyes.scene().all(Mover.class)) {
            List<String> waits = SignalUser.names(mover.on);
            if (eyes.scene().entities().stream().anyMatch(other -> other != mover.entity() && SignalUser.sentBy(other).stream().anyMatch(waits::contains))) return true;
        }
        return false;
    }
}
