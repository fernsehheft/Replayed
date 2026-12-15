package com.fernsehheft.replayed.core.data;

/** Broad entity categories that decide how an entity is rebuilt during playback. */
public enum EntityKind {
	/** The local player whose death is being replayed. */
	LOCAL_PLAYER,
	/** Any other player; rebuilt as a client-side player clone with the recorded skin. */
	PLAYER,
	/** Mobs, armor stands and other living entities. */
	LIVING,
	/** Projectiles: arrows, tridents, fireballs, potions, ... */
	PROJECTILE,
	/** Dropped items, experience orbs and other non-living entities. */
	OTHER;

	private static final EntityKind[] VALUES = values();

	public static EntityKind byOrdinal(int ordinal) {
		return ordinal >= 0 && ordinal < VALUES.length ? VALUES[ordinal] : OTHER;
	}
}
