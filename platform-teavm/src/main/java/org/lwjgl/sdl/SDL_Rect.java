package org.lwjgl.sdl;

import org.lwjgl.system.MemoryStack;

/** Eagler browser SDL stub (web build only). */
public class SDL_Rect {

	private int x;
	private int y;
	private int w;
	private int h;

	public static SDL_Rect malloc(final MemoryStack stack) {
		return new SDL_Rect();
	}

	public static SDL_Rect malloc() {
		return new SDL_Rect();
	}

	public static Buffer malloc(final int count, final MemoryStack stack) {
		return new Buffer(count);
	}

	public int x() {
		return this.x;
	}

	public int y() {
		return this.y;
	}

	public int w() {
		return this.w;
	}

	public int h() {
		return this.h;
	}

	public SDL_Rect x(final int value) {
		this.x = value;
		return this;
	}

	public SDL_Rect y(final int value) {
		this.y = value;
		return this;
	}

	public SDL_Rect w(final int value) {
		this.w = value;
		return this;
	}

	public SDL_Rect h(final int value) {
		this.h = value;
		return this;
	}

	public static class Buffer {

		private final SDL_Rect[] entries;

		Buffer(final int count) {
			this.entries = new SDL_Rect[count];
			for (int i = 0; i < count; i++) {
				this.entries[i] = new SDL_Rect();
			}
		}

		public SDL_Rect get(final int index) {
			return this.entries[index];
		}

		public Buffer x(final int value) {
			this.entries[0].x = value;
			return this;
		}

		public Buffer y(final int value) {
			this.entries[0].y = value;
			return this;
		}

		public Buffer w(final int value) {
			this.entries[0].w = value;
			return this;
		}

		public Buffer h(final int value) {
			this.entries[0].h = value;
			return this;
		}
	}
}
