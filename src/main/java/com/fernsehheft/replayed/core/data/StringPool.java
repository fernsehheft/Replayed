package com.fernsehheft.replayed.core.data;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Interns strings such as entity type ids, item ids, block ids and dimension ids into small
 * integer indices.
 *
 * <p>Frames store only these indices, which keeps every recorded tick free of string allocations.
 * The pool only ever grows; its size is bounded by the number of distinct registry ids that were
 * seen, which is small in practice. Index {@link #EMPTY} is always the empty string and is used
 * for "nothing" (no item, no block, ...).
 */
public final class StringPool {
	/** Index of the empty string, used as "no value". */
	public static final int EMPTY = 0;

	private final List<String> values = new ArrayList<>();
	private final Map<String, Integer> indices = new HashMap<>();

	public StringPool() {
		values.add("");
		indices.put("", EMPTY);
	}

	/** Returns the index of {@code value}, adding it to the pool if it is new. */
	public int intern(String value) {
		if (value == null || value.isEmpty()) {
			return EMPTY;
		}
		Integer existing = indices.get(value);
		if (existing != null) {
			return existing;
		}
		int index = values.size();
		values.add(value);
		indices.put(value, index);
		return index;
	}

	/** Returns the string stored at {@code index}, or the empty string for unknown indices. */
	public String get(int index) {
		return index >= 0 && index < values.size() ? values.get(index) : "";
	}

	public int size() {
		return values.size();
	}

	/** Returns an immutable copy of all pooled strings in index order. */
	public List<String> values() {
		return List.copyOf(values);
	}

	/** Creates a pool from a list previously returned by {@link #values()}. */
	public static StringPool of(List<String> values) {
		StringPool pool = new StringPool();
		for (int i = 1; i < values.size(); i++) {
			pool.values.add(values.get(i));
			pool.indices.put(values.get(i), i);
		}
		return pool;
	}
}
