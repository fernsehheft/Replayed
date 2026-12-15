package com.fernsehheft.replayed.core.data;

import java.util.Arrays;

/**
 * The state of the local player and all nearby entities during one client tick.
 *
 * <p>Entities are stored as a structure of arrays instead of one object per entity, so recording a
 * tick allocates nothing once the arrays have grown to their working size. Frames inside the ring
 * buffer are reused: {@link #clear()} resets the entity count but keeps the arrays.
 *
 * <p>Index {@code i} in every per-entity array describes the same entity ("slot {@code i}"). All
 * string-like values (pose names, item ids, block ids, dimension ids) are indices into the
 * {@link StringPool} of the owning recorder or replay.
 */
public final class TickFrame {
	/** Number of equipment slots stored per entity, see {@link #EQUIPMENT_SLOTS}. */
	public static final int EQUIPMENT_SLOT_COUNT = 6;

	/** Order of the equipment slots in {@link #equipment}. */
	public static final String[] EQUIPMENT_SLOTS = {"mainhand", "offhand", "head", "chest", "legs", "feet"};

	// Bits of livingFlags.
	public static final int LIVING_USING_ITEM = 1;
	public static final int LIVING_OFFHAND = 1 << 1;
	public static final int LIVING_SPIN_ATTACK = 1 << 2;
	public static final int LIVING_SWINGING = 1 << 3;
	public static final int LIVING_SWING_OFFHAND = 1 << 4;
	public static final int LIVING_ON_GROUND = 1 << 5;

	private static final int INITIAL_CAPACITY = 16;

	// Frame-level data.
	/** World game time of this tick, used to detect gaps (for example while the game was paused). */
	public long gameTime;
	/** Dimension id (pool index) the local player was in. */
	public int dimension;
	/** Block id (pool index) at the local player's feet, for example lava or fire. */
	public int feetBlock;
	/** Block or fluid id (pool index) at the local player's eyes, for example water while drowning. */
	public int eyeBlock;

	// Per-entity data.
	public int count;
	public int[] entityId;
	public double[] x;
	public double[] y;
	public double[] z;
	public float[] yaw;
	public float[] pitch;
	public float[] headYaw;
	public float[] bodyYaw;
	public float[] walkPosition;
	public float[] walkSpeed;
	public float[] attackAnim;
	public float[] health;
	public int[] pose;
	public byte[] sharedFlags;
	public byte[] livingFlags;
	public byte[] hurtTime;
	public short[] useTicks;
	public int[] equipment;

	public TickFrame() {
		allocate(INITIAL_CAPACITY);
	}

	private void allocate(int capacity) {
		entityId = new int[capacity];
		x = new double[capacity];
		y = new double[capacity];
		z = new double[capacity];
		yaw = new float[capacity];
		pitch = new float[capacity];
		headYaw = new float[capacity];
		bodyYaw = new float[capacity];
		walkPosition = new float[capacity];
		walkSpeed = new float[capacity];
		attackAnim = new float[capacity];
		health = new float[capacity];
		pose = new int[capacity];
		sharedFlags = new byte[capacity];
		livingFlags = new byte[capacity];
		hurtTime = new byte[capacity];
		useTicks = new short[capacity];
		equipment = new int[capacity * EQUIPMENT_SLOT_COUNT];
	}

	/** Number of entity slots that fit without growing the arrays. */
	public int capacity() {
		return entityId.length;
	}

	/** Resets this frame for reuse without releasing its arrays. */
	public void clear() {
		gameTime = 0;
		dimension = StringPool.EMPTY;
		feetBlock = StringPool.EMPTY;
		eyeBlock = StringPool.EMPTY;
		count = 0;
	}

	/**
	 * Reserves the next entity slot, growing the arrays if needed, and returns its index. All
	 * values of the new slot must be written by the caller.
	 */
	public int addEntity(int id) {
		if (count == capacity()) {
			grow(capacity() * 2);
		}
		int slot = count++;
		entityId[slot] = id;
		Arrays.fill(equipment, slot * EQUIPMENT_SLOT_COUNT, (slot + 1) * EQUIPMENT_SLOT_COUNT, StringPool.EMPTY);
		return slot;
	}

	/** Returns the slot of the entity with network id {@code id}, or -1 if it is not in this frame. */
	public int slotOf(int id) {
		for (int i = 0; i < count; i++) {
			if (entityId[i] == id) {
				return i;
			}
		}
		return -1;
	}

	public int equipment(int slot, int equipmentSlot) {
		return equipment[slot * EQUIPMENT_SLOT_COUNT + equipmentSlot];
	}

	public void setEquipment(int slot, int equipmentSlot, int itemId) {
		equipment[slot * EQUIPMENT_SLOT_COUNT + equipmentSlot] = itemId;
	}

	public boolean hasLivingFlag(int slot, int flag) {
		return (livingFlags[slot] & flag) != 0;
	}

	private void grow(int newCapacity) {
		entityId = Arrays.copyOf(entityId, newCapacity);
		x = Arrays.copyOf(x, newCapacity);
		y = Arrays.copyOf(y, newCapacity);
		z = Arrays.copyOf(z, newCapacity);
		yaw = Arrays.copyOf(yaw, newCapacity);
		pitch = Arrays.copyOf(pitch, newCapacity);
		headYaw = Arrays.copyOf(headYaw, newCapacity);
		bodyYaw = Arrays.copyOf(bodyYaw, newCapacity);
		walkPosition = Arrays.copyOf(walkPosition, newCapacity);
		walkSpeed = Arrays.copyOf(walkSpeed, newCapacity);
		attackAnim = Arrays.copyOf(attackAnim, newCapacity);
		health = Arrays.copyOf(health, newCapacity);
		pose = Arrays.copyOf(pose, newCapacity);
		sharedFlags = Arrays.copyOf(sharedFlags, newCapacity);
		livingFlags = Arrays.copyOf(livingFlags, newCapacity);
		hurtTime = Arrays.copyOf(hurtTime, newCapacity);
		useTicks = Arrays.copyOf(useTicks, newCapacity);
		equipment = Arrays.copyOf(equipment, newCapacity * EQUIPMENT_SLOT_COUNT);
	}

	/**
	 * Creates a compact, independent copy whose arrays are exactly as large as needed. Used when a
	 * replay is built from the ring buffer, so the buffer can keep reusing its own frames.
	 */
	public TickFrame compactCopy() {
		TickFrame copy = new TickFrame(Math.max(1, count));
		copy.gameTime = gameTime;
		copy.dimension = dimension;
		copy.feetBlock = feetBlock;
		copy.eyeBlock = eyeBlock;
		copy.count = count;
		System.arraycopy(entityId, 0, copy.entityId, 0, count);
		System.arraycopy(x, 0, copy.x, 0, count);
		System.arraycopy(y, 0, copy.y, 0, count);
		System.arraycopy(z, 0, copy.z, 0, count);
		System.arraycopy(yaw, 0, copy.yaw, 0, count);
		System.arraycopy(pitch, 0, copy.pitch, 0, count);
		System.arraycopy(headYaw, 0, copy.headYaw, 0, count);
		System.arraycopy(bodyYaw, 0, copy.bodyYaw, 0, count);
		System.arraycopy(walkPosition, 0, copy.walkPosition, 0, count);
		System.arraycopy(walkSpeed, 0, copy.walkSpeed, 0, count);
		System.arraycopy(attackAnim, 0, copy.attackAnim, 0, count);
		System.arraycopy(health, 0, copy.health, 0, count);
		System.arraycopy(pose, 0, copy.pose, 0, count);
		System.arraycopy(sharedFlags, 0, copy.sharedFlags, 0, count);
		System.arraycopy(livingFlags, 0, copy.livingFlags, 0, count);
		System.arraycopy(hurtTime, 0, copy.hurtTime, 0, count);
		System.arraycopy(useTicks, 0, copy.useTicks, 0, count);
		System.arraycopy(equipment, 0, copy.equipment, 0, count * EQUIPMENT_SLOT_COUNT);
		return copy;
	}

	private TickFrame(int capacity) {
		allocate(capacity);
	}

	/** Rough number of bytes held by this frame's arrays, for the debug command. */
	public long estimateBytes() {
		int c = capacity();
		// 4 (id) + 3*8 (pos) + 8*4 (floats) + 4 (pose) + 3 (bytes) + 2 (short) + 6*4 (equipment)
		return 64L + (long) c * (4 + 24 + 32 + 4 + 3 + 2 + EQUIPMENT_SLOT_COUNT * 4);
	}
}
