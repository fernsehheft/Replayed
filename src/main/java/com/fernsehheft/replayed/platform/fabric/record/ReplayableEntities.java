package com.fernsehheft.replayed.platform.fabric.record;

import com.fernsehheft.replayed.core.data.EntityKind;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;

/**
 * Decides which entities take part in a replay.
 *
 * <p>Only entities that move or matter for a death are recorded: living entities, projectiles,
 * dropped items, experience orbs and primed TNT. Their full appearance can be rebuilt from synced
 * entity data. Static decorations (paintings, item frames, boats, ...) are left alone and stay
 * visible as part of the live world.
 */
public final class ReplayableEntities {
	private ReplayableEntities() {
	}

	public static boolean isReplayable(Entity entity) {
		return entity instanceof LivingEntity
				|| entity instanceof Projectile
				|| entity instanceof ItemEntity
				|| entity instanceof ExperienceOrb
				|| entity instanceof PrimedTnt;
	}

	public static EntityKind kindOf(Entity entity) {
		if (entity instanceof LocalPlayer) {
			return EntityKind.LOCAL_PLAYER;
		}
		if (entity instanceof Player) {
			return EntityKind.PLAYER;
		}
		if (entity instanceof LivingEntity) {
			return EntityKind.LIVING;
		}
		if (entity instanceof Projectile) {
			return EntityKind.PROJECTILE;
		}
		return EntityKind.OTHER;
	}
}
