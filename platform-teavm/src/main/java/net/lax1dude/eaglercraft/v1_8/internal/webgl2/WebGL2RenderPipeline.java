/*
 * Copyright (c) 2026 lax1dude / Eagler 26.4. All Rights Reserved.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
 * ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
 * WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE DISCLAIMED.
 */

package net.lax1dude.eaglercraft.v1_8.internal.webgl2;

import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.backend.api.BackendRenderPipeline;

/** A linked WebGL2 program plus the pipeline state and vertex layout it uses. */
public final class WebGL2RenderPipeline implements BackendRenderPipeline {

	private final CompiledRenderPipeline.CreateInfo createInfo;
	private final WebGL2Program program;
	private final WebGL2VertexArray vertexArray;
	private boolean closed;

	public WebGL2RenderPipeline(final CompiledRenderPipeline.CreateInfo createInfo, final WebGL2Program program,
			final WebGL2VertexArray vertexArray) {
		this.createInfo = createInfo;
		this.program = program;
		this.vertexArray = vertexArray;
	}

	public CompiledRenderPipeline.CreateInfo createInfo() {
		return this.createInfo;
	}

	public WebGL2Program program() {
		return this.program;
	}

	public WebGL2VertexArray vertexArray() {
		return this.vertexArray;
	}

	@Override
	public boolean isClosed() {
		return this.closed;
	}

	@Override
	public void close() {
		if (!this.closed) {
			this.closed = true;
			this.program.close();
			this.vertexArray.close();
		}
	}
}
