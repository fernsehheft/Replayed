package com.fernsehheft.replayed.core.replay;

import java.util.UUID;

/**
 * Descriptive information about a replay that is not part of the recorded frames.
 *
 * @param formatVersion    replay file format version the data follows, see {@link ReplayFormat}
 * @param modVersion       version of Replayed that recorded the replay
 * @param minecraftVersion Minecraft version the replay was recorded in, for example "1.21.11"
 * @param dataVersion      Minecraft data version; version-specific blobs are only applied if it matches
 * @param worldName        singleplayer world name or multiplayer server name
 * @param playerName       name of the player who died
 * @param playerUuid       UUID of the player who died
 * @param createdAt        wall clock time the replay was created, in epoch milliseconds
 */
public record ReplayMetadata(
		int formatVersion,
		String modVersion,
		String minecraftVersion,
		int dataVersion,
		String worldName,
		String playerName,
		UUID playerUuid,
		long createdAt
) {
}
