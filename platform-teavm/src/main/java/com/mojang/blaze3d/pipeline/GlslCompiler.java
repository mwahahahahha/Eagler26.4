package com.mojang.blaze3d.pipeline;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.mojang.renderpearl.api.device.DeviceInfo;
import com.mojang.renderpearl.api.pipeline.ShaderType;
import com.mojang.renderpearl.util.ShaderCompileException;
import com.mojang.renderpearl.util.UncheckedAutoCloseable;

import net.minecraft.client.renderer.ShaderDefines;
import net.minecraft.resources.Identifier;

/**
 * Browser shadow of the 26.4 GLSL compiler.
 *
 * <p>Desktop compiles GLSL to SPIR-V with shaderc and the backend decompiles it.
 * WebGL2 takes GLSL ES 3.00 directly, so the browser path must keep the GLSL
 * text. This compiler resolves {@code #include} directives (shaderc syntax),
 * applies the pipeline defines, evaluates the preprocessor conditionals, and
 * returns the finished source in a marker buffer. {@code PipelineValidator} and
 * {@code SPIRVModule} accept that marker; {@code WebGL2Device} turns it into a
 * GLSL ES program. The returned Buffer is not SPIR-V, and the marker makes that
 * explicit instead of feeding invalid bytes to a SPIR-V consumer.</p>
 */
public class GlslCompiler implements UncheckedAutoCloseable {

	/** "EAGL" little-endian. */
	public static final int MARKER = 0x4541474C;
	private static final int MAX_INCLUDE_DEPTH = 64;
	private static final int MAX_SOURCE_CHARS = 4 * 1024 * 1024;

	private final Map<String, String> macroCache = new HashMap<>();

	public GlslCompiler() {
	}

	@Override
	public void close() {
		this.macroCache.clear();
	}

	public ByteBuffer compileToSpv(
			final String name,
			final String source,
			final ShaderType type,
			final ShaderDefines shaderDefines,
			final ShaderSource shaderSource,
			final DeviceInfo deviceInfo
	) throws ShaderCompileException {
		if (source == null) {
			throw new ShaderCompileException("No source for " + type.getName() + " shader " + name);
		}
		Preprocessor preprocessor = new Preprocessor(shaderSource, name);
		for (Map.Entry<String, String> entry : shaderDefines.values().entrySet()) {
			preprocessor.define(entry.getKey(), entry.getValue());
		}
		for (String flag : shaderDefines.flags()) {
			preprocessor.define(flag, "1");
		}
		List<String> lines = preprocessor.expand(source, 0);
		if (lines.size() > MAX_SOURCE_CHARS) {
			throw new ShaderCompileException("Shader " + name + " expands to more than " + MAX_SOURCE_CHARS + " lines");
		}

		// shaderc takes the pipeline defines as preprocessor macros (-D flags), so
		// the GLSL source sees them as text. Emit them here: the preprocessor above
		// only used them to evaluate #if conditions, and shaders such as
		// rendertype_end_portal read PORTAL_LAYERS as a value in a for loop.
		StringBuilder defineLines = new StringBuilder();
		for (Map.Entry<String, String> entry : shaderDefines.values().entrySet()) {
			defineLines.append("#define ").append(entry.getKey()).append(' ').append(entry.getValue()).append('\n');
		}
		for (String flag : shaderDefines.flags()) {
			defineLines.append("#define ").append(flag).append(" 1\n");
		}

		StringBuilder out = new StringBuilder(source.length() + 1024);
		boolean sawVersion = false;
		for (String line : lines) {
			String trimmed = line.trim();
			if (!sawVersion && trimmed.startsWith("#version")) {
				// The shader is still GLSL 330 here; WebGL2ShaderTranslator rewrites it
				// to "#version 300 es" when it compiles the program. The defines must
				// follow #version, because #version must be the first directive.
				out.append(trimmed).append('\n').append(defineLines);
				sawVersion = true;
				continue;
			}
			if (trimmed.startsWith("#version")) {
				continue;
			}
			out.append(line).append('\n');
		}
		if (!sawVersion) {
			out.insert(0, "#version 330\n" + defineLines);
		}

		byte[] utf8 = out.toString().getBytes(StandardCharsets.UTF_8);
		ByteBuffer buffer = ByteBuffer.allocateDirect(utf8.length + 8).order(ByteOrder.LITTLE_ENDIAN);
		buffer.putInt(MARKER);
		buffer.putInt(utf8.length);
		buffer.put(utf8);
		buffer.flip();
		return buffer;
	}

	/** Reads the GLSL text out of a marker buffer, or returns null for real SPIR-V. */
	public static String sourceOf(final ByteBuffer buffer) {
		ByteBuffer view = buffer.duplicate().order(ByteOrder.LITTLE_ENDIAN);
		if (view.remaining() < 8 || view.getInt(0) != MARKER) {
			return null;
		}
		int length = view.getInt(4);
		if (length < 0 || length > view.remaining() - 8) {
			return null;
		}
		byte[] bytes = new byte[length];
		view.position(8);
		view.get(bytes);
		return new String(bytes, StandardCharsets.UTF_8);
	}

	private static final class Preprocessor {
		private final ShaderSource shaderSource;
		private final String shaderName;
		private final Map<String, String> macros = new HashMap<>();
		private final Set<String> includeStack = new HashSet<>();

		private Preprocessor(final ShaderSource shaderSource, final String shaderName) {
			this.shaderSource = shaderSource;
			this.shaderName = shaderName;
		}

		private void define(final String name, final String value) {
			this.macros.put(name, value);
		}

		private List<String> expand(final String source, final int depth) throws ShaderCompileException {
			if (depth > MAX_INCLUDE_DEPTH) {
				throw new ShaderCompileException("Include depth exceeded in shader " + this.shaderName);
			}
			List<String> out = new ArrayList<>();
			String[] lines = source.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
			Deque<Conditional> conditionals = new ArrayDeque<>();
			for (String raw : lines) {
				String line = raw;
				String trimmed = line.trim();
				boolean active = true;
				for (Conditional conditional : conditionals) {
					if (!conditional.active) {
						active = false;
						break;
					}
				}

				if (trimmed.startsWith("#ifdef") || trimmed.startsWith("#ifndef") || trimmed.startsWith("#if ")
						|| trimmed.equals("#if") || trimmed.startsWith("#elif") || trimmed.equals("#else") || trimmed.startsWith("#endif")) {
					String directive = directiveName(trimmed);
					switch (directive) {
						case "ifdef" -> {
							boolean parentActive = active;
							boolean condition = parentActive && this.macros.containsKey(argument(trimmed, "#ifdef"));
							out.add("// " + trimmed);
							conditionals.push(new Conditional(parentActive, condition, condition));
						}
						case "ifndef" -> {
							boolean parentActive = active;
							boolean condition = parentActive && !this.macros.containsKey(argument(trimmed, "#ifndef"));
							out.add("// " + trimmed);
							conditionals.push(new Conditional(parentActive, condition, condition));
						}
						case "if" -> {
							boolean parentActive = active;
							boolean condition = parentActive && evaluate(trimmed.substring(3).trim(), this.macros);
							out.add("// " + trimmed);
							conditionals.push(new Conditional(parentActive, condition, condition));
						}
						case "elif" -> {
							if (conditionals.isEmpty()) {
								throw new ShaderCompileException("#elif without #if in shader " + this.shaderName);
							}
							Conditional conditional = conditionals.peek();
							if (conditional.taken) {
								conditional.active = false;
							} else {
								boolean condition = conditional.parentActive && evaluate(trimmed.substring(5).trim(), this.macros);
								conditional.active = condition;
								conditional.taken = condition;
							}
							out.add("// " + trimmed);
						}
						case "else" -> {
							if (conditionals.isEmpty()) {
								throw new ShaderCompileException("#else without #if in shader " + this.shaderName);
							}
							Conditional conditional = conditionals.peek();
							conditional.active = conditional.parentActive && !conditional.taken;
							conditional.taken = true;
							out.add("// " + trimmed);
						}
						default -> {
							if (conditionals.isEmpty()) {
								throw new ShaderCompileException("#endif without #if in shader " + this.shaderName);
							}
							conditionals.pop();
							out.add("// " + trimmed);
						}
					}
					continue;
				}

				if (!active) {
					continue;
				}
				if (trimmed.startsWith("#include")) {
					String target = includeTarget(trimmed);
					if (target == null) {
						throw new ShaderCompileException("Malformed #include in shader " + this.shaderName + ": " + trimmed);
					}
					out.addAll(this.include(target, depth + 1));
					continue;
				}
				if (trimmed.startsWith("#define")) {
					String body = trimmed.substring(7).trim();
					int space = indexOfWhitespace(body);
					if (space < 0) {
						this.macros.put(body, "1");
					} else {
						String key = body.substring(0, space);
						if (!key.contains("(")) {
							this.macros.put(key, body.substring(space + 1).trim());
						}
					}
					out.add(line);
					continue;
				}
				if (trimmed.startsWith("#undef")) {
					this.macros.remove(argument(trimmed, "#undef"));
					out.add(line);
					continue;
				}
				if (trimmed.startsWith("#extension")) {
					String extension = trimmed.substring(10).trim();
					if (extension.startsWith("GL_ARB_") || extension.startsWith("GL_NV_") || extension.startsWith("GL_AMD_")) {
						out.add("// dropped desktop extension: " + trimmed);
						continue;
					}
				}
				if (trimmed.startsWith("#pragma") || trimmed.startsWith("#line")) {
					continue;
				}
				out.add(line);
			}
			if (!conditionals.isEmpty()) {
				throw new ShaderCompileException("Unterminated #if block in shader " + this.shaderName);
			}
			return out;
		}

		private List<String> include(final String target, final int depth) throws ShaderCompileException {
			Identifier id = Identifier.tryParse(target);
			if (id == null) {
				throw new ShaderCompileException("Malformed include id '" + target + "' in shader " + this.shaderName);
			}
			if (this.shaderSource == null) {
				throw new ShaderCompileException("No include source while compiling shader " + this.shaderName);
			}
			ShaderSource.CachedIncludeSource include = this.shaderSource.getInclude(id);
			String text = include == null ? null : include.source();
			if (text == null) {
				throw new ShaderCompileException("Could not find include '" + target + "' used by shader " + this.shaderName);
			}
			if (!this.includeStack.add(id.toString())) {
				throw new ShaderCompileException("Recursive include '" + target + "' in shader " + this.shaderName);
			}
			try {
				return this.expand(text, depth);
			} finally {
				this.includeStack.remove(id.toString());
			}
		}

		private static String directiveName(final String trimmed) {
			int i = 1;
			while (i < trimmed.length() && Character.isWhitespace(trimmed.charAt(i))) {
				i++;
			}
			int start = i;
			while (i < trimmed.length() && Character.isLetter(trimmed.charAt(i))) {
				i++;
			}
			return trimmed.substring(start, i);
		}

		private static String argument(final String trimmed, final String directive) {
			String rest = trimmed.substring(directive.length()).trim();
			int space = indexOfWhitespace(rest);
			return space < 0 ? rest : rest.substring(0, space);
		}

		private static String includeTarget(final String trimmed) {
			int start = -1;
			char close = 0;
			for (int i = "#include".length(); i < trimmed.length(); i++) {
				char c = trimmed.charAt(i);
				if (c == '<') {
					start = i + 1;
					close = '>';
					break;
				}
				if (c == '"') {
					start = i + 1;
					close = '"';
					break;
				}
			}
			if (start < 0) {
				return null;
			}
			int end = trimmed.indexOf(close, start);
			return end < 0 ? null : trimmed.substring(start, end);
		}

		private static int indexOfWhitespace(final String text) {
			for (int i = 0; i < text.length(); i++) {
				if (Character.isWhitespace(text.charAt(i))) {
					return i;
				}
			}
			return -1;
		}

		private static boolean evaluate(final String expression, final Map<String, String> macros) {
			String replaced = expression.replaceAll("defined\\s*\\(\\s*([A-Za-z0-9_]+)\\s*\\)", " defined_$1 ")
					.replaceAll("defined\\s+([A-Za-z0-9_]+)", " defined_$1 ");
			List<String> tokens = new ArrayList<>();
			int i = 0;
			while (i < replaced.length()) {
				char c = replaced.charAt(i);
				if (Character.isWhitespace(c)) {
					i++;
				} else if (Character.isLetterOrDigit(c) || c == '_') {
					int start = i;
					while (i < replaced.length() && (Character.isLetterOrDigit(replaced.charAt(i)) || replaced.charAt(i) == '_')) {
						i++;
					}
					String word = replaced.substring(start, i);
					if (word.startsWith("defined_")) {
						tokens.add(macros.containsKey(word.substring(8)) ? "1" : "0");
					} else if (macros.containsKey(word)) {
						String value = macros.get(word);
						tokens.add(value == null || value.isEmpty() ? "1" : value);
					} else {
						tokens.add("0");
					}
				} else if (c == '&' || c == '|' || c == '=' || c == '!' || c == '<' || c == '>' || c == '(' || c == ')') {
					boolean pair = i + 1 < replaced.length();
					if (pair && ((c == '&' && replaced.charAt(i + 1) == '&') || (c == '|' && replaced.charAt(i + 1) == '|')
							|| (c == '=' && replaced.charAt(i + 1) == '=') || (c == '!' && replaced.charAt(i + 1) == '=')
							|| (c == '<' && replaced.charAt(i + 1) == '=') || (c == '>' && replaced.charAt(i + 1) == '='))) {
						tokens.add(replaced.substring(i, i + 2));
						i += 2;
					} else {
						tokens.add(String.valueOf(c));
						i++;
					}
				} else {
					i++;
				}
			}
			try {
				ExpressionParser parser = new ExpressionParser(tokens);
				int value = parser.parseOr();
				return value != 0;
			} catch (RuntimeException ex) {
				return false;
			}
		}
	}

	private static final class Conditional {
		private final boolean parentActive;
		private boolean active;
		private boolean taken;

		private Conditional(final boolean parentActive, final boolean active, final boolean taken) {
			this.parentActive = parentActive;
			this.active = active;
			this.taken = taken;
		}
	}

	private static final class ExpressionParser {
		private final List<String> tokens;
		private int pos;

		private ExpressionParser(final List<String> tokens) {
			this.tokens = tokens;
		}

		private int parseOr() {
			int value = this.parseAnd();
			while (this.peek("||")) {
				this.pos++;
				int right = this.parseAnd();
				value = value != 0 || right != 0 ? 1 : 0;
			}
			return value;
		}

		private int parseAnd() {
			int value = this.parseEquality();
			while (this.peek("&&")) {
				this.pos++;
				int right = this.parseEquality();
				value = value != 0 && right != 0 ? 1 : 0;
			}
			return value;
		}

		private int parseEquality() {
			int value = this.parseRelational();
			while (this.pos < this.tokens.size() && (this.peek("==") || this.peek("!="))) {
				String op = this.tokens.get(this.pos++);
				int right = this.parseRelational();
				value = "==".equals(op) ? (value == right ? 1 : 0) : (value != right ? 1 : 0);
			}
			return value;
		}

		private int parseRelational() {
			int value = this.parseUnary();
			while (this.pos < this.tokens.size()
					&& (this.peek("<") || this.peek(">") || this.peek("<=") || this.peek(">="))) {
				String op = this.tokens.get(this.pos++);
				int right = this.parseUnary();
				value = switch (op) {
					case "<" -> value < right ? 1 : 0;
					case ">" -> value > right ? 1 : 0;
					case "<=" -> value <= right ? 1 : 0;
					default -> value >= right ? 1 : 0;
				};
			}
			return value;
		}

		private int parseUnary() {
			if (this.peek("!")) {
				this.pos++;
				return this.parseUnary() == 0 ? 1 : 0;
			}
			if (this.peek("-")) {
				this.pos++;
				return -this.parseUnary();
			}
			return this.parsePrimary();
		}

		private int parsePrimary() {
			if (this.pos >= this.tokens.size()) {
				throw new IllegalArgumentException("missing operand");
			}
			String token = this.tokens.get(this.pos++);
			if ("(".equals(token)) {
				int value = this.parseOr();
				if (this.pos < this.tokens.size() && ")".equals(this.tokens.get(this.pos))) {
					this.pos++;
				}
				return value;
			}
			return Integer.decode(token);
		}

		private boolean peek(final String token) {
			return this.pos < this.tokens.size() && token.equals(this.tokens.get(this.pos));
		}
	}
}
