package net.lax1dude.eaglercraft.v1_8.teavmcompat.java.security;

import java.security.NoSuchAlgorithmException;

import net.lax1dude.eaglercraft.v1_8.teavmcompat.java.security.spec.TX509EncodedKeySpec;
import net.lax1dude.eaglercraft.v1_8.teavmcompat.java.security.spec.TKeySpec;

/**
 * Minimal KeyFactory used by the Minecraft login protocol. X.509 bytes are
 * kept as they are; the browser runtime never parses the key material.
 */
public class TKeyFactory {

	private final String algorithm;

	protected TKeyFactory() {
		this.algorithm = "RSA";
	}

	private TKeyFactory(String algorithm) {
		this.algorithm = algorithm;
	}

	public static TKeyFactory getInstance(String algorithm) throws NoSuchAlgorithmException {
		if ("RSA".equalsIgnoreCase(algorithm)) {
			return new TKeyFactory("RSA");
		}
		if ("XDH".equalsIgnoreCase(algorithm) || "X25519".equalsIgnoreCase(algorithm)) {
			return new TKeyFactory("XDH");
		}
		throw new NoSuchAlgorithmException("unsupported browser KeyFactory: " + algorithm);
	}

	public final TPublicKey generatePublic(TKeySpec keySpec) {
		if (!(keySpec instanceof TX509EncodedKeySpec)) {
			throw new IllegalArgumentException("public keys must use X509EncodedKeySpec");
		}
		return new EncodedPublicKey(algorithm, ((TX509EncodedKeySpec)keySpec).getEncoded());
	}

	public final TPrivateKey generatePrivate(TKeySpec keySpec) {
		throw new UnsupportedOperationException("no KeyFactory support in the browser runtime");
	}

	private static final class EncodedPublicKey implements TPublicKey {
		private final String algorithm;
		private final byte[] encoded;

		private EncodedPublicKey(String algorithm, byte[] encoded) {
			this.algorithm = algorithm;
			this.encoded = encoded.clone();
		}

		public String getAlgorithm() {
			return algorithm;
		}

		public String getFormat() {
			return "X.509";
		}

		public byte[] getEncoded() {
			return encoded.clone();
		}
	}
}
