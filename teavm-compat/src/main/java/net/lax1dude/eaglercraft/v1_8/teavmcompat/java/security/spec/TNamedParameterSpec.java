package net.lax1dude.eaglercraft.v1_8.teavmcompat.java.security.spec;

/**
 * java.security.spec.NamedParameterSpec — browser replacement that carries the
 * modern curve constants the 26.4 session key exchange names.
 */
public class TNamedParameterSpec implements TAlgorithmParameterSpec {

	public static final TNamedParameterSpec X25519 = new TNamedParameterSpec("X25519");
	public static final TNamedParameterSpec X448 = new TNamedParameterSpec("X448");
	public static final TNamedParameterSpec ED25519 = new TNamedParameterSpec("Ed25519");
	public static final TNamedParameterSpec ED448 = new TNamedParameterSpec("Ed448");

	private final String name;

	public TNamedParameterSpec(String name) {
		if (name == null) {
			throw new NullPointerException("name");
		}
		this.name = name;
	}

	public String getName() {
		return this.name;
	}
}
