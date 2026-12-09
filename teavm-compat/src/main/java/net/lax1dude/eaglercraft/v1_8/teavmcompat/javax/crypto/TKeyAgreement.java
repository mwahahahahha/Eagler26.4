package net.lax1dude.eaglercraft.v1_8.teavmcompat.javax.crypto;

import java.security.Key;
import java.security.spec.AlgorithmParameterSpec;

/**
 * javax.crypto.KeyAgreement — browser stub. No JCE provider is present in the
 * TeaVM class library.
 */
public abstract class TKeyAgreement {

	public static TKeyAgreement getInstance(String algorithm) {
		throw new UnsupportedOperationException("javax.crypto.KeyAgreement is unsupported in the browser runtime");
	}

	public final void init(Key key, AlgorithmParameterSpec params) {
		throw new UnsupportedOperationException("javax.crypto.KeyAgreement is unsupported in the browser runtime");
	}

	public final Key doPhase(Key key, boolean lastPhase) {
		throw new UnsupportedOperationException("javax.crypto.KeyAgreement is unsupported in the browser runtime");
	}

	public final byte[] generateSecret() {
		throw new UnsupportedOperationException("javax.crypto.KeyAgreement is unsupported in the browser runtime");
	}
}
