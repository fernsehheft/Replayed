package com.fernsehheft.replayed.core.death;

/**
 * Everything known about the moment the local player died.
 *
 * @param message        vanilla death message as plain text, for example "Steve was slain by Zombie"
 * @param damageTypeId   registry id of the final damage type, or {@code null} if no damage event was seen
 * @param cause          coarse category derived from {@link #damageTypeId}
 * @param killerEntityId network id of the responsible entity (attacker or projectile owner), -1 if none
 * @param directEntityId network id of the entity that dealt the damage directly (for example the arrow), -1 if none
 * @param killerTypeId   entity type id of the killer, {@code null} if there is no killer
 * @param killerName     display name of the killer, {@code null} if there is no killer
 * @param x              death position
 * @param y              death position
 * @param z              death position
 * @param dimension      dimension id the player died in
 * @param timestamp      wall clock time of the death in epoch milliseconds
 */
public record DeathInfo(
		String message,
		String damageTypeId,
		DeathCause cause,
		int killerEntityId,
		int directEntityId,
		String killerTypeId,
		String killerName,
		double x,
		double y,
		double z,
		String dimension,
		long timestamp
) {
	public boolean hasKiller() {
		return killerEntityId >= 0;
	}

	/** Entity the killer camera should follow: the attacker if known, otherwise the projectile. */
	public int killCamTarget() {
		return killerEntityId >= 0 ? killerEntityId : directEntityId;
	}
}
