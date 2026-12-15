package com.fernsehheft.replayed.core.data;

import java.util.List;

/**
 * The blocks around a death, captured once when the replay is created.
 *
 * <p>Lets a saved replay be watched anywhere, even from the main menu: the surroundings are
 * rebuilt in a temporary world. Blocks are stored as a palette of block state strings (for example
 * {@code minecraft:oak_stairs[facing=north,half=bottom,shape=straight,waterlogged=false]}) plus one
 * palette index per position. Block entity contents (chest items, sign text) are not stored.
 *
 * @param minX    lowest corner of the captured box
 * @param minY    lowest corner of the captured box
 * @param minZ    lowest corner of the captured box
 * @param sizeX   box size in blocks
 * @param sizeY   box size in blocks
 * @param sizeZ   box size in blocks
 * @param palette distinct block states; index 0 is the most common state (usually air)
 * @param blocks  palette index per position, x fastest, then z, then y (see {@link #index})
 * @param dayTime time of day when the replay was recorded, so the light matches
 */
public record WorldSnapshot(
		int minX,
		int minY,
		int minZ,
		int sizeX,
		int sizeY,
		int sizeZ,
		List<String> palette,
		int[] blocks,
		long dayTime
) {
	/** Largest box edge that is captured; keeps snapshots below a few hundred kilobytes. */
	public static final int MAX_SIZE = 64;

	public WorldSnapshot {
		palette = List.copyOf(palette);
		if (sizeX <= 0 || sizeY <= 0 || sizeZ <= 0 || blocks.length != sizeX * sizeY * sizeZ) {
			throw new IllegalArgumentException("Block array does not match the box size");
		}
	}

	public int index(int x, int y, int z) {
		return (y * sizeZ + z) * sizeX + x;
	}

	/** Block state string at a position relative to the box corner. */
	public String blockAt(int x, int y, int z) {
		return palette.get(blocks[index(x, y, z)]);
	}

	public int volume() {
		return blocks.length;
	}
}
