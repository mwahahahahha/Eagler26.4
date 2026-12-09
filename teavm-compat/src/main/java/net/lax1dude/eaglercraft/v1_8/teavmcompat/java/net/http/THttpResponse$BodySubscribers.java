package net.lax1dude.eaglercraft.v1_8.teavmcompat.java.net.http;

/**
 * java.net.http.HttpResponse$BodySubscribers — link-only stub. The HTTP client
 * never runs in the browser, so no subscriber is ever produced.
 */
public interface THttpResponse$BodySubscribers {

	static THttpResponse$BodySubscriber<java.io.InputStream> ofInputStream() {
		throw new UnsupportedOperationException("no java.net.http HTTP client in the browser runtime");
	}

	static THttpResponse$BodySubscriber<java.lang.Void> discarding() {
		throw new UnsupportedOperationException("no java.net.http HTTP client in the browser runtime");
	}
}
