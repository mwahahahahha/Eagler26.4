package net.lax1dude.eaglercraft.v1_8.teavmcompat.inject;

import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.OpenOption;
import java.nio.file.Path;

/**
 * Donor for java.nio.channels.FileChannel (see plugin.JdkMethodInjector).
 * Real file channels are backed by the mounted TeaVM VirtualFileSystem (the
 * Eagler IndexedDB game directory) through {@code TVfsFileChannel}, which
 * materializes as java.nio.channels.VfsFileChannel. The cast goes through
 * Object because the class extends the compat TFileChannel at compile time,
 * which is the mapped FileChannel at link time.
 */
public final class FileChannelInject {

	public static FileChannel open(Path path, OpenOption... options) throws IOException {
		return (FileChannel) (Object) net.lax1dude.eaglercraft.v1_8.teavmcompat.java.nio.channels.TVfsFileChannel.open(path,
				options);
	}

}
