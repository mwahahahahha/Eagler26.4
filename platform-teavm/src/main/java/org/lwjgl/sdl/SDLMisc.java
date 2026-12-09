package org.lwjgl.sdl;

import java.nio.ByteBuffer;

/** Eagler browser SDL stub (web build only). */
public class SDLMisc {

	public static boolean SDL_OpenURL(final CharSequence url) {
		return true;
	}

	public static boolean SDL_OpenURL(final ByteBuffer url) {
		return true;
	}
}
