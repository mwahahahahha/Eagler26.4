package org.lwjgl.sdl;

import java.nio.ByteBuffer;

/** Eagler browser SDL stub (web build only). Eagler uses the browser clipboard API. */
public class SDLClipboard {

	public static String SDL_GetClipboardText() {
		return "";
	}

	public static boolean SDL_SetClipboardText(final CharSequence text) {
		return true;
	}

	public static boolean SDL_SetClipboardText(final ByteBuffer text) {
		return true;
	}
}
