/*
 * Copyright (c) 2026 lax1dude / Eagler 26.4. All Rights Reserved.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
 * ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
 * WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE DISCLAIMED.
 */

package net.lax1dude.eaglercraft.v1_8.internal.webgl2;

import com.mojang.renderpearl.api.GpuFormat;

import org.teavm.jso.webgl.WebGLUniformLocation;

/** A bound program uniform: a uniform block (UBO) or a sampled texture unit. */
public sealed interface WebGL2Uniform permits WebGL2Uniform.Ubo, WebGL2Uniform.Sampler, WebGL2Uniform.TexelBuffer {


	record Ubo(int blockBinding) implements WebGL2Uniform {
	}

	record Sampler(WebGLUniformLocation location, int samplerIndex) implements WebGL2Uniform {
	}

	/** Emulated texel buffer: the bound GpuBuffer is uploaded to a 2D texture. */
	record TexelBuffer(WebGLUniformLocation location, int samplerIndex, GpuFormat format) implements WebGL2Uniform {
	}
}
