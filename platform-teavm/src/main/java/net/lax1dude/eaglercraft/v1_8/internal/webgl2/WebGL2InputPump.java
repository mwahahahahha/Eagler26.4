/*
 * Copyright (c) 2026 lax1dude / Eagler 26.4. All Rights Reserved.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
 * ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
 * WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE DISCLAIMED.
 */

package net.lax1dude.eaglercraft.v1_8.internal.webgl2;

import net.lax1dude.eaglercraft.v1_8.internal.PlatformInput;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonInfo;
import com.mojang.blaze3d.platform.Window;

/**
 * The browser listeners in PlatformInput only fill event queues. Nothing in the
 * 26.4 client reads those queues, so no click and no key press ever reached a
 * screen. This bridge drains both queues once a frame and calls the same
 * handlers the desktop GLFW callbacks would call.
 */
public final class WebGL2InputPump {

	private static final int PRESS = 1;
	private static final int RELEASE = 0;

	// TEMPORARY: prints why a click is or is not handled. Remove once the
	// browser click path is proven on the live build.
	private static final boolean DIAGNOSTICS = true;

	private static boolean havePosition = false;
	private static double lastX = 0.0D;
	private static double lastY = 0.0D;
	private static boolean loggedFailure = false;
	private static Screen lastScreen = null;
	private static boolean loggedFirstScreen = false;

	private WebGL2InputPump() {
	}

	/**
	 * Visible as window.__eaglerInput, so a test can tell a dead bridge (pumps
	 * stay 0) from a bridge that runs but receives no browser events (keys and
	 * mice stay 0).
	 */
	@org.teavm.jso.JSBody(params = { "keys", "mice", "lastKey", "lastButton" }, script = "var d=globalThis.__eaglerInput||(globalThis.__eaglerInput={pumps:0,keys:0,mice:0,lastKey:0,lastButton:0});"
			+ "d.pumps++; d.keys+=keys; d.mice+=mice;"
			+ "if(lastKey!==0)d.lastKey=lastKey; if(lastButton!==-1)d.lastButton=lastButton;")
	private static native void count(int keys, int mice, int lastKey, int lastButton);

	/** Reports the numbers Minecraft itself uses, so a test can compare them with the canvas. */
	@org.teavm.jso.JSBody(params = { "w", "h", "gw", "gh", "x", "y", "queued" }, script = "var d=globalThis.__eaglerInput||(globalThis.__eaglerInput={pumps:0,keys:0,mice:0,lastKey:0,lastButton:0});"
			+ "d.winW=w; d.winH=h; d.guiW=gw; d.guiH=gh; d.lastX=x; d.lastY=y; d.queued=queued;")
	private static native void report(int w, int h, int gw, int gh, int x, int y, int queued);

	public static void pump() {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft == null || minecraft.keyboardHandler == null || minecraft.mouseHandler == null) {
			return;
		}
		try {
			pumpEvents(minecraft);
		} catch (Throwable t) {
			if (!loggedFailure) {
				loggedFailure = true;
				System.err.println("[input] event pump failed: " + t.getClass().getName() + ": " + t.getMessage());
				for (Throwable c = t.getCause(); c != null; c = c.getCause()) {
					System.err.println("[input] caused by: " + c.getClass().getName() + ": " + c.getMessage());
				}
				t.printStackTrace();
			}
		}
	}

	private static void pumpEvents(final Minecraft minecraft) {
		Window window = minecraft.getWindow();
		// The canvas decides the window size in the browser, not SDL. MouseHandler
		// scales the cursor by this size, so keep it equal to the real canvas.
		int canvasWidth = PlatformInput.getWindowWidth();
		int canvasHeight = PlatformInput.getWindowHeight();
		window.setScreenSize(canvasWidth, canvasHeight);
		if (window.setFramebufferSize(canvasWidth, canvasHeight)) {
			// A resize also moves the GUI scale, the open screen and the cursor.
			minecraft.framebufferSizeChanged();
		}
		long handle = window.handle();
		int keyCount = 0;
		int mouseCount = 0;
		int lastKey = 0;
		int lastButton = -1;

		while (PlatformInput.keyboardNext()) {
			boolean pressed = PlatformInput.keyboardGetEventKeyState();
			int key = PlatformInput.keyboardGetEventHostKey();
			int modifiers = PlatformInput.keyboardGetEventHostMods();
			boolean repeat = PlatformInput.keyboardIsRepeatEvent();
			int shortcutKey = shortcutKey(key);
			int scancode = scancode(key);
			if (key != 0) {
				++keyCount;
				lastKey = key;
				if (DIAGNOSTICS) {
					logLine("[input] key " + (pressed ? "down" : "up") + " code=" + key + " shortcut=" + shortcutKey
							+ " screen=" + describe(minecraft.gui.screen()));
				}
				minecraft.keyboardHandler.keyPress(handle, pressed ? PRESS : RELEASE,
						new KeyEvent(scancode, shortcutKey, modifiers, repeat));
			}
			if (pressed && !repeat) {
				char typed = PlatformInput.keyboardGetEventCharacter();
				// Control keys must not reach the text fields as characters.
				if (typed >= 32 && typed != 127) {
					minecraft.keyboardHandler.charTyped(handle, new CharacterEvent(typed));
				}
			}
		}

		while (PlatformInput.mouseNext()) {
			int x = PlatformInput.mouseGetEventX();
			int y = toTopDown(PlatformInput.mouseGetEventY());
			int button = PlatformInput.mouseGetEventButton();
			double wheel = PlatformInput.mouseGetEventDWheelF();
			int modifiers = PlatformInput.mouseGetEventHostMods();
			if (!havePosition) {
				havePosition = true;
				lastX = x;
				lastY = y;
			}
			minecraft.mouseHandler.onMove(handle, x, y, x - lastX, y - lastY);
			lastX = x;
			lastY = y;
			if (wheel != 0.0D) {
				// PlatformInput already reports whole notches, the unit onScroll uses.
				minecraft.mouseHandler.onScroll(handle, 0.0D, wheel);
			}
			if (button >= 0) {
				lastButton = button;
				++mouseCount;
				int mcButton = mouseButton(button);
				boolean isPress = PlatformInput.mouseGetEventButtonState();
				if (DIAGNOSTICS) {
					logClickBefore(minecraft, handle, mcButton, isPress, x, y);
				}
				minecraft.mouseHandler.onButton(handle, new MouseButtonInfo(mcButton, modifiers),
						isPress ? PRESS : RELEASE);
				if (DIAGNOSTICS) {
					logClickAfter(minecraft, mcButton, isPress);
				}
			}
		}
		// Pointer Lock drops the absolute move events above: while the cursor is locked
		// PlatformInput only accumulates relative motion. Feed it to MouseHandler as
		// grabbed motion, or the player can never turn. PlatformInput reports Y up
		// positive and the game wants GLFW's Y down positive, so negate it.
		int relDX = PlatformInput.mouseGetDX();
		int relDY = PlatformInput.mouseGetDY();
		if (relDX != 0 || relDY != 0) {
			minecraft.mouseHandler.onMove(handle, lastX, lastY, relDX, -relDY);
		}
		count(keyCount, mouseCount, lastKey, lastButton);
		report(window.getWidth(), window.getHeight(),
				window.getGuiScaledWidth(), window.getGuiScaledHeight(),
				(int) lastX, (int) lastY, PlatformInput.queuedMouseEvents());
		if (DIAGNOSTICS) {
			logScreenChange(minecraft);
		}
	}

	private static void logClickBefore(Minecraft minecraft, long handle, int button, boolean pressed, int rawX,
			int rawY) {
		Window window = minecraft.getWindow();
		Screen screen = minecraft.gui.screen();
		StringBuilder sb = new StringBuilder(256);
		sb.append("[input] click ").append(pressed ? "down" : "up");
		sb.append(" btn=").append(button);
		sb.append(" handleMatch=").append(handle == window.handle());
		sb.append(" overlay=").append(describe(minecraft.gui.overlay()));
		sb.append(" win=").append(window.getWidth()).append('x').append(window.getHeight());
		sb.append(" scr=").append(window.getScreenWidth()).append('x').append(window.getScreenHeight());
		sb.append(" gui=").append(window.getGuiScaledWidth()).append('x').append(window.getGuiScaledHeight());
		sb.append(" scale=").append(window.getGuiScale());
		sb.append(" raw=").append(rawX).append(',').append(rawY);
		double mx = minecraft.mouseHandler.getScaledXPos(window);
		double my = minecraft.mouseHandler.getScaledYPos(window);
		sb.append(" pos=").append((int) mx).append(',').append((int) my);
		sb.append(" input=").append(minecraft.getLastInputType());
		if (screen == null) {
			sb.append(" screen=null");
		} else {
			sb.append(" screen=").append(screen.getClass().getName());
			sb.append(" size=").append(screen.width).append('x').append(screen.height);
			sb.append(" children=").append(screen.children().size());
			sb.append(" childAt=").append(describe(childAt(screen, mx, my)));
			sb.append(" focused=").append(describe(screen.getFocused()));
		}
		logLine(sb.toString());
	}

	private static void logClickAfter(Minecraft minecraft, int button, boolean pressed) {
		Screen screen = minecraft.gui.screen();
		logLine("[input] click done btn=" + button + " " + (pressed ? "down" : "up") + " screen="
				+ describe(screen) + " focused=" + describe(screen == null ? null : screen.getFocused())
				+ " overlay=" + describe(minecraft.gui.overlay()));
	}

	private static GuiEventListener childAt(Screen screen, double x, double y) {
		try {
			return screen.getChildAt(x, y).orElse(null);
		} catch (Throwable t) {
			return null;
		}
	}

	private static void logScreenChange(Minecraft minecraft) {
		Screen screen = minecraft.gui.screen();
		if (screen != lastScreen || !loggedFirstScreen) {
			loggedFirstScreen = true;
			logLine("[input] screen " + describe(lastScreen) + " -> " + describe(screen));
			lastScreen = screen;
		}
	}

	private static String describe(Object o) {
		if (o == null) {
			return "null";
		}
		String name = o.getClass().getName();
		int dot = name.lastIndexOf('.');
		return dot < 0 ? name : name.substring(dot + 1);
	}

	/** Silent unless the page sets window.__eaglerInputDebug, so players see no console noise. */
	@org.teavm.jso.JSBody(params = { "line" }, script = "if(globalThis.__eaglerInputDebug) console.log(line);")
	private static native void logLine(String line);

	/**
	 * Minecraft's KeyEvent carries the GLFW key in input() and the SDL3 keycode
	 * in shortcutKey(). Screens and text fields switch on the keycode for
	 * Backspace, Delete, the arrows, Home and End. The browser supplies no SDL3
	 * keycode, so translate the GLFW key here.
	 */
	private static int shortcutKey(int glfwKey) {
		switch (glfwKey) {
			case 256: return 27;             // escape
			case 257: return 13;             // enter
			case 258: return 9;              // tab
			case 259: return 8;              // backspace
			case 260: return 0x40000049;     // insert
			case 261: return 127;            // delete
			case 262: return 0x4000004F;     // right
			case 263: return 0x40000050;     // left
			case 264: return 0x40000051;     // down
			case 265: return 0x40000052;     // up
			case 266: return 0x4000004B;     // page up
			case 267: return 0x4000004E;     // page down
			case 268: return 0x4000004A;     // home
			case 269: return 0x4000004D;     // end
			case 280: return 0x40000039;     // caps lock
			case 335: return 0x40000058;     // keypad enter
			case 340: return 0x400000E1;     // left shift
			case 341: return 0x400000E0;     // left control
			case 342: return 0x400000E2;     // left alt
			case 343: return 0x400000E3;     // left gui
			case 344: return 0x400000E5;     // right shift
			case 345: return 0x400000E4;     // right control
			case 346: return 0x400000E6;     // right alt
			case 347: return 0x400000E7;     // right gui
			default:
				if (glfwKey >= 290 && glfwKey <= 301) {
					return 0x4000003A + (glfwKey - 290); // F1 to F12
				}
				return glfwKey;
		}
	}

	/**
	 * KeyEvent.input() must be an SDL scancode: the port's InputConstants and
	 * KeyMappings (WASD, Escape, inventory, F3) compare against scancodes.
	 */
	private static int scancode(int glfwKey) {
		if (glfwKey >= 65 && glfwKey <= 90) {
			return 4 + (glfwKey - 65); // A to Z
		}
		if (glfwKey >= 48 && glfwKey <= 57) {
			return glfwKey == 48 ? 39 : glfwKey - 48 + 29; // 1 to 9, then 0
		}
		if (glfwKey >= 290 && glfwKey <= 301) {
			return 58 + (glfwKey - 290); // F1 to F12
		}
		switch (glfwKey) {
			case 32: return 44;              // space
			case 39: return 52;              // apostrophe
			case 44: return 54;              // comma
			case 45: return 45;              // minus
			case 46: return 55;              // period
			case 47: return 56;              // slash
			case 59: return 51;              // semicolon
			case 61: return 46;              // equals
			case 91: return 47;              // left bracket
			case 92: return 49;              // backslash
			case 93: return 48;              // right bracket
			case 96: return 53;              // grave
			case 256: return 41;             // escape
			case 257: return 40;             // enter
			case 258: return 43;             // tab
			case 259: return 42;             // backspace
			case 260: return 73;             // insert
			case 261: return 76;             // delete
			case 262: return 79;             // right
			case 263: return 80;             // left
			case 264: return 81;             // down
			case 265: return 82;             // up
			case 266: return 75;             // page up
			case 267: return 78;             // page down
			case 268: return 74;             // home
			case 269: return 77;             // end
			case 280: return 57;             // caps lock
			case 335: return 88;             // keypad enter
			case 340: return 225;            // left shift
			case 341: return 224;            // left control
			case 342: return 226;            // left alt
			case 343: return 227;            // left gui
			case 344: return 229;            // right shift
			case 345: return 228;            // right control
			case 346: return 230;            // right alt
			case 347: return 231;            // right gui
			default: return glfwKey;
		}
	}

	private static int toTopDown(int y) {
		return Math.max(0, PlatformInput.getWindowHeight() - 1 - y);
	}

	/**
	 * PlatformInput already reorders browser buttons to the low-level order where
	 * 0 is left, 1 is right and 2 is middle. MouseButtonInfo counts left as 1,
	 * middle as 2 and right as 3.
	 */
	private static int mouseButton(int platformButton) {
		switch (platformButton) {
			case 0:
				return 1;
			case 1:
				return 3;
			case 2:
				return 2;
			default:
				return Math.min(8, platformButton + 1);
		}
	}
}
