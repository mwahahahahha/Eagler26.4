/*
 * Copyright (c) 2026 lax1dude / Eagler 26.4. All Rights Reserved.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
 * ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
 * WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE DISCLAIMED.
 */

package net.lax1dude.eaglercraft.v1_8.internal.webgl2;

import com.mojang.renderpearl.api.pipeline.ShaderType;

/**
 * Turns the preprocessed GLSL 330 source into GLSL ES 3.00. The edits are:
 * rewrite the version line, add the mandatory precision qualifiers, drop
 * desktop extension directives, and remove explicit locations from varyings
 * (GLSL ES 3.00 only allows locations on vertex inputs and fragment outputs;
 * varyings link by name).
 */
public final class WebGL2ShaderTranslator {

	private WebGL2ShaderTranslator() {
	}

	private static final String ES_HEADER = "#version 300 es\n";
	private static final String EAGLER_PACK_HEADER = "#define EAGLER_WEBGL2 1\n";
	private static final int MAX_SHADER_SOURCE_CHARS = 4 * 1024 * 1024;
	// GLSL ES 3.00 requires a precision for every sampler type a shader uses;
	// integer samplers have no default, so declare all four in both stages.
	private static final String FRAGMENT_PRECISION = "precision highp float;\nprecision highp int;\n"
			+ "precision highp sampler2D;\nprecision highp samplerCube;\n"
			+ "precision highp isampler2D;\nprecision highp usampler2D;\n";
	private static final String VERTEX_PRECISION = FRAGMENT_PRECISION;

	/** Texture width used to emulate a texel buffer with a 2D integer texture. */
	public static final int TEXEL_BUFFER_WIDTH = 4096;

	public static String translate(final String originalSource, final ShaderType type) {
		String source = rewriteVertexIndex(originalSource);
		source = rewriteTexelBuffers(source);
		source = rewriteSubpassInputs(source);
		validateCompatible(source);
		String precision = type == ShaderType.FRAGMENT ? FRAGMENT_PRECISION : VERTEX_PRECISION;
		String body = stripVaryingLocations(source, type);
		int versionIdx = body.indexOf("#version");
		StringBuilder sb = new StringBuilder(body.length() + 256);
		if (versionIdx < 0) {
			sb.append(ES_HEADER).append(EAGLER_PACK_HEADER).append(precision).append(body);
			return sb.toString();
		}
		int lineEnd = body.indexOf('\n', versionIdx);
		if (lineEnd < 0) {
			lineEnd = body.length();
		}
		String before = body.substring(0, versionIdx);
		String after = lineEnd < body.length() ? body.substring(lineEnd + 1) : "";
		// Always declare the sampler precisions: a shader that already has a
		// "precision highp float;" line still needs usampler2D/isampler2D
		// precision for the texel-buffer rewrite, and GLSL ES has no default.
		sb.append(before).append(ES_HEADER).append(EAGLER_PACK_HEADER).append(precision).append(after);
		return sb.toString();
	}

	/**
	 * GLSL 330 (Vulkan style) built-in vertex index. GLSL ES 3.00 calls the same
	 * value gl_VertexID, and gl_VertexIndex does not exist there.
	 */
	private static String rewriteVertexIndex(final String source) {
		if (source.indexOf("gl_VertexIndex") < 0) {
			return source;
		}
		return source.replace("gl_VertexIndex", "gl_VertexID");
	}

	/**
	 * WebGL2 has no buffer textures. A samplerBuffer samples a flat array of
	 * texels, so keep the data flat in a 2D integer texture of fixed width and
	 * turn texelFetch(buffer, i) into texelFetch(texture, ivec2(i % W, i / W), 0).
	 * The backend uploads the bound buffer into that texture.
	 */
	private static String rewriteTexelBuffers(final String source) {
		if (source.indexOf("samplerBuffer") < 0) {
			return source;
		}
		java.util.Set<String> names = new java.util.HashSet<>();
		java.util.regex.Matcher matcher = java.util.regex.Pattern
				.compile("\\b[ui]?samplerBuffer\\s+([A-Za-z_][A-Za-z0-9_]*)").matcher(source);
		while (matcher.find()) {
			names.add(matcher.group(1));
		}
		String out = source.replaceAll("\\b([ui]?)samplerBuffer\\b", "$1sampler2D");
		if (names.isEmpty()) {
			return out;
		}
		StringBuilder sb = new StringBuilder(out.length() + 128);
		int i = 0;
		while (true) {
			int idx = out.indexOf("texelFetch", i);
			if (idx < 0) {
				sb.append(out, i, out.length());
				break;
			}
			sb.append(out, i, idx);
			int open = idx + "texelFetch".length();
			while (open < out.length() && Character.isWhitespace(out.charAt(open))) {
				open++;
			}
			if (open >= out.length() || out.charAt(open) != '(') {
				sb.append("texelFetch");
				i = open;
				continue;
			}
			int[] end = new int[1];
			java.util.List<String> args = splitArguments(out, open, end);
			if (args == null || args.size() < 2 || !names.contains(args.get(0).trim())) {
				int callEnd = end[0] > 0 ? end[0] : open;
				sb.append(out, idx, callEnd);
				i = callEnd;
				continue;
			}
			String index = args.get(1).trim();
			sb.append("texelFetch(").append(args.get(0).trim())
					.append(", ivec2(((").append(index).append(")) % ").append(TEXEL_BUFFER_WIDTH)
					.append(", ((").append(index).append(")) / ").append(TEXEL_BUFFER_WIDTH).append("), 0)");
			i = end[0];
		}
		return sb.toString();
	}

	/**
	 * GLSL ES has no subpass inputs. A subpassInput reads the current fragment
	 * position of another attachment, which on WebGL2 is a plain 2D texture, so
	 * map it to a sampler and subpassLoad(x) to texelFetch(x, frag coord, 0).
	 */
	private static String rewriteSubpassInputs(final String source) {
		if (source.indexOf("subpassInput") < 0) {
			return source;
		}
		String out = source.replace("isubpassInput", "isampler2D")
				.replace("usubpassInput", "usampler2D")
				.replace("subpassInput", "sampler2D");
		out = out.replaceAll("layout\\s*\\(\\s*input_attachment_index\\s*=\\s*[0-9]+\\s*\\)", "");
		StringBuilder sb = new StringBuilder(out.length() + 32);
		int i = 0;
		while (true) {
			int idx = out.indexOf("subpassLoad", i);
			if (idx < 0) {
				sb.append(out, i, out.length());
				break;
			}
			sb.append(out, i, idx);
			int open = idx + "subpassLoad".length();
			while (open < out.length() && Character.isWhitespace(out.charAt(open))) {
				open++;
			}
			if (open >= out.length() || out.charAt(open) != '(') {
				sb.append("subpassLoad");
				i = open;
				continue;
			}
			int[] end = new int[1];
			java.util.List<String> args = splitArguments(out, open, end);
			if (args == null || args.isEmpty()) {
				int callEnd = end[0] > 0 ? end[0] : open;
				sb.append(out, idx, callEnd);
				i = callEnd;
				continue;
			}
			sb.append("texelFetch(").append(args.get(0).trim())
					.append(", ivec2(gl_FragCoord.xy), 0)");
			i = end[0];
		}
		return sb.toString();
	}

	/** Splits the call arguments that start at openParen; end[0] is one past ')'. */
	private static java.util.List<String> splitArguments(final String source, final int openParen, final int[] end) {
		java.util.List<String> args = new java.util.ArrayList<>();
		int depth = 0;
		int start = openParen + 1;
		for (int i = openParen; i < source.length(); i++) {
			char c = source.charAt(i);
			if (c == '(') {
				depth++;
			} else if (c == ')') {
				depth--;
				if (depth == 0) {
					args.add(source.substring(start, i));
					end[0] = i + 1;
					return args;
				}
			} else if (c == ',' && depth == 1) {
				args.add(source.substring(start, i));
				start = i + 1;
			}
		}
		return null;
	}

	/**
	 * Removes "layout(location = n)" from varying declarations, and drops desktop
	 * "#extension" lines. Vertex inputs and fragment outputs keep their locations.
	 */
	private static String stripVaryingLocations(final String source, final ShaderType type) {
		StringBuilder out = new StringBuilder(source.length());
		String[] lines = source.split("\n", -1);
		for (String line : lines) {
			String trimmed = line.trim();
			if (trimmed.startsWith("#extension")) {
				out.append("// dropped: ").append(trimmed).append('\n');
				continue;
			}
			// 26.4 shaders put an explicit location on every interface variable, so
			// the qualifier must be inspected AFTER the layout(...) prefix is removed.
			String declaration = trimmed;
			if (declaration.startsWith("layout")) {
				int close = declaration.indexOf(')');
				if (close >= 0) {
					declaration = declaration.substring(close + 1).trim();
				}
			}
			boolean isVarying = (type == ShaderType.VERTEX && isInterfaceDeclaration(declaration, "out"))
					|| (type == ShaderType.FRAGMENT && isInterfaceDeclaration(declaration, "in"));
			if (isVarying && declaration != trimmed) {
				line = declaration;
			}
			out.append(line).append('\n');
		}
		return out.toString();
	}

	private static boolean isInterfaceDeclaration(String declaration, final String keyword) {
		while (true) {
			if (declaration.startsWith(keyword + " ")) {
				return true;
			}
			int space = declaration.indexOf(' ');
			if (space < 0) {
				return false;
			}
			String qualifier = declaration.substring(0, space);
			if (!"flat".equals(qualifier) && !"smooth".equals(qualifier) && !"noperspective".equals(qualifier)
					&& !"centroid".equals(qualifier) && !"sample".equals(qualifier) && !"invariant".equals(qualifier)
					&& !"precise".equals(qualifier) && !"highp".equals(qualifier) && !"mediump".equals(qualifier)
					&& !"lowp".equals(qualifier)) {
				return false;
			}
			declaration = declaration.substring(space + 1).trim();
		}
	}

	public static void validateCompatible(final String source) {
		if (source == null) {
			throw new IllegalArgumentException("shader source is null");
		}
		if (source.length() > MAX_SHADER_SOURCE_CHARS) {
			throw new IllegalArgumentException("shader source exceeds the 4 MiB WebGL2 safety limit");
		}
		String code = stripComments(source);
		reject(code, "image2D", "image load/store");
		reject(code, "image3D", "image load/store");
		reject(code, "samplerBuffer", "texture-buffer samplers");
		reject(code, "atomic_uint", "atomic counters");
		reject(code, "gl_InvocationID", "geometry/tessellation stages");
	}

	private static void reject(final String code, final String token, final String feature) {
		if (code.contains(token)) {
			throw new IllegalArgumentException(feature + " are not supported by WebGL2 shaders");
		}
	}

	private static String stripComments(final String source) {
		StringBuilder out = new StringBuilder(source.length());
		boolean line = false;
		boolean block = false;
		for (int i = 0; i < source.length(); ++i) {
			char c = source.charAt(i);
			char n = i + 1 < source.length() ? source.charAt(i + 1) : '\0';
			if (line) {
				if (c == '\n') {
					line = false;
					out.append(c);
				}
			} else if (block) {
				if (c == '*' && n == '/') {
					block = false;
					i++;
				} else if (c == '\n') {
					out.append(c);
				}
			} else if (c == '/' && n == '/') {
				line = true;
				i++;
			} else if (c == '/' && n == '*') {
				block = true;
				i++;
			} else {
				out.append(c);
			}
		}
		return out.toString();
	}
}
