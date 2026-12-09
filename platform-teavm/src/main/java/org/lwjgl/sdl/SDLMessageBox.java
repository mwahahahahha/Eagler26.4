package org.lwjgl.sdl;

import java.nio.IntBuffer;

/** Eagler browser SDL stub (web build only). The browser uses window.alert/confirm. */
public class SDLMessageBox {

	public static boolean SDL_ShowMessageBox(final SDL_MessageBoxData data, final IntBuffer buttonId) {
		return false;
	}

	public static boolean SDL_ShowSimpleMessageBox(final int flags, final CharSequence title, final CharSequence message, final long window) {
		return false;
	}
}
