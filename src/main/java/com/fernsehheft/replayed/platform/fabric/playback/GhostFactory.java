package com.fernsehheft.replayed.platform.fabric.playback;

import com.fernsehheft.replayed.core.data.EntityInfo;
import com.google.common.collect.ImmutableMultimap;
import com.mojang.authlib.GameProfile;
import com.mojang.authlib.properties.Property;
import com.mojang.authlib.properties.PropertyMap;
import io.netty.buffer.Unpooled;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.RemotePlayer;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.PlayerSkin;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

/**
 * Creates client-only ghost entities for recorded entities.
 *
 * <p>Ghosts are ordinary entity instances that only ever exist in the client level: the server
 * never hears about them. They get a random UUID and a negative network id so they can not clash
 * with real entities, and their vanilla tick is disabled (see the ClientLevel mixin).
 */
final class GhostFactory {
	private static final Logger LOGGER = LoggerFactory.getLogger("Replayed");
	private static final Set<String> REPORTED_TYPES = ConcurrentHashMap.newKeySet();

	private GhostFactory() {
	}

	/**
	 * @param applyTrackedData whether the version-specific synced data snapshot may be applied
	 * @return the ghost, or {@code null} if the entity type can not be created on the client
	 */
	static Entity create(Minecraft client, ClientLevel level, EntityInfo info, boolean applyTrackedData) {
		Entity entity;
		Supplier<PlayerSkin> skin = null;
		try {
			if (info.isPlayer()) {
				entity = new RemotePlayer(level, new GameProfile(UUID.randomUUID(), info.name()));
				skin = skinLookup(client, info);
			} else {
				EntityType<?> type = EntityType.byString(info.typeId()).orElse(null);
				entity = type == null ? null : type.create(level, EntitySpawnReason.LOAD);
				if (entity == null) {
					return null;
				}
				entity.setUUID(UUID.randomUUID());
			}
		} catch (RuntimeException e) {
			// Usually another mod that does not expect client-only entities. Logged once per type, with
			// the stack trace, so the cause can be found in latest.log.
			if (REPORTED_TYPES.add(info.typeId())) {
				LOGGER.warn("Could not show {} ({}) in the replay", info.name(), info.typeId(), e);
			}
			return null;
		}
		entity.setId(GhostRegistry.nextGhostId());
		entity.setSilent(true);
		entity.setNoGravity(true);
		if (applyTrackedData) {
			applyTrackedData(entity, info.trackedData(), level);
		}
		GhostRegistry.register(entity, skin);
		return entity;
	}

	/**
	 * Skin of a recorded player: taken from the tab list while the player is still online, otherwise
	 * loaded from the recorded texture property, otherwise the default skin for their UUID.
	 */
	private static Supplier<PlayerSkin> skinLookup(Minecraft client, EntityInfo info) {
		if (client.getConnection() != null) {
			PlayerInfo live = client.getConnection().getPlayerInfo(info.uuid());
			if (live != null) {
				return live::getSkin;
			}
		}
		if (info.skin() != null) {
			Property textures = new Property("textures", info.skin().value(), info.skin().signature());
			GameProfile profile = new GameProfile(info.uuid(), info.name(),
					new PropertyMap(ImmutableMultimap.of("textures", textures)));
			return client.getSkinManager().createLookup(profile, false);
		}
		PlayerSkin fallback = DefaultPlayerSkin.get(info.uuid());
		return () -> fallback;
	}

	private static void applyTrackedData(Entity entity, byte[] data, ClientLevel level) {
		if (data.length == 0) {
			return;
		}
		RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.wrappedBuffer(data), level.registryAccess());
		try {
			ClientboundSetEntityDataPacket packet = ClientboundSetEntityDataPacket.STREAM_CODEC.decode(buf);
			entity.getEntityData().assignValues(packet.packedItems());
		} catch (RuntimeException e) {
			// Data from another game or mod version: the ghost keeps its default appearance.
			LOGGER.debug("Could not apply recorded entity data to {}", entity.getType(), e);
		} finally {
			buf.release();
		}
	}
}
