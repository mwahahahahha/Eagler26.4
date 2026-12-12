/*
 * Copyright (c) 2026 lax1dude / Eagler 26.4. All Rights Reserved.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
 * ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
 * WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE DISCLAIMED.
 */

package net.lax1dude.eaglercraft.v1_8.internal.webgl2;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.GpuFence;
import com.mojang.renderpearl.api.commands.GpuQueryPool;
import com.mojang.renderpearl.api.commands.RenderPassDescriptor;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.CompareOp;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.DepthStencilState;
import com.mojang.renderpearl.api.pipeline.IndexType;
import com.mojang.renderpearl.api.pipeline.RenderPassLayout;
import com.mojang.renderpearl.api.pipeline.StencilTest;
import com.mojang.renderpearl.api.pipeline.StencilTest;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.backend.api.CommandEncoderBackend;
import com.mojang.renderpearl.backend.api.RenderPassBackend;
import com.mojang.renderpearl.util.ScissorState;
import com.mojang.renderpearl.util.TextureViewAndSampler;

import org.joml.Vector4fc;
import org.teavm.jso.typedarrays.Int8Array;
import org.teavm.jso.typedarrays.Uint8Array;
import org.teavm.jso.webgl.WebGLFramebuffer;
import org.teavm.jso.webgl.WebGLProgram;
import org.teavm.jso.webgl.WebGLShader;
import org.teavm.jso.webgl.WebGLUniformLocation;
import org.teavm.jso.webgl.WebGLVertexArrayObject;

/**
 * WebGL2 command encoder. submit() is non-blocking: the compositor paces frames
 * at the requestAnimationFrame boundary, so no extra fence wait is needed.
 * Framebuffer objects are bound directly (WebGL2 has no direct state access).
 */
public class WebGL2CommandEncoder implements CommandEncoderBackend, AutoCloseable {

	private final WebGL2Device device;
	private final WebGL2RenderingContextExt gl;
	private WebGL2TransientMemory transientMemory;
	private final WebGLFramebuffer readFbo;
	private final WebGLFramebuffer drawFbo;
	private final Map<WebGLFramebuffer, Integer> colorAttachmentCounts = new HashMap<>();
	/** Texel-buffer textures, one per bound GpuBuffer, kept across frames. */
	private final Map<GpuBuffer, WebGL2TexelTexture> texelBufferTextures = new HashMap<>();

	private CompiledRenderPipeline.CreateInfo lastPipelineInfo;
	private WebGL2Program lastProgram;
	private long drawCallsTotal;

	protected WebGL2CommandEncoder(final WebGL2Device device) {
		this.device = device;
		this.gl = device.gl();
		this.readFbo = this.gl.createFramebuffer();
		this.drawFbo = this.gl.createFramebuffer();
	}

	WebGL2Device device() {
		return this.device;
	}

	WebGL2RenderingContextExt gl() {
		return this.gl;
	}

	public long getDrawCallsTotal() {
		return this.drawCallsTotal;
	}

	private static Int8Array asInt8(final ByteBuffer data) {
		return Int8Array.fromJavaBuffer(data);
	}

	private static Uint8Array asUint8(final ByteBuffer data) {
		Int8Array i8 = Int8Array.fromJavaBuffer(data);
		return Uint8Array.create(i8.getBuffer(), i8.getByteOffset(), i8.getLength());
	}

	@Override
	public void submit() {
		if (this.transientMemory != null) {
			this.transientMemory.rotate();
		}
	}

	@Override
	public com.mojang.renderpearl.api.buffers.TransientMemory transientMemory() {
		if (this.transientMemory == null) {
			this.transientMemory = new WebGL2TransientMemory(this.gl);
		}
		return this.transientMemory;
	}

	private void bindColorDepthFbo(final WebGLFramebuffer fbo, final int target, final List<WebGL2Texture> colors, final int[] colorMips,
			final WebGL2Texture depth, final int depthMip, final WebGL2Texture stencil, final int stencilMip) {
		this.gl.bindFramebuffer(target, fbo);
		for (int i = 0; i < colors.size(); i++) {
			WebGL2Texture texture = colors.get(i);
			int mip = i < colorMips.length ? colorMips[i] : 0;
			this.gl.framebufferTexture2D(target, WebGL2Const.GL_COLOR_ATTACHMENT0 + i, WebGL2Const.GL_TEXTURE_2D,
					texture == null ? null : texture.id, texture == null ? 0 : mip);
		}
		// Detach color attachments left over from a pass that had more targets.
		// Framebuffer attachment state is per-FBO, so count per FBO.
		int previous = this.colorAttachmentCounts.getOrDefault(fbo, 0);
		for (int i = colors.size(); i < previous; i++) {
			this.gl.framebufferTexture2D(target, WebGL2Const.GL_COLOR_ATTACHMENT0 + i, WebGL2Const.GL_TEXTURE_2D, null, 0);
		}
		this.colorAttachmentCounts.put(fbo, colors.size());
		this.gl.framebufferTexture2D(target, WebGL2Const.GL_DEPTH_ATTACHMENT, WebGL2Const.GL_TEXTURE_2D,
				depth == null ? null : depth.id, depth == null ? 0 : depthMip);
		this.gl.framebufferTexture2D(target, WebGL2Const.GL_STENCIL_ATTACHMENT, WebGL2Const.GL_TEXTURE_2D,
				stencil == null ? null : stencil.id, stencil == null ? 0 : stencilMip);
		// Draw-buffer state belongs to the bound framebuffer: set it on every bind so a
		// clear or copy cannot inherit GL_NONE from the previous depth/stencil clear.
		if (colors.isEmpty()) {
			this.gl.drawBuffers(new int[] { 0 });
		} else {
			int[] drawBuffers = new int[colors.size()];
			for (int i = 0; i < drawBuffers.length; i++) {
				drawBuffers[i] = WebGL2Const.GL_COLOR_ATTACHMENT0 + i;
			}
			this.gl.drawBuffers(drawBuffers);
		}
	}

	@Override
	public RenderPassBackend createRenderPass(final RenderPassDescriptor descriptor) {
		List<WebGL2Texture> colors = new ArrayList<>();
		List<Integer> colorMipLevels = new ArrayList<>();
		WebGL2Texture depth = null;
		int depthMip = 0;
		WebGL2Texture stencil = null;
		int stencilMip = 0;
		WebGL2TextureView first = null;
		for (RenderPassDescriptor.Attachment attachment : descriptor.attachments()) {
			WebGL2TextureView view = (WebGL2TextureView) attachment.textureView();
			GpuFormat format = view.texture().getFormat();
			if (format.hasColorAspect()) {
				colors.add(view.texture());
				colorMipLevels.add(view.baseMipLevel());
			} else {
				if (format.hasDepthAspect()) {
					depth = view.texture();
					depthMip = view.baseMipLevel();
				}
				if (format.hasStencilAspect()) {
					stencil = view.texture();
					stencilMip = view.baseMipLevel();
				}
			}
			if (first == null) {
				first = view;
			}
		}
		int[] colorMips = new int[colorMipLevels.size()];
		for (int i = 0; i < colorMips.length; i++) {
			colorMips[i] = colorMipLevels.get(i);
		}
		this.bindColorDepthFbo(this.drawFbo, WebGL2Const.GL_FRAMEBUFFER, colors, colorMips, depth, depthMip, stencil, stencilMip);

		this.gl.enable(WebGL2Const.GL_SCISSOR_TEST);
		this.gl.scissor(descriptor.renderArea().x(), descriptor.renderArea().y(), descriptor.renderArea().width(), descriptor.renderArea().height());

		for (RenderPassDescriptor.Attachment attachment : descriptor.attachments()) {
			RenderPassDescriptor.Attachment.ClearValue clearValue = attachment.clearValue();
			if (clearValue == null) {
				continue;
			}
			GpuFormat format = attachment.textureView().texture().getFormat();
			if (format.hasColorAspect()) {
				Vector4fc cv = clearValue.color();
				this.gl.colorMask(true, true, true, true);
				this.gl.clearColor(cv.x(), cv.y(), cv.z(), cv.w());
				this.gl.clear(WebGL2Const.GL_COLOR_BUFFER_BIT);
			} else {
				if (format.hasDepthAspect()) {
					this.gl.depthMask(true);
					this.gl.clearDepth(clearValue.depth());
					this.gl.clear(WebGL2Const.GL_DEPTH_BUFFER_BIT);
				}
				if (format.hasStencilAspect()) {
					this.gl.stencilMask(0xFF);
					this.gl.clearStencil(clearValue.stencil());
					this.gl.clear(WebGL2Const.GL_STENCIL_BUFFER_BIT);
				}
			}
		}

		int width = first != null ? first.getWidth(0) : 1;
		int height = first != null ? first.getHeight(0) : 1;
		this.gl.viewport(0, 0, width, height);
		this.lastPipelineInfo = null;

		ScissorState scissorState = new ScissorState();
		scissorState.enable(descriptor.renderArea().x(), descriptor.renderArea().y(), descriptor.renderArea().width(), descriptor.renderArea().height());
		return new WebGL2RenderPass(this, this.device, descriptor.layout(), scissorState);
	}

	@Override
	public void submitRenderPass() {
		this.gl.bindFramebuffer(WebGL2Const.GL_FRAMEBUFFER, null);
	}

	public void beginSubpass(final RenderPassLayout layout, final int subpass) {
		// WebGL2 renders every subpass into the same bound attachments. Input
		// attachments (subpassLoad) are not available, so nothing to rebind here.
	}

	@Override
	public void clearColorTexture(final GpuTexture colorTexture, final Vector4fc clearColor) {
		this.bindColorDepthFbo(this.drawFbo, WebGL2Const.GL_FRAMEBUFFER, List.of((WebGL2Texture) colorTexture), new int[] { 0 }, null, 0, null, 0);
		this.gl.clearColor(clearColor.x(), clearColor.y(), clearColor.z(), clearColor.w());
		this.gl.disable(WebGL2Const.GL_SCISSOR_TEST);
		this.gl.colorMask(true, true, true, true);
		this.gl.clear(WebGL2Const.GL_COLOR_BUFFER_BIT);
		this.gl.bindFramebuffer(WebGL2Const.GL_FRAMEBUFFER, null);
	}

	@Override
	public void clearColorAndDepthTextures(final GpuTexture colorTexture, final Vector4fc clearColor, final GpuTexture depthTexture,
			final double clearDepth) {
		WebGL2Texture depth = (WebGL2Texture) depthTexture;
		WebGL2Texture stencil = depthTexture.getFormat().hasStencilAspect() ? depth : null;
		this.bindColorDepthFbo(this.drawFbo, WebGL2Const.GL_FRAMEBUFFER, List.of((WebGL2Texture) colorTexture), new int[] { 0 },
				depth, 0, stencil, 0);
		this.gl.disable(WebGL2Const.GL_SCISSOR_TEST);
		this.gl.clearDepth((float) clearDepth);
		this.gl.clearColor(clearColor.x(), clearColor.y(), clearColor.z(), clearColor.w());
		this.gl.depthMask(true);
		this.gl.colorMask(true, true, true, true);
		this.gl.clear(WebGL2Const.GL_COLOR_BUFFER_BIT | WebGL2Const.GL_DEPTH_BUFFER_BIT);
		this.gl.bindFramebuffer(WebGL2Const.GL_FRAMEBUFFER, null);
	}

	@Override
	public void clearDepthTexture(final GpuTexture depthTexture, final double clearDepth) {
		this.bindColorDepthFbo(this.drawFbo, WebGL2Const.GL_FRAMEBUFFER, new ArrayList<>(), new int[0], (WebGL2Texture) depthTexture, 0, null, 0);
		this.gl.clearDepth((float) clearDepth);
		this.gl.depthMask(true);
		this.gl.disable(WebGL2Const.GL_SCISSOR_TEST);
		this.gl.clear(WebGL2Const.GL_DEPTH_BUFFER_BIT);
		this.gl.bindFramebuffer(WebGL2Const.GL_FRAMEBUFFER, null);
	}

	@Override
	public void clearStencilTexture(final GpuTexture stencilTexture, final byte clearStencil) {
		this.bindColorDepthFbo(this.drawFbo, WebGL2Const.GL_FRAMEBUFFER, new ArrayList<>(), new int[0], null, 0, (WebGL2Texture) stencilTexture, 0);
		this.gl.stencilMask(0xFF);
		this.gl.clearStencil(clearStencil);
		this.gl.disable(WebGL2Const.GL_SCISSOR_TEST);
		this.gl.clear(WebGL2Const.GL_STENCIL_BUFFER_BIT);
		this.gl.bindFramebuffer(WebGL2Const.GL_FRAMEBUFFER, null);
	}

	@Override
	public void writeToBuffer(final GpuBufferSlice slice, final ByteBuffer data) {
		WebGL2Buffer buffer = (WebGL2Buffer) slice.buffer();
		buffer.checkCanBeUsed();
		this.gl.bindBuffer(buffer.target(), buffer.handle());
		this.gl.bufferSubData(buffer.target(), (int) slice.offset(), asInt8(data));
		this.gl.bindBuffer(buffer.target(), null);
		buffer.markWritten(slice.offset(), data.remaining());
	}

	@Override
	public void copyToBuffer(final GpuBufferSlice source, final GpuBufferSlice target) {
		WebGL2Buffer src = (WebGL2Buffer) source.buffer();
		WebGL2Buffer dst = (WebGL2Buffer) target.buffer();
		src.checkCanBeUsed();
		dst.checkCanBeUsed();
		// WebGL2 forbids copyBufferSubData when exactly one endpoint is bound to
		// ELEMENT_ARRAY_BUFFER. Round-trip through the CPU in that case.
		final boolean srcElem = src.target() == WebGL2Const.GL_ELEMENT_ARRAY_BUFFER;
		final boolean dstElem = dst.target() == WebGL2Const.GL_ELEMENT_ARRAY_BUFFER;
		if (srcElem != dstElem) {
			final int len = (int) source.length();
			final Int8Array view = Int8Array.create(len);
			this.gl.bindBuffer(src.target(), src.handle());
			this.gl.getBufferSubData(src.target(), (int) source.offset(), view, 0, len);
			this.gl.bindBuffer(src.target(), null);
			this.gl.bindBuffer(dst.target(), dst.handle());
			this.gl.bufferSubData(dst.target(), (int) target.offset(), view);
			this.gl.bindBuffer(dst.target(), null);
			dst.markWritten(target.offset(), source.length());
			return;
		}
		this.gl.bindBuffer(WebGL2Const.GL_COPY_READ_BUFFER, src.handle());
		this.gl.bindBuffer(WebGL2Const.GL_COPY_WRITE_BUFFER, dst.handle());
		this.gl.copyBufferSubData(WebGL2Const.GL_COPY_READ_BUFFER, WebGL2Const.GL_COPY_WRITE_BUFFER, (int) source.offset(),
				(int) target.offset(), (int) source.length());
		this.gl.bindBuffer(WebGL2Const.GL_COPY_READ_BUFFER, null);
		this.gl.bindBuffer(WebGL2Const.GL_COPY_WRITE_BUFFER, null);
		dst.markWritten(target.offset(), source.length());
	}

	@Override
	public void writeToTexture(final GpuTexture destination, final ByteBuffer source, final int mipLevel, final int depthOrLayer, final int destX,
			final int destY, final int width, final int height) {
		WebGL2Texture tex = (WebGL2Texture) destination;
		int target;
		if (tex.cubemap) {
			target = WebGL2Const.CUBEMAP_TARGETS[depthOrLayer % 6];
			this.gl.bindTexture(WebGL2Const.GL_TEXTURE_CUBE_MAP, tex.id);
		} else {
			target = WebGL2Const.GL_TEXTURE_2D;
			this.gl.bindTexture(WebGL2Const.GL_TEXTURE_2D, tex.id);
		}
		this.gl.pixelStorei(WebGL2Const.GL_UNPACK_ROW_LENGTH, width);
		this.gl.pixelStorei(WebGL2Const.GL_UNPACK_SKIP_PIXELS, 0);
		this.gl.pixelStorei(WebGL2Const.GL_UNPACK_SKIP_ROWS, 0);
		this.gl.pixelStorei(WebGL2Const.GL_UNPACK_ALIGNMENT, destination.getFormat().byteAlignment());
		this.gl.texSubImage2D(target, mipLevel, destX, destY, width, height, WebGL2Const.toGlExternalId(destination.getFormat()), 5121,
				asUint8(source));
	}

	@Override
	public void copyBufferToTexture(final GpuBufferSlice source, final int sourceX, final int sourceY, final int sourceWidth, final int sourceHeight,
			final GpuTexture destination, final int destinationX, final int destinationY, final int copyWidth, final int copyHeight, final int mipLevel,
			final int arrayLayer) {
		WebGL2Texture tex = (WebGL2Texture) destination;
		int target;
		if (tex.cubemap) {
			target = WebGL2Const.CUBEMAP_TARGETS[arrayLayer % 6];
			this.gl.bindTexture(WebGL2Const.GL_TEXTURE_CUBE_MAP, tex.id);
		} else {
			target = WebGL2Const.GL_TEXTURE_2D;
			this.gl.bindTexture(WebGL2Const.GL_TEXTURE_2D, tex.id);
		}
		int texelSize = destination.getFormat().blockSize();
		long skipBytes = (sourceX + (long) sourceY * sourceWidth) * texelSize;
		WebGL2Buffer srcBuf = (WebGL2Buffer) source.buffer();
		this.gl.bindBuffer(WebGL2Const.GL_PIXEL_UNPACK_BUFFER, srcBuf.handle());
		this.gl.pixelStorei(WebGL2Const.GL_UNPACK_ROW_LENGTH, sourceWidth);
		this.gl.pixelStorei(WebGL2Const.GL_UNPACK_IMAGE_HEIGHT, sourceHeight);
		this.gl.pixelStorei(WebGL2Const.GL_UNPACK_SKIP_PIXELS, 0);
		this.gl.pixelStorei(WebGL2Const.GL_UNPACK_SKIP_ROWS, 0);
		this.gl.pixelStorei(WebGL2Const.GL_UNPACK_ALIGNMENT, destination.getFormat().byteAlignment());
		this.gl.texSubImage2D(target, mipLevel, destinationX, destinationY, copyWidth, copyHeight,
				WebGL2Const.toGlExternalId(destination.getFormat()), WebGL2Const.toGlType(destination.getFormat()),
				(int) (source.offset() + skipBytes));
		this.gl.bindBuffer(WebGL2Const.GL_PIXEL_UNPACK_BUFFER, null);
	}

	@Override
	public void copyTextureToBuffer(final GpuTexture source, final GpuBuffer destination, final long offset, final int mipLevel, final int x,
			final int y, final int width, final int height) {
		WebGL2Buffer dst = (WebGL2Buffer) destination;
		dst.checkCanBeUsed();
		this.bindColorDepthFbo(this.readFbo, WebGL2Const.GL_READ_FRAMEBUFFER, List.of((WebGL2Texture) source), new int[] { mipLevel }, null, 0, null, 0);
		this.gl.bindBuffer(WebGL2Const.GL_PIXEL_PACK_BUFFER, dst.handle());
		this.gl.pixelStorei(WebGL2Const.GL_PACK_ROW_LENGTH, width);
		this.gl.readPixels(x, y, width, height, WebGL2Const.toGlExternalId(source.getFormat()),
				WebGL2Const.toGlType(source.getFormat()), (int) offset);
		this.gl.bindBuffer(WebGL2Const.GL_PIXEL_PACK_BUFFER, null);
		this.gl.bindFramebuffer(WebGL2Const.GL_READ_FRAMEBUFFER, null);
	}

	@Override
	public void copyTextureToTexture(final GpuTexture source, final GpuTexture destination, final int mipLevel, final int destX, final int destY,
			final int sourceX, final int sourceY, final int width, final int height) {
		boolean isDepth = source.getFormat().hasDepthAspect();
		WebGL2Texture srcTex = (WebGL2Texture) source;
		WebGL2Texture dstTex = (WebGL2Texture) destination;
		this.bindColorDepthFbo(this.readFbo, WebGL2Const.GL_READ_FRAMEBUFFER, isDepth ? new ArrayList<>() : List.of(srcTex), new int[] { mipLevel },
				isDepth ? srcTex : null, mipLevel, null, 0);
		this.bindColorDepthFbo(this.drawFbo, WebGL2Const.GL_DRAW_FRAMEBUFFER, isDepth ? new ArrayList<>() : List.of(dstTex), new int[] { mipLevel },
				isDepth ? dstTex : null, mipLevel, null, 0);
		int mask = isDepth ? WebGL2Const.GL_DEPTH_BUFFER_BIT : WebGL2Const.GL_COLOR_BUFFER_BIT;
		this.gl.blitFramebuffer(sourceX, sourceY, sourceX + width, sourceY + height, destX, destY, destX + width, destY + height, mask,
				WebGL2Const.GL_NEAREST);
		this.gl.bindFramebuffer(WebGL2Const.GL_READ_FRAMEBUFFER, null);
		this.gl.bindFramebuffer(WebGL2Const.GL_DRAW_FRAMEBUFFER, null);
	}

	private static WebGLProgram presentProgram;
	private static WebGLUniformLocation presentTexLoc;
	private static WebGLVertexArrayObject presentVao;
	private static boolean presentPipelineFailed;

	private void ensurePresentPipeline() {
		if (presentProgram != null || presentPipelineFailed) {
			return;
		}
		final String vsh = "#version 300 es\n"
				+ "precision highp float;\n"
				+ "out vec2 v_uv;\n"
				+ "void main() {\n"
				+ "  vec2 p = vec2(float((gl_VertexID << 1) & 2), float(gl_VertexID & 2));\n"
				+ "  v_uv = p;\n"
				+ "  gl_Position = vec4(p * 2.0 - 1.0, 0.0, 1.0);\n"
				+ "}\n";
		final String fsh = "#version 300 es\n"
				+ "precision highp float;\n"
				+ "uniform sampler2D u_tex;\n"
				+ "in vec2 v_uv;\n"
				+ "out vec4 fragColor;\n"
				+ "void main() {\n"
				+ "  fragColor = texture(u_tex, v_uv);\n"
				+ "}\n";
		WebGLShader vs = this.gl.createShader(WebGL2Const.GL_VERTEX_SHADER);
		this.gl.shaderSource(vs, vsh);
		this.gl.compileShader(vs);
		if (!this.gl.getShaderParameterb(vs, WebGL2Const.GL_COMPILE_STATUS)) {
			System.err.println("eagler-present: present VS compile failed: " + this.gl.getShaderInfoLog(vs));
			this.gl.deleteShader(vs);
			presentPipelineFailed = true;
			return;
		}
		WebGLShader fs = this.gl.createShader(WebGL2Const.GL_FRAGMENT_SHADER);
		this.gl.shaderSource(fs, fsh);
		this.gl.compileShader(fs);
		if (!this.gl.getShaderParameterb(fs, WebGL2Const.GL_COMPILE_STATUS)) {
			System.err.println("eagler-present: present FS compile failed: " + this.gl.getShaderInfoLog(fs));
			this.gl.deleteShader(vs);
			this.gl.deleteShader(fs);
			presentPipelineFailed = true;
			return;
		}
		WebGLProgram prog = this.gl.createProgram();
		this.gl.attachShader(prog, vs);
		this.gl.attachShader(prog, fs);
		this.gl.linkProgram(prog);
		if (!this.gl.getProgramParameterb(prog, WebGL2Const.GL_LINK_STATUS)) {
			System.err.println("eagler-present: present program link failed: " + this.gl.getProgramInfoLog(prog));
			this.gl.deleteProgram(prog);
			this.gl.deleteShader(vs);
			this.gl.deleteShader(fs);
			presentPipelineFailed = true;
			return;
		}
		this.gl.deleteShader(vs);
		this.gl.deleteShader(fs);
		presentTexLoc = this.gl.getUniformLocation(prog, "u_tex");
		presentVao = this.gl.createVertexArray();
		presentProgram = prog;
	}

	public void presentTexture(final GpuTextureView textureView, final int swapchainWidth, final int swapchainHeight) {
		this.ensurePresentPipeline();
		WebGL2Texture srcTex = ((WebGL2TextureView) textureView).texture();

		this.gl.bindFramebuffer(WebGL2Const.GL_FRAMEBUFFER, null);
		this.gl.viewport(0, 0, swapchainWidth, swapchainHeight);
		this.gl.disable(WebGL2Const.GL_SCISSOR_TEST);
		this.gl.disable(WebGL2Const.GL_DEPTH_TEST);
		this.gl.disable(WebGL2Const.GL_BLEND);
		this.gl.disable(WebGL2Const.GL_CULL_FACE);
		this.gl.disable(WebGL2Const.GL_STENCIL_TEST);
		this.gl.depthMask(true);
		this.gl.colorMask(true, true, true, true);

		if (presentProgram != null) {
			this.gl.useProgram(presentProgram);
			this.gl.activeTexture(WebGL2Const.GL_TEXTURE0);
			this.gl.bindSampler(0, null);
			this.gl.bindTexture(WebGL2Const.GL_TEXTURE_2D, srcTex.id);
			this.gl.texParameteri(WebGL2Const.GL_TEXTURE_2D, WebGL2Const.GL_TEXTURE_MIN_FILTER, WebGL2Const.GL_NEAREST);
			this.gl.texParameteri(WebGL2Const.GL_TEXTURE_2D, WebGL2Const.GL_TEXTURE_MAG_FILTER, WebGL2Const.GL_NEAREST);
			this.gl.texParameteri(WebGL2Const.GL_TEXTURE_2D, WebGL2Const.GL_TEXTURE_WRAP_S, WebGL2Const.GL_CLAMP_TO_EDGE);
			this.gl.texParameteri(WebGL2Const.GL_TEXTURE_2D, WebGL2Const.GL_TEXTURE_WRAP_T, WebGL2Const.GL_CLAMP_TO_EDGE);
			this.gl.uniform1i(presentTexLoc, 0);
			this.gl.bindVertexArray(presentVao);
			this.gl.drawArrays(WebGL2Const.GL_TRIANGLES, 0, 3);
			this.gl.bindVertexArray(null);
			this.lastProgram = null;
		}
	}

	@Override
	public GpuFence createFence() {
		return new WebGL2Fence(this.gl);
	}

	@Override
	public void writeTimestamp(final GpuQueryPool pool, final int index) {
		((WebGL2QueryPool) pool).writeTimestamp(index);
	}

	protected void executeDraw(final WebGL2RenderPass renderPass, final int baseVertex, final int firstIndex, final int drawCount,
			final IndexType indexType, final int instanceCount, final int firstInstance) {
		if (!this.trySetup(renderPass)) {
			return;
		}
		renderPass.pipeline.vertexArray().bind(renderPass.vertexBuffers, indexType != null ? baseVertex : 0);
		this.drawFromBuffers(renderPass, baseVertex, firstIndex, drawCount, indexType, renderPass.pipeline, instanceCount);
	}

	private void drawFromBuffers(final WebGL2RenderPass renderPass, final int baseVertex, final int firstIndex, final int drawCount,
			final IndexType indexType, final WebGL2RenderPipeline pipeline, final int instanceCount) {
		++this.drawCallsTotal;
		int mode = WebGL2Const.toGl(pipeline.createInfo().primitiveTopology());
		if (indexType != null) {
			this.gl.bindBuffer(WebGL2Const.GL_ELEMENT_ARRAY_BUFFER, ((WebGL2Buffer) renderPass.indexBuffer).handle());
			this.gl.drawElementsInstanced(mode, drawCount, WebGL2Const.toGl(indexType), firstIndex * indexType.bytes, instanceCount);
		} else {
			this.gl.drawArraysInstanced(mode, baseVertex, drawCount, instanceCount);
		}
	}

	private void bindTexelBuffer(final WebGL2Uniform.TexelBuffer uniform, final GpuBufferSlice slice) {
		WebGL2Buffer buffer = (WebGL2Buffer) slice.buffer();
		WebGL2TexelTexture texture = this.texelBufferTextures.get(buffer);
		if (texture == null || texture.format != uniform.format()) {
			if (texture != null) {
				texture.close();
			}
			texture = new WebGL2TexelTexture(this.gl, uniform.format());
			this.texelBufferTextures.put(buffer, texture);
		}
		texture.update(buffer);
		if (uniform.location() != null) {
			this.gl.uniform1i(uniform.location(), uniform.samplerIndex());
		}
		this.gl.activeTexture(WebGL2Const.GL_TEXTURE0 + uniform.samplerIndex());
		this.gl.bindTexture(WebGL2Const.GL_TEXTURE_2D, texture.id);
		this.gl.bindSampler(uniform.samplerIndex(), null);
	}

	private void bindUbo(final WebGL2Uniform.Ubo ubo, final GpuBufferSlice slice) {
		final WebGL2Buffer buf = (WebGL2Buffer) slice.buffer();
		final int offset = (int) slice.offset();
		final int sliceLen = (int) slice.length();
		int bindSize = sliceLen;
		if (sliceLen > buf.glCapacity() - offset) {
			bindSize = buf.glCapacity() - offset;
		}
		this.gl.bindBufferRange(WebGL2Const.GL_UNIFORM_BUFFER, ubo.blockBinding(), buf.handle(), offset, bindSize);
	}

	private boolean trySetup(final WebGL2RenderPass renderPass) {
		if (renderPass.pipeline == null || renderPass.pipeline.program() == WebGL2Program.INVALID_PROGRAM) {
			return false;
		}
		CompiledRenderPipeline.CreateInfo createInfo = renderPass.pipeline.createInfo();
		WebGL2Program program = renderPass.pipeline.program();
		this.applyPipelineState(createInfo);
		boolean differentProgram = this.lastProgram != program;
		if (differentProgram) {
			this.gl.useProgram(program.getProgramId());
			this.lastProgram = program;
		}
		if (differentProgram || renderPass.anyUniformDirty) {
			for (int i = 0; i < renderPass.uniforms.length; i++) {
				if (!differentProgram && !renderPass.dirtyUniforms[i]) {
					continue;
				}
				WebGL2Uniform uniform = program.uniformAt(i);
				Object value = renderPass.uniforms[i];
				if (uniform == null || value == null) {
					continue;
				}
				switch (uniform) {
					case WebGL2Uniform.Ubo ubo -> {
						if (value instanceof GpuBufferSlice slice) {
							this.bindUbo(ubo, slice);
						}
					}
					case WebGL2Uniform.TexelBuffer texel -> {
						if (value instanceof GpuBufferSlice slice) {
							this.bindTexelBuffer(texel, slice);
						}
					}
					case WebGL2Uniform.Sampler sampler -> {
						WebGL2TextureView view;
						WebGL2Sampler samplerObject;
						if (value instanceof TextureViewAndSampler pair) {
							view = (WebGL2TextureView) pair.view();
							samplerObject = (WebGL2Sampler) pair.sampler();
						} else if (value instanceof GpuTextureView textureView) {
							view = (WebGL2TextureView) textureView;
							samplerObject = null;
						} else {
							continue;
						}
						this.gl.uniform1i(sampler.location(), sampler.samplerIndex());
						this.gl.activeTexture(WebGL2Const.GL_TEXTURE0 + sampler.samplerIndex());
						WebGL2Texture texture = view.texture();
						int target = texture.cubemap ? WebGL2Const.GL_TEXTURE_CUBE_MAP : WebGL2Const.GL_TEXTURE_2D;
						this.gl.bindTexture(target, texture.id);
						this.gl.bindSampler(sampler.samplerIndex(), samplerObject == null ? null : samplerObject.getId());
						this.gl.texParameteri(target, WebGL2Const.GL_TEXTURE_BASE_LEVEL, view.baseMipLevel());
						this.gl.texParameteri(target, WebGL2Const.GL_TEXTURE_MAX_LEVEL, view.baseMipLevel() + view.mipLevels() - 1);
					}
				}
			}
			for (int i = 0; i < renderPass.dirtyUniforms.length; i++) {
				renderPass.dirtyUniforms[i] = false;
			}
			renderPass.anyUniformDirty = false;
		}

		if (renderPass.isScissorEnabled()) {
			this.gl.enable(WebGL2Const.GL_SCISSOR_TEST);
			this.gl.scissor(renderPass.getScissorX(), renderPass.getScissorY(), renderPass.getScissorWidth(), renderPass.getScissorHeight());
		} else {
			this.gl.disable(WebGL2Const.GL_SCISSOR_TEST);
		}
		return true;
	}

	private void applyPipelineState(final CompiledRenderPipeline.CreateInfo createInfo) {
		if (this.lastPipelineInfo == createInfo) {
			return;
		}
		this.lastPipelineInfo = createInfo;
		DepthStencilState depthStencilState = createInfo.depthStencilState();
		if (depthStencilState != null) {
			this.gl.enable(WebGL2Const.GL_DEPTH_TEST);
			this.gl.depthFunc(WebGL2Const.toGl(depthStencilState.depthTest()));
			this.gl.depthMask(depthStencilState.writeDepth());
			if (depthStencilState.depthBiasConstant() == 0.0F && depthStencilState.depthBiasScaleFactor() == 0.0F) {
				this.gl.disable(WebGL2Const.GL_POLYGON_OFFSET_FILL);
			} else {
				this.gl.polygonOffset(depthStencilState.depthBiasScaleFactor(), depthStencilState.depthBiasConstant());
				this.gl.enable(WebGL2Const.GL_POLYGON_OFFSET_FILL);
			}
		} else {
			this.gl.disable(WebGL2Const.GL_DEPTH_TEST);
			this.gl.depthMask(false);
			this.gl.disable(WebGL2Const.GL_POLYGON_OFFSET_FILL);
		}

		StencilTest stencilTest = depthStencilState != null ? depthStencilState.stencilTest() : null;
		if (stencilTest != null) {
			this.gl.enable(WebGL2Const.GL_STENCIL_TEST);
			this.applyStencilFace(WebGL2Const.GL_FRONT, stencilTest.front());
			this.applyStencilFace(WebGL2Const.GL_BACK, stencilTest.back());
		} else {
			this.gl.disable(WebGL2Const.GL_STENCIL_TEST);
		}

		if (createInfo.cull()) {
			this.gl.enable(WebGL2Const.GL_CULL_FACE);
		} else {
			this.gl.disable(WebGL2Const.GL_CULL_FACE);
		}

		boolean blendApplied = false;
		for (ColorTargetState state : createInfo.colorTargetStates()) {
			if (state != null && !blendApplied) {
				if (state.blendFunction().isPresent()) {
					this.gl.enable(WebGL2Const.GL_BLEND);
					var blend = state.blendFunction().get();
					this.gl.blendFuncSeparate(WebGL2Const.toGl(blend.color().sourceFactor()), WebGL2Const.toGl(blend.color().destFactor()),
							WebGL2Const.toGl(blend.alpha().sourceFactor()), WebGL2Const.toGl(blend.alpha().destFactor()));
					this.gl.blendEquationSeparate(WebGL2Const.toGl(blend.color().op()), WebGL2Const.toGl(blend.alpha().op()));
				} else {
					this.gl.disable(WebGL2Const.GL_BLEND);
				}
				blendApplied = true;
			}
		}
		ColorTargetState first = createInfo.colorTargetStates().isEmpty() ? null : createInfo.colorTargetStates().get(0);
		if (first != null) {
			this.gl.colorMask(first.writeRed(), first.writeGreen(), first.writeBlue(), first.writeAlpha());
		}
	}

	private void applyStencilFace(final int face, final StencilTest.PerFace state) {
		if (state == null) {
			this.gl.stencilFuncSeparate(face, WebGL2Const.toGl(CompareOp.ALWAYS_PASS), 0, 0xFF);
			this.gl.stencilOpSeparate(face, WebGL2Const.toGl(StencilTest.Op.KEEP), WebGL2Const.toGl(StencilTest.Op.KEEP),
					WebGL2Const.toGl(StencilTest.Op.KEEP));
			this.gl.stencilMaskSeparate(face, 0xFF);
			return;
		}
		this.gl.stencilFuncSeparate(face, WebGL2Const.toGl(state.compare()), state.reference() & 0xFF, state.compareMask() & 0xFF);
		this.gl.stencilOpSeparate(face, WebGL2Const.toGl(state.fail()), WebGL2Const.toGl(state.depthFail()), WebGL2Const.toGl(state.pass()));
		this.gl.stencilMaskSeparate(face, state.writeMask() & 0xFF);
	}

	@Override
	public void close() {
		if (this.transientMemory != null) {
			this.transientMemory.close();
		}
	}
}
