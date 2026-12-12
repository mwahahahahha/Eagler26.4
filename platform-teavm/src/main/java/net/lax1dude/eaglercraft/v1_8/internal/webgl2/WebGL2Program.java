/*
 * Copyright (c) 2026 lax1dude / Eagler 26.4. All Rights Reserved.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
 * ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
 * WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE DISCLAIMED.
 */

package net.lax1dude.eaglercraft.v1_8.internal.webgl2;

import java.util.List;

import com.mojang.renderpearl.api.pipeline.CompiledRenderPipeline;
import com.mojang.renderpearl.api.pipeline.ShaderType;

import org.teavm.jso.JSBody;
import org.teavm.jso.webgl.WebGLProgram;
import org.teavm.jso.webgl.WebGLShader;
import org.teavm.jso.webgl.WebGLUniformLocation;

/**
 * WebGL2 program: compiles the browser GLSL (translated to ES 3.00), links it,
 * and maps every pipeline uniform to a UBO binding point or texture unit. The
 * game addresses uniforms by their numeric binding, so the table is indexed by
 * that binding.
 */
public class WebGL2Program implements AutoCloseable {

	public static final WebGL2Program INVALID_PROGRAM = new WebGL2Program(null, null, "invalid");

	private final WebGL2RenderingContextExt gl;
	private final WebGLProgram programId;
	private final String debugLabel;
	private WebGL2Uniform[] uniforms = new WebGL2Uniform[0];

	private WebGL2Program(final WebGL2RenderingContextExt gl, final WebGLProgram programId, final String debugLabel) {
		this.gl = gl;
		this.programId = programId;
		this.debugLabel = debugLabel;
	}

	public WebGLProgram getProgramId() {
		return this.programId;
	}

	public String getDebugLabel() {
		return this.debugLabel;
	}

	public int maxUniformBinding() {
		return this.uniforms.length - 1;
	}

	public WebGL2Uniform uniformAt(final int binding) {
		return binding >= 0 && binding < this.uniforms.length ? this.uniforms[binding] : null;
	}

	public static WebGL2ShaderModule compileShaderModule(final WebGL2RenderingContextExt gl, final String preprocessedSource, final String id,
			final ShaderType type) {
		String esSource;
		try {
			esSource = WebGL2ShaderTranslator.translate(preprocessedSource, type);
		} catch (IllegalArgumentException ex) {
			recordShaderCompile(id, false, ex.getMessage());
			System.err.println("eagler-webgl2: rejected incompatible " + type.getName() + " shader (" + id + "): " + ex.getMessage());
			return WebGL2ShaderModule.INVALID_SHADER;
		}
		WebGLShader shaderId = gl.createShader(WebGL2Const.toGl(type));
		gl.shaderSource(shaderId, esSource);
		gl.compileShader(shaderId);
		if (!gl.getShaderParameterb(shaderId, WebGL2Const.GL_COMPILE_STATUS)) {
			String logInfo = gl.getShaderInfoLog(shaderId);
			gl.deleteShader(shaderId);
			recordShaderCompile(id, false, logInfo);
			System.err.println("eagler-webgl2: couldn't compile " + type.getName() + " shader (" + id + "): "
					+ (logInfo == null ? "" : logInfo.trim()));
			dumpFailingLines(id, esSource, logInfo);
			return WebGL2ShaderModule.INVALID_SHADER;
		}
		recordShaderCompile(id, true, null);
		return new WebGL2ShaderModule(gl, shaderId, id, type);
	}

	/**
	 * Prints the translated source around every line the driver rejected, so a
	 * compile failure can be diagnosed from the browser console alone.
	 */
	private static void dumpFailingLines(final String id, final String source, final String logInfo) {
		if (logInfo == null || source == null) {
			return;
		}
		String[] lines = source.split("\n", -1);
		java.util.Set<Integer> reported = new java.util.TreeSet<>();
		java.util.regex.Matcher matcher = java.util.regex.Pattern.compile("ERROR:\\s*\\d+:(\\d+):").matcher(logInfo);
		while (matcher.find() && reported.size() < 12) {
			reported.add(Integer.valueOf(matcher.group(1)));
		}
		for (Integer lineNumber : reported) {
			int center = lineNumber.intValue() - 1;
			for (int i = Math.max(0, center - 2); i <= Math.min(lines.length - 1, center + 2); i++) {
				System.err.println("eagler-webgl2: " + id + " " + (i + 1) + "| " + lines[i]);
			}
			System.err.println("eagler-webgl2: " + id + " ---");
		}
	}

	@JSBody(params = { "id", "ok", "message" }, script = "try {"
			+ " var s = globalThis.__eaglerShaderPack || (globalThis.__eaglerShaderPack = {"
			+ " backend:'WebGL2 GLSL ES 3.00', api:1, compiled:0, failed:0, lastError:null});"
			+ " if(ok) s.compiled++; else { s.failed++; s.lastError = { shader:id, message:message || '' }; }"
			+ "} catch(e) {}")
	private static native void recordShaderCompile(String id, boolean ok, String message);

	public static WebGL2Program link(final WebGL2RenderingContextExt gl, final List<WebGL2ShaderModule> shaders,
			final CompiledRenderPipeline.CreateInfo createInfo) {
		WebGLProgram programId = gl.createProgram();
		if (programId == null) {
			throw new WebGL2ShaderException("Could not create shader program");
		}
		for (WebGL2ShaderModule shader : shaders) {
			gl.attachShader(programId, shader.getShader());
		}
		gl.linkProgram(programId);
		boolean linkStatus = gl.getProgramParameterb(programId, WebGL2Const.GL_LINK_STATUS);
		String linkMessage = gl.getProgramInfoLog(programId);
		if (!linkStatus || (linkMessage != null && linkMessage.contains("Failed for unknown reason"))) {
			gl.deleteProgram(programId);
			throw new WebGL2ShaderException("Error linking program " + createInfo.name() + ": " + linkMessage);
		}
		WebGL2Program program = new WebGL2Program(gl, programId, createInfo.name());
		program.setupUniforms(createInfo.uniforms());
		return program;
	}

	private void setupUniforms(final List<CompiledRenderPipeline.CreateInfo.Uniform> descriptions) {
		int maxBinding = 0;
		for (CompiledRenderPipeline.CreateInfo.Uniform uniform : descriptions) {
			maxBinding = Math.max(maxBinding, uniform.binding());
		}
		this.uniforms = new WebGL2Uniform[maxBinding + 1];
		int nextUboBinding = 0;
		int nextSamplerIndex = 0;
		this.gl.useProgram(this.programId);
		for (CompiledRenderPipeline.CreateInfo.Uniform description : descriptions) {
			switch (description.type()) {
				case UNIFORM_BUFFER -> {
					int blockIndex = this.gl.getUniformBlockIndex(this.programId, description.name());
					if ((blockIndex & 0xFFFFFFFFL) != 0xFFFFFFFFL) {
						int uboBinding = nextUboBinding++;
						this.gl.uniformBlockBinding(this.programId, blockIndex, uboBinding);
						this.uniforms[description.binding()] = new WebGL2Uniform.Ubo(uboBinding);
					}
				}
				case COMBINED_IMAGE_SAMPLER -> {
					WebGLUniformLocation location = this.gl.getUniformLocation(this.programId, description.name());
					if (location != null) {
						int samplerIndex = nextSamplerIndex++;
						this.gl.uniform1i(location, samplerIndex);
						this.uniforms[description.binding()] = new WebGL2Uniform.Sampler(location, samplerIndex);
					}
				}
				case INPUT_ATTACHMENT -> {
					// WebGL2 has no framebuffer fetch. Input attachments only exist on the
					// optional OIT path, which this backend does not run.
				}
				case TEXEL_BUFFER -> {
					// WebGL2 has no buffer textures: the shader was rewritten to sample a
					// 2D integer texture, and the encoder uploads the buffer into it.
					// Keep the table entry even if the driver reports no location, so the
					// encoder still binds the texture and the unit stays distinct from the
					// sampler2D units. A missing location means the driver kept the default
					// binding 0, and the texture still goes to this unit.
					WebGLUniformLocation location = this.gl.getUniformLocation(this.programId, description.name());
					int samplerIndex = nextSamplerIndex++;
					if (location != null) {
						this.gl.uniform1i(location, samplerIndex);
					}
					this.uniforms[description.binding()] = new WebGL2Uniform.TexelBuffer(location, samplerIndex,
							description.gpuFormat());
					System.err.println("eagler-webgl2: texel buffer " + description.name() + " location="
							+ (location != null ? "found" : "MISSING") + " unit=" + samplerIndex);
				}
			}
		}
		this.gl.useProgram(null);
	}

	@Override
	public void close() {
		if (this.programId != null && this.gl != null) {
			this.gl.deleteProgram(this.programId);
		}
	}
}
