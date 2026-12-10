package org.lwjgl.sdl;

import java.nio.IntBuffer;

import org.lwjgl.PointerBuffer;

import net.lax1dude.eaglercraft.v1_8.internal.PlatformRuntime;

/**
 * Eagler browser SDL stub (web build only). The browser has one display and one
 * canvas; the real window is created by the WebGL2 backend. The window size is
 * the canvas backing size, not a fixed 854x480: the swapchain is created from
 * this value and the GL viewport uses it, so a fixed size drew the game into
 * the lower-left corner of a larger canvas and moved every GUI hit box.
 */
public class SDLVideo {

	public static final int WINDOW_WIDTH = 854;
	public static final int WINDOW_HEIGHT = 480;

	/** Current canvas backing width, which is what the browser actually shows. */
	public static int getCanvasWidth() {
		return PlatformRuntime.canvas != null ? Math.max(1, PlatformRuntime.canvas.getWidth()) : WINDOW_WIDTH;
	}

	/** Current canvas backing height, which is what the browser actually shows. */
	public static int getCanvasHeight() {
		return PlatformRuntime.canvas != null ? Math.max(1, PlatformRuntime.canvas.getHeight()) : WINDOW_HEIGHT;
	}

	public static IntBuffer SDL_GetDisplays() {
		IntBuffer buffer = IntBuffer.allocate(1);
		buffer.put(0, 1);
		return buffer;
	}

	public static int SDL_GetPrimaryDisplay() {
		return 1;
	}

	public static String SDL_GetDisplayName(final int displayId) {
		return "Browser";
	}

	public static boolean SDL_GetDisplayBounds(final int displayId, final SDL_Rect rect) {
		if (rect != null) {
			rect.x(0).y(0).w(getCanvasWidth()).h(getCanvasHeight());
		}
		return true;
	}

	public static SDL_DisplayMode SDL_GetDesktopDisplayMode(final int displayId) {
		return new SDL_DisplayMode().set(getCanvasWidth(), getCanvasHeight(), 0, 60.0F);
	}

	public static SDL_DisplayMode SDL_GetCurrentDisplayMode(final int displayId) {
		return SDL_GetDesktopDisplayMode(displayId);
	}

	public static PointerBuffer SDL_GetFullscreenDisplayModes(final int displayId) {
		return new PointerBuffer(0);
	}

	public static String SDL_GetCurrentVideoDriver() {
		return "browser";
	}

	public static boolean SDL_GetWindowSizeInPixels(final long window, final IntBuffer width, final IntBuffer height) {
		if (width != null && width.capacity() > 0) {
			width.put(0, getCanvasWidth());
		}
		if (height != null && height.capacity() > 0) {
			height.put(0, getCanvasHeight());
		}
		return true;
	}

	public static boolean SDL_GetWindowPosition(final long window, final IntBuffer x, final IntBuffer y) {
		if (x != null && x.capacity() > 0) {
			x.put(0, 0);
		}
		if (y != null && y.capacity() > 0) {
			y.put(0, 0);
		}
		return true;
	}

	public static long SDL_GetWindowFlags(final long window) {
		return 0L;
	}

	public static float SDL_GetWindowPixelDensity(final long window) {
		return 1.0F;
	}

	public static int SDL_GetDisplayForWindow(final long window) {
		return 1;
	}

	public static SDL_DisplayMode SDL_GetWindowFullscreenMode(final long window) {
		return null;
	}

	public static boolean SDL_SetWindowFullscreenMode(final long window, final SDL_DisplayMode mode) {
		return true;
	}

	public static boolean SDL_GetClosestFullscreenDisplayMode(
			final int displayId, final int width, final int height, final float refresh, final boolean includeHighDensity,
			final SDL_DisplayMode result) {
		if (result != null) {
			result.set(width, height, 0, refresh <= 0.0F ? 60.0F : refresh);
		}
		return true;
	}

	public static boolean SDL_SyncWindow(final long window) {
		return true;
	}

	public static boolean SDL_ShowWindow(final long window) {
		return true;
	}

	public static boolean SDL_RestoreWindow(final long window) {
		return true;
	}

	public static boolean SDL_SetWindowMinimumSize(final long window, final int width, final int height) {
		return true;
	}

	public static boolean SDL_SetWindowMaximumSize(final long window, final int width, final int height) {
		return true;
	}

	public static boolean SDL_SetWindowBordered(final long window, final boolean bordered) {
		return true;
	}

	public static boolean SDL_SetWindowFullscreen(final long window, final boolean fullscreen) {
		return true;
	}

	public static boolean SDL_SetWindowMouseGrab(final long window, final boolean grabbed) {
		return true;
	}

	public static boolean SDL_SetWindowPosition(final long window, final int x, final int y) {
		return true;
	}

	public static boolean SDL_SetWindowSize(final long window, final int width, final int height) {
		return true;
	}

	public static boolean SDL_SetWindowTitle(final long window, final CharSequence title) {
		return true;
	}

	public static boolean SDL_SetWindowIcon(final long window, final SDL_Surface icon) {
		return true;
	}

	public static void SDL_DestroyWindow(final long window) {
	}
}
