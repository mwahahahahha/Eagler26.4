package org.lwjgl.sdl;

/** Eagler browser SDL stub (web build only). */
public class SDL_Surface {

	private final int w;
	private final int h;

	public SDL_Surface(final int w, final int h) {
		this.w = w;
		this.h = h;
	}

	public int w() {
		return this.w;
	}

	public int h() {
		return this.h;
	}

	public void close() {
	}
}
