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
	private static final String FRAGMENT_PRECISION =
			"precision highp float;\nprecision highp int;\nprecision highp sampler2D;\nprecision highp samplerCube;\n";
	private static final String VERTEX_PRECISION = "precision highp float;\nprecision highp int;\n";

	public static String translate(final String source, final ShaderType type) {
		validateCompatible(source);
		String precision = type == ShaderType.FRAGMENT ? FRAGMENT_PRECISION : VERTEX_PRECISION;
		String body = stripVaryingLocations(source, type);
		int versionIdx = body.indexOf("#version");
		StringBuilder sb = new StringBuilder(body.length() + 256);
		if (versionIdx < 0) {
			sb.append(ES_HEADER).append(EAGLER_PACK_HEADER);
			if (!body.contains("precision ")) {
				sb.append(precision);
			}
			sb.append(body);
			return sb.toString();
		}
		int lineEnd = body.indexOf('\n', versionIdx);
		if (lineEnd < 0) {
			lineEnd = body.length();
		}
		String before = body.substring(0, versionIdx);
		String after = lineEnd < body.length() ? body.substring(lineEnd + 1) : "";
		sb.append(before).append(ES_HEADER).append(EAGLER_PACK_HEADER);
		if (!after.contains("precision ")) {
			sb.append(precision);
		}
		sb.append(after);
		return sb.toString();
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
