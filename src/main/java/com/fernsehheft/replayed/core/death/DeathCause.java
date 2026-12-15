package com.fernsehheft.replayed.core.death;

import java.util.Locale;

/**
 * Coarse death categories derived from the vanilla damage type id.
 *
 * <p>Used for file names, UI icons and camera decisions. The exact damage type id and the vanilla
 * death message are always kept as well, so nothing is lost by this simplification.
 */
public enum DeathCause {
	PLAYER("player"),
	MOB("mob"),
	PROJECTILE("projectile"),
	EXPLOSION("explosion"),
	LAVA("lava"),
	FIRE("fire"),
	DROWNING("drowning"),
	FALL("fall"),
	VOID("void"),
	STARVATION("starvation"),
	SUFFOCATION("suffocation"),
	FREEZING("freezing"),
	MAGIC("magic"),
	LIGHTNING("lightning"),
	CONTACT("contact"),
	KILL_COMMAND("kill"),
	OTHER("other");

	private final String shortName;

	DeathCause(String shortName) {
		this.shortName = shortName;
	}

	/** Short lowercase name, safe for file names. */
	public String shortName() {
		return shortName;
	}

	/**
	 * Classifies a death from the damage type id (for example {@code minecraft:lava}) and whether
	 * the attacker was a player or another entity.
	 *
	 * @param damageTypeId   registry id of the damage type, may be {@code null} if unknown
	 * @param killerIsPlayer whether the entity responsible for the damage is a player
	 * @param hasKiller      whether any entity is responsible for the damage
	 */
	public static DeathCause classify(String damageTypeId, boolean killerIsPlayer, boolean hasKiller) {
		String path = damageTypeId == null ? "" : damageTypeId.toLowerCase(Locale.ROOT);
		int colon = path.indexOf(':');
		if (colon >= 0) {
			path = path.substring(colon + 1);
		}
		switch (path) {
			case "lava":
				return LAVA;
			case "in_fire", "on_fire", "campfire", "hot_floor", "unattributed_fireball":
				return FIRE;
			case "fireball":
				return killerIsPlayer ? PLAYER : hasKiller ? PROJECTILE : FIRE;
			case "drown":
				return DROWNING;
			case "fall", "fly_into_wall", "stalagmite", "ender_pearl":
				return FALL;
			case "out_of_world", "outside_border":
				return VOID;
			case "starve":
				return STARVATION;
			case "in_wall", "cramming":
				return SUFFOCATION;
			case "freeze":
				return FREEZING;
			case "magic", "indirect_magic", "wither", "dragon_breath", "sonic_boom":
				return hasKiller ? (killerIsPlayer ? PLAYER : MOB) : MAGIC;
			case "lightning_bolt":
				return LIGHTNING;
			case "cactus", "sweet_berry_bush", "falling_block", "falling_anvil", "falling_stalactite":
				return CONTACT;
			case "generic_kill":
				return KILL_COMMAND;
			case "explosion", "player_explosion", "bad_respawn_point", "firework":
				return killerIsPlayer ? PLAYER : EXPLOSION;
			case "arrow", "trident", "thrown", "mob_projectile", "spit", "wind_charge":
				return killerIsPlayer ? PLAYER : PROJECTILE;
			case "player_attack", "mace_smash":
				return PLAYER;
			case "mob_attack", "mob_attack_no_aggro", "sting", "thorns":
				return killerIsPlayer ? PLAYER : MOB;
			default:
				if (killerIsPlayer) {
					return PLAYER;
				}
				return hasKiller ? MOB : OTHER;
		}
	}

	public static DeathCause byName(String name) {
		for (DeathCause cause : values()) {
			if (cause.name().equalsIgnoreCase(name) || cause.shortName.equalsIgnoreCase(name)) {
				return cause;
			}
		}
		return OTHER;
	}
}
