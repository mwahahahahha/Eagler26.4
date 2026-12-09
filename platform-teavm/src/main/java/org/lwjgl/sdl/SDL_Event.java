package org.lwjgl.sdl;

import org.lwjgl.system.MemoryStack;

/**
 * Eagler browser SDL stub (web build only). SDL_PollEvent always returns false,
 * so the fields are only read when a caller inspects an empty event.
 */
public class SDL_Event {

	private int type;
	private final SDL_KeyboardEvent key = new SDL_KeyboardEvent();
	private final SDL_MouseButtonEvent button = new SDL_MouseButtonEvent();
	private final SDL_MouseMotionEvent motion = new SDL_MouseMotionEvent();
	private final SDL_MouseWheelEvent wheel = new SDL_MouseWheelEvent();
	private final SDL_TextInputEvent text = new SDL_TextInputEvent();
	private final SDL_TextEditingEvent edit = new SDL_TextEditingEvent();
	private final SDL_WindowEvent window = new SDL_WindowEvent();
	private final SDL_DisplayEvent display = new SDL_DisplayEvent();
	private final SDL_DropEvent drop = new SDL_DropEvent();

	public static SDL_Event malloc() {
		return new SDL_Event();
	}

	public static SDL_Event malloc(final MemoryStack stack) {
		return new SDL_Event();
	}

	public static SDL_Event calloc() {
		return new SDL_Event();
	}

	public static SDL_Event calloc(final MemoryStack stack) {
		return new SDL_Event();
	}

	public int type() {
		return this.type;
	}

	public SDL_KeyboardEvent key() {
		return this.key;
	}

	public SDL_MouseButtonEvent button() {
		return this.button;
	}

	public SDL_MouseMotionEvent motion() {
		return this.motion;
	}

	public SDL_MouseWheelEvent wheel() {
		return this.wheel;
	}

	public SDL_TextInputEvent text() {
		return this.text;
	}

	public SDL_TextEditingEvent edit() {
		return this.edit;
	}

	public SDL_WindowEvent window() {
		return this.window;
	}

	public SDL_DisplayEvent display() {
		return this.display;
	}

	public SDL_DropEvent drop() {
		return this.drop;
	}

	public void close() {
	}
}
