package io.netty.util.internal;

import java.security.PrivilegedAction;

/**
 * Eagler browser netty shim (web build only). The real class probes for
 * java.util.SplittableRandom#nextBytes, which the TeaVM class library lacks.
 * Returning null makes netty fall back to SecureRandom.
 */
class PlatformDependent0$13 implements PrivilegedAction<Object> {

	@Override
	public Object run() {
		return null;
	}
}
