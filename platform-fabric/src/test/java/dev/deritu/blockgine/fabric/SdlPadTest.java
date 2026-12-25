package dev.deritu.blockgine.fabric;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.deritu.blockgine.input.Pad;
import org.junit.jupiter.api.Test;
import org.lwjgl.sdl.SDLGamepad;
import org.lwjgl.sdl.SDLHints;
import org.lwjgl.sdl.SDLInit;
import org.lwjgl.sdl.SDLJoystick;
import org.lwjgl.sdl.SDL_VirtualJoystickDesc;
import org.lwjgl.system.MemoryStack;

/** A gamepad that only exists inside SDL, read by the same code as the real ones. */
class SdlPadTest {
    private static int attach() {
        try (MemoryStack stack = MemoryStack.stackPush()) {
            SDL_VirtualJoystickDesc made = SDL_VirtualJoystickDesc.calloc(stack);
            SDLJoystick.SDL_INIT_INTERFACE(made);
            made.type((short) SDLJoystick.SDL_JOYSTICK_TYPE_GAMEPAD).naxes((short) SDLGamepad.SDL_GAMEPAD_AXIS_COUNT).name(stack.UTF8("Pretended")).nbuttons((short) SDLGamepad.SDL_GAMEPAD_BUTTON_COUNT);
            return SDLJoystick.SDL_AttachVirtualJoystick(made);
        }
    }

    @Test
    void twoGamepadsWithAButtonHeldDoNotTakeTurns() {
        SDLHints.SDL_SetHint(SDLHints.SDL_HINT_JOYSTICK_ALLOW_BACKGROUND_EVENTS, "1");
        assertTrue(SDLInit.SDL_InitSubSystem(SDLInit.SDL_INIT_GAMEPAD));
        int first = attach(), second = attach();
        Pad.State state = new Pad.State();
        SdlPad pad = new SdlPad();
        try {
            assertTrue(pad.read(state));
            long one = SDLJoystick.SDL_GetJoystickFromID(first), other = SDLJoystick.SDL_GetJoystickFromID(second);
            SDLJoystick.SDL_SetJoystickVirtualButton(one, SDLGamepad.SDL_GAMEPAD_BUTTON_SOUTH, true);
            pad.read(state);
            pad.read(state);
            assertTrue(state.down[Pad.Button.A.ordinal()]);
            SDLJoystick.SDL_SetJoystickVirtualButton(other, SDLGamepad.SDL_GAMEPAD_BUTTON_EAST, true);
            for (int i = 0; i < 6; i++) {
                pad.read(state);
                assertTrue(state.down[Pad.Button.A.ordinal()] && !state.down[Pad.Button.B.ordinal()], "frame " + i);
            }
            SDLJoystick.SDL_SetJoystickVirtualButton(one, SDLGamepad.SDL_GAMEPAD_BUTTON_SOUTH, false);
            pad.read(state);
            pad.read(state);
            assertTrue(state.down[Pad.Button.B.ordinal()], "the other one plays once this one is let go");
        } finally {
            pad.close();
            SDLJoystick.SDL_DetachVirtualJoystick(first);
            SDLJoystick.SDL_DetachVirtualJoystick(second);
            SDLInit.SDL_QuitSubSystem(SDLInit.SDL_INIT_GAMEPAD);
        }
    }

    @Test
    void aGamepadIsReadFoundAndLost() {
        // Without a window SDL would not listen to any.
        SDLHints.SDL_SetHint(SDLHints.SDL_HINT_JOYSTICK_ALLOW_BACKGROUND_EVENTS, "1");
        assertTrue(SDLInit.SDL_InitSubSystem(SDLInit.SDL_INIT_GAMEPAD));
        int id = attach();
        assertTrue(id != 0);
        Pad.State state = new Pad.State();
        SdlPad pad = new SdlPad();
        try {
            assertTrue(pad.read(state));
            long joystick = SDLJoystick.SDL_GetJoystickFromID(id);
            assertTrue(joystick != 0, "it is open");
            SDLJoystick.SDL_SetJoystickVirtualButton(joystick, SDLGamepad.SDL_GAMEPAD_BUTTON_SOUTH, true);
            SDLJoystick.SDL_SetJoystickVirtualButton(joystick, SDLGamepad.SDL_GAMEPAD_BUTTON_DPAD_LEFT, true);
            SDLJoystick.SDL_SetJoystickVirtualAxis(joystick, SDLGamepad.SDL_GAMEPAD_AXIS_LEFTX, (short) -32768);
            SDLJoystick.SDL_SetJoystickVirtualAxis(joystick, SDLGamepad.SDL_GAMEPAD_AXIS_RIGHTY, (short) 16384);
            SDLJoystick.SDL_SetJoystickVirtualAxis(joystick, SDLGamepad.SDL_GAMEPAD_AXIS_RIGHT_TRIGGER, (short) 32767);
            assertTrue(pad.read(state));
            assertTrue(state.down[Pad.Button.A.ordinal()] && state.down[Pad.Button.LEFT.ordinal()]);
            assertFalse(state.down[Pad.Button.B.ordinal()] || state.down[Pad.Button.START.ordinal()]);
            assertEquals(-1, state.leftX);
            assertEquals(0.5f, state.rightY, 0.01f);
            assertEquals(1, state.rightTrigger);
            SDLJoystick.SDL_DetachVirtualJoystick(id);
            assertFalse(pad.read(state), "it was unplugged");
        } finally {
            pad.close();
            SDLInit.SDL_QuitSubSystem(SDLInit.SDL_INIT_GAMEPAD);
        }
    }

    /** Something with buttons that nobody has described. The player is told, and the report says what it is. */
    @Test
    void aControllerThatSdlDoesNotKnowIsFound() {
        SDLHints.SDL_SetHint(SDLHints.SDL_HINT_JOYSTICK_ALLOW_BACKGROUND_EVENTS, "1");
        assertTrue(SDLInit.SDL_InitSubSystem(SDLInit.SDL_INIT_GAMEPAD));
        int odd, good = 0;
        try (MemoryStack stack = MemoryStack.stackPush()) {
            SDL_VirtualJoystickDesc made = SDL_VirtualJoystickDesc.calloc(stack);
            SDLJoystick.SDL_INIT_INTERFACE(made);
            made.type((short) SDLJoystick.SDL_JOYSTICK_TYPE_UNKNOWN).vendor_id((short) 0x9123).product_id((short) 0x0042).naxes((short) 2).name(stack.UTF8("Stick of Ana")).nbuttons((short) 9);
            odd = SDLJoystick.SDL_AttachVirtualJoystick(made);
        }
        SdlPad pad = new SdlPad();
        try {
            assertEquals(Pad.Trouble.NONE, pad.trouble(), "nobody looked yet");
            assertFalse(pad.read(new Pad.State()));
            assertEquals(Pad.Trouble.UNKNOWN, pad.trouble());
            assertTrue(pad.connected().stream().anyMatch(each -> each.startsWith("not known") && each.endsWith("9123:0042")), pad.connected()::toString);
            assertFalse(pad.connected().toString().contains("Ana"), "some have the name of their owner");
            good = attach();
            for (int i = 0; i < 130; i++) pad.read(new Pad.State());
            assertEquals(Pad.Trouble.NONE, pad.trouble(), "with a good one nobody needs to hear of the other");
        } finally {
            pad.close();
            SDLJoystick.SDL_DetachVirtualJoystick(odd);
            if (good != 0) SDLJoystick.SDL_DetachVirtualJoystick(good);
            SDLInit.SDL_QuitSubSystem(SDLInit.SDL_INIT_GAMEPAD);
        }
    }
}
