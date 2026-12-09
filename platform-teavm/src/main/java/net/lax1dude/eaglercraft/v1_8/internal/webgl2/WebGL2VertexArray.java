/*
 * Copyright (c) 2026 lax1dude / Eagler 26.4. All Rights Reserved.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
 * ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
 * WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE DISCLAIMED.
 */

package net.lax1dude.eaglercraft.v1_8.internal.webgl2;

import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.util.UncheckedAutoCloseable;

import org.teavm.jso.webgl.WebGLVertexArrayObject;

/**
 * One VAO per pipeline, built from the pipeline's explicit attribute bindings.
 * WebGL2 has no glDrawElementsBaseVertex, so a baseVertex is folded into the
 * attribute byte offsets here before the draw.
 */
public final class WebGL2VertexArray implements UncheckedAutoCloseable {

	private final WebGL2RenderingContextExt gl;
	private final WebGLVertexArrayObject id;
	private final CompiledRenderPipeline.CreateInfo createInfo;
	private final int[] strides = new int[CompiledRenderPipeline.CreateInfo.MAX_VERTEX_BUFFERS];

	private WebGL2VertexArray(final WebGL2RenderingContextExt gl, final CompiledRenderPipeline.CreateInfo createInfo) {
		this.gl = gl;
		this.createInfo = createInfo;
		this.id = gl.createVertexArray();
		for (CompiledRenderPipeline.CreateInfo.VertexBuffer vertexBuffer : createInfo.vertexBuffers()) {
			this.strides[vertexBuffer.bufferSlot()] = vertexBuffer.stride();
		}
	}

	public static WebGL2VertexArray create(final WebGL2RenderingContextExt gl, final CompiledRenderPipeline.CreateInfo createInfo) {
		return new WebGL2VertexArray(gl, createInfo);
	}

	public void bind(final GpuBufferSlice[] vertexBuffers, final int baseVertex) {
		this.gl.bindVertexArray(this.id);
		for (CompiledRenderPipeline.CreateInfo.AttribBinding attrib : this.createInfo.attribBindings()) {
			int location = attrib.location();
			GpuBufferSlice slice = vertexBuffers[attrib.bufferSlot()];
			if (slice == null) {
				throw new IllegalStateException("Vertex buffer slot " + attrib.bufferSlot() + " not specified but required");
			}
			WebGL2Buffer buffer = (WebGL2Buffer) slice.buffer();
			this.gl.bindBuffer(WebGL2Const.GL_ARRAY_BUFFER, buffer.handle());
			int stride = this.strides[attrib.bufferSlot()];
			long offset = slice.offset() + attrib.offset() + (long) baseVertex * stride;
			int glExternalId = WebGL2Const.toGlExternalId(attrib.format());
			int glType = WebGL2Const.toGlType(attrib.format());
			int channels = WebGL2Const.glFormatChannelCount(glExternalId);
			this.gl.enableVertexAttribArray(location);
			if (WebGL2Const.isGlFormatInteger(glExternalId)) {
				this.gl.vertexAttribIPointer(location, channels, glType, stride, (int) offset);
			} else {
				this.gl.vertexAttribPointer(location, channels, glType, WebGL2Const.isFormatNormalized(attrib.format()), stride, (int) offset);
			}
			this.gl.vertexAttribDivisor(location, this.stepRate(attrib.bufferSlot()));
		}
		this.gl.bindBuffer(WebGL2Const.GL_ARRAY_BUFFER, null);
	}

	private int stepRate(final int slot) {
		for (CompiledRenderPipeline.CreateInfo.VertexBuffer vertexBuffer : this.createInfo.vertexBuffers()) {
			if (vertexBuffer.bufferSlot() == slot) {
				return vertexBuffer.stepRate();
			}
		}
		return 0;
	}

	@Override
	public void close() {
		this.gl.deleteVertexArray(this.id);
	}
}
