/*
 * Copyright (c) 2026 lax1dude / Eagler 26.4. All Rights Reserved.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
 * ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
 * WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE DISCLAIMED.
 */

package net.lax1dude.eaglercraft.v1_8.internal.webgl2;

import java.util.Collection;
import java.util.EnumSet;
import java.util.Set;

import com.mojang.renderpearl.api.device.GpuSurface;
import com.mojang.renderpearl.api.device.SurfaceException;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.backend.api.CommandEncoderBackend;
import com.mojang.renderpearl.backend.api.GpuSurfaceBackend;

import net.lax1dude.eaglercraft.v1_8.internal.PlatformInput;

import org.teavm.jso.JSBody;
import org.teavm.jso.typedarrays.Uint8Array;

/**
 * Browser surface: the canvas backbuffer. present() is the frame boundary. The
 * canvas is composited when the render green thread yields to
 * requestAnimationFrame, which PlatformInput.update() carries.
 */
public class WebGL2Surface implements GpuSurfaceBackend {

	private static final Set<GpuSurface.PresentMode> SUPPORTED_PRESENT_MODES =
			EnumSet.of(GpuSurface.PresentMode.FIFO, GpuSurface.PresentMode.IMMEDIATE);

	public static boolean titleProbeEnabled = false;
	public static int titleProbeFrame = 120;

	private final WebGL2RenderingContextExt gl;
	private int swapchainWidth;
	private int swapchainHeight;
	private boolean vsync = true;
	private WebGL2CommandEncoder lastEncoder;
	private long frameCounter;
	private boolean titleProbeDone;
	private boolean gameReadySignaled;

	public WebGL2Surface(final WebGL2RenderingContextExt gl) {
		this.gl = gl;
	}

	@Override
	public boolean isDXGI() {
		return false;
	}

	@Override
	public void configure(final GpuSurface.Configuration config) throws SurfaceException {
		this.swapchainWidth = config.width();
		this.swapchainHeight = config.height();
		this.vsync = config.presentMode() != GpuSurface.PresentMode.IMMEDIATE;
		PlatformInput.setVSync(this.vsync);
	}

	@Override
	public boolean isSuboptimal() {
		return false;
	}

	@Override
	public void acquireNextTexture() {
	}

	@Override
	public void blitFromTexture(final CommandEncoderBackend commandEncoder, final GpuTextureView textureView) {
		this.lastEncoder = (WebGL2CommandEncoder) commandEncoder;
		this.lastEncoder.presentTexture(textureView, this.swapchainWidth, this.swapchainHeight);
	}

	@Override
	public void present() {
		++this.frameCounter;
		if (!this.gameReadySignaled) {
			this.gameReadySignaled = true;
			signalGameReadyJS();
		}
		if (titleProbeEnabled && !this.titleProbeDone && this.frameCounter >= titleProbeFrame) {
			this.titleProbeDone = true;
			this.runTitleProbe();
		}
		PlatformInput.update(net.minecraft.client.FramerateLimiter.getFramerateLimit());
		WebGL2InputPump.pump();
		org.lwjgl.glfw.GLFW.eaglerPumpSizeCallbacks();
	}

	@JSBody(params = {}, script = "globalThis.__eaglerGameReady = true;")
	private static native void signalGameReadyJS();

	private void runTitleProbe() {
		try {
			int cx = Math.max(0, this.swapchainWidth / 2);
			int cy = Math.max(0, this.swapchainHeight / 2);
			Uint8Array center = Uint8Array.create(4);
			Uint8Array corner = Uint8Array.create(4);
			this.gl.bindFramebuffer(WebGL2Const.GL_READ_FRAMEBUFFER, null);
			this.gl.readPixels(cx, cy, 1, 1, 6408, 5121, center);
			this.gl.readPixels(2, 2, 1, 1, 6408, 5121, corner);
			long draws = this.lastEncoder != null ? this.lastEncoder.getDrawCallsTotal() : -1L;
			String line = "eagler-titleprobe: frames=" + this.frameCounter
					+ " px=" + center.get(0) + "," + center.get(1) + "," + center.get(2)
					+ " corner=" + corner.get(0) + "," + corner.get(1) + "," + corner.get(2)
					+ " drawcalls=" + draws;
			System.out.println(line);
			System.err.println(line);
		} catch (Throwable t) {
			System.err.println("eagler-titleprobe: EXCEPTION " + t);
		}
	}

	@Override
	public void close() {
	}

	@Override
	public Collection<GpuSurface.PresentMode> supportedPresentModes() {
		return SUPPORTED_PRESENT_MODES;
	}
}
