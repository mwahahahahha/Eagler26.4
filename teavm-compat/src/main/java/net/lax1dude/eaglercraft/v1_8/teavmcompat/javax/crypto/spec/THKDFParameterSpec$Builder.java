package net.lax1dude.eaglercraft.v1_8.teavmcompat.javax.crypto.spec;

/**
 * javax.crypto.spec.HKDFParameterSpec$Builder — browser stub.
 */
public interface THKDFParameterSpec$Builder {

	THKDFParameterSpec$Builder addIKM(byte[] ikm);

	THKDFParameterSpec$Builder addSalt(byte[] salt);

	THKDFParameterSpec$ExtractThenExpand thenExpand(byte[] info, int length);
}
