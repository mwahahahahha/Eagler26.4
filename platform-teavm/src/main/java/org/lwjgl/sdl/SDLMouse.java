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
		// The browser wants Pointer Lock for relative mouse input. The old Eagler
		// input layer owns that request (and retries it on a real click), so bridge
		// the SDL call into it instead of faking success.
		net.lax1dude.eaglercraft.v1_8.internal.PlatformInput.mouseSetGrabbed(enabled);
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
