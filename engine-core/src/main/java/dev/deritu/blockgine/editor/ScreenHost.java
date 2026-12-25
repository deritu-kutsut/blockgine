package dev.deritu.blockgine.editor;

import dev.deritu.blockgine.ui.Bindings;
import dev.deritu.blockgine.ui.UiDocument;
import dev.deritu.blockgine.ui.UiPainter;
import dev.deritu.blockgine.ui.UiView;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/** What a game tells the editor about the screens that its author may design, such as its HUD. The names are keys for {@link dev.deritu.blockgine.core.Language#tr}. */
public interface ScreenHost {
    /** Something that a match goes through, with an example of all the data that a design reads. The first one of a screen is the usual one. */
    record Moment(String name, Bindings data) {}

    /** An element that only has a place in a design, because the game draws it. {@code element} is what it has to be called, and its size is in pixels of Minecraft. */
    record Special(String element, String name, String about, int width, int height) {}

    /** A part of the screen that the game draws on, which no element should cover. */
    record Zone(String name, UiView.Rect box) {}

    List<String> screens();

    /** The page opens. What the game is like may have changed since the last time. */
    void open();

    /** Why this game does not have some data, or the place of a {@link Special}, as a whole sentence, or null when it has it. */
    String lacks(String what);

    /** The elements that the players of this game never see, with the reason. They stay in the file, because the game may change. */
    Map<Integer, String> lost(String screen, UiDocument design);

    /** The design as the players of this game see it. It may be the same object. */
    UiDocument fitted(String screen, UiDocument design);

    /** The file of the game as it is on the disk, or null without one. Throws {@link IllegalArgumentException} when it cannot be read. */
    String read(String screen);

    /** The one that comes with the game. */
    String normal(String screen);

    /** In order with the other things that are saved: see {@link EditorHost#written}. A null takes the file away. With {@code keep} the one that is there now stays as a copy. */
    void save(String screen, String text, boolean keep);

    /** Why the game would not use such a design, for {@link dev.deritu.blockgine.core.Language#sentence}, or null when it would. */
    String wrong(String screen, String text);

    List<String> actions(String screen);

    /** The data of this type that a design may read, also what this game {@link #lacks}. With {@link Object} all of them. */
    List<String> data(String screen, Class<?> type);

    /** What people call an action, a piece of data or a look, already in their language. */
    String name(String choice);

    /** The looks for this kind of element, as Lienzo UI calls it, the usual ones first. */
    List<String> looks(String kind);

    /** The picture of a look for {@link UiPainter#image}, or null. */
    String sign(String look);

    List<Special> specials(String screen);

    List<Moment> moments(String screen);

    /** The files with a picture that the game has for its screens. */
    List<String> pictures();

    /** What the painter calls the picture in this file, or null when there is none or it is still being read. */
    String image(String file);

    /** Takes a picture into the game and returns the name of its file. Throws {@link IllegalArgumentException} with the reason when it cannot. */
    String add(Path file);

    /** Goes up when what {@link #pictures} and {@link #image} say is another thing. */
    int version();

    /** Draws what the game puts over a design, on a screen of this size where each pixel of Minecraft takes {@code pixel}. */
    void over(UiPainter painter, String screen, UiView view, float width, float height, float pixel);

    /** The parts of such a screen that the game draws on in this moment. */
    List<Zone> zones(String screen, Moment moment, UiView view, float width, float height, float pixel);

    /** What the players would miss in this design, in its usual moment, as whole sentences. */
    List<String> misses(String screen, UiView view);

    /** What the players would get from this action, to say it while the design is tried in the editor, or null when it ends the trial. With an empty action, null means that this screen is only tried in a match. */
    String tried(String screen, String action);
}
