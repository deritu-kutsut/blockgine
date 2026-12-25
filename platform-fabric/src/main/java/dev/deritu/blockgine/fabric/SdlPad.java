package dev.deritu.blockgine.fabric;

import dev.deritu.blockgine.input.Keys;
import dev.deritu.blockgine.input.Pad;
import java.nio.IntBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.lwjgl.sdl.SDLGamepad;
import org.lwjgl.sdl.SDLInit;
import org.lwjgl.sdl.SDLJoystick;
import org.lwjgl.sdl.SDLStdinc;

/**
 * The gamepads of the computer, through the SDL that Minecraft already brings for its window. Everything runs in the thread that draws, which is the
 * one of the window. Minecraft hears nothing of them: it does not get their events.
 */
final class SdlPad implements Pad, AutoCloseable {
    /** By the order of {@link Button}. The triggers are axes, and are filled by who reads the state. */
    private static final int[] BUTTONS = {SDLGamepad.SDL_GAMEPAD_BUTTON_SOUTH, SDLGamepad.SDL_GAMEPAD_BUTTON_EAST, SDLGamepad.SDL_GAMEPAD_BUTTON_WEST, SDLGamepad.SDL_GAMEPAD_BUTTON_NORTH, SDLGamepad.SDL_GAMEPAD_BUTTON_BACK, SDLGamepad.SDL_GAMEPAD_BUTTON_START,
            SDLGamepad.SDL_GAMEPAD_BUTTON_LEFT_STICK, SDLGamepad.SDL_GAMEPAD_BUTTON_RIGHT_STICK, SDLGamepad.SDL_GAMEPAD_BUTTON_LEFT_SHOULDER, SDLGamepad.SDL_GAMEPAD_BUTTON_RIGHT_SHOULDER,
            SDLGamepad.SDL_GAMEPAD_BUTTON_DPAD_UP, SDLGamepad.SDL_GAMEPAD_BUTTON_DPAD_DOWN, SDLGamepad.SDL_GAMEPAD_BUTTON_DPAD_LEFT, SDLGamepad.SDL_GAMEPAD_BUTTON_DPAD_RIGHT, -1, -1,
            SDLGamepad.SDL_GAMEPAD_BUTTON_RIGHT_PADDLE1, SDLGamepad.SDL_GAMEPAD_BUTTON_LEFT_PADDLE1, SDLGamepad.SDL_GAMEPAD_BUTTON_RIGHT_PADDLE2, SDLGamepad.SDL_GAMEPAD_BUTTON_LEFT_PADDLE2};
    /** Reads between two looks for new ones, and how many are listened to at once. */
    private static final int LOOK = 60, MOST = 4;
    private static final float WHOLE = 32767;

    private final long[] open = new long[MOST];
    private final int[] ids = new int[MOST];
    private int many, current, wait;
    private boolean begun, works;
    private Keys.Style style = Keys.Style.LETTERS;

    private void begin() {
        begun = true;
        works = SDLInit.SDL_InitSubSystem(SDLInit.SDL_INIT_GAMEPAD);
        if (!works) {
            BlockgineClient.LOG.warn("There are no gamepads: SDL did not begin with them");
            return;
        }
        SDLGamepad.SDL_SetGamepadEventsEnabled(false);
        SDLJoystick.SDL_SetJoystickEventsEnabled(false);
    }

    @Override
    public boolean read(State state) {
        if (!begun) begin();
        if (!works) return false;
        SDLGamepad.SDL_UpdateGamepads();
        for (int i = many - 1; i >= 0; i--) if (!SDLGamepad.SDL_GamepadConnected(open[i])) remove(i);
        if (--wait <= 0) look();
        if (many == 0) return false;
        // The last one that somebody touched, and never one after the other while both have a button held.
        if (!touched(open[current])) for (int i = 0; i < many; i++) {
            if (i == current || !touched(open[i])) continue;
            use(i);
            break;
        }
        long pad = open[current];
        for (int i = 0; i < BUTTONS.length; i++) state.down[i] = BUTTONS[i] >= 0 && SDLGamepad.SDL_GetGamepadButton(pad, BUTTONS[i]);
        state.leftX = axis(pad, SDLGamepad.SDL_GAMEPAD_AXIS_LEFTX);
        state.leftY = axis(pad, SDLGamepad.SDL_GAMEPAD_AXIS_LEFTY);
        state.rightX = axis(pad, SDLGamepad.SDL_GAMEPAD_AXIS_RIGHTX);
        state.rightY = axis(pad, SDLGamepad.SDL_GAMEPAD_AXIS_RIGHTY);
        state.leftTrigger = axis(pad, SDLGamepad.SDL_GAMEPAD_AXIS_LEFT_TRIGGER);
        state.rightTrigger = axis(pad, SDLGamepad.SDL_GAMEPAD_AXIS_RIGHT_TRIGGER);
        state.style = style;
        return true;
    }

    private static float axis(long pad, int axis) {
        return Math.max(-1, SDLGamepad.SDL_GetGamepadAxis(pad, axis) / WHOLE);
    }

    private static boolean touched(long pad) {
        for (int button : BUTTONS) if (button >= 0 && SDLGamepad.SDL_GetGamepadButton(pad, button)) return true;
        return false;
    }

    private void use(int at) {
        current = at;
        style = switch (SDLGamepad.SDL_GetGamepadButtonLabel(open[at], SDLGamepad.SDL_GAMEPAD_BUTTON_SOUTH)) {
            case SDLGamepad.SDL_GAMEPAD_BUTTON_LABEL_CROSS -> Keys.Style.SHAPES;
            case SDLGamepad.SDL_GAMEPAD_BUTTON_LABEL_B -> Keys.Style.NINTENDO;
            default -> Keys.Style.LETTERS;
        };
    }

    private void look() {
        wait = LOOK;
        IntBuffer found = SDLGamepad.SDL_GetGamepads();
        if (found == null) return;
        for (int i = found.position(); i < found.limit() && many < MOST; i++) {
            int id = found.get(i);
            boolean known = false;
            for (int at = 0; at < many; at++) known |= ids[at] == id;
            long pad = known ? 0 : SDLGamepad.SDL_OpenGamepad(id);
            if (pad == 0) continue;
            ids[many] = id;
            open[many++] = pad;
            if (many == 1) use(0);
            BlockgineClient.LOG.info("Gamepad: {}", SDLGamepad.SDL_GetGamepadName(pad));
        }
        SDLStdinc.SDL_free(found);
    }

    @Override
    public Trouble trouble() {
        if (!begun) return Trouble.NONE;
        if (!works) return Trouble.CLOSED;
        // With a good one nobody needs to hear of the pedals next to it.
        return many == 0 && !controllers(false).isEmpty() ? Trouble.UNKNOWN : Trouble.NONE;
    }

    /** What is connected, by its kind and the numbers of its maker. Never by its name, because some have the one of their owner. */
    List<String> connected() {
        if (!begun || !works) return List.of();
        List<String> all = controllers(true);
        all.addAll(controllers(false));
        return all;
    }

    /** Either those that SDL knows how to read, or the others. */
    private static List<String> controllers(boolean known) {
        List<String> all = new ArrayList<>();
        IntBuffer found = SDLJoystick.SDL_GetJoysticks();
        if (found == null) return all;
        for (int i = found.position(); i < found.limit(); i++) {
            int id = found.get(i);
            if (SDLGamepad.SDL_IsGamepad(id) != known) continue;
            String kind = known ? SDLGamepad.SDL_GetGamepadStringForType(SDLGamepad.SDL_GetGamepadTypeForID(id)) : "not known, of kind " + SDLJoystick.SDL_GetJoystickTypeForID(id);
            all.add(kind + " " + String.format(Locale.ROOT, "%04x:%04x", SDLJoystick.SDL_GetJoystickVendorForID(id) & 0xFFFF, SDLJoystick.SDL_GetJoystickProductForID(id) & 0xFFFF));
        }
        SDLStdinc.SDL_free(found);
        return all;
    }

    private void remove(int at) {
        SDLGamepad.SDL_CloseGamepad(open[at]);
        many--;
        open[at] = open[many];
        ids[at] = ids[many];
        if (many > 0) use(at == current ? 0 : current == many ? at : current);
        else current = 0;
    }

    @Override
    public void close() {
        while (many > 0) remove(many - 1);
        if (works) SDLInit.SDL_QuitSubSystem(SDLInit.SDL_INIT_GAMEPAD);
        begun = works = false;
    }
}
