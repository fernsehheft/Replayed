package com.fernsehheft.replayed.platform.fabric.record;

import com.fernsehheft.replayed.core.data.TickFrame;
import com.fernsehheft.replayed.core.data.WorldSnapshot;
import com.fernsehheft.replayed.core.death.DeathInfo;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.commands.arguments.blocks.BlockStateParser;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

/**
 * Captures the blocks around a death from the client level into a {@link WorldSnapshot}.
 *
 * <p>The box covers everywhere the player (and the killer) went during the replay plus a margin,
 * but never more than {@link WorldSnapshot#MAX_SIZE} blocks per edge; larger paths (a long fall)
 * are cut to a box centred on the death position.
 */
public final class WorldCapture {
	private static final int MARGIN_SIDE = 12;
	private static final int MARGIN_BELOW = 8;
	private static final int MARGIN_ABOVE = 12;

	private WorldCapture() {
	}

	/**
	 * Captures the surroundings of a death. Called at the moment of death, while the area is
	 * guaranteed to be loaded (servers may move the player away right after).
	 *
	 * @param frames        the frames recorded so far, used to find where the player and killer went
	 * @param localPlayerId network id of the local player in those frames
	 */
	public static WorldSnapshot capture(ClientLevel level, Iterable<TickFrame> frames, DeathInfo death, int localPlayerId) {
		double minX = death.x();
		double minY = death.y();
		double minZ = death.z();
		double maxX = minX;
		double maxY = minY;
		double maxZ = minZ;
		int[] subjects = {localPlayerId, death.killCamTarget()};
		for (TickFrame frame : frames) {
			for (int subject : subjects) {
				int slot = subject < 0 ? -1 : frame.slotOf(subject);
				if (slot >= 0) {
					minX = Math.min(minX, frame.x[slot]);
					minY = Math.min(minY, frame.y[slot]);
					minZ = Math.min(minZ, frame.z[slot]);
					maxX = Math.max(maxX, frame.x[slot]);
					maxY = Math.max(maxY, frame.y[slot]);
					maxZ = Math.max(maxZ, frame.z[slot]);
				}
			}
		}

		int[] x = axis((int) Math.floor(minX) - MARGIN_SIDE, (int) Math.floor(maxX) + MARGIN_SIDE, (int) Math.floor(death.x()));
		int[] z = axis((int) Math.floor(minZ) - MARGIN_SIDE, (int) Math.floor(maxZ) + MARGIN_SIDE, (int) Math.floor(death.z()));
		int[] y = axis((int) Math.floor(minY) - MARGIN_BELOW, (int) Math.floor(maxY) + MARGIN_ABOVE, (int) Math.floor(death.y()));
		// Stay inside the build height.
		int low = Math.max(y[0], level.getMinY());
		int high = Math.min(y[0] + y[1] - 1, level.getMaxY());
		if (high < low) {
			// Entirely outside the world (deep in the void): capture the lowest layers instead.
			low = level.getMinY();
			high = Math.min(level.getMaxY(), low + 15);
		}
		int sizeX = x[1];
		int sizeY = high - low + 1;
		int sizeZ = z[1];

		Map<BlockState, Integer> paletteIndex = new IdentityHashMap<>();
		List<String> palette = new ArrayList<>();
		int[] blocks = new int[sizeX * sizeY * sizeZ];
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		int i = 0;
		for (int dy = 0; dy < sizeY; dy++) {
			for (int dz = 0; dz < sizeZ; dz++) {
				for (int dx = 0; dx < sizeX; dx++) {
					BlockState state = level.getBlockState(pos.set(x[0] + dx, low + dy, z[0] + dz));
					Integer index = paletteIndex.get(state);
					if (index == null) {
						index = palette.size();
						palette.add(BlockStateParser.serialize(state));
						paletteIndex.put(state, index);
					}
					blocks[i++] = index;
				}
			}
		}
		return new WorldSnapshot(x[0], low, z[0], sizeX, sizeY, sizeZ, palette, blocks, level.getDayTime());
	}

	/** Returns {start, size} for one axis, limited to the maximum size around {@code center}. */
	private static int[] axis(int min, int max, int center) {
		int size = max - min + 1;
		if (size <= WorldSnapshot.MAX_SIZE) {
			return new int[]{min, size};
		}
		return new int[]{center - WorldSnapshot.MAX_SIZE / 2, WorldSnapshot.MAX_SIZE};
	}
}
