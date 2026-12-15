package com.fernsehheft.replayed.platform.fabric.playback;

import com.fernsehheft.replayed.platform.fabric.record.ReplayableEntities;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.PlayerSkin;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;

/**
 * Global view of the ghost entities of the replay that is currently playing.
 *
 * <p>Mixins consult this registry, so it must be cheap: every check is a single identity lookup.
 * All access happens on the client thread.
 */
public final class GhostRegistry {
	/**
	 * Ghost entities get network ids far below anything a server hands out, so they can never
	 * collide with real entities.
	 */
	public static final int FIRST_GHOST_ID = -1_000_000;

	private static final Set<Entity> GHOSTS = Collections.newSetFromMap(new IdentityHashMap<>());
	private static final Map<Entity, Supplier<PlayerSkin>> SKINS = new IdentityHashMap<>();
	private static boolean replayActive;
	private static Entity hiddenGhost;
	private static int nextGhostId = FIRST_GHOST_ID;

	private GhostRegistry() {
	}

	public static int nextGhostId() {
		return nextGhostId--;
	}

	public static void register(Entity ghost, Supplier<PlayerSkin> skin) {
		GHOSTS.add(ghost);
		if (skin != null) {
			SKINS.put(ghost, skin);
		}
	}

	public static void unregister(Entity ghost) {
		GHOSTS.remove(ghost);
		SKINS.remove(ghost);
		if (hiddenGhost == ghost) {
			hiddenGhost = null;
		}
	}

	public static boolean isGhost(Entity entity) {
		return !GHOSTS.isEmpty() && GHOSTS.contains(entity);
	}

	/** Marks whether a replay is playing; live replayable entities are hidden while it is. */
	public static void setReplayActive(boolean active) {
		replayActive = active;
		if (!active) {
			GHOSTS.clear();
			SKINS.clear();
			hiddenGhost = null;
			nextGhostId = FIRST_GHOST_ID;
		}
	}

	public static boolean isReplayActive() {
		return replayActive;
	}

	/** Hides one ghost, for example the recorded player while looking through their eyes. */
	public static void setHiddenGhost(Entity ghost) {
		hiddenGhost = ghost;
	}

	/** Whether the renderer should skip this entity right now. */
	public static boolean shouldHide(Entity entity) {
		if (!replayActive) {
			return false;
		}
		if (GHOSTS.contains(entity)) {
			return entity == hiddenGhost;
		}
		return ReplayableEntities.isReplayable(entity);
	}

	/** Skin override for ghost players, or {@code null} for every other player. */
	public static PlayerSkin skinOf(AbstractClientPlayer player) {
		if (SKINS.isEmpty()) {
			return null;
		}
		Supplier<PlayerSkin> skin = SKINS.get(player);
		return skin == null ? null : skin.get();
	}
}
