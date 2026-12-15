package com.fernsehheft.replayed.platform.fabric.playback;

import com.fernsehheft.replayed.core.camera.CameraMode;
import com.fernsehheft.replayed.core.camera.CameraPose;
import com.fernsehheft.replayed.core.camera.ChaseCamera;
import com.fernsehheft.replayed.core.camera.KillerCamera;
import com.fernsehheft.replayed.core.camera.OrbitCamera;
import com.fernsehheft.replayed.core.data.EntityInfo;
import com.fernsehheft.replayed.core.data.StringPool;
import com.fernsehheft.replayed.core.data.TickFrame;
import com.fernsehheft.replayed.core.playback.EntitySample;
import com.fernsehheft.replayed.core.playback.PlaybackTimeline;
import com.fernsehheft.replayed.core.playback.ReplaySampler;
import com.fernsehheft.replayed.core.replay.Replay;
import com.fernsehheft.replayed.core.util.ReplayMath;
import com.fernsehheft.replayed.platform.fabric.mixin.EntityInvoker;
import com.fernsehheft.replayed.platform.fabric.mixin.LivingEntityAccessor;
import com.fernsehheft.replayed.platform.fabric.mixin.WalkAnimationStateAccessor;
import com.fernsehheft.replayed.platform.fabric.record.FrameCapture;
import net.minecraft.SharedConstants;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Arrays;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Plays one {@link Replay} inside the current client level.
 *
 * <p>Every recorded entity is represented by a client-only ghost entity that is added to the level
 * while it exists in the recording, so vanilla renders it with its normal model, skin, armor and
 * animations. Live entities of the same categories are hidden meanwhile (see {@link GhostRegistry}).
 * The view comes from a detached camera entity that is never added to the level.
 *
 * <p>Ghosts are updated once per client tick, after the world tick. Their previous position and
 * rotation are kept in the vanilla "old" fields, so the renderer interpolates smoothly between
 * ticks at any playback speed.
 */
public final class ReplaySession {
	private static final Logger LOGGER = LoggerFactory.getLogger("Replayed");

	private final Minecraft client;
	private final ClientLevel level;
	private final Replay replay;
	private final PlaybackTimeline timeline;
	private final boolean trackedDataUsable;

	private final Map<Integer, Ghost> ghosts = new HashMap<>();
	private final Set<Integer> failedGhosts = new HashSet<>();
	private final Map<Integer, Item> itemCache = new HashMap<>();
	private final Map<Integer, Pose> poseCache = new HashMap<>();
	private final EntitySample sample = new EntitySample();

	private final Entity camera;
	private final CameraPose cameraPose = new CameraPose();
	private final ChaseCamera chaseCamera = new ChaseCamera();
	private final KillerCamera killerCamera = new KillerCamera();
	private final OrbitCamera orbitCamera = new OrbitCamera();
	private CameraMode cameraMode;
	private CameraMode effectiveCameraMode;

	private final CameraType previousCameraType;
	private final boolean previousHideGui;
	private boolean running;
	private boolean warnedMissingPlayer;
	/** Set by {@link #scrubTo}; the following tick must not overwrite the interpolation start. */
	private boolean scrubbed;

	private ReplaySession(Minecraft client, ClientLevel level, Replay replay, CameraMode cameraMode) {
		this.client = client;
		this.level = level;
		this.replay = replay;
		this.timeline = new PlaybackTimeline(replay.frameCount());
		this.cameraMode = cameraMode;
		this.effectiveCameraMode = cameraMode;
		this.trackedDataUsable = replay.metadata().dataVersion() == SharedConstants.getCurrentVersion().dataVersion().version();
		this.camera = EntityType.MARKER.create(level, EntitySpawnReason.LOAD);
		this.previousCameraType = client.options.getCameraType();
		this.previousHideGui = client.options.hideGui;
	}

	/**
	 * Starts playing a replay in the current level.
	 *
	 * @param anyDimension also play when the player is in a different dimension than the recording
	 * @return the running session, or {@code null} if the replay can not be shown here (no world, or
	 * a different dimension while {@code anyDimension} is false)
	 */
	public static ReplaySession start(Minecraft client, Replay replay, CameraMode cameraMode, boolean anyDimension) {
		if (check(client, replay, anyDimension) != Problem.NONE) {
			return null;
		}
		ClientLevel level = client.level;
		ReplaySession session = new ReplaySession(client, level, replay, cameraMode);
		if (session.camera == null) {
			return null;
		}
		session.begin();
		return session;
	}

	/** Why a replay can not be shown in the current world. */
	public enum Problem {
		NONE,
		/** Not in a world. */
		NO_WORLD,
		/** A fresh death must be shown in the dimension it happened in. */
		OTHER_DIMENSION,
		/**
		 * The place of the death is not loaded on this client, for example because the server
		 * teleported the player away right after dying. A replay there would show only empty sky.
		 */
		NOT_LOADED
	}

	/**
	 * Checks whether a replay can be shown in the current world.
	 *
	 * @param anyDimension saved replays may be watched in any dimension
	 */
	public static Problem check(Minecraft client, Replay replay, boolean anyDimension) {
		ClientLevel level = client.level;
		if (level == null || client.player == null) {
			return Problem.NO_WORLD;
		}
		if (!anyDimension && !level.dimension().identifier().toString().equals(replay.death().dimension())) {
			return Problem.OTHER_DIMENSION;
		}
		if (!isSceneLoaded(level, replay)) {
			return Problem.NOT_LOADED;
		}
		return Problem.NONE;
	}

	/** Whether the chunk the player died in is loaded on this client. */
	public static boolean isSceneLoaded(ClientLevel level, Replay replay) {
		return level.hasChunkAt(BlockPos.containing(replay.death().x(), replay.death().y(), replay.death().z()));
	}

	/** Whether the scene is still loaded; servers may move the player away while the replay plays. */
	public boolean isSceneLoaded() {
		return client.level == level && isSceneLoaded(level, replay);
	}

	private void begin() {
		running = true;
		GhostRegistry.setReplayActive(true);
		client.options.setCameraType(CameraType.FIRST_PERSON);
		client.options.hideGui = true;
		// Start at the place of death: a camera left at 0 0 0 would look at solid stone.
		camera.snapTo(replay.death().x(), replay.death().y() + 1.62, replay.death().z(), 0.0F, 20.0F);
		applyFrame(true, false);
		client.setCameraEntity(camera);
		LOGGER.info("Replay started: {} frames, {} recorded entities, {} shown, recorded player shown: {}, camera {} at {}",
				replay.frameCount(), replay.entities().size(), ghosts.size(), ghosts.containsKey(replay.localPlayerId()),
				effectiveCameraMode, camera.position());
	}

	/** Advances playback by one client tick. */
	public void tick() {
		if (!running) {
			return;
		}
		if (!isValid()) {
			stop();
			return;
		}
		if (scrubbed) {
			// Someone else positioned the replay this tick (animated scrubbing).
			scrubbed = false;
			return;
		}
		double before = timeline.position();
		timeline.tick();
		applyFrame(false, timeline.position() != before);
	}

	/** Jumps to a frame position; ghosts and camera move there without interpolation. */
	public void seek(double framePosition) {
		timeline.seek(framePosition);
		resetAnimationState();
		applyFrame(true, false);
	}

	/**
	 * Moves to a frame position with interpolation from the current state, for animated scrubbing
	 * (for example the rewind intro).
	 */
	public void scrubTo(double framePosition) {
		timeline.seek(framePosition);
		applyFrame(false, false);
		scrubbed = true;
	}

	public void restart() {
		timeline.restart();
		resetAnimationState();
		applyFrame(true, false);
	}

	/** Removes all ghosts and gives the view back to the player. Safe to call more than once. */
	public void stop() {
		if (!running) {
			return;
		}
		running = false;
		if (client.level == level) {
			for (Ghost ghost : ghosts.values()) {
				level.removeEntity(ghost.entity.getId(), Entity.RemovalReason.DISCARDED);
			}
		}
		ghosts.clear();
		GhostRegistry.setReplayActive(false);
		client.options.setCameraType(previousCameraType);
		client.options.hideGui = previousHideGui;
		if (client.player != null) {
			client.setCameraEntity(client.player);
		}
	}

	public boolean isRunning() {
		return running;
	}

	/** The session can only continue while the world it was started in is still loaded. */
	public boolean isValid() {
		return client.level == level && client.player != null;
	}

	public Replay replay() {
		return replay;
	}

	public PlaybackTimeline timeline() {
		return timeline;
	}

	public CameraMode cameraMode() {
		return cameraMode;
	}

	/**
	 * The camera that is actually used right now. Differs from {@link #cameraMode()} when the killer
	 * camera has nobody to follow (no killer, or the killer is not in the recording at this moment).
	 */
	public CameraMode effectiveCameraMode() {
		return effectiveCameraMode;
	}

	public void setCameraMode(CameraMode cameraMode) {
		this.cameraMode = cameraMode;
		resetCameras();
		updateCamera(true);
	}

	private void resetCameras() {
		chaseCamera.reset();
		killerCamera.reset();
	}

	private void resetAnimationState() {
		resetCameras();
		for (Ghost ghost : ghosts.values()) {
			ghost.deathTime = 0;
		}
	}

	// ------------------------------------------------------------------------------------------
	// Ghosts

	private void applyFrame(boolean snap, boolean advanced) {
		double position = timeline.position();
		for (EntityInfo info : replay.entities().values()) {
			int id = info.entityId();
			Ghost ghost = ghosts.get(id);
			if (!ReplaySampler.sample(replay, id, position, sample)) {
				if (ghost != null) {
					level.removeEntity(ghost.entity.getId(), Entity.RemovalReason.DISCARDED);
					GhostRegistry.unregister(ghost.entity);
					ghosts.remove(id);
				}
				continue;
			}
			boolean created = false;
			if (ghost == null) {
				if (failedGhosts.contains(id)) {
					continue;
				}
				Entity entity = GhostFactory.create(client, level, info, trackedDataUsable);
				if (entity == null) {
					failedGhosts.add(id);
					continue;
				}
				ghost = new Ghost(entity);
				ghosts.put(id, ghost);
				created = true;
			}
			applySample(ghost, snap || created, advanced);
			if (created && !addToLevel(id, info, ghost)) {
				continue;
			}
		}
		updateCamera(snap);
	}

	/**
	 * Adds a new ghost to the level. Other mods may react to new entities and fail on a client-only
	 * one; then only this entity is left out instead of the whole replay.
	 */
	private boolean addToLevel(int id, EntityInfo info, Ghost ghost) {
		try {
			level.addEntity(ghost.entity);
			return true;
		} catch (RuntimeException e) {
			LOGGER.warn("Could not show {} ({}) in the replay", info.name(), info.typeId(), e);
			GhostRegistry.unregister(ghost.entity);
			ghosts.remove(id);
			failedGhosts.add(id);
			return false;
		}
	}

	private void applySample(Ghost ghost, boolean snap, boolean advanced) {
		Entity entity = ghost.entity;
		LivingEntity living = entity instanceof LivingEntity l ? l : null;

		// Remember the previous state as interpolation start (vanilla does this in its own tick,
		// which is disabled for ghosts).
		entity.setOldPosAndRot();
		if (living != null) {
			living.yBodyRotO = living.yBodyRot;
			living.yHeadRotO = living.yHeadRot;
			living.oAttackAnim = living.attackAnim;
		}

		entity.setPos(sample.x, sample.y, sample.z);
		entity.setYRot(continuous(entity.yRotO, sample.yaw));
		entity.setXRot(sample.pitch);
		entity.setYHeadRot(sample.headYaw);
		entity.setPose(pose(sample.pose));

		EntityInvoker flags = (EntityInvoker) entity;
		for (int bit = 0; bit < 8; bit++) {
			flags.replayed$setSharedFlag(bit, sample.hasSharedFlag(bit));
		}

		if (living != null) {
			applyLiving(ghost, living, snap, advanced);
		}

		if (snap) {
			entity.setOldPosAndRot();
			if (living != null) {
				living.yBodyRotO = living.yBodyRot;
				living.yHeadRotO = living.yHeadRot;
				living.oAttackAnim = living.attackAnim;
			}
		}
		if (advanced) {
			entity.tickCount++;
		}
	}

	private void applyLiving(Ghost ghost, LivingEntity living, boolean snap, boolean advanced) {
		living.yBodyRot = continuous(living.yBodyRotO, sample.bodyYaw);
		living.yHeadRot = continuous(living.yHeadRotO, sample.headYaw);
		living.attackAnim = sample.attackAnim;
		living.swinging = sample.hasLivingFlag(TickFrame.LIVING_SWINGING);
		living.swingingArm = sample.hasLivingFlag(TickFrame.LIVING_SWING_OFFHAND) ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND;

		WalkAnimationStateAccessor walk = (WalkAnimationStateAccessor) living.walkAnimation;
		walk.replayed$setSpeedOld(snap ? sample.walkSpeed : ghost.walkSpeed);
		walk.replayed$setSpeed(sample.walkSpeed);
		walk.replayed$setPosition(sample.walkPosition);
		ghost.walkSpeed = sample.walkSpeed;

		living.setHealth(Math.max(0.0F, sample.health));
		living.hurtTime = sample.hurtTime;
		living.hurtDuration = 10;
		// The death animation (falling over) is driven by deathTime, which vanilla only advances in
		// the tick we disabled.
		if (sample.health <= 0.0F) {
			if (advanced) {
				ghost.deathTime = Math.min(20, ghost.deathTime + 1);
			}
		} else {
			ghost.deathTime = 0;
		}
		living.deathTime = ghost.deathTime;

		for (int i = 0; i < FrameCapture.EQUIPMENT_SLOTS.length; i++) {
			int itemId = sample.equipment[i];
			if (ghost.equipment[i] != itemId) {
				ghost.equipment[i] = itemId;
				living.setItemSlot(FrameCapture.EQUIPMENT_SLOTS[i], stack(itemId));
			}
		}

		LivingEntityAccessor use = (LivingEntityAccessor) living;
		boolean using = sample.hasLivingFlag(TickFrame.LIVING_USING_ITEM);
		boolean offhand = sample.hasLivingFlag(TickFrame.LIVING_OFFHAND);
		use.replayed$setLivingEntityFlag(1, using);
		use.replayed$setLivingEntityFlag(2, offhand);
		use.replayed$setLivingEntityFlag(4, sample.hasLivingFlag(TickFrame.LIVING_SPIN_ATTACK));
		if (using) {
			ItemStack stack = living.getItemInHand(offhand ? InteractionHand.OFF_HAND : InteractionHand.MAIN_HAND);
			use.replayed$setUseItem(stack);
			use.replayed$setUseItemRemaining(Math.max(0, stack.getUseDuration(living) - sample.useTicks));
		} else {
			use.replayed$setUseItem(ItemStack.EMPTY);
			use.replayed$setUseItemRemaining(0);
		}
	}

	private ItemStack stack(int itemId) {
		if (itemId == StringPool.EMPTY) {
			return ItemStack.EMPTY;
		}
		Item item = itemCache.computeIfAbsent(itemId, id -> {
			Identifier key = Identifier.tryParse(replay.strings().get(id));
			return key == null ? Items.AIR : BuiltInRegistries.ITEM.getValue(key);
		});
		return item == Items.AIR ? ItemStack.EMPTY : new ItemStack(item);
	}

	private Pose pose(int poseId) {
		return poseCache.computeIfAbsent(poseId, id -> {
			try {
				return Pose.valueOf(replay.strings().get(id));
			} catch (IllegalArgumentException e) {
				return Pose.STANDING;
			}
		});
	}

	/**
	 * Returns {@code target} shifted by whole turns so it is closest to {@code previous}. Vanilla
	 * interpolates angles linearly, so a jump from 179 to -179 degrees would otherwise spin the
	 * model once around.
	 */
	private static float continuous(float previous, float target) {
		return previous + ReplayMath.wrapDegrees(target - previous);
	}

	// ------------------------------------------------------------------------------------------
	// Camera

	private void updateCamera(boolean snap) {
		Ghost target = ghosts.get(replay.localPlayerId());
		Entity subject = target == null ? null : target.entity;
		double eyeX = subject == null ? replay.death().x() : subject.getX();
		double eyeY = subject == null ? replay.death().y() + 1.62 : subject.getY() + subject.getEyeHeight();
		double eyeZ = subject == null ? replay.death().z() : subject.getZ();

		Ghost killer = ghosts.get(replay.death().killCamTarget());
		CameraMode mode = cameraMode == CameraMode.KILLER && killer == null ? CameraMode.CHASE : cameraMode;
		if (subject == null && mode != CameraMode.KILLER) {
			// The recorded player can not be shown right now (for example because another mod
			// prevents the copy from being created). Circle the place of death instead, so the world
			// and everything else in the replay stay visible.
			if (!warnedMissingPlayer) {
				warnedMissingPlayer = true;
				LOGGER.warn("Replay: the recorded player could not be shown; using the orbit camera instead");
			}
			mode = CameraMode.ORBIT;
		}
		if (mode != effectiveCameraMode) {
			// Switching between cameras (also by fallback) must not glide across the scene.
			resetCameras();
			snap = true;
			effectiveCameraMode = mode;
		}

		// Looking through the recorded player's eyes: their own head would block the view.
		GhostRegistry.setHiddenGhost(mode == CameraMode.FIRST_PERSON ? subject : null);

		switch (mode) {
			case FIRST_PERSON -> cameraPose.set(eyeX, eyeY, eyeZ, subject.getYHeadRot(), subject.getXRot());
			case KILLER -> {
				Entity attacker = killer.entity;
				killerCamera.update(attacker.getX(), attacker.getY() + attacker.getEyeHeight(), attacker.getZ(),
						eyeX, eyeY, eyeZ, cameraPose);
				clipToWorld(attacker.getX(), attacker.getY() + attacker.getEyeHeight(), attacker.getZ(), cameraPose);
			}
			case ORBIT -> {
				double centerX = replay.death().x();
				double centerY = replay.death().y();
				double centerZ = replay.death().z();
				orbitCamera.update(centerX, centerY, centerZ, timeline.position(), cameraPose);
				clipToWorld(centerX, centerY + 1.0, centerZ, cameraPose);
			}
			default -> {
				chaseCamera.update(eyeX, eyeY, eyeZ, subject.getYHeadRot(), subject.getXRot(), cameraPose);
				clipToWorld(eyeX, eyeY, eyeZ, cameraPose);
			}
		}

		camera.setOldPosAndRot();
		camera.setPos(cameraPose.x, cameraPose.y, cameraPose.z);
		camera.setYRot(continuous(camera.getYRot(), cameraPose.yaw));
		camera.setXRot(cameraPose.pitch);
		if (snap) {
			camera.setOldPosAndRot();
		}
	}

	/** Pulls the camera towards the subject if a block is between them. */
	private void clipToWorld(double fromX, double fromY, double fromZ, CameraPose pose) {
		Vec3 from = new Vec3(fromX, fromY, fromZ);
		Vec3 to = new Vec3(pose.x, pose.y, pose.z);
		HitResult hit = level.clip(new ClipContext(from, to, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, camera));
		if (hit.getType() != HitResult.Type.MISS) {
			Vec3 direction = to.subtract(from);
			double length = direction.length();
			if (length > 1.0E-4) {
				double distance = Math.max(0.0, from.distanceTo(hit.getLocation()) - 0.3);
				Vec3 clipped = from.add(direction.scale(distance / length));
				pose.x = clipped.x;
				pose.y = clipped.y;
				pose.z = clipped.z;
			}
		}
	}

	/** Per-ghost state that is not stored in the entity itself. */
	private static final class Ghost {
		final Entity entity;
		final int[] equipment = new int[TickFrame.EQUIPMENT_SLOT_COUNT];
		float walkSpeed;
		int deathTime;

		Ghost(Entity entity) {
			this.entity = entity;
			Arrays.fill(equipment, -1);
		}
	}
}
