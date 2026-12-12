/*
 * Copyright (c) 2026 lax1dude / Eagler 26.4. All Rights Reserved.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
 * ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
 * WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE DISCLAIMED.
 */

package net.lax1dude.eaglercraft.v1_8.internal.webgl2;

import java.nio.ByteBuffer;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.backend.common.BaseGpuBuffer;

import org.teavm.jso.typedarrays.Int8Array;
import org.teavm.jso.webgl.WebGLBuffer;

/**
 * WebGL2 buffer with a CPU shadow for mapping. WebGL2 has no buffer mapping; a
 * write mapping flushes through bufferSubData on close, a read mapping first
 * pulls the current GPU contents.
 */
public class WebGL2Buffer extends BaseGpuBuffer {

	private final WebGL2RenderingContextExt gl;
	private final WebGLBuffer handle;
	private final int target;
	/** GL-allocated capacity; UNIFORM buffers are rounded to 16 for std140. */
	private final int glCapacity;
	private boolean closed;
	int mappingRefCount;
	/** Bumped on every data write, so texel-buffer textures know when to re-upload. */
	private int version = 1;
	/** Highest byte written so far. Texel textures only mirror this much. */
	private long writtenBytes;
	/** Dirty byte range [dirtyLo, dirtyHi) since the last texel texture sync. */
	private int dirtyLo = Integer.MAX_VALUE;
	private int dirtyHi = -1;

	public WebGL2Buffer(final WebGL2RenderingContextExt gl, final @GpuBuffer.Usage int usage, final long size, final ByteBuffer initialData) {
		super(usage, initialData != null ? initialData.remaining() : size);
		this.gl = gl;
		this.target = WebGL2Const.selectBufferBindTarget(usage);
		this.handle = gl.createBuffer();
		final int logical = (int) Math.min(initialData != null ? initialData.remaining() : size, Integer.MAX_VALUE);
		this.glCapacity = (usage & 128) != 0 ? ((logical + 15) & ~15) : logical;
		gl.bindBuffer(this.target, this.handle);
		if (initialData != null) {
			this.writtenBytes = initialData.remaining();
			if (this.glCapacity > initialData.remaining()) {
				gl.bufferData(this.target, this.glCapacity, WebGL2Const.bufferUsageToGlEnum(usage));
				gl.bufferSubData(this.target, 0, Int8Array.fromJavaBuffer(initialData));
			} else {
				gl.bufferData(this.target, Int8Array.fromJavaBuffer(initialData), WebGL2Const.bufferUsageToGlEnum(usage));
			}
		} else {
			gl.bufferData(this.target, this.glCapacity, WebGL2Const.bufferUsageToGlEnum(usage));
		}
		gl.bindBuffer(this.target, null);
	}

	public int glCapacity() {
		return this.glCapacity;
	}

	public int version() {
		return this.version;
	}

	/** Highest byte written so far, clamped to the buffer size. */
	public long writtenBytes() {
		return this.writtenBytes;
	}

	public int dirtyLo() {
		return this.dirtyLo;
	}

	public int dirtyHi() {
		return this.dirtyHi;
	}

	public void clearDirty() {
		this.dirtyLo = Integer.MAX_VALUE;
		this.dirtyHi = -1;
	}

	/**
	 * Records a write so texel-buffer textures re-upload the touched bytes. Every
	 * GPU-side write path must call this; WebGL2 has no way to watch a buffer.
	 */
	public void markWritten(final long offset, final long length) {
		if (length <= 0L) {
			return;
		}
		long end = Math.min(offset + length, Integer.MAX_VALUE);
		if (end > this.writtenBytes) {
			this.writtenBytes = end;
		}
		int lo = (int) Math.max(0L, offset);
		int hi = (int) Math.max(lo, end);
		if (this.dirtyHi < this.dirtyLo) {
			this.dirtyLo = lo;
			this.dirtyHi = hi;
		} else {
			this.dirtyLo = Math.min(this.dirtyLo, lo);
			this.dirtyHi = Math.max(this.dirtyHi, hi);
		}
		this.version++;
	}

	/** Reads byteLength bytes from the start of the buffer into dst (texel uploads). */
	public void readInto(final Int8Array dst, final int byteLength) {
		this.readInto(dst, 0, 0, byteLength);
	}

	/** Reads length bytes at srcOffset into dst at dstOffset (texel uploads). */
	public void readInto(final Int8Array dst, final int srcOffset, final int dstOffset, final int length) {
		int len = (int) Math.min(length, Math.max(0L, this.size() - srcOffset));
		if (len > 0 && !this.closed) {
			this.gl.bindBuffer(this.target, this.handle);
			this.gl.getBufferSubData(this.target, srcOffset, dst, dstOffset, len);
			this.gl.bindBuffer(this.target, null);
		}
	}

	public WebGLBuffer handle() {
		return this.handle;
	}

	public int target() {
		return this.target;
	}

	public void checkCanBeUsed() {
		if (this.mappingRefCount != 0) {
			throw new IllegalStateException("Attempt to use buffer while mapped (WebGL2 has no persistent mapping)");
		}
	}

	@Override
	public boolean isClosed() {
		return this.closed;
	}

	@Override
	public void close() {
		if (!this.closed) {
			this.closed = true;
			if (this.mappingRefCount != 0) {
				throw new IllegalStateException("Attempt to close a mapped buffer");
			}
			this.gl.deleteBuffer(this.handle);
		}
	}

	@Override
	public GpuBufferSlice.MappedView map(final long offset, final long length, final boolean read, final boolean write) {
		if (this.closed) {
			throw new IllegalStateException("Buffer already closed");
		}
		if (!read && !write) {
			throw new IllegalArgumentException("At least read or write must be true");
		}
		if (read && (this.usage() & 1) == 0) {
			throw new IllegalStateException("Buffer is not readable");
		}
		if (write && (this.usage() & 2) == 0) {
			throw new IllegalStateException("Buffer is not writable");
		}
		if (offset + length > this.size()) {
			throw new IllegalArgumentException("Cannot map more data than this buffer can hold");
		}
		if (offset > Integer.MAX_VALUE || length > Integer.MAX_VALUE) {
			throw new IllegalArgumentException("Mapping buffers larger than 2GB is not supported");
		}

		this.mappingRefCount++;
		final ByteBuffer shadow = ByteBuffer.allocateDirect((int) length).order(java.nio.ByteOrder.LITTLE_ENDIAN);
		if (read) {
			this.gl.bindBuffer(this.target, this.handle);
			Int8Array view = Int8Array.fromJavaBuffer(shadow);
			this.gl.getBufferSubData(this.target, (int) offset, view, 0, (int) length);
			this.gl.bindBuffer(this.target, null);
			shadow.position(0);
			shadow.limit((int) length);
		}

		final boolean doFlush = write;
		return new GpuBufferSlice.MappedView(this.slice(offset, length), shadow, new Runnable() {
			private boolean done;

			@Override
			public void run() {
				if (!this.done) {
					this.done = true;
					if (doFlush) {
						shadow.position(0);
						shadow.limit((int) length);
						WebGL2Buffer.this.gl.bindBuffer(WebGL2Buffer.this.target, WebGL2Buffer.this.handle);
						WebGL2Buffer.this.gl.bufferSubData(WebGL2Buffer.this.target, (int) offset, Int8Array.fromJavaBuffer(shadow));
						WebGL2Buffer.this.gl.bindBuffer(WebGL2Buffer.this.target, null);
						WebGL2Buffer.this.markWritten(offset, length);
					}
					WebGL2Buffer.this.mappingRefCount--;
				}
			}
		});
	}
}
