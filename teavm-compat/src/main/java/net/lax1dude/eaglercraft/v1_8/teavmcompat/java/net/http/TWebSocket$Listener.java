package net.lax1dude.eaglercraft.v1_8.teavmcompat.java.net.http;

import java.nio.ByteBuffer;
import java.util.concurrent.CompletionStage;

/**
 * java.net.http.WebSocket$Listener — link-only browser stub.
 */
public interface TWebSocket$Listener {

	default void onOpen(TWebSocket webSocket) {
	}

	default CompletionStage<?> onText(TWebSocket webSocket, CharSequence data, boolean last) {
		return null;
	}

	default CompletionStage<?> onBinary(TWebSocket webSocket, ByteBuffer data, boolean last) {
		return null;
	}

	default CompletionStage<?> onPing(TWebSocket webSocket, ByteBuffer message) {
		return null;
	}

	default CompletionStage<?> onPong(TWebSocket webSocket, ByteBuffer message) {
		return null;
	}

	default CompletionStage<?> onClose(TWebSocket webSocket, int statusCode, String reason) {
		return null;
	}

	default void onError(TWebSocket webSocket, Throwable error) {
	}
}
