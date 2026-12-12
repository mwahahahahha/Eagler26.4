/*
 * Copyright (c) 2026 lax1dude / Eagler 26.4. All Rights Reserved.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
 * ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
 * WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE DISCLAIMED.
 */

package net.lax1dude.eaglercraft.v1_8.internal.webgl2;

import com.mojang.renderpearl.api.GpuFormat;

import org.teavm.jso.typedarrays.ArrayBufferView;
import org.teavm.jso.typedarrays.Int8Array;
import org.teavm.jso.webgl.WebGLTexture;

/**
 * A 2D integer texture that holds the data of a texel buffer. WebGL2 has no
 * buffer textures, so WebGL2ShaderTranslator turns a samplerBuffer into a 2D
 * sampler and this class keeps the texture in sync with the GpuBuffer bytes.
 *
 * <p>The width is fixed so the shader can compute the texel coordinate as
 * {@code ivec2(index % W, index / W)}.</p>
 *
 * <p>The heap buffers that feed this texture are written with bufferSubData,
 * which WebGL2 cannot observe. They report their writes through
 * {@link WebGL2Buffer#markWritten}, so only the dirty rows are uploaded again.
 * Mirroring the whole multi-megabyte heap on every bind is far too slow.</p>
 */
final class WebGL2TexelTexture {

	private static final int WIDTH = WebGL2ShaderTranslator.TEXEL_BUFFER_WIDTH;
	/** WebGL2 guarantees at least 2048; stay well inside it. */
	private static final int MAX_ROWS = 16384;

	private final WebGL2RenderingContextExt gl;
	final WebGLTexture id;
	final GpuFormat format;
	private final int bytesPerTexel;
	private final int rowBytes;
	private final int internal;
	private final int external;
	private final int type;
	private int version = -1;
	private int capacityRows = 0;
	/** Temporary singleplayer diagnosis: limits the texel head dumps. */
	private static int eaglerTexelProbes = 0;

	WebGL2TexelTexture(final WebGL2RenderingContextExt gl, final GpuFormat format) {
		this.gl = gl;
		this.format = format;
		this.bytesPerTexel = Math.max(1, format.blockSize());
		this.rowBytes = WIDTH * this.bytesPerTexel;
		this.id = gl.createTexture();
		if (this.id == null) {
			throw new IllegalStateException("Could not create the texel buffer texture");
		}
		this.internal = WebGL2Const.toGlInternalId(format);
		this.external = WebGL2Const.toGlExternalId(format);
		this.type = WebGL2Const.toGlType(format);
		if (this.internal == 0 || this.external == 0 || this.type == 0) {
			throw new IllegalStateException(format + " cannot be used as a texel buffer format");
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

	/** Re-uploads the bytes the buffer wrote since the last call. */
	void update(final WebGL2Buffer buffer) {
		if (buffer.version() == this.version) {
			return;
		}
		final long written = Math.min(buffer.writtenBytes(), (long) MAX_ROWS * this.rowBytes);
		final int neededRows = (int) Math.max(1L, (written + this.rowBytes - 1L) / this.rowBytes);
		boolean fresh = this.version < 0 || this.capacityRows <= 0;
		if (neededRows > this.capacityRows) {
			// Grow with slack so a filling heap does not reallocate every section.
			final int rows = Math.min(MAX_ROWS, Math.max(neededRows, Math.max(1, this.capacityRows) * 2));
			this.allocate(rows);
			fresh = true;
		}
		if (fresh) {
			this.uploadRows(buffer, 0, this.capacityRows);
		} else {
			final int lo = buffer.dirtyLo();
			final int hi = buffer.dirtyHi();
			if (hi > lo) {
				final int fromRow = Math.max(0, lo / this.rowBytes);
				final int toRow = Math.min(this.capacityRows, (int) (((long) hi + this.rowBytes - 1L) / this.rowBytes));
				if (toRow > fromRow) {
					this.uploadRows(buffer, fromRow, toRow);
				}
			}
		}
		if (this.bytesPerTexel == 16 && eaglerTexelProbes < 3) {
			++eaglerTexelProbes;
			final Int8Array head = Int8Array.create(Math.max(1, Math.min(32, (int) written)));
			buffer.readInto(head, 0, 0, head.getLength());
			final StringBuilder sb = new StringBuilder();
			for (int i = 0; i < head.getLength(); ++i) {
				sb.append(head.get(i)).append(' ');
			}
			System.err.println("eagler-probe texel: written=" + written + " rows=" + this.capacityRows
					+ " rowsTotal=" + neededRows + " head=" + sb);
		}
		buffer.clearDirty();
		this.version = buffer.version();
	}

	private void allocate(final int rows) {
		this.gl.bindTexture(WebGL2Const.GL_TEXTURE_2D, this.id);
		this.gl.texImage2D(WebGL2Const.GL_TEXTURE_2D, 0, this.internal, WIDTH, rows, 0, this.external, this.type,
				(ArrayBufferView) null);
		this.gl.bindTexture(WebGL2Const.GL_TEXTURE_2D, null);
		this.capacityRows = rows;
	}

	private void uploadRows(final WebGL2Buffer buffer, final int fromRow, final int toRow) {
		final int rows = Math.min(toRow, this.capacityRows) - fromRow;
		if (rows <= 0) {
			return;
		}
		final int offset = fromRow * this.rowBytes;
		final int length = (int) Math.min((long) rows * this.rowBytes, Math.max(0L, buffer.size() - offset));
		if (length <= 0) {
			return;
		}
		final int fullRows = length / this.rowBytes;
		if (fullRows <= 0) {
			return;
		}
		final Int8Array data = Int8Array.create(fullRows * this.rowBytes);
		buffer.readInto(data, offset, 0, data.getLength());
		this.gl.bindTexture(WebGL2Const.GL_TEXTURE_2D, this.id);
		this.gl.texSubImage2D(WebGL2Const.GL_TEXTURE_2D, 0, 0, fromRow, WIDTH, fullRows, this.external, this.type, data);
		this.gl.bindTexture(WebGL2Const.GL_TEXTURE_2D, null);
	}

	void close() {
		this.gl.deleteTexture(this.id);
	}
}
