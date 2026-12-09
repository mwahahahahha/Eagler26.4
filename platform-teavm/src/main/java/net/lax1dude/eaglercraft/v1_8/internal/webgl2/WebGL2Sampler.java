/*
 * Copyright (c) 2026 lax1dude / Eagler 26.4. All Rights Reserved.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
 * ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
 * WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE DISCLAIMED.
 */

package net.lax1dude.eaglercraft.v1_8.internal.webgl2;

import java.util.OptionalDouble;

import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;

import org.teavm.jso.webgl.WebGLSampler;

/** WebGL2 has sampler objects, so this is a direct port of the GL sampler. */
public class WebGL2Sampler implements GpuSampler {

	private final WebGL2RenderingContextExt gl;
	private final WebGLSampler id;
	private final AddressMode addressModeU;
	private final AddressMode addressModeV;
	private final FilterMode minFilter;
	private final FilterMode magFilter;
	private final int maxAnisotropy;
	private final OptionalDouble maxLod;
	private boolean closed;

	public WebGL2Sampler(final WebGL2RenderingContextExt gl, final AddressMode addressModeU, final AddressMode addressModeV,
			final FilterMode minFilter, final FilterMode magFilter, final int maxAnisotropy, final OptionalDouble maxLod, final boolean anisotropySupported) {
		this.gl = gl;
		this.addressModeU = addressModeU;
		this.addressModeV = addressModeV;
		this.minFilter = minFilter;
		this.magFilter = magFilter;
		this.maxAnisotropy = maxAnisotropy;
		this.maxLod = maxLod;
		this.id = gl.createSampler();
		gl.samplerParameteri(this.id, WebGL2Const.GL_TEXTURE_WRAP_S, WebGL2Const.toGl(addressModeU));
		gl.samplerParameteri(this.id, WebGL2Const.GL_TEXTURE_WRAP_T, WebGL2Const.toGl(addressModeV));
		if (maxAnisotropy > 1 && anisotropySupported) {
			gl.samplerParameterf(this.id, WebGL2Const.GL_TEXTURE_MAX_ANISOTROPY_EXT, maxAnisotropy);
		}
		// A MIPMAP min filter on a 1-mip texture samples black at minification on
		// ANGLE/D3D11. maxLod=0 means "never sample past mip 0", so use the plain
		// filter for textures without a mip chain.
		final boolean noMipmaps = maxLod.isPresent() && maxLod.getAsDouble() <= 0.0;
		switch (minFilter) {
			case NEAREST -> gl.samplerParameteri(this.id, WebGL2Const.GL_TEXTURE_MIN_FILTER,
					noMipmaps ? WebGL2Const.GL_NEAREST : WebGL2Const.GL_NEAREST_MIPMAP_LINEAR);
			case LINEAR -> gl.samplerParameteri(this.id, WebGL2Const.GL_TEXTURE_MIN_FILTER,
					noMipmaps ? WebGL2Const.GL_LINEAR : WebGL2Const.GL_LINEAR_MIPMAP_LINEAR);
		}
		switch (magFilter) {
			case NEAREST -> gl.samplerParameteri(this.id, WebGL2Const.GL_TEXTURE_MAG_FILTER, WebGL2Const.GL_NEAREST);
			// Pixel-art textures have no mip chain and tiny facial details; linear
			// magnification would blend them away.
			case LINEAR -> gl.samplerParameteri(this.id, WebGL2Const.GL_TEXTURE_MAG_FILTER,
					noMipmaps ? WebGL2Const.GL_NEAREST : WebGL2Const.GL_LINEAR);
		}
		if (maxLod.isPresent()) {
			gl.samplerParameterf(this.id, WebGL2Const.GL_TEXTURE_MAX_LOD, (float) maxLod.getAsDouble());
		}
	}

	public WebGLSampler getId() {
		return this.id;
	}

	@Override
	public AddressMode getAddressModeU() {
		return this.addressModeU;
	}

	@Override
	public AddressMode getAddressModeV() {
		return this.addressModeV;
	}

	@Override
	public FilterMode getMinFilter() {
		return this.minFilter;
	}

	@Override
	public FilterMode getMagFilter() {
		return this.magFilter;
	}

	@Override
	public int getMaxAnisotropy() {
		return this.maxAnisotropy;
	}

	@Override
	public OptionalDouble getMaxLod() {
		return this.maxLod;
	}

	@Override
	public boolean isClosed() {
		return this.closed;
	}

	@Override
	public void close() {
		if (!this.closed) {
			this.closed = true;
			this.gl.deleteSampler(this.id);
		}
	}
}
