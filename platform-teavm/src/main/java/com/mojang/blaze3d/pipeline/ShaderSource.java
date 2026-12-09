package com.mojang.blaze3d.pipeline;

import com.mojang.renderpearl.api.pipeline.ShaderType;
import net.minecraft.resources.Identifier;
import org.jspecify.annotations.Nullable;

/**
 * Browser shadow of the 26.4 shader source seam.
 *
 * <p>The desktop class stores include text inside a native ShadercIncludeResult
 * so shaderc can read it. WebGL2 has no shaderc: the browser path keeps the
 * include text as a Java string and preprocesses GLSL in GlslCompiler. The
 * method signatures that game code uses are identical, so ShaderManager.Configs
 * (compiled against the desktop class) links against this one unchanged.</p>
 */
public interface ShaderSource extends AutoCloseable {

	@Nullable
	String getShader(Identifier id, ShaderType type);

	ShaderSource.@Nullable CachedIncludeSource getInclude(Identifier id);

	@Override
	void close();

	record CachedIncludeSource(String source) implements AutoCloseable {

		public static ShaderSource.CachedIncludeSource create(final Identifier id, final String source) {
			return new CachedIncludeSource(source);
		}

		public static ShaderSource.CachedIncludeSource createError(final String message) {
			return new CachedIncludeSource(null);
		}

		@Override
		public void close() {
		}
	}
}
