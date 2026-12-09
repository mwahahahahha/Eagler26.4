package org.lwjgl.sdl;

/** Eagler browser SDL stub (web build only). Browser input arrives through Eagler, not SDL. */
public class SDLEvents {

	public static boolean SDL_PollEvent(final SDL_Event event) {
		return false;
	}

	public static void SDL_PumpEvents() {
	}

	public static void SDL_FlushEvents(final int minType, final int maxType) {
	}

	public static long SDL_GetWindowFromEvent(final SDL_Event event) {
		return 0L;
	}
}
