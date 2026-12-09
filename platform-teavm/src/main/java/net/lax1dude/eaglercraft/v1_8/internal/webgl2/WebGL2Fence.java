/*
 * Copyright (c) 2026 lax1dude / Eagler 26.4. All Rights Reserved.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
 * ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
 * WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE DISCLAIMED.
 */

package net.lax1dude.eaglercraft.v1_8.internal.webgl2;

import com.mojang.renderpearl.api.commands.GpuFence;

import net.lax1dude.eaglercraft.v1_8.internal.PlatformRuntime;

import org.teavm.jso.webgl.WebGLSync;

/**
 * WebGL2 fence. clientWaitSync is poll-only here: a blocking wait would freeze
 * the browser main thread, so a positive timeout yields to the event loop
 * between polls.
 */
public class WebGL2Fence implements GpuFence {

	private final WebGL2RenderingContextExt gl;
	private WebGLSync sync;
	private boolean closedOrCompleted;

	public WebGL2Fence(final WebGL2RenderingContextExt gl) {
		this.gl = gl;
		this.sync = gl.fenceSync(WebGL2Const.GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
	}

	@Override
	public void close() {
		if (!this.closedOrCompleted) {
			this.closedOrCompleted = true;
			if (this.sync != null) {
				this.gl.deleteSync(this.sync);
				this.sync = null;
			}
		}
	}

	private boolean poll() {
		int result = this.gl.clientWaitSync(this.sync, 0, 0);
		return result == WebGL2Const.GL_ALREADY_SIGNALED || result == WebGL2Const.GL_CONDITION_SATISFIED
				|| result == WebGL2Const.GL_SIGNALED || result == WebGL2Const.GL_WAIT_FAILED;
	}

	@Override
	public boolean awaitCompletion(final long timeoutNS) {
		if (this.closedOrCompleted) {
			return true;
		}
		if (this.poll()) {
			this.close();
			this.closedOrCompleted = true;
			return true;
		}
		if (timeoutNS <= 0L) {
			return false;
		}
		long deadline = PlatformRuntime.nanoTime() + timeoutNS;
		while (PlatformRuntime.nanoTime() < deadline) {
			PlatformRuntime.sleep(0);
			if (this.poll()) {
				this.close();
				this.closedOrCompleted = true;
				return true;
			}
		}
		return false;
	}
}
