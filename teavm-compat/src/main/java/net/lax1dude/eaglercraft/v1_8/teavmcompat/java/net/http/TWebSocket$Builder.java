package net.lax1dude.eaglercraft.v1_8.teavmcompat.java.net.http;

import java.net.URI;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;

/**
 * java.net.http.WebSocket$Builder — link-only browser stub.
 */
public interface TWebSocket$Builder {

	TWebSocket$Builder header(String name, String value);

	TWebSocket$Builder subprotocols(String... subprotocols);

	TWebSocket$Builder connectTimeout(Duration timeout);

	CompletableFuture<TWebSocket> buildAsync(URI uri, TWebSocket$Listener listener);
}
