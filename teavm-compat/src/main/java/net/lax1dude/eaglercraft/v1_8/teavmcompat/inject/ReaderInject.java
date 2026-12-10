package net.lax1dude.eaglercraft.v1_8.teavmcompat.inject;

import java.io.IOException;

/**
 * Donor for java.io.Reader (see plugin.JdkMethodInjector). TeaVM 0.13's
 * TReader lacks readAllAsString(), but the 26.4 resource and shader loaders
 * call it on every shader, include and structure file. Read through the
 * standard char[] method instead.
 */
public final class ReaderInject {

	/** placeholder: the target already implements read(char[], int, int) */
	public int read(char[] cbuf, int off, int len) throws IOException {
		return -1;
	}

	public String readAllAsString() throws IOException {
		StringBuilder sb = new StringBuilder();
		char[] buf = new char[8192];
		int n;
		while ((n = this.read(buf, 0, buf.length)) != -1) {
			sb.append(buf, 0, n);
		}
		return sb.toString();
	}

}
