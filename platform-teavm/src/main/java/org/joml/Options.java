package org.joml;

import java.text.NumberFormat;
import java.util.Locale;

/**
 * Eagler browser JOML options (web build only). The browser has no Unsafe
 * memory access, so the NIO implementation is selected and the Unsafe classes
 * are never instantiated.
 */
public final class Options {

	public static final boolean DEBUG = false;
	public static final boolean NO_UNSAFE = true;
	public static final boolean INTERNAL_UNSAFE = false;
	public static final boolean FORCE_UNSAFE = false;
	public static final boolean FASTMATH = false;
	public static final boolean SIN_LOOKUP = false;
	public static final int SIN_LOOKUP_BITS = 12;
	public static final boolean useNumberFormat = true;
	public static final boolean USE_MATH_FMA = false;
	public static final int numberFormatDecimals = 4;
	public static final NumberFormat NUMBER_FORMAT = NumberFormat.getInstance(Locale.ROOT);

	private Options() {
	}
}
