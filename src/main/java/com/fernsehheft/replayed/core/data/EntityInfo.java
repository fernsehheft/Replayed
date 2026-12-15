package com.fernsehheft.replayed.core.data;

import java.util.UUID;

/**
 * Static information about one recorded entity, captured once when the entity is first seen.
 *
 * <p>Per-tick state lives in {@link TickFrame}; this class only holds data that does not change (or
 * is not worth re-recording) during the few seconds a replay covers.
 *
 * @param entityId    network id of the entity in the world it was recorded in
 * @param uuid        entity UUID
 * @param kind        broad category used to rebuild the entity
 * @param typeId      registry id of the entity type, for example {@code minecraft:zombie}
 * @param name        display name at capture time (player name, custom name or type name)
 * @param skin        skin texture property for players, {@code null} for everything else
 * @param trackedData opaque, version-specific snapshot of the entity's synced data (variants,
 *                    colors, item of an item entity, ...). Only valid for the Minecraft data
 *                    version stored in the replay header; may be empty.
 */
public record EntityInfo(
		int entityId,
		UUID uuid,
		EntityKind kind,
		String typeId,
		String name,
		SkinProperty skin,
		byte[] trackedData
) {
	public EntityInfo {
		trackedData = trackedData == null ? new byte[0] : trackedData;
	}

	public boolean isPlayer() {
		return kind == EntityKind.LOCAL_PLAYER || kind == EntityKind.PLAYER;
	}

	/**
	 * The signed "textures" property of a player's game profile. Storing it lets saved replays show
	 * the correct skin even when the player is offline or the replay is opened on another server.
	 */
	public record SkinProperty(String value, String signature) {
	}
}
