package net.lax1dude.eaglercraft.v1_8.teavmcompat.java.net.http;

import java.nio.ByteBuffer;
import java.util.concurrent.CompletableFuture;

/**
 * java.net.http.WebSocket — link-only browser stub. Online signaling is not
 * used by the Eagler client, so no socket instance is ever produced.
 */
public interface TWebSocket {

	CompletableFuture<TWebSocket> sendText(CharSequence data, boolean last);

	CompletableFuture<TWebSocket> sendBinary(ByteBuffer data, boolean last);

	CompletableFuture<TWebSocket> sendPing(ByteBuffer message);

	CompletableFuture<TWebSocket> sendPong(ByteBuffer message);

	CompletableFuture<TWebSocket> sendClose(int statusCode, String reason);

	void request(long n);

	void abort();

	String getSubprotocol();

	boolean isOutputClosed();

	boolean isInputClosed();

	void close();
}
