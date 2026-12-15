package com.fernsehheft.replayed.platform.fabric.record;

import com.fernsehheft.replayed.core.data.EntityInfo;
import com.fernsehheft.replayed.core.data.EntityKind;
import com.fernsehheft.replayed.core.data.TickFrame;
import com.fernsehheft.replayed.core.record.ReplayRecorder;
import com.fernsehheft.replayed.platform.fabric.mixin.EntityInvoker;
import com.fernsehheft.replayed.platform.fabric.playback.GhostRegistry;
import com.mojang.authlib.properties.Property;
import io.netty.buffer.Unpooled;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundSetEntityDataPacket;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.IntPredicate;

/**
 * Copies the current client world state into a {@link TickFrame} once per tick.
 *
 * <p>All registry ids are interned through small identity caches, so a warm recorder does not
 * allocate strings: each item, block, pose or dimension is converted to text only the first time
 * it is seen.
 */
public final class FrameCapture {
	/** Equipment slots in the order of {@link TickFrame#EQUIPMENT_SLOTS}. */
	public static final EquipmentSlot[] EQUIPMENT_SLOTS = {
			EquipmentSlot.MAINHAND, EquipmentSlot.OFFHAND, EquipmentSlot.HEAD,
			EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET
	};

	/**
	 * Upper limit of recorded entities per tick, not counting the player and recent attackers.
	 * Protects against mob farms and item piles: beyond this, only the nearest entities are kept.
	 */
	public static final int MAX_ENTITIES_PER_FRAME = 256;

	private final ReplayRecorder recorder;
	/** Reused every tick to collect entities in range without allocating a new list. */
	private final List<Entity> candidates = new ArrayList<>();
	private final Map<Item, Integer> itemIds = new IdentityHashMap<>();
	private final Map<Block, Integer> blockIds = new IdentityHashMap<>();
	private final Map<Fluid, Integer> fluidIds = new IdentityHashMap<>();
	private final Map<ResourceKey<Level>, String> dimensionIds = new IdentityHashMap<>();
	private final int[] poseIds = new int[Pose.values().length];
	private final BlockPos.MutableBlockPos mutablePos = new BlockPos.MutableBlockPos();

	public FrameCapture(ReplayRecorder recorder) {
		this.recorder = recorder;
		Arrays.fill(poseIds, -1);
	}

	/**
	 * Records one tick.
	 *
	 * @param radius       entities closer than this many blocks to the player are recorded
	 * @param recordItems  whether dropped items and experience orbs are recorded
	 * @param ofInterest   entity ids that are always recorded regardless of distance (recent attackers)
	 */
	public void capture(Minecraft client, double radius, boolean recordItems, IntPredicate ofInterest) {
		LocalPlayer player = client.player;
		ClientLevel level = client.level;
		if (player == null || level == null) {
			return;
		}
		TickFrame frame = recorder.beginFrame(level.getGameTime(), dimensionId(level.dimension()));
		if (frame == null) {
			return;
		}
		try {
			captureContext(level, player, frame);
			writeEntity(client, frame, player);
			double radiusSq = radius * radius;
			candidates.clear();
			for (Entity entity : level.entitiesForRendering()) {
				if (entity == player || !ReplayableEntities.isReplayable(entity)
						|| GhostRegistry.isGhost(entity)) {
					continue;
				}
				if (ofInterest.test(entity.getId())) {
					// Whatever hurt the player is always recorded, at any distance and beyond the limit.
					writeEntity(client, frame, entity);
					continue;
				}
				if (!recordItems && ReplayableEntities.kindOf(entity) == EntityKind.OTHER) {
					continue;
				}
				if (entity.distanceToSqr(player) <= radiusSq) {
					candidates.add(entity);
				}
			}
			if (candidates.size() > MAX_ENTITIES_PER_FRAME) {
				// Rare crowded case: keep the nearest ones.
				candidates.sort(Comparator.comparingDouble(entity -> entity.distanceToSqr(player)));
			}
			int limit = Math.min(candidates.size(), MAX_ENTITIES_PER_FRAME);
			for (int i = 0; i < limit; i++) {
				writeEntity(client, frame, candidates.get(i));
			}
			candidates.clear();
		} finally {
			recorder.endFrame();
		}
	}

	/** Stores what the player stands in and what their head is in (lava, fire, water, a wall, ...). */
	private void captureContext(ClientLevel level, LocalPlayer player, TickFrame frame) {
		mutablePos.set(player.getX(), player.getY() + 0.1, player.getZ());
		frame.feetBlock = blockId(level.getBlockState(mutablePos).getBlock());
		mutablePos.set(player.getX(), player.getEyeY(), player.getZ());
		FluidState fluid = level.getFluidState(mutablePos);
		frame.eyeBlock = fluid.isEmpty() ? blockId(level.getBlockState(mutablePos).getBlock()) : fluidId(fluid.getType());
	}

	private void writeEntity(Minecraft client, TickFrame frame, Entity entity) {
		int id = entity.getId();
		if (!recorder.isKnown(id, entity.getUUID())) {
			recorder.register(createInfo(client, entity));
		}
		recorder.markSeen(id);

		int slot = frame.addEntity(id);
		frame.x[slot] = entity.getX();
		frame.y[slot] = entity.getY();
		frame.z[slot] = entity.getZ();
		frame.yaw[slot] = entity.getYRot();
		frame.pitch[slot] = entity.getXRot();
		frame.headYaw[slot] = entity.getYHeadRot();
		frame.pose[slot] = poseId(entity.getPose());

		EntityInvoker flags = (EntityInvoker) entity;
		byte shared = 0;
		for (int bit = 0; bit < 8; bit++) {
			if (flags.replayed$getSharedFlag(bit)) {
				shared |= (byte) (1 << bit);
			}
		}
		// Bit 0 is "on fire"; the client only knows the shared flag, not the remaining fire ticks.
		frame.sharedFlags[slot] = shared;

		if (entity instanceof LivingEntity living) {
			frame.bodyYaw[slot] = living.yBodyRot;
			frame.walkPosition[slot] = living.walkAnimation.position();
			frame.walkSpeed[slot] = living.walkAnimation.speed();
			frame.attackAnim[slot] = living.attackAnim;
			frame.health[slot] = living.getHealth();
			frame.hurtTime[slot] = (byte) Math.min(living.hurtTime, Byte.MAX_VALUE);
			frame.useTicks[slot] = (short) Math.min(living.getTicksUsingItem(), Short.MAX_VALUE);
			int livingFlags = 0;
			if (living.isUsingItem()) {
				livingFlags |= TickFrame.LIVING_USING_ITEM;
				if (living.getUsedItemHand() == InteractionHand.OFF_HAND) {
					livingFlags |= TickFrame.LIVING_OFFHAND;
				}
			}
			if (living.isAutoSpinAttack()) {
				livingFlags |= TickFrame.LIVING_SPIN_ATTACK;
			}
			if (living.swinging) {
				livingFlags |= TickFrame.LIVING_SWINGING;
				if (living.swingingArm == InteractionHand.OFF_HAND) {
					livingFlags |= TickFrame.LIVING_SWING_OFFHAND;
				}
			}
			if (living.onGround()) {
				livingFlags |= TickFrame.LIVING_ON_GROUND;
			}
			frame.livingFlags[slot] = (byte) livingFlags;
			for (int i = 0; i < EQUIPMENT_SLOTS.length; i++) {
				frame.setEquipment(slot, i, itemId(living.getItemBySlot(EQUIPMENT_SLOTS[i]).getItem()));
			}
		} else {
			frame.bodyYaw[slot] = entity.getYRot();
			frame.walkPosition[slot] = 0.0F;
			frame.walkSpeed[slot] = 0.0F;
			frame.attackAnim[slot] = 0.0F;
			frame.health[slot] = 0.0F;
			frame.hurtTime[slot] = 0;
			frame.useTicks[slot] = 0;
			frame.livingFlags[slot] = entity.onGround() ? (byte) TickFrame.LIVING_ON_GROUND : 0;
		}
	}

	private EntityInfo createInfo(Minecraft client, Entity entity) {
		EntityInfo.SkinProperty skin = null;
		if (entity instanceof Player player) {
			skin = skinOf(client, player);
		}
		return new EntityInfo(
				entity.getId(),
				entity.getUUID(),
				ReplayableEntities.kindOf(entity),
				EntityType.getKey(entity.getType()).toString(),
				entity.getName().getString(),
				skin,
				encodeTrackedData(entity)
		);
	}

	/** Reads the signed skin texture from the tab list entry, falling back to the entity's profile. */
	private static EntityInfo.SkinProperty skinOf(Minecraft client, Player player) {
		Property textures = null;
		if (client.getConnection() != null) {
			PlayerInfo info = client.getConnection().getPlayerInfo(player.getUUID());
			if (info != null) {
				textures = first(info.getProfile().properties().get("textures"));
			}
		}
		if (textures == null) {
			textures = first(player.getGameProfile().properties().get("textures"));
		}
		return textures == null ? null : new EntityInfo.SkinProperty(textures.value(), textures.signature());
	}

	private static Property first(Collection<Property> properties) {
		return properties.isEmpty() ? null : properties.iterator().next();
	}

	/**
	 * Serializes all non-default synced data values with the same codec the server uses to send
	 * them. This captures entity variants, colors, sizes, held items of item entities and much more
	 * without knowing about each entity type.
	 */
	private static byte[] encodeTrackedData(Entity entity) {
		try {
			List<SynchedEntityData.DataValue<?>> values = entity.getEntityData().getNonDefaultValues();
			if (values == null || values.isEmpty()) {
				return new byte[0];
			}
			RegistryFriendlyByteBuf buf = new RegistryFriendlyByteBuf(Unpooled.buffer(), entity.level().registryAccess());
			try {
				ClientboundSetEntityDataPacket.STREAM_CODEC.encode(buf, new ClientboundSetEntityDataPacket(entity.getId(), values));
				byte[] bytes = new byte[buf.readableBytes()];
				buf.readBytes(bytes);
				return bytes;
			} finally {
				buf.release();
			}
		} catch (RuntimeException e) {
			// Some modded data serializers may not support encoding on the client; the ghost then
			// simply uses default appearance.
			return new byte[0];
		}
	}

	private String dimensionId(ResourceKey<Level> dimension) {
		return dimensionIds.computeIfAbsent(dimension, key -> key.identifier().toString());
	}

	private int itemId(Item item) {
		Integer cached = itemIds.get(item);
		if (cached == null) {
			cached = recorder.strings().intern(BuiltInRegistries.ITEM.getKey(item).toString());
			itemIds.put(item, cached);
		}
		return cached;
	}

	private int blockId(Block block) {
		Integer cached = blockIds.get(block);
		if (cached == null) {
			cached = recorder.strings().intern(BuiltInRegistries.BLOCK.getKey(block).toString());
			blockIds.put(block, cached);
		}
		return cached;
	}

	private int fluidId(Fluid fluid) {
		Integer cached = fluidIds.get(fluid);
		if (cached == null) {
			cached = recorder.strings().intern(BuiltInRegistries.FLUID.getKey(fluid).toString());
			fluidIds.put(fluid, cached);
		}
		return cached;
	}

	private int poseId(Pose pose) {
		int cached = poseIds[pose.ordinal()];
		if (cached < 0) {
			cached = recorder.strings().intern(pose.name());
			poseIds[pose.ordinal()] = cached;
		}
		return cached;
	}
}
