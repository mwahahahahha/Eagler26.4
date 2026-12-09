package org.lwjgl.sdl;

import java.nio.ByteBuffer;

/** Eagler browser SDL stub (web build only). Window icons are ignored. */
public class SDLSurface {

	public static SDL_Surface SDL_CreateSurfaceFrom(final int width, final int height, final int format, final ByteBuffer pixels, final int pitch) {
		return new SDL_Surface(width, height);
	}

	public static void SDL_DestroySurface(final SDL_Surface surface) {
	}

	public static boolean SDL_AddSurfaceAlternateImage(final SDL_Surface surface, final SDL_Surface image) {
		return true;
	}
}
