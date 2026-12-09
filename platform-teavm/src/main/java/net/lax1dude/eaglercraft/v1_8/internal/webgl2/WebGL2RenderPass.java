/*
 * Copyright (c) 2026 lax1dude / Eagler 26.4. All Rights Reserved.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
 * ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
 * WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE DISCLAIMED.
 */

package net.lax1dude.eaglercraft.v1_8.internal.webgl2;

import java.nio.ByteBuffer;
import java.nio.IntBuffer;
import java.util.function.Supplier;

import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.GpuQueryPool;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.IndexType;
import com.mojang.renderpearl.api.pipeline.RenderPassLayout;
import com.mojang.renderpearl.backend.api.BackendRenderPipeline;
import com.mojang.renderpearl.backend.api.RenderPassBackend;
import com.mojang.renderpearl.util.ScissorState;

import org.jspecify.annotations.Nullable;
import org.lwjgl.PointerBuffer;

/**
 * WebGL2 render pass state. The pipeline addresses uniforms by binding index,
 * so the uniform table is a plain array indexed by that binding. Draws are
 * handed to the encoder, which applies the pipeline state and folds baseVertex
 * into the vertex attribute offsets.
 */
public class WebGL2RenderPass implements RenderPassBackend {

	private final WebGL2CommandEncoder encoder;
	private final WebGL2Device device;
	private final RenderPassLayout renderPassLayout;
	private final ScissorState defaultScissorState;
	private final ScissorState scissorState = new ScissorState();
	private int currentSubpass;

	protected @Nullable WebGL2RenderPipeline pipeline;
	protected final GpuBufferSlice[] vertexBuffers = new GpuBufferSlice[CompiledRenderPipeline.CreateInfo.MAX_VERTEX_BUFFERS];
	protected boolean vertexBufferDirty = true;
	protected @Nullable GpuBuffer indexBuffer;
	protected IndexType indexType = IndexType.INT;
	protected boolean indexBufferDirty = false;
	protected Object[] uniforms = new Object[0];
	protected boolean[] dirtyUniforms = new boolean[0];
	protected boolean anyUniformDirty = false;

	public WebGL2RenderPass(final WebGL2CommandEncoder encoder, final WebGL2Device device, final RenderPassLayout renderPassLayout,
			final ScissorState defaultScissorState) {
		this.encoder = encoder;
		this.device = device;
		this.renderPassLayout = renderPassLayout;
		this.defaultScissorState = defaultScissorState;
		this.scissorState.setFrom(defaultScissorState);
	}

	@Override
	public void nextSubpass() {
		this.currentSubpass++;
		this.encoder.beginSubpass(this.renderPassLayout, this.currentSubpass);
	}

	@Override
	public void pushDebugGroup(final Supplier<String> label) {
	}

	@Override
	public void popDebugGroup() {
	}

	@Override
	public void setPipeline(final BackendRenderPipeline newPipeline) {
		if (!(newPipeline instanceof WebGL2RenderPipeline webglPipeline)) {
			throw new IllegalArgumentException("Pipeline must be a WebGL2RenderPipeline");
		}
		if (this.pipeline != webglPipeline) {
			this.uniforms = new Object[webglPipeline.program().maxUniformBinding() + 1];
			this.dirtyUniforms = new boolean[this.uniforms.length];
			for (int i = 0; i < this.dirtyUniforms.length; i++) {
				this.dirtyUniforms[i] = true;
			}
			this.anyUniformDirty = true;
		}
		this.pipeline = webglPipeline;
		this.vertexBufferDirty = true;
		this.indexBufferDirty = this.indexBuffer != null;
	}

	@Override
	public void setUniform(final int index, final @Nullable Object value) {
		if (index < 0 || index >= this.uniforms.length) {
			throw new IllegalArgumentException("Uniform binding " + index + " is out of range for the bound pipeline");
		}
		this.uniforms[index] = value;
		this.dirtyUniforms[index] = true;
		this.anyUniformDirty = true;
	}

	@Override
	public void pushConstants(final ByteBuffer value) {
		// WebGL2Program and WebGL2Device.compilePipeline reject any pipeline that
		// declares push constants, so no program can reach this point.
		throw new UnsupportedOperationException("WebGL2 does not support push constants");
	}

	@Override
	public void setViewport(final int x, final int y, final int width, final int height) {
		this.device.gl().viewport(x, y, width, height);
	}

	@Override
	public void enableScissor(final int x, final int y, final int width, final int height) {
		this.scissorState.enable(x, y, width, height);
	}

	@Override
	public void disableScissor() {
		this.scissorState.setFrom(this.defaultScissorState);
	}

	public boolean isScissorEnabled() {
		return this.scissorState.enabled();
	}

	public int getScissorX() {
		return this.scissorState.x();
	}

	public int getScissorY() {
		return this.scissorState.y();
	}

	public int getScissorWidth() {
		return this.scissorState.width();
	}

	public int getScissorHeight() {
		return this.scissorState.height();
	}

	@Override
	public void setVertexBuffer(final int slot, final @Nullable GpuBufferSlice vertexBuffer) {
		GpuBuffer inputBuffer = vertexBuffer != null ? vertexBuffer.buffer() : null;
		GpuBuffer existingBuffer = this.vertexBuffers[slot] != null ? this.vertexBuffers[slot].buffer() : null;
		long inputOffset = vertexBuffer != null ? vertexBuffer.offset() : 0L;
		long existingOffset = this.vertexBuffers[slot] != null ? this.vertexBuffers[slot].offset() : 0L;
		this.vertexBufferDirty |= inputBuffer != existingBuffer || inputOffset != existingOffset;
		this.vertexBuffers[slot] = vertexBuffer;
	}

	@Override
	public void setIndexBuffer(final GpuBuffer indexBuffer, final IndexType indexType) {
		this.indexBuffer = indexBuffer;
		this.indexType = indexType;
		this.indexBufferDirty = true;
	}

	@Override
	public void drawIndexed(final int indexCount, final int instanceCount, final int firstIndex, final int vertexOffset, final int firstInstance) {
		this.encoder.executeDraw(this, vertexOffset, firstIndex, indexCount, this.indexType, instanceCount, firstInstance);
	}

	@Override
	public void draw(final int vertexCount, final int instanceCount, final int firstVertex, final int firstInstance) {
		this.encoder.executeDraw(this, firstVertex, 0, vertexCount, null, instanceCount, firstInstance);
	}

	@Override
	public void multiDrawIndexed(final IntBuffer drawParameters, final int instanceCount, final int firstInstance, final int drawCount) {
		throw new UnsupportedOperationException("WebGL2 does not support multiDrawDirectInterleaved");
	}

	@Override
	public void multiDrawIndexed(final PointerBuffer firstIndexOffsets, final IntBuffer indexCounts, final IntBuffer vertexOffsets, final int drawCount) {
		throw new UnsupportedOperationException("WebGL2 does not support multiDrawDirectSeparate");
	}

	@Override
	public void drawIndexedIndirect(final GpuBufferSlice commands, final int drawCount) {
		throw new UnsupportedOperationException("WebGL2 does not support drawIndexedIndirect");
	}

	@Override
	public void multiDraw(final IntBuffer drawParameters, final int instanceCount, final int firstInstance, final int drawCount) {
		throw new UnsupportedOperationException("WebGL2 does not support multiDrawDirectInterleaved");
	}

	@Override
	public void multiDraw(final IntBuffer firstVertices, final IntBuffer vertexCounts, final int drawCount) {
		throw new UnsupportedOperationException("WebGL2 does not support multiDrawDirectSeparate");
	}

	@Override
	public void drawIndirect(final GpuBufferSlice commands, final int drawCount) {
		throw new UnsupportedOperationException("WebGL2 does not support drawIndirect");
	}

	@Override
	public void writeTimestamp(final GpuQueryPool pool, final int index) {
		((WebGL2QueryPool) pool).writeTimestamp(index);
	}
}
