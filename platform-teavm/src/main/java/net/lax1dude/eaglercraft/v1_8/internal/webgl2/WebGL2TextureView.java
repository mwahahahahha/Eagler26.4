/*
 * Copyright (c) 2026 lax1dude / Eagler 26.4. All Rights Reserved.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
 * ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
 * WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE DISCLAIMED.
 */

package net.lax1dude.eaglercraft.v1_8.internal.webgl2;

import com.mojang.renderpearl.backend.common.BaseGpuTextureView;

/**
 * WebGL2 has no separate texture-view object. A view is a mip window over its
 * texture, applied through TEXTURE_BASE_LEVEL / TEXTURE_MAX_LEVEL at bind time.
 */
public class WebGL2TextureView extends BaseGpuTextureView {

	private boolean closed;

	public WebGL2TextureView(final WebGL2Texture texture, final int baseMipLevel, final int mipLevels) {
		super(texture, baseMipLevel, mipLevels);
		texture.addViews();
	}

	@Override
	public WebGL2Texture texture() {
		return (WebGL2Texture) super.texture();
	}

	@Override
	public boolean isClosed() {
		return this.closed;
	}

	@Override
	public void close() {
		if (!this.closed) {
			this.closed = true;
			this.texture().removeViews();
		}
	}
}
