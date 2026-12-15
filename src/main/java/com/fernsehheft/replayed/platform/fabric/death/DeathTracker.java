package com.fernsehheft.replayed.platform.fabric.death;

import com.fernsehheft.replayed.core.death.DeathCause;
import com.fernsehheft.replayed.core.death.DeathInfo;
import com.fernsehheft.replayed.core.record.ReplayRecorder;
import com.fernsehheft.replayed.core.replay.ReplayFormat;
import com.fernsehheft.replayed.core.replay.ReplayMetadata;
import com.fernsehheft.replayed.platform.fabric.mixin.DeathScreenAccessor;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.SharedConstants;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundDamageEventPacket;
import net.minecraft.network.protocol.game.ClientboundPlayerCombatKillPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

import java.util.HashMap;
import java.util.Map;

/**
 * Detects deaths of the local player and collects their cause.
 *
 * <p>Primary trigger is the death packet the server sends for every player death, independent of
 * the cause. As a safety net, a player that has been at zero health for a few ticks without such a
 * packet (for example due to a server plugin) also counts as dead.
 *
 * <p>The cause comes from the last damage event that targeted the local player: it carries the
 * damage type and the responsible entities, so lava, falling, the void and attacks by mobs or
 * players are all told apart.
 */
public final class DeathTracker {
	/** A damage event older than this is not considered the cause of a death. */
	private static final int DAMAGE_RELEVANCE_TICKS = 20 * 10;
	/** How long an attacker stays "of interest" and is recorded even outside the normal radius. */
	private static final int ATTACKER_INTEREST_TICKS = 20 * 30;
	/** Ticks at zero health without a death packet before the fallback trigger fires. */
	private static final int FALLBACK_DELAY_TICKS = 5;

	private final ReplayRecorder recorder;

	private String lastDamageType;
	private int lastCauseId = -1;
	private int lastDirectId = -1;
	private long lastDamageTime = Long.MIN_VALUE;
	private final Map<Integer, Long> attackers = new HashMap<>();
	private int ticksDeadWithoutPacket;
	/** The player entity that died. Respawning always creates a new player entity. */
	private LocalPlayer deadPlayer;

	/** Receives every detected death of the local player, on the client thread. */
	@FunctionalInterface
	public interface DeathListener {
		/** Called right before the death is handed to the recorder, while the world is still as it was. */
		void onDeath(DeathInfo death, int localPlayerId);
	}

	private final DeathListener onDeath;

	public DeathTracker(ReplayRecorder recorder, DeathListener onDeath) {
		this.recorder = recorder;
		this.onDeath = onDeath;
	}

	/** Called for every damage event packet. */
	public void onDamageEvent(ClientboundDamageEventPacket packet) {
		Minecraft client = Minecraft.getInstance();
		if (client.player == null || client.level == null || packet.entityId() != client.player.getId()) {
			return;
		}
		lastDamageType = packet.sourceType().unwrapKey().map(key -> key.identifier().toString()).orElse(null);
		lastCauseId = packet.sourceCauseId();
		lastDirectId = packet.sourceDirectId();
		lastDamageTime = client.level.getGameTime();
		long now = client.level.getGameTime();
		if (lastCauseId >= 0) {
			attackers.put(lastCauseId, now);
		}
		if (lastDirectId >= 0) {
			attackers.put(lastDirectId, now);
		}
	}

	/** Called for every death packet. */
	public void onCombatKill(ClientboundPlayerCombatKillPacket packet) {
		Minecraft client = Minecraft.getInstance();
		if (client.player != null && packet.playerId() == client.player.getId()) {
			triggerDeath(client, packet.message());
		}
	}

	/**
	 * Per-tick bookkeeping: fallback death detection, respawn detection and expiry of old attackers.
	 */
	public void tick(Minecraft client) {
		LocalPlayer player = client.player;
		ClientLevel level = client.level;
		if (player == null || level == null) {
			return;
		}
		long now = level.getGameTime();
		attackers.values().removeIf(time -> now - time > ATTACKER_INTEREST_TICKS || time > now);

		boolean dead = player.isDeadOrDying();
		if (dead && recorder.state() == ReplayRecorder.State.RECORDING) {
			if (++ticksDeadWithoutPacket >= FALLBACK_DELAY_TICKS) {
				Component message = client.screen instanceof DeathScreen deathScreen
						? ((DeathScreenAccessor) deathScreen).replayed$getCauseOfDeath()
						: null;
				triggerDeath(client, message);
			}
		} else {
			ticksDeadWithoutPacket = 0;
		}

		// Health may still be above zero for a moment after the death packet, so the only reliable
		// respawn signal is the new player entity the client creates when respawning.
		if (deadPlayer != null && player != deadPlayer) {
			deadPlayer = null;
			recorder.onRespawn();
			clearDamage();
		}
	}

	/** Whether the entity recently damaged the local player and should be recorded at any distance. */
	public boolean isOfInterest(int entityId) {
		return !attackers.isEmpty() && attackers.containsKey(entityId);
	}

	/** Forgets everything, for example when leaving a world. */
	public void reset() {
		clearDamage();
		attackers.clear();
		ticksDeadWithoutPacket = 0;
		deadPlayer = null;
	}

	private void clearDamage() {
		lastDamageType = null;
		lastCauseId = -1;
		lastDirectId = -1;
		lastDamageTime = Long.MIN_VALUE;
	}

	private void triggerDeath(Minecraft client, Component message) {
		LocalPlayer player = client.player;
		ClientLevel level = client.level;
		if (player == null || level == null || recorder.state() != ReplayRecorder.State.RECORDING) {
			return;
		}
		long now = level.getGameTime();
		boolean recent = lastDamageTime != Long.MIN_VALUE && now - lastDamageTime <= DAMAGE_RELEVANCE_TICKS;
		String damageType = recent ? lastDamageType : null;
		int causeId = recent ? lastCauseId : -1;
		int directId = recent ? lastDirectId : -1;

		// The responsible entity is the attacker (or projectile owner); a projectile without owner counts too.
		int killerId = causeId >= 0 ? causeId : directId;
		Entity killer = killerId >= 0 ? level.getEntity(killerId) : null;
		if (killer == player) {
			// Hurting yourself (own TNT, own arrow) is not a killer worth following.
			killer = null;
			killerId = -1;
		}
		boolean killerIsPlayer = killer instanceof Player;
		DeathCause cause = DeathCause.classify(damageType, killerIsPlayer, killerId >= 0);

		String text = message != null ? message.getString() : "";
		if (text.isBlank()) {
			text = player.getName().getString() + " died";
		}

		DeathInfo death = new DeathInfo(
				text,
				damageType,
				cause,
				killerId,
				directId == killerId ? -1 : directId,
				killer != null ? BuiltInRegistries.ENTITY_TYPE.getKey(killer.getType()).toString() : null,
				killer != null ? killer.getName().getString() : null,
				player.getX(),
				player.getY(),
				player.getZ(),
				level.dimension().identifier().toString(),
				System.currentTimeMillis()
		);
		deadPlayer = player;
		onDeath.onDeath(death, player.getId());
		recorder.onDeath(death, createMetadata(client), player.getId());
	}

	private static ReplayMetadata createMetadata(Minecraft client) {
		String modVersion = FabricLoader.getInstance().getModContainer("replayed")
				.map(container -> container.getMetadata().getVersion().getFriendlyString())
				.orElse("unknown");
		LocalPlayer player = client.player;
		return new ReplayMetadata(
				ReplayFormat.CURRENT_VERSION,
				modVersion,
				SharedConstants.getCurrentVersion().name(),
				SharedConstants.getCurrentVersion().dataVersion().version(),
				worldName(client),
				player.getName().getString(),
				player.getUUID(),
				System.currentTimeMillis()
		);
	}

	/** Singleplayer world name, multiplayer server name, or "unknown". */
	public static String worldName(Minecraft client) {
		MinecraftServer server = client.getSingleplayerServer();
		if (server != null) {
			return server.getWorldData().getLevelName();
		}
		if (client.getCurrentServer() != null) {
			return client.getCurrentServer().name;
		}
		return "unknown";
	}
}
