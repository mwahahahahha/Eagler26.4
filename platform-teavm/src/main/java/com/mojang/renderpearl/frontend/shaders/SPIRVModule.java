package com.mojang.renderpearl.frontend.shaders;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.pipeline.GlslCompiler;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import com.mojang.renderpearl.api.pipeline.SpvModule;
import com.mojang.renderpearl.util.ShaderCompileException;

import org.jspecify.annotations.Nullable;

/**
 * Browser shadow of the frontend SPIR-V module.
 *
 * <p>The real class parses SPIR-V for reflection. WebGL2 has no SPIR-V, so the
 * browser compiler hands over preprocessed GLSL in a marker buffer instead and
 * this class reflects that GLSL: interface variables with their locations, and
 * uniform descriptors with their names. PipelineBuilder consumes both to build
 * the vertex layout and the uniform table, exactly as it does for real SPIR-V.</p>
 */
public final class SPIRVModule implements SpvModule {

	private final String name;
	private final ByteBuffer spv;
	private final ShaderType type;
	private final String entryPoint;
	private final @Nullable String source;
	private @Nullable Reflection reflection;

	public SPIRVModule(final String name, final ByteBuffer spv, final ShaderType type, final String entryPoint) {
		this.name = name;
		this.spv = spv;
		this.type = type;
		this.entryPoint = entryPoint;
		this.source = GlslCompiler.sourceOf(spv);
	}

	@Override
	public String name() {
		return this.name;
	}

	@Override
	public ByteBuffer spv() {
		return this.spv;
	}

	@Override
	public ShaderType type() {
		return this.type;
	}

	@Override
	public String entryPoint() {
		return this.entryPoint;
	}

	@Override
	public Reflection reflect() throws ShaderCompileException {
		if (this.reflection == null) {
			if (this.source == null) {
				throw new ShaderCompileException("Shader " + this.name + " does not contain browser GLSL");
			}
			this.reflection = parse(this.source);
		}
		return this.reflection;
	}

	@Override
	public @Nullable Reflection getReflectionInfoIfAvailable() {
		return this.reflection;
	}

	@Override
	public void close() {
	}

	private static Reflection parse(final String source) {
		List<SpvModule.Reflection.InterfaceVariable> inputs = new ArrayList<>();
		List<SpvModule.Reflection.InterfaceVariable> outputs = new ArrayList<>();
		List<SpvModule.Reflection.Descriptor> descriptors = new ArrayList<>();
		int nextInputLocation = 0;
		int nextOutputLocation = 0;
		int location = -1;
		boolean flat = false;
		int component = 0;

		for (String rawLine : stripComments(source).split("\n")) {
			String line = rawLine.trim();
			if (line.isEmpty() || line.startsWith("#")) {
				continue;
			}
			location = -1;
			flat = false;
			component = 0;
			while (line.startsWith("layout")) {
				int close = line.indexOf(')');
				if (close < 0) {
					break;
				}
				String layout = line.substring(line.indexOf('(') + 1, close);
				location = intAttribute(layout, "location", location);
				component = intAttribute(layout, "component", component);
				line = line.substring(close + 1).trim();
			}
			while (true) {
				if (line.startsWith("flat ")) {
					flat = true;
					line = line.substring(5).trim();
				} else if (line.startsWith("smooth ") || line.startsWith("noperspective ") || line.startsWith("centroid ")
						|| line.startsWith("invariant ") || line.startsWith("precise ")) {
					line = line.substring(line.indexOf(' ') + 1).trim();
				} else if (line.startsWith("highp ") || line.startsWith("mediump ") || line.startsWith("lowp ")) {
					line = line.substring(line.indexOf(' ') + 1).trim();
				} else {
					break;
				}
			}

			if (line.startsWith("uniform ")) {
				String rest = line.substring(8).trim();
				int brace = rest.indexOf('{');
				int semi = rest.indexOf(';');
				if (brace >= 0 && (semi < 0 || brace < semi)) {
					String blockName = firstIdentifier(rest);
					if (blockName != null) {
						descriptors.add(new Descriptor(blockName, 0, 0, -1, new Type(0, 0, 0, 0, new int[0])));
					}
				} else {
					String token = rest;
					if (semi >= 0) {
						token = token.substring(0, semi);
					}
					String uniformType = firstIdentifier(token);
					if (uniformType != null && uniformType.startsWith("sampler")) {
						String uniformName = identifierAfter(token, uniformType);
						if (uniformName != null) {
							int bracket = uniformName.indexOf('[');
							int arrayDimensions = 0;
							if (bracket >= 0) {
								uniformName = uniformName.substring(0, bracket);
								arrayDimensions = 1;
							}
							int dimensions = "samplerCube".equals(uniformType) ? 3 : 2;
							descriptors.add(new Descriptor(uniformName, 2, dimensions, -1,
									new Type(0, dimensions, 4, arrayDimensions, new int[] { 1 })));
						}
					}
				}
				continue;
			}

			if (line.startsWith("in ")) {
				InterfaceVariable var = parseInterface(line.substring(3).trim(), location, nextInputLocation++, flat, component);
				if (var != null) {
					inputs.add(var);
				}
			} else if (line.startsWith("out ")) {
				InterfaceVariable var = parseInterface(line.substring(4).trim(), location, nextOutputLocation++, flat, component);
				if (var != null) {
					outputs.add(var);
				}
			}
		}

		return new Reflection(inputs, outputs, descriptors);
	}

	private static @Nullable InterfaceVariable parseInterface(final String declaration, final int explicitLocation,
			final int implicitLocation, final boolean flat, final int component) {
		String text = declaration;
		int semi = text.indexOf(';');
		if (semi >= 0) {
			text = text.substring(0, semi);
		}
		String glslType = firstIdentifier(text);
		String varName = glslType == null ? null : identifierAfter(text, glslType);
		if (glslType == null || varName == null) {
			return null;
		}
		int bracket = varName.indexOf('[');
		if (bracket >= 0) {
			varName = varName.substring(0, bracket);
		}
		int location = explicitLocation >= 0 ? explicitLocation : implicitLocation;
		return new InterfaceVariable(varName, typeOf(glslType), location, component, flat);
	}

	private static Type typeOf(final String glslType) {
		int baseType = switch (glslType) {
			case "int" -> 7;
			case "uint" -> 8;
			default -> 13;
		};
		int vectorSize = switch (glslType) {
			case "vec2", "ivec2", "uvec2", "dvec2" -> 2;
			case "vec3", "ivec3", "uvec3", "dvec3" -> 3;
			case "vec4", "ivec4", "uvec4", "dvec4", "mat2", "mat3", "mat4" -> 4;
			default -> 1;
		};
		return new Type(baseType, 0, vectorSize, 0, new int[0]);
	}

	private static int intAttribute(final String layout, final String key, final int fallback) {
		int at = layout.indexOf(key);
		if (at < 0) {
			return fallback;
		}
		int equals = layout.indexOf('=', at + key.length());
		if (equals < 0) {
			return fallback;
		}
		int i = equals + 1;
		while (i < layout.length() && Character.isWhitespace(layout.charAt(i))) {
			i++;
		}
		int value = 0;
		boolean any = false;
		while (i < layout.length() && Character.isDigit(layout.charAt(i))) {
			value = value * 10 + layout.charAt(i) - '0';
			any = true;
			i++;
		}
		return any ? value : fallback;
	}

	private static @Nullable String firstIdentifier(final String text) {
		int i = 0;
		while (i < text.length() && !Character.isJavaIdentifierStart(text.charAt(i))) {
			i++;
		}
		if (i >= text.length()) {
			return null;
		}
		int start = i;
		while (i < text.length() && Character.isJavaIdentifierPart(text.charAt(i))) {
			i++;
		}
		return text.substring(start, i);
	}

	private static @Nullable String identifierAfter(final String text, final String first) {
		int at = text.indexOf(first);
		if (at < 0) {
			return null;
		}
		int i = at + first.length();
		while (i < text.length() && !Character.isJavaIdentifierStart(text.charAt(i))) {
			i++;
		}
		if (i >= text.length()) {
			return null;
		}
		int start = i;
		while (i < text.length() && (Character.isJavaIdentifierPart(text.charAt(i)) || text.charAt(i) == '[' || text.charAt(i) == ']'
				|| Character.isDigit(text.charAt(i)))) {
			i++;
		}
		return text.substring(start, i);
	}

	private static String stripComments(final String source) {
		StringBuilder out = new StringBuilder(source.length());
		boolean lineComment = false;
		boolean blockComment = false;
		for (int i = 0; i < source.length(); i++) {
			char c = source.charAt(i);
			char n = i + 1 < source.length() ? source.charAt(i + 1) : '\0';
			if (lineComment) {
				if (c == '\n') {
					lineComment = false;
					out.append(c);
				}
			} else if (blockComment) {
				if (c == '*' && n == '/') {
					blockComment = false;
					i++;
				} else if (c == '\n') {
					out.append(c);
				}
			} else if (c == '/' && n == '/') {
				lineComment = true;
				i++;
			} else if (c == '/' && n == '*') {
				blockComment = true;
				i++;
			} else {
				out.append(c);
			}
		}
		return out.toString();
	}

	private record Reflection(List<SpvModule.Reflection.InterfaceVariable> inputs,
			List<SpvModule.Reflection.InterfaceVariable> outputs, List<SpvModule.Reflection.Descriptor> descriptors)
			implements SpvModule.Reflection {
		@Override
		public List<SpvModule.Reflection.Descriptor> descriptors(final int resourceType) {
			List<SpvModule.Reflection.Descriptor> filtered = new ArrayList<>();
			for (Descriptor descriptor : this.descriptors) {
				if (descriptor.resourceType() == resourceType) {
					filtered.add(descriptor);
				}
			}
			return filtered;
		}

		@Override
		public List<PushConstant> pushConstants() {
			return List.of();
		}
	}

	private static final class InterfaceVariable implements SpvModule.Reflection.InterfaceVariable {
		private final String name;
		private final Type type;
		private int location;
		private final int component;
		private final boolean flat;

		private InterfaceVariable(final String name, final Type type, final int location, final int component, final boolean flat) {
			this.name = name;
			this.type = type;
			this.location = location;
			this.component = component;
			this.flat = flat;
		}

		@Override
		public String name() {
			return this.name;
		}

		@Override
		public Type type() {
			return this.type;
		}

		@Override
		public int location() {
			return this.location;
		}

		@Override
		public void location(final int location) {
			this.location = location;
		}

		@Override
		public int decoration(final int decoration) {
			if (decoration == 14) {
				return this.flat ? 1 : 0;
			}
			return decoration == 31 ? this.component : 0;
		}
	}

	private static final class Descriptor implements SpvModule.Reflection.Descriptor {
		private final String name;
		private final int resourceType;
		private final Type type;
		private final int inputAttachmentIndex;
		private int descriptorSetIndex;
		private int binding;

		private Descriptor(final String name, final int resourceType, final int dimensions, final int inputAttachmentIndex,
				final Type type) {
			this.name = name;
			this.resourceType = resourceType;
			this.inputAttachmentIndex = inputAttachmentIndex;
			this.type = type;
		}

		@Override
		public String name() {
			return this.name;
		}

		@Override
		public Type type() {
			return this.type;
		}

		@Override
		public int resourceType() {
			return this.resourceType;
		}

		@Override
		public int descriptorSetIndex() {
			return this.descriptorSetIndex;
		}

		@Override
		public void descriptorSetIndex(final int index) {
			this.descriptorSetIndex = index;
		}

		@Override
		public int binding() {
			return this.binding;
		}

		@Override
		public void binding(final int binding) {
			this.binding = binding;
		}

		@Override
		public int inputAttachmentIndex() {
			return this.inputAttachmentIndex;
		}
	}

	private record Type(int baseType, int dimensions, int vectorSize, int arrayDimensions, int[] arrayLengths)
			implements SpvModule.Reflection.Type {
		@Override
		public int arrayLength(final int dimensionIndex) {
			return dimensionIndex >= 0 && dimensionIndex < this.arrayLengths.length ? this.arrayLengths[dimensionIndex] : 0;
		}
	}
}
