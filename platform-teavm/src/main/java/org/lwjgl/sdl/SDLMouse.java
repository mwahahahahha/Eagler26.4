package org.lwjgl.sdl;

import java.nio.FloatBuffer;

/** Eagler browser SDL stub (web build only). Browser input arrives through Eagler. */
public class SDLMouse {

	public static long SDL_CreateSystemCursor(final int shape) {
		return 1L;
	}

	public static long SDL_GetDefaultCursor() {
		return 1L;
	}

	public static boolean SDL_SetCursor(final long cursor) {
		return true;
	}

	public static boolean SDL_ShowCursor() {
		return true;
	}

	public static boolean SDL_HideCursor() {
		return true;
	}

	public static boolean SDL_SetWindowRelativeMouseMode(final long window, final boolean enabled) {
		return true;
	}

	public static void SDL_WarpMouseInWindow(final long window, final float x, final float y) {
	}

	public static int SDL_GetMouseState(final FloatBuffer x, final FloatBuffer y) {
		if (x != null && x.capacity() > 0) {
			x.put(0, 0.0F);
		}
		if (y != null && y.capacity() > 0) {
			y.put(0, 0.0F);
		}
		return 0;
	}

	public static int SDL_GetGlobalMouseState(final FloatBuffer x, final FloatBuffer y) {
		return SDL_GetMouseState(x, y);
	}
}
