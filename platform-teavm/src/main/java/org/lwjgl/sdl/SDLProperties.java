package org.lwjgl.sdl;

import java.nio.ByteBuffer;

/** Eagler browser SDL stub (web build only). */
public class SDLProperties {

	public static long SDL_GetPointerProperty(final int props, final CharSequence name, final long defaultValue) {
		return defaultValue;
	}

	public static long SDL_GetPointerProperty(final int props, final ByteBuffer name, final long defaultValue) {
		return defaultValue;
	}
}
