package com.mojang.renderpearl.backend.opengl;

import com.mojang.renderpearl.api.device.BackendCreationException;
import com.mojang.renderpearl.api.device.GpuBackend;
import com.mojang.renderpearl.api.device.GpuDebugOptions;
import com.mojang.renderpearl.api.device.GpuDevice;

import org.jspecify.annotations.Nullable;

/**
 * Browser shadow of the desktop OpenGL backend. PreferredGraphicsApi constructs
 * this class for its desktop fallback list, which is unreachable in the browser
 * because ClientMain installs the WebGL2 factory through EaglerHosted. The
 * shadow keeps SDL, GLFW and the native OpenGL backend out of the TeaVM link.
 */
public class GlBackend implements GpuBackend {

	@Override
	public String getName() {
		return "OpenGL";
	}

	@Override
	public void loadLibrary() throws BackendCreationException {
		throw new BackendCreationException("Desktop OpenGL is not available in the browser", BackendCreationException.Reason.OPENGL_MISSING);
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
		throw new BackendCreationException("Desktop OpenGL is not available in the browser", BackendCreationException.Reason.OPENGL_MISSING);
	}
}
