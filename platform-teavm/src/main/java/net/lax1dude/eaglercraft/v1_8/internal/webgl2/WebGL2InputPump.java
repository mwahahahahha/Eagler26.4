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

	private WebGL2InputPump() {
	}

	public static void pump() {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft == null || minecraft.keyboardHandler == null || minecraft.mouseHandler == null) {
			return;
		}
		long handle = minecraft.getWindow().handle();

		while (PlatformInput.keyboardNext()) {
			boolean pressed = PlatformInput.keyboardGetEventKeyState();
			int key = PlatformInput.keyboardGetEventHostKey();
			int scancode = PlatformInput.keyboardGetEventHostScancode();
			int modifiers = PlatformInput.keyboardGetEventHostMods();
			boolean repeat = PlatformInput.keyboardIsRepeatEvent();
			if (key != 0) {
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
				minecraft.mouseHandler.onButton(handle, new MouseButtonInfo(mouseButton(button), modifiers),
						PlatformInput.mouseGetEventButtonState() ? PRESS : RELEASE);
			}
		}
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
