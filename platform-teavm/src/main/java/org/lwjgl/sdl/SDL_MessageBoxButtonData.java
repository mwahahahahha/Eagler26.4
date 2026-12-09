package org.lwjgl.sdl;

import java.nio.ByteBuffer;

import org.lwjgl.system.MemoryStack;
import org.lwjgl.system.Struct;

/** Eagler browser SDL stub (web build only). */
public class SDL_MessageBoxButtonData extends Struct {

	public static Buffer calloc(final int count, final MemoryStack stack) {
		return new Buffer(count);
	}

	public SDL_MessageBoxButtonData buttonID(final int value) {
		return this;
	}

	public SDL_MessageBoxButtonData text(final ByteBuffer value) {
		return this;
	}

	public static class Buffer {

		private final SDL_MessageBoxButtonData[] entries;

		Buffer(final int count) {
			this.entries = new SDL_MessageBoxButtonData[count];
			for (int i = 0; i < count; i++) {
				this.entries[i] = new SDL_MessageBoxButtonData();
			}
		}

		public Struct get(final int index) {
			return this.entries[index];
		}
	}
}
