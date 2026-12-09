package net.lax1dude.eaglercraft.v1_8.teavmcompat.java.lang;

/**
 * java.lang.Thread$Builder$OfPlatform — link-only browser placeholder. The
 * browser has no real platform threads; the injected Thread.ofPlatform() stub
 * throws before this type is used.
 */
public class TThread$Builder$OfPlatform {

	public TThread$Builder$OfPlatform daemon() {
		return this;
	}

	public TThread$Builder$OfPlatform daemon(boolean on) {
		return this;
	}

	public TThread$Builder$OfPlatform name(String name) {
		return this;
	}

	public TThread$Builder$OfPlatform name(String prefix, long start) {
		return this;
	}

	public TThread$Builder$OfPlatform priority(int priority) {
		return this;
	}

	public TThread$Builder$OfPlatform stackSize(long stackSize) {
		return this;
	}

	public TThread$Builder$OfPlatform inheritInheritableThreadLocals(boolean inherit) {
		return this;
	}

	public TThread$Builder$OfPlatform uncaughtExceptionHandler(java.lang.Thread.UncaughtExceptionHandler handler) {
		return this;
	}

	public java.util.concurrent.ThreadFactory factory() {
		return new java.util.concurrent.ThreadFactory() {
			@Override
			public Thread newThread(Runnable runnable) {
				return new Thread(runnable);
			}
		};
	}

	public Thread start(Runnable runnable) {
		Thread thread = new Thread(runnable);
		thread.start();
		return thread;
	}

	public Thread unstarted(Runnable runnable) {
		return new Thread(runnable);
	}
}
