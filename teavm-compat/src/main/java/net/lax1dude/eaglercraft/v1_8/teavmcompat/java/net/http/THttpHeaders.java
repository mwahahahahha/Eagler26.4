package net.lax1dude.eaglercraft.v1_8.teavmcompat.java.net.http;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * java.net.http.HttpHeaders — link-only stub (see THttpClient). No HTTP response
 * is ever produced in the browser runtime, so this is only reached as a return
 * type; all accessors report an empty header set.
 */
public final class THttpHeaders {

	private final Map<String, List<String>> headers;

	private THttpHeaders(Map<String, List<String>> headers) {
		this.headers = headers;
	}

	public static THttpHeaders of(Map<String, List<String>> headers,
			java.util.function.BiPredicate<String, String> filter) {
		return new THttpHeaders(headers);
	}

	public Map<String, List<String>> map() {
		return this.headers;
	}

	public Optional<String> firstValue(String name) {
		return Optional.empty();
	}

	public List<String> allValues(String name) {
		return Collections.emptyList();
	}

	public java.util.OptionalLong firstValueAsLong(String name) {
		return java.util.OptionalLong.empty();
	}
}
