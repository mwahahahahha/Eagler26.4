package net.lax1dude.eaglercraft.v1_8.teavmcompat.java.net;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.SocketAddress;
import java.net.URI;
import java.util.Collections;
import java.util.List;

/**
 * java.net.ProxySelector — link-only browser stub. The browser cannot open a
 * proxy socket; the Realms upload path is never reached here.
 */
public abstract class TProxySelector {

	public static TProxySelector of(InetSocketAddress address) {
		return new TProxySelector() {
			@Override
			public List<java.net.Proxy> select(URI uri) {
				return Collections.emptyList();
			}

			@Override
			public void connectFailed(URI uri, SocketAddress socketAddress, IOException failure) {
			}
		};
	}

	public abstract List<java.net.Proxy> select(URI uri);

	public abstract void connectFailed(URI uri, SocketAddress socketAddress, IOException failure);
}
