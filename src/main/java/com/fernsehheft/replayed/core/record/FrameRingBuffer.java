package com.fernsehheft.replayed.core.record;

import com.fernsehheft.replayed.core.data.TickFrame;

import java.util.ArrayList;
import java.util.List;

/**
 * Fixed-size ring buffer of {@link TickFrame}s that always holds the most recent ticks.
 *
 * <p>All frames are allocated up front and then reused: writing a new tick overwrites the oldest
 * frame in place, so recording does not create garbage once the buffer is warm.
 */
public final class FrameRingBuffer {
	private final TickFrame[] frames;
	/** Index the next frame will be written to. */
	private int head;
	private int size;

	public FrameRingBuffer(int capacity) {
		if (capacity <= 0) {
			throw new IllegalArgumentException("capacity must be positive: " + capacity);
		}
		frames = new TickFrame[capacity];
		for (int i = 0; i < capacity; i++) {
			frames[i] = new TickFrame();
		}
	}

	/**
	 * Returns the frame for the next tick, already cleared. The oldest frame is overwritten once the
	 * buffer is full. The returned frame belongs to the buffer and must not be kept.
	 */
	public TickFrame next() {
		TickFrame frame = frames[head];
		frame.clear();
		head = (head + 1) % frames.length;
		if (size < frames.length) {
			size++;
		}
		return frame;
	}

	/** Returns the {@code index}-th stored frame, where 0 is the oldest and {@code size() - 1} the newest. */
	public TickFrame get(int index) {
		if (index < 0 || index >= size) {
			throw new IndexOutOfBoundsException("index " + index + " out of " + size);
		}
		int start = (head - size + frames.length) % frames.length;
		return frames[(start + index) % frames.length];
	}

	/** Returns the newest frame, or {@code null} if the buffer is empty. */
	public TickFrame newest() {
		return size == 0 ? null : get(size - 1);
	}

	public int size() {
		return size;
	}

	public int capacity() {
		return frames.length;
	}

	public boolean isEmpty() {
		return size == 0;
	}

	/** Forgets all frames; the frame objects themselves are kept for reuse. */
	public void clear() {
		head = 0;
		size = 0;
	}

	/** Creates compact, independent copies of all stored frames, oldest first. */
	public List<TickFrame> snapshot() {
		List<TickFrame> copies = new ArrayList<>(size);
		for (int i = 0; i < size; i++) {
			copies.add(get(i).compactCopy());
		}
		return copies;
	}

	/** Rough memory usage of all frames, for the debug command. */
	public long estimateBytes() {
		long total = 0;
		for (TickFrame frame : frames) {
			total += frame.estimateBytes();
		}
		return total;
	}
}
