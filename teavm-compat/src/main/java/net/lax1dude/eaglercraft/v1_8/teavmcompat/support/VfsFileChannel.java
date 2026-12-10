package net.lax1dude.eaglercraft.v1_8.teavmcompat.support;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.NonReadableChannelException;
import java.nio.channels.NonWritableChannelException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.NoSuchFileException;
import java.nio.file.OpenOption;
import java.nio.file.StandardOpenOption;

import net.lax1dude.eaglercraft.v1_8.teavmcompat.java.nio.channels.TFileChannel;
import org.teavm.runtime.fs.VirtualFile;
import org.teavm.runtime.fs.VirtualFileAccessor;
import org.teavm.runtime.fs.VirtualFileSystemProvider;

/**
 * Real FileChannel for the browser runtime, backed by the mounted TeaVM
 * VirtualFileSystem (the Eagler IndexedDB game directory). The old stub threw
 * from FileChannel.open, which stopped 26.4 while it opened the server-pack
 * download log (JsonEventLog uses a FileChannel: position/size/write/read).
 *
 * <p>Lives in the support package so the teavm.properties package mapping does
 * not rename it. Extends the compat TFileChannel at compile time; at link time
 * TFileChannel is the mapped java.nio.channels.FileChannel.</p>
 */
public final class VfsFileChannel extends TFileChannel {

	private static final int TRANSFER_SIZE = 8192;

	private final VirtualFile file;
	private final VirtualFileAccessor accessor;
	private final boolean readable;
	private final boolean writable;
	private final boolean deleteOnClose;
	private boolean open = true;

	private VfsFileChannel(final VirtualFile file, final VirtualFileAccessor accessor, final boolean readable,
			final boolean writable, final boolean deleteOnClose) {
		this.file = file;
		this.accessor = accessor;
		this.readable = readable;
		this.writable = writable;
		this.deleteOnClose = deleteOnClose;
	}

	public static TFileChannel open(final java.nio.file.Path path, final OpenOption... options) throws IOException {
		boolean read = false;
		boolean write = false;
		boolean append = false;
		boolean create = false;
		boolean createNew = false;
		boolean truncate = false;
		boolean deleteOnClose = false;
		if (options != null) {
			for (int i = 0; i < options.length; ++i) {
				final OpenOption option = options[i];
				if (option == null || option == StandardOpenOption.SYNC || option == StandardOpenOption.DSYNC
						|| option == StandardOpenOption.SPARSE) {
					continue;
				}
				if (option == StandardOpenOption.READ) {
					read = true;
				} else if (option == StandardOpenOption.WRITE) {
					write = true;
				} else if (option == StandardOpenOption.APPEND) {
					write = true;
					append = true;
				} else if (option == StandardOpenOption.CREATE) {
					create = true;
				} else if (option == StandardOpenOption.CREATE_NEW) {
					write = true;
					create = true;
					createNew = true;
				} else if (option == StandardOpenOption.TRUNCATE_EXISTING) {
					write = true;
					truncate = true;
				} else if (option == StandardOpenOption.DELETE_ON_CLOSE) {
					write = true;
					deleteOnClose = true;
				} else {
					throw new UnsupportedOperationException("unsupported open option: " + option);
				}
			}
		}
		if (!read && !write) {
			read = true;
		}

		final String pathString = path.toString();
		final VirtualFile file = VirtualFileSystemProvider.getInstance().getFile(pathString);
		if (file.isDirectory()) {
			throw new IOException(pathString + " is a directory");
		}
		final boolean exists = file.exists();
		if (!exists) {
			if (!create) {
				throw new NoSuchFileException(pathString);
			}
			if (!write) {
				throw new IOException("cannot create " + pathString + " without write access");
			}
		} else if (createNew) {
			throw new FileAlreadyExistsException(pathString);
		}

		final VirtualFileAccessor accessor = file.createAccessor(read, write, append);
		if (accessor == null) {
			throw new NoSuchFileException(pathString);
		}
		if (truncate && write) {
			accessor.resize(0);
			accessor.seek(0);
		}
		return new VfsFileChannel(file, accessor, read, write, deleteOnClose);
	}

	private void ensureOpen() throws IOException {
		if (!open) {
			throw new IOException("channel is closed");
		}
	}

	@Override
	public int read(final ByteBuffer dst) throws IOException {
		ensureOpen();
		if (!readable) {
			throw new NonReadableChannelException();
		}
		if (!dst.hasRemaining()) {
			return 0;
		}
		final byte[] transfer = new byte[Math.min(dst.remaining(), TRANSFER_SIZE)];
		final int n = accessor.read(transfer, 0, transfer.length);
		if (n > 0) {
			dst.put(transfer, 0, n);
		}
		return n;
	}

	@Override
	public int write(final ByteBuffer src) throws IOException {
		ensureOpen();
		if (!writable) {
			throw new NonWritableChannelException();
		}
		final int length = src.remaining();
		if (length == 0) {
			return 0;
		}
		final byte[] transfer = new byte[Math.min(length, TRANSFER_SIZE)];
		int written = 0;
		while (src.hasRemaining()) {
			final int chunk = Math.min(src.remaining(), transfer.length);
			src.get(transfer, 0, chunk);
			accessor.write(transfer, 0, chunk);
			written += chunk;
		}
		return written;
	}

	@Override
	public int read(final ByteBuffer dst, final long position) throws IOException {
		ensureOpen();
		if (!readable) {
			throw new NonReadableChannelException();
		}
		if (position < 0L) {
			throw new IllegalArgumentException("negative position");
		}
		final int saved = accessor.tell();
		try {
			accessor.seek((int) Math.min(position, Integer.MAX_VALUE));
			return read(dst);
		} finally {
			accessor.seek(saved);
		}
	}

	@Override
	public int write(final ByteBuffer src, final long position) throws IOException {
		ensureOpen();
		if (!writable) {
			throw new NonWritableChannelException();
		}
		if (position < 0L) {
			throw new IllegalArgumentException("negative position");
		}
		final int saved = accessor.tell();
		try {
			accessor.seek((int) Math.min(position, Integer.MAX_VALUE));
			return write(src);
		} finally {
			accessor.seek(saved);
		}
	}

	@Override
	public long position() throws IOException {
		ensureOpen();
		return accessor.tell();
	}

	@Override
	public TFileChannel position(final long newPosition) throws IOException {
		ensureOpen();
		if (newPosition < 0L) {
			throw new IllegalArgumentException("negative position");
		}
		accessor.seek((int) Math.min(newPosition, Integer.MAX_VALUE));
		return this;
	}

	@Override
	public long size() throws IOException {
		ensureOpen();
		return accessor.size();
	}

	@Override
	public TFileChannel truncate(final long size) throws IOException {
		ensureOpen();
		if (!writable) {
			throw new NonWritableChannelException();
		}
		if (size < 0L) {
			throw new IllegalArgumentException("negative size");
		}
		if (size < accessor.size()) {
			accessor.resize((int) size);
		}
		return this;
	}

	@Override
	public void force(final boolean metaData) throws IOException {
		ensureOpen();
		accessor.flush();
	}

	@Override
	public boolean isOpen() {
		return open;
	}

	@Override
	public void close() throws IOException {
		if (open) {
			open = false;
			try {
				accessor.close();
			} finally {
				if (deleteOnClose) {
					file.delete();
				}
			}
		}
	}
}
