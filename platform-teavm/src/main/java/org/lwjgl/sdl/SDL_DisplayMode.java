package org.lwjgl.sdl;

import org.lwjgl.system.MemoryStack;

/** Eagler browser SDL stub (web build only). */
public class SDL_DisplayMode {

	private int w;
	private int h;
	private int format;
	private float refreshRate;

	public static SDL_DisplayMode create(final long address) {
		return new SDL_DisplayMode();
	}

	public static SDL_DisplayMode create() {
		return new SDL_DisplayMode();
	}

	public static SDL_DisplayMode malloc(final MemoryStack stack) {
		return new SDL_DisplayMode();
	}

	public static SDL_DisplayMode malloc() {
		return new SDL_DisplayMode();
	}

	public SDL_DisplayMode set(final int width, final int height, final int pixelFormat, final float refresh) {
		this.w = width;
		this.h = height;
		this.format = pixelFormat;
		this.refreshRate = refresh;
		return this;
	}

	public int w() {
		return this.w;
	}

	public int h() {
		return this.h;
	}

	public int format() {
		return this.format;
	}

	public float refresh_rate() {
		return this.refreshRate;
	}

	public SDL_DisplayMode w(final int value) {
		this.w = value;
		return this;
	}

	public SDL_DisplayMode h(final int value) {
		this.h = value;
		return this;
	}

	public SDL_DisplayMode format(final int value) {
		this.format = value;
		return this;
	}

	public SDL_DisplayMode refresh_rate(final float value) {
		this.refreshRate = value;
		return this;
	}
}
