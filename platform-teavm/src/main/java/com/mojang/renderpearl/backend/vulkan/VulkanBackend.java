package com.mojang.renderpearl.backend.vulkan;

import com.mojang.renderpearl.api.device.BackendCreationException;
import com.mojang.renderpearl.api.device.GpuBackend;
import com.mojang.renderpearl.api.device.GpuDebugOptions;
import com.mojang.renderpearl.api.device.GpuDevice;

import org.jspecify.annotations.Nullable;

/**
 * Browser shadow of the desktop Vulkan backend. See GlBackend: the browser
 * installs the WebGL2 backend through EaglerHosted, so this desktop class must
 * not pull Vulkan and LWJGL into the TeaVM link.
 */
public class VulkanBackend implements GpuBackend {

	@Override
	public String getName() {
		return "Vulkan";
	}

	@Override
	public void loadLibrary() throws BackendCreationException {
		throw new BackendCreationException("Vulkan is not available in the browser",
				BackendCreationException.Reason.VULKAN_LOADER_MISSING);
	}

	@Override
	public void unloadLibrary() {
	}

	@Override
	public long createWindow(final @Nullable String title, final int width, final int height, final long flags) {
		return 0L;
	}

	@Override
	public GpuDevice createDevice(final String applicationName, final int applicationVersion, final GpuDebugOptions debugOptions)
			throws BackendCreationException {
		throw new BackendCreationException("Vulkan is not available in the browser",
				BackendCreationException.Reason.VULKAN_LOADER_MISSING);
	}
}
