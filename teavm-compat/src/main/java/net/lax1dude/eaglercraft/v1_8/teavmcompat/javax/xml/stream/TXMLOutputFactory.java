package net.lax1dude.eaglercraft.v1_8.teavmcompat.javax.xml.stream;

import java.io.Writer;
import java.util.ArrayList;
import java.util.List;

/**
 * javax.xml.stream.XMLOutputFactory — minimal browser replacement. The browser
 * has no StAX implementation, so this writes the small XML documents Minecraft
 * builds (the Realms block list) directly to the supplied writer.
 */
public abstract class TXMLOutputFactory {

	public static TXMLOutputFactory newFactory() {
		return new Impl();
	}

	public static TXMLOutputFactory newInstance() {
		return new Impl();
	}

	public abstract TXMLStreamWriter createXMLStreamWriter(Writer writer) throws TXMLStreamException;

	private static final class Impl extends TXMLOutputFactory {

		@Override
		public TXMLStreamWriter createXMLStreamWriter(Writer writer) {
			return new WriterImpl(writer);
		}
	}

	private static final class WriterImpl implements TXMLStreamWriter {

		private final Writer writer;
		private final List<String> openElements = new ArrayList<>();

		private WriterImpl(Writer writer) {
			this.writer = writer;
		}

		@Override
		public void writeStartDocument(String encoding, String version) throws TXMLStreamException {
			this.write("<?xml version=\"" + version + "\" encoding=\"" + encoding + "\"?>");
		}

		@Override
		public void writeStartElement(String localName) throws TXMLStreamException {
			this.write("<" + localName + ">");
			this.openElements.add(localName);
		}

		@Override
		public void writeCharacters(String text) throws TXMLStreamException {
			this.write(text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;"));
		}

		@Override
		public void writeEndElement() throws TXMLStreamException {
			if (this.openElements.isEmpty()) {
				throw new TXMLStreamException("no open element");
			}
			String name = this.openElements.remove(this.openElements.size() - 1);
			this.write("</" + name + ">");
		}

		@Override
		public void writeEndDocument() {
		}

		@Override
		public void flush() throws TXMLStreamException {
			this.flushWriter();
		}

		@Override
		public void close() throws TXMLStreamException {
			this.flushWriter();
		}

		private void write(String text) throws TXMLStreamException {
			try {
				this.writer.write(text);
			} catch (java.io.IOException e) {
				throw new TXMLStreamException(String.valueOf(e));
			}
		}

		private void flushWriter() throws TXMLStreamException {
			try {
				this.writer.flush();
			} catch (java.io.IOException e) {
				throw new TXMLStreamException(String.valueOf(e));
			}
		}
	}
}
