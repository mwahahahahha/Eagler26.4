/*
 * Copyright (c) 2026 lax1dude / Eagler 26.4. All Rights Reserved.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
 * ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
 * WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE DISCLAIMED.
 */

package net.lax1dude.eaglercraft.v1_8.internal.webgl2;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.backend.common.BaseGpuTexture;

import org.teavm.jso.webgl.WebGLTexture;

/** WebGL2 texture over TEXTURE_2D or TEXTURE_CUBE_MAP. */
public class WebGL2Texture extends BaseGpuTexture {

	private final WebGL2RenderingContextExt gl;
	final WebGLTexture id;
	final boolean cubemap;
	private boolean closed;
	private int views;

	public WebGL2Texture(final WebGL2RenderingContextExt gl, final @GpuTexture.Usage int usage, final String label, final GpuFormat format,
			final int width, final int height, final int depthOrLayers, final int mipLevels, final WebGLTexture id) {
		super(usage, label, format, width, height, depthOrLayers, mipLevels);
		this.gl = gl;
		this.id = id;
		this.cubemap = (usage & 16) != 0;
	}

	public WebGLTexture glId() {
		return this.id;
	}

	@Override
	public void close() {
		if (!this.closed) {
			this.closed = true;
			if (this.views == 0) {
				this.gl.deleteTexture(this.id);
			}
		}
	}

	@Override
	public boolean isClosed() {
		return this.closed;
	}

	void addViews() {
		this.views++;
	}

	void removeViews() {
		this.views--;
		if (this.closed && this.views == 0) {
			this.gl.deleteTexture(this.id);
		}
	}
}
