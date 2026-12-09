package net.lax1dude.eaglercraft.v1_8.teavmcompat.java.net.http;

import java.util.concurrent.CompletionStage;
import java.util.concurrent.Executor;

/**
 * java.net.http.HttpResponse$BodySubscriber — link-only stub. The browser HTTP
 * client is never built, so no subscriber instance exists.
 */
public interface THttpResponse$BodySubscriber<T> {

	CompletionStage<T> getBody();

	CompletionStage<T> getBody(Executor executor);
}
