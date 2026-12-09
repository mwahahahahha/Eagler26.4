package org.lwjgl.sdl;

import java.nio.ByteBuffer;

import org.lwjgl.system.MemoryStack;

/** Eagler browser SDL stub (web build only). */
public class SDL_MessageBoxData {

	public static SDL_MessageBoxData calloc(final MemoryStack stack) {
		return new SDL_MessageBoxData();
	}

	public SDL_MessageBoxData flags(final int value) {
		return this;
	}

	public SDL_MessageBoxData title(final ByteBuffer value) {
		return this;
	}

	public SDL_MessageBoxData message(final ByteBuffer value) {
		return this;
	}

	public SDL_MessageBoxData buttons(final SDL_MessageBoxButtonData.Buffer value) {
		return this;
	}
}
