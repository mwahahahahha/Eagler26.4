/*
 * Copyright (c) 2026 lax1dude / Eagler 26.4. All Rights Reserved.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
 * ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
 * WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE DISCLAIMED.
 */

package net.lax1dude.eaglercraft.v1_8.internal.webgl2;

import com.mojang.renderpearl.api.GpuFormat;

import org.teavm.jso.typedarrays.Int8Array;
import org.teavm.jso.webgl.WebGLTexture;

/**
 * A 2D integer texture that holds the data of a texel buffer. WebGL2 has no
 * buffer textures, so WebGL2ShaderTranslator turns a samplerBuffer into a 2D
 * sampler and this class keeps the texture in sync with the GpuBuffer bytes.
 *
 * <p>The width is fixed so the shader can compute the texel coordinate as
 * {@code ivec2(index % W, index / W)}. A partial last row is zero-padded.</p>
 */
final class WebGL2TexelTexture {

	private final WebGL2RenderingContextExt gl;
	final WebGLTexture id;
	final GpuFormat format;
	private final int bytesPerTexel;
	private int version = -1;
	/** Temporary singleplayer diagnosis: limits the texel head dumps. */
	private static int eaglerTexelProbes = 0;

	WebGL2TexelTexture(final WebGL2RenderingContextExt gl, final GpuFormat format) {
		this.gl = gl;
		this.format = format;
		this.bytesPerTexel = Math.max(1, format.blockSize());
		this.id = gl.createTexture();
		if (this.id == null) {
			throw new IllegalStateException("Could not create the texel buffer texture");
		}
		gl.bindTexture(WebGL2Const.GL_TEXTURE_2D, this.id);
		// Integer textures need NEAREST filtering, and clamping avoids reading
		// the padded row edge as wrap-around data.
		gl.texParameteri(WebGL2Const.GL_TEXTURE_2D, WebGL2Const.GL_TEXTURE_MIN_FILTER, WebGL2Const.GL_NEAREST);
		gl.texParameteri(WebGL2Const.GL_TEXTURE_2D, WebGL2Const.GL_TEXTURE_MAG_FILTER, WebGL2Const.GL_NEAREST);
		gl.texParameteri(WebGL2Const.GL_TEXTURE_2D, WebGL2Const.GL_TEXTURE_WRAP_S, WebGL2Const.GL_CLAMP_TO_EDGE);
		gl.texParameteri(WebGL2Const.GL_TEXTURE_2D, WebGL2Const.GL_TEXTURE_WRAP_T, WebGL2Const.GL_CLAMP_TO_EDGE);
		gl.bindTexture(WebGL2Const.GL_TEXTURE_2D, null);
	}

	/** Re-uploads the buffer bytes when the buffer changed since the last bind. */
	void update(final WebGL2Buffer buffer) {
		if (buffer.version() == this.version) {
			return;
		}
		int total = (int) Math.min(buffer.size(), Integer.MAX_VALUE);
		int texels = Math.max(1, total / this.bytesPerTexel);
		int width = WebGL2ShaderTranslator.TEXEL_BUFFER_WIDTH;
		int rows = Math.max(1, (texels + width - 1) / width);
		int paddedBytes = rows * width * this.bytesPerTexel;
		Int8Array data = Int8Array.create(paddedBytes);
		buffer.readInto(data, total);
		if (this.bytesPerTexel == 16 && eaglerTexelProbes < 3) {
			++eaglerTexelProbes;
			StringBuilder head = new StringBuilder();
			for (int i = 0; i < Math.min(32, total); ++i) {
				head.append(data.get(i)).append(' ');
			}
			System.err.println("eagler-probe texel: bytes=" + total + " texels=" + texels + " rows=" + rows + " head=" + head);
		}
		int internal = WebGL2Const.toGlInternalId(this.format);
		int external = WebGL2Const.toGlExternalId(this.format);
		int type = WebGL2Const.toGlType(this.format);
		if (internal == 0 || external == 0 || type == 0) {
			throw new IllegalStateException(this.format + " cannot be used as a texel buffer format");
		}
		this.gl.bindTexture(WebGL2Const.GL_TEXTURE_2D, this.id);
		this.gl.texImage2D(WebGL2Const.GL_TEXTURE_2D, 0, internal, width, rows, 0, external, type, data);
		this.gl.bindTexture(WebGL2Const.GL_TEXTURE_2D, null);
		this.version = buffer.version();
	}

	void close() {
		this.gl.deleteTexture(this.id);
	}
}
