/*
 * Copyright (c) 2026 lax1dude / Eagler 26.4. All Rights Reserved.
 *
 * THIS SOFTWARE IS PROVIDED BY THE COPYRIGHT HOLDERS AND CONTRIBUTORS "AS IS" AND
 * ANY EXPRESS OR IMPLIED WARRANTIES, INCLUDING, BUT NOT LIMITED TO, THE IMPLIED
 * WARRANTIES OF MERCHANTABILITY AND FITNESS FOR A PARTICULAR PURPOSE ARE DISCLAIMED.
 */

package net.lax1dude.eaglercraft.v1_8.internal.webgl2;

import java.util.OptionalLong;

import com.mojang.renderpearl.api.commands.GpuQueryPool;

/**
 * Timestamp queries for WebGL2. The backend does not expose
 * EXT_disjoint_timer_query_webgl2, so queries stay empty and the profiler treats
 * device timing as unavailable.
 */
public class WebGL2QueryPool implements GpuQueryPool {

	private final int size;
	private boolean closed;

	public WebGL2QueryPool(final int size) {
		this.size = size;
	}

	@Override
	public int size() {
		return this.size;
	}

	@Override
	public OptionalLong getValue(final int index) {
		return OptionalLong.empty();
	}

	@Override
	public OptionalLong[] getValues(final int index, final int count) {
		if (index + count > this.size) {
			throw new IndexOutOfBoundsException("getValues out of range");
		}
		OptionalLong[] result = new OptionalLong[count];
		for (int i = 0; i < count; i++) {
			result[i] = OptionalLong.empty();
		}
		return result;
	}

	public void writeTimestamp(final int index) {
	}

	@Override
	public void close() {
		this.closed = true;
	}
}
