package net.lax1dude.eaglercraft.v1_8.teavmcompat.javax.xml.stream;

/**
 * javax.xml.stream.XMLStreamWriter — minimal browser implementation surface.
 * Only the methods the Realms block-list builder calls are declared.
 */
public interface TXMLStreamWriter {

	void writeStartDocument(String encoding, String version) throws TXMLStreamException;

	void writeStartElement(String localName) throws TXMLStreamException;

	void writeCharacters(String text) throws TXMLStreamException;

	void writeEndElement() throws TXMLStreamException;

	void writeEndDocument() throws TXMLStreamException;

	void flush() throws TXMLStreamException;

	void close() throws TXMLStreamException;
}
