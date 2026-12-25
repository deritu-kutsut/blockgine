/*
 * The tutorial format is that of Tutorlume (https://github.com/deritu-kutsut/Tutorlume), read here by the smallest Java host of it.
 *
 * MIT License
 *
 * Copyright (c) 2026 Dalytria Studio
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy of this software and associated documentation files
 * (the "Software"), to deal in the Software without restriction, including without limitation the rights to use, copy, modify, merge,
 * publish, distribute, sublicense, and/or sell copies of the Software, and to permit persons to whom the Software is furnished to do so,
 * subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF
 * MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT HOLDERS BE LIABLE
 * FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM, OUT OF OR IN CONNECTION
 * WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
 */
package dev.deritu.blockgine.tutorial;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * One tutorial of Tutorlume, schema 1.0. Its texts are the English ones, which the interface translates as any other. Only what the
 * editor can honour is read: a step needs a goal, and a file with anything else (branches, actions, levels) is refused, not half read.
 */
public record Tutorial(String id, String title, List<Step> steps) {
    /** {@code highlight} is empty, or the English names of buttons and lines, the first on screen of which gets a frame: {@code Share game|Levels}. */
    public record Step(String id, String title, String description, String highlight, Condition goal) {}

    /** {@code name} is the object, {@code of} a component, event or check, and {@code value} a text, number or yes or no. What a type has not is empty or null. */
    public record Condition(String type, String name, String of, String property, Object value, List<Condition> conditions) {}

    /** Every condition of the format that is read. */
    private static final Set<String> TYPES = Set.of("selection-matches", "object-exists", "component-exists", "property-equals", "property-changed", "event-received", "host", "all", "any", "not");

    /** Throws {@link IllegalArgumentException} with what is wrong. */
    public static Tutorial read(String json) {
        try {
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();
            only(root, "$schema", "schemaVersion", "id", "title", "description", "version", "steps");
            if (!"1.0".equals(text(root, "schemaVersion"))) throw new IllegalArgumentException("Not the schema 1.0 of Tutorlume");
            List<Step> steps = new ArrayList<>();
            Set<String> ids = new HashSet<>();
            for (JsonElement element : root.getAsJsonArray("steps")) {
                JsonObject step = element.getAsJsonObject();
                only(step, "id", "title", "description", "highlight", "goal");
                String id = text(step, "id");
                if (!ids.add(id)) throw new IllegalArgumentException("Two steps are called " + id);
                if (!step.has("goal")) throw new IllegalArgumentException("The step " + id + " has no goal");
                steps.add(new Step(id, text(step, "title"), text(step, "description"), optional(step, "highlight"), condition(step.getAsJsonObject("goal"))));
            }
            if (steps.isEmpty()) throw new IllegalArgumentException("A tutorial needs a step");
            return new Tutorial(text(root, "id"), text(root, "title"), List.copyOf(steps));
        } catch (JsonParseException | IllegalStateException | NullPointerException | ClassCastException e) {
            throw new IllegalArgumentException("Damaged tutorial", e);
        }
    }

    private static Condition condition(JsonObject from) {
        String type = text(from, "type");
        if (!TYPES.contains(type)) throw new IllegalArgumentException("A goal that the editor cannot check: " + type);
        only(from, "type", "object", "component", "property", "value", "event", "check", "conditions", "condition");
        List<Condition> conditions = new ArrayList<>();
        if (type.equals("not")) conditions.add(condition(from.getAsJsonObject("condition")));
        if (type.equals("all") || type.equals("any")) {
            for (JsonElement element : from.getAsJsonArray("conditions")) conditions.add(condition(element.getAsJsonObject()));
            if (conditions.isEmpty()) throw new IllegalArgumentException("Nothing to check in " + type);
        }
        boolean object = type.startsWith("property-") || type.startsWith("object-") || type.startsWith("component-") || type.startsWith("selection-");
        String of = switch (type) {
            case "event-received" -> text(from, "event");
            case "host" -> text(from, "check");
            case "component-exists" -> text(from, "component");
            default -> optional(from, "component");
        };
        Object value = null;
        if (type.equals("property-equals")) {
            JsonPrimitive primitive = from.getAsJsonPrimitive("value");
            value = primitive.isNumber() ? (Object) primitive.getAsDouble() : primitive.isBoolean() ? (Object) primitive.getAsBoolean() : primitive.getAsString();
        }
        return new Condition(type, object ? text(from.getAsJsonObject("object"), "name") : "", of, type.startsWith("property-") ? text(from, "property") : "", value, List.copyOf(conditions));
    }

    private static String text(JsonObject from, String field) {
        String text = from.get(field).getAsString();
        if (text.isBlank()) throw new IllegalArgumentException("Empty " + field);
        return text;
    }

    private static String optional(JsonObject from, String field) {
        return from.has(field) ? from.get(field).getAsString() : "";
    }

    private static void only(JsonObject object, String... fields) {
        for (String field : object.keySet()) if (!List.of(fields).contains(field)) throw new IllegalArgumentException("A part of a tutorial that the editor does not have: " + field);
    }
}
