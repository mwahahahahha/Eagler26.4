package org.lwjgl.sdl;

/** Eagler browser SDL stub (web build only). */
public class SDL_LogOutputFunction {

	private final SDL_LogOutputFunctionI callback;

	private SDL_LogOutputFunction(final SDL_LogOutputFunctionI callback) {
		this.callback = callback;
	}

	public static SDL_LogOutputFunction create(final SDL_LogOutputFunctionI callback) {
		return new SDL_LogOutputFunction(callback);
	}

	public void invoke(final int category, final int priority, final String message) {
		if (this.callback != null) {
			this.callback.invoke(category, priority, message);
		}
	}
}
