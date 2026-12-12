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
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.OptionalDouble;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;

import com.mojang.blaze3d.pipeline.GlslCompiler;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.commands.GpuQueryPool;
import com.mojang.renderpearl.api.device.DeviceFeatures;
import com.mojang.renderpearl.api.device.DeviceInfo;
import com.mojang.renderpearl.api.device.DeviceLimits;
import com.mojang.renderpearl.api.device.DeviceType;
import com.mojang.renderpearl.api.device.GpuDebugOptions;
import com.mojang.renderpearl.api.device.GpuOutOfMemoryException;
import com.mojang.renderpearl.api.device.HintsAndWorkarounds;
import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.SpvModule;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.mojang.renderpearl.api.textures.GpuTexture;
import com.mojang.renderpearl.api.textures.GpuTextureView;
import com.mojang.renderpearl.backend.api.BackendRenderPipeline;
import com.mojang.renderpearl.backend.api.CommandEncoderBackend;
import com.mojang.renderpearl.backend.api.GpuDeviceBackend;
import com.mojang.renderpearl.backend.api.GpuSurfaceBackend;

import org.teavm.jso.webgl.WebGLTexture;

/**
 * WebGL2 implementation of GpuDeviceBackend.
 *
 * <p>All optional device features are reported false: WebGL2 has no multi-draw,
 * no indirect draw, no base instance and no persistent mapping. Textures are
 * per-mip texImage2D over TEXTURE_2D or TEXTURE_CUBE_MAP. Shaders arrive as
 * browser GLSL (see GlslCompiler) and are compiled to GLSL ES 3.00 here.</p>
 */
public class WebGL2Device implements GpuDeviceBackend {

	private final WebGL2RenderingContextExt gl;
	private final DeviceInfo deviceInfo;
	private final boolean anisotropySupported;

	private WebGL2CommandEncoder encoder;

	public WebGL2Device(final WebGL2RenderingContextExt gl, final GpuDebugOptions debugOptions) {
		this.gl = gl;

		Set<String> enabledExtensions = new HashSet<>();
		int maxAnisotropy = 1;
		boolean aniso = false;
		if (gl.getExtension("EXT_texture_filter_anisotropic") != null) {
			aniso = true;
			enabledExtensions.add("EXT_texture_filter_anisotropic");
			maxAnisotropy = (int) gl.getParameterf(34047);
			if (maxAnisotropy < 1) {
				maxAnisotropy = 1;
			}
		}
		this.anisotropySupported = aniso;
		if (gl.getExtension("EXT_color_buffer_float") != null) {
			enabledExtensions.add("EXT_color_buffer_float");
		}

		String renderer = safeStr(gl.getParameterString(WebGL2Const.GL_RENDERER), "WebGL 2.0");
		String vendor = safeStr(gl.getParameterString(WebGL2Const.GL_VENDOR), "unknown");
		String version = safeStr(gl.getParameterString(WebGL2Const.GL_VERSION), "WebGL 2.0");

		int maxTextureSize = gl.getParameteri(WebGL2Const.GL_MAX_TEXTURE_SIZE);
		int uboAlign = gl.getParameteri(WebGL2Const.GL_UNIFORM_BUFFER_OFFSET_ALIGNMENT);
		if (uboAlign <= 0) {
			uboAlign = 256;
		}

		// WebGL2 has no texel-buffer query. The backend emulates texel buffers with
		// ordinary buffers, so report a 16 MiB budget. A zero here made the chunk
		// staging buffer zero bytes and the first terrain upload crashed.
		int maxTexelBufferElements = (16 * 1024 * 1024) / 16;
		DeviceLimits limits = new DeviceLimits(maxAnisotropy, uboAlign, maxTextureSize, Long.MAX_VALUE, 0, 0, maxTexelBufferElements);
		DeviceFeatures features = new DeviceFeatures(false, false, false, false, false, false, false, false, false);
		this.deviceInfo = new DeviceInfo(renderer, vendor, version, false, "WebGL2", 0.0F, limits, features,
				Collections.unmodifiableSet(enabledExtensions), new HintsAndWorkarounds(false, false, false, false), DeviceType.OTHER);
	}

	private static String safeStr(final String s, final String fallback) {
		return s == null ? fallback : s;
	}

	public WebGL2RenderingContextExt gl() {
		return this.gl;
	}

	@Override
	public GpuSurfaceBackend createSurface(final long windowHandle, final BooleanSupplier isIconified, final boolean dxgi) {
		if (dxgi) {
			throw new IllegalArgumentException("WebGL2 does not support a DXGI surface");
		}
		return new WebGL2Surface(this.gl);
	}

	@Override
	public CommandEncoderBackend createCommandEncoder() {
		if (this.encoder == null) {
			this.encoder = new WebGL2CommandEncoder(this);
		}
		return this.encoder;
	}

	@Override
	public GpuSampler createSampler(final AddressMode addressModeU, final AddressMode addressModeV, final FilterMode minFilter,
			final FilterMode magFilter, final int maxAnisotropy, final OptionalDouble maxLod) {
		int anisotropy = Math.min(Math.max(1, maxAnisotropy), this.deviceInfo.limits().maxAnisotropy());
		return new WebGL2Sampler(this.gl, addressModeU, addressModeV, minFilter, magFilter, anisotropy, maxLod, this.anisotropySupported);
	}

	@Override
	public GpuTexture createTexture(final String label, final @GpuTexture.Usage int usage, final GpuFormat format, final int width,
			final int height, final int depthOrLayers, final int mipLevels) {
		boolean isCubemap = (usage & 16) != 0;
		WebGLTexture id = this.gl.createTexture();
		if (id == null) {
			throw new GpuOutOfMemoryException("Could not create texture object of " + width + "x" + height);
		}
		try {
			String textureLabel = label == null ? "webgl2-tex" : label;
			int target = isCubemap ? WebGL2Const.GL_TEXTURE_CUBE_MAP : WebGL2Const.GL_TEXTURE_2D;
			this.gl.bindTexture(target, id);
			this.gl.texParameteri(target, WebGL2Const.GL_TEXTURE_MAX_LEVEL, mipLevels - 1);
			this.gl.texParameteri(target, WebGL2Const.GL_TEXTURE_BASE_LEVEL, 0);
			if (format.hasDepthAspect()) {
				this.gl.texParameteri(target, WebGL2Const.GL_TEXTURE_COMPARE_MODE, 0);
			}

			int glInternalID = WebGL2Const.toGlInternalId(format);
			int glExternalID = WebGL2Const.toGlExternalId(format);
			int glType = WebGL2Const.toGlType(format);
			if (glInternalID == 0 || glExternalID == 0 || glType == 0) {
				throw new IllegalArgumentException(format + " format cannot be used to create textures");
			}

			for (int drain = 0; drain < 64 && this.gl.getError() != WebGL2Const.GL_NO_ERROR; drain++) {
			}

			if (isCubemap) {
				for (int cubeTarget : WebGL2Const.CUBEMAP_TARGETS) {
					for (int i = 0; i < mipLevels; i++) {
						this.gl.texImage2D(cubeTarget, i, glInternalID, width >> i, height >> i, 0, glExternalID, glType,
								(org.teavm.jso.typedarrays.ArrayBufferView) null);
					}
				}
			} else {
				for (int i = 0; i < mipLevels; i++) {
					this.gl.texImage2D(target, i, glInternalID, width >> i, height >> i, 0, glExternalID, glType,
							(org.teavm.jso.typedarrays.ArrayBufferView) null);
				}
			}

			int error = this.gl.getError();
			if (error == WebGL2Const.GL_OUT_OF_MEMORY) {
				throw new GpuOutOfMemoryException("Could not allocate texture of " + width + "x" + height + " for " + textureLabel);
			}
			if (error != WebGL2Const.GL_NO_ERROR) {
				throw new IllegalStateException("WebGL error " + error + " creating texture '" + textureLabel + "' ("
						+ format + " " + width + "x" + height + " mips=" + mipLevels + " internal=" + glInternalID
						+ " external=" + glExternalID + " type=" + glType + ")");
			}
			return new WebGL2Texture(this.gl, usage, textureLabel, format, width, height, depthOrLayers, mipLevels, id);
		} catch (RuntimeException | Error exception) {
			try {
				this.gl.deleteTexture(id);
			} catch (RuntimeException | Error cleanupException) {
				exception.addSuppressed(cleanupException);
			}
			throw exception;
		}
	}

	@Override
	public GpuTextureView createTextureView(final GpuTexture texture, final int baseMipLevel, final int mipLevels) {
		return new WebGL2TextureView((WebGL2Texture) texture, baseMipLevel, mipLevels);
	}

	@Override
	public GpuBuffer createBuffer(final Supplier<String> label, final @GpuBuffer.Usage int usage, final long size) {
		return new WebGL2Buffer(this.gl, usage, size, null);
	}

	@Override
	public GpuBuffer createBuffer(final Supplier<String> label, final @GpuBuffer.Usage int usage, final ByteBuffer data) {
		return new WebGL2Buffer(this.gl, usage, data.remaining(), data);
	}

	@Override
	public List<String> getLastDebugMessages() {
		return Collections.emptyList();
	}

	@Override
	public boolean isDebuggingEnabled() {
		return false;
	}

	@Override
	public BackendRenderPipeline.Pending compilePipeline(final CompiledRenderPipeline.CreateInfo createInfo) {
		if (createInfo.pushConstantsSize() > 0) {
			System.err.println("eagler-webgl2: pipeline " + createInfo.name() + " uses push constants, which WebGL2 does not support");
			return BackendRenderPipeline.Pending.NULL;
		}
		return () -> {
			List<WebGL2ShaderModule> modules = new ArrayList<>();
			try {
				for (SpvModule shader : createInfo.shaders()) {
					String source = GlslCompiler.sourceOf(shader.spv());
					if (source == null) {
						System.err.println("eagler-webgl2: pipeline " + createInfo.name() + " shader " + shader.name() + " is not browser GLSL");
						return null;
					}
					WebGL2ShaderModule module = WebGL2Program.compileShaderModule(this.gl, source, shader.name(), shader.type());
					if (module == WebGL2ShaderModule.INVALID_SHADER) {
						return null;
					}
					modules.add(module);
				}
				WebGL2Program program = WebGL2Program.link(this.gl, modules, createInfo);
				return new WebGL2RenderPipeline(createInfo, program, WebGL2VertexArray.create(this.gl, createInfo));
			} catch (RuntimeException e) {
				System.err.println("eagler-webgl2: couldn't compile pipeline " + createInfo.name() + ": " + e.getMessage());
				return null;
			} finally {
				for (WebGL2ShaderModule module : modules) {
					module.close();
				}
			}
		};
	}

	@Override
	public void close() {
		if (this.encoder != null) {
			this.encoder.close();
		}
	}

	@Override
	public GpuQueryPool createTimestampQueryPool(final int size) {
		return new WebGL2QueryPool(size);
	}

	@Override
	public long getTimestampCalibrationOffset() {
		return 0L;
	}

	@Override
	public DeviceInfo getDeviceInfo() {
		return this.deviceInfo;
	}
}
