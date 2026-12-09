package net.lax1dude.eaglercraft.v1_8.teavmcompat.inject;

import java.util.stream.Stream;

/**
 * Donor for java.util.stream.Stream (see plugin.JdkMethodInjector).
 */
public final class StreamInject {

	public static <T> Stream<T> ofNullable(T value) {
		return value == null ? Stream.empty() : Stream.of(value);
	}
}
