package org.lwjgl.sdl;

/** Eagler browser SDL stub (web build only). */
public class SDLInit {

	public static boolean SDL_Init(final int flags) {
		return true;
	}

	public static void SDL_Quit() {
	}

	public static boolean SDL_SetAppMetadataProperty(final CharSequence name, final CharSequence value) {
		return true;
	}
}
