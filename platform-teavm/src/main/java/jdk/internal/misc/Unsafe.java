package jdk.internal.misc;

import java.lang.reflect.Field;

/**
 * Eagler browser Unsafe stub (web build only). JOML references this type, but
 * its NIO path is selected, so no method here is called at run time.
 */
public final class Unsafe {

	private static final Unsafe INSTANCE = new Unsafe();

	private Unsafe() {
	}

	public static Unsafe getUnsafe() {
		return INSTANCE;
	}

	public long objectFieldOffset(final Class<?> owner, final String name) {
		throw new UnsupportedOperationException("Unsafe is not available in the browser");
	}

	public long objectFieldOffset(final Field field) {
		throw new UnsupportedOperationException("Unsafe is not available in the browser");
	}

	public int getIntUnaligned(final Object o, final long offset) {
		throw new UnsupportedOperationException("Unsafe is not available in the browser");
	}

	public long getLongUnaligned(final Object o, final long offset) {
		throw new UnsupportedOperationException("Unsafe is not available in the browser");
	}

	public long getLong(final Object o, final long offset) {
		throw new UnsupportedOperationException("Unsafe is not available in the browser");
	}

	public long getLong(final long address) {
		throw new UnsupportedOperationException("Unsafe is not available in the browser");
	}

	public float getFloat(final Object o, final long offset) {
		throw new UnsupportedOperationException("Unsafe is not available in the browser");
	}

	public float getFloat(final long address) {
		throw new UnsupportedOperationException("Unsafe is not available in the browser");
	}

	public double getDouble(final Object o, final long offset) {
		throw new UnsupportedOperationException("Unsafe is not available in the browser");
	}

	public double getDouble(final long address) {
		throw new UnsupportedOperationException("Unsafe is not available in the browser");
	}

	public void putIntUnaligned(final Object o, final long offset, final int value) {
		throw new UnsupportedOperationException("Unsafe is not available in the browser");
	}

	public void putLongUnaligned(final Object o, final long offset, final long value) {
		throw new UnsupportedOperationException("Unsafe is not available in the browser");
	}

	public void putLong(final Object o, final long offset, final long value) {
		throw new UnsupportedOperationException("Unsafe is not available in the browser");
	}

	public void putLong(final long address, final long value) {
		throw new UnsupportedOperationException("Unsafe is not available in the browser");
	}

	public void putFloat(final Object o, final long offset, final float value) {
		throw new UnsupportedOperationException("Unsafe is not available in the browser");
	}

	public void putFloat(final long address, final float value) {
		throw new UnsupportedOperationException("Unsafe is not available in the browser");
	}

	public void putDouble(final Object o, final long offset, final double value) {
		throw new UnsupportedOperationException("Unsafe is not available in the browser");
	}

	public void putDouble(final long address, final double value) {
		throw new UnsupportedOperationException("Unsafe is not available in the browser");
	}
}
