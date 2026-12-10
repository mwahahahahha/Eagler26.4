package net.lax1dude.eaglercraft.v1_8.teavmcompat.inject;

import java.io.IOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileAttribute;

/**
 * REPLACE-mode donor for java.nio.file.Files (see plugin.JdkMethodInjector).
 * TeaVM 0.13's createDirectories calls createDirectory directly and lets
 * FileAlreadyExistsException escape, so the second boot crashes when
 * ./downloads (or any other directory) already exists. This is the JDK
 * behaviour: create the parents, then accept an existing directory.
 */
public final class CreateDirectoriesInject {

	public static Path createDirectories(Path dir, FileAttribute<?>... attrs) throws IOException {
		Path parent = dir.getParent();
		if (parent != null) {
			createDirectories(parent, attrs);
		}
		try {
			Files.createDirectory(dir, attrs);
		} catch (FileAlreadyExistsException e) {
			if (!Files.isDirectory(dir)) {
				throw e;
			}
		}
		return dir;
	}

}
