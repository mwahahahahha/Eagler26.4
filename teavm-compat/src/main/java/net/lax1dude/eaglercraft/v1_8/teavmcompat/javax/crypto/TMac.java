package net.lax1dude.eaglercraft.v1_8.teavmcompat.javax.crypto;

import java.security.Key;
import java.security.spec.AlgorithmParameterSpec;

/**
 * javax.crypto.Mac — browser stub. The TeaVM class library has no JCE
 * provider; the integrated server worker links this path but browser LAN
 * connections negotiate before these digests are needed.
 */
public abstract class TMac {

	public static TMac getInstance(String algorithm) {
		throw new UnsupportedOperationException("javax.crypto.Mac is unsupported in the browser runtime");
	}

	public final void init(Key key) {
		throw new UnsupportedOperationException("javax.crypto.Mac is unsupported in the browser runtime");
	}

	public final void init(Key key, AlgorithmParameterSpec params) {
		throw new UnsupportedOperationException("javax.crypto.Mac is unsupported in the browser runtime");
	}

	public final void update(byte input) {
		throw new UnsupportedOperationException("javax.crypto.Mac is unsupported in the browser runtime");
	}

	public final void update(byte[] input) {
		throw new UnsupportedOperationException("javax.crypto.Mac is unsupported in the browser runtime");
	}

	public final void update(byte[] input, int offset, int length) {
		throw new UnsupportedOperationException("javax.crypto.Mac is unsupported in the browser runtime");
	}

	public final byte[] doFinal() {
		throw new UnsupportedOperationException("javax.crypto.Mac is unsupported in the browser runtime");
	}

	public final byte[] doFinal(byte[] input) {
		throw new UnsupportedOperationException("javax.crypto.Mac is unsupported in the browser runtime");
	}

	public final void reset() {
		throw new UnsupportedOperationException("javax.crypto.Mac is unsupported in the browser runtime");
	}

	public final String getAlgorithm() {
		throw new UnsupportedOperationException("javax.crypto.Mac is unsupported in the browser runtime");
	}

	public final int getMacLength() {
		throw new UnsupportedOperationException("javax.crypto.Mac is unsupported in the browser runtime");
	}
}
