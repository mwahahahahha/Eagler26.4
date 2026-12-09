package net.lax1dude.eaglercraft.v1_8.teavmcompat.javax.crypto;

import java.security.spec.AlgorithmParameterSpec;

/**
 * javax.crypto.KDF — browser stub for the Java 25 key-derivation API.
 */
public abstract class TKDF {

	public static TKDF getInstance(String algorithm) {
		throw new UnsupportedOperationException("javax.crypto.KDF is unsupported in the browser runtime");
	}

	public final TSecretKey deriveKey(String algorithm, AlgorithmParameterSpec spec) {
		throw new UnsupportedOperationException("javax.crypto.KDF is unsupported in the browser runtime");
	}
}
