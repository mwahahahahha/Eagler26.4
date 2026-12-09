package org.lwjgl.sdl;

import java.nio.ByteBuffer;

/** Eagler browser SDL stub (web build only). Browser input arrives through Eagler. */
public class SDLKeyboard {

	private static final ByteBuffer KEY_STATE = ByteBuffer.allocate(512);

	public static ByteBuffer SDL_GetKeyboardState() {
		return KEY_STATE;
	}

	public static short SDL_GetModState() {
		return 0;
	}

	public static int SDL_GetKeyFromScancode(final int scancode, final short modstate, final boolean keyEvent) {
		return 0;
	}

	public static String SDL_GetKeyName(final int keycode) {
		return "";
	}

	public static boolean SDL_StartTextInput(final long window) {
		return true;
	}

	public static boolean SDL_StopTextInput(final long window) {
		return true;
	}

	public static boolean SDL_ClearComposition(final long window) {
		return true;
	}

	public static boolean SDL_SetTextInputArea(final long window, final SDL_Rect.Buffer rect, final int cursor) {
		return true;
	}
}
