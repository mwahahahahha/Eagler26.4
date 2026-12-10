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
import net.minecraft.client.input.CharacterEvent;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonInfo;

/**
 * The browser listeners in PlatformInput only fill event queues. Nothing in the
 * 26.4 client reads those queues, so no click and no key press ever reached a
 * screen. This bridge drains both queues once a frame and calls the same
 * handlers the desktop GLFW callbacks would call.
 */
public final class WebGL2InputPump {

	private static final int PRESS = 1;
	private static final int RELEASE = 0;

	private static boolean havePosition = false;
	private static double lastX = 0.0D;
	private static double lastY = 0.0D;
	private static boolean loggedFailure = false;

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
				System.err.println("[input] event pump failed: " + t);
				t.printStackTrace();
			}
		}
	}

	private static void pumpEvents(final Minecraft minecraft) {
		long handle = minecraft.getWindow().handle();
		int keyCount = 0;
		int mouseCount = 0;
		int lastKey = 0;
		int lastButton = -1;

		while (PlatformInput.keyboardNext()) {
			boolean pressed = PlatformInput.keyboardGetEventKeyState();
			int key = PlatformInput.keyboardGetEventHostKey();
			int scancode = PlatformInput.keyboardGetEventHostScancode();
			int modifiers = PlatformInput.keyboardGetEventHostMods();
			boolean repeat = PlatformInput.keyboardIsRepeatEvent();
			if (key != 0) {
				++keyCount;
				lastKey = key;
				minecraft.keyboardHandler.keyPress(handle, pressed ? PRESS : RELEASE,
						new KeyEvent(key, scancode, modifiers, repeat));
			}
			if (pressed && !repeat) {
				char typed = PlatformInput.keyboardGetEventCharacter();
				if (typed != '\0') {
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
			if (wheel != 0.0D) {
				// Browser wheel deltas are notches; GLFW reports 1.0 per notch.
				minecraft.mouseHandler.onScroll(handle, 0.0D, wheel / 120.0D);
			}
			if (!havePosition) {
				havePosition = true;
				lastX = x;
				lastY = y;
			}
			minecraft.mouseHandler.onMove(handle, x, y, x - lastX, y - lastY);
			lastX = x;
			lastY = y;
			if (button >= 0) {
				lastButton = button;
				++mouseCount;
				minecraft.mouseHandler.onButton(handle, new MouseButtonInfo(mouseButton(button), modifiers),
						PlatformInput.mouseGetEventButtonState() ? PRESS : RELEASE);
			}
		}
		count(keyCount, mouseCount, lastKey, lastButton);
		report(minecraft.getWindow().getWidth(), minecraft.getWindow().getHeight(),
				minecraft.getWindow().getGuiScaledWidth(), minecraft.getWindow().getGuiScaledHeight(),
				(int) lastX, (int) lastY, PlatformInput.queuedMouseEvents());
	}

	private static int toTopDown(int y) {
		return Math.max(0, PlatformInput.getWindowHeight() - 1 - y);
	}

	/** Browsers order buttons left, middle, right; Minecraft counts left as 1. */
	private static int mouseButton(int browserButton) {
		switch (browserButton) {
			case 0:
				return 1;
			case 1:
				return 2;
			case 2:
				return 3;
			default:
				return browserButton + 2;
		}
	}
}
