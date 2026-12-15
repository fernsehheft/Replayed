package com.fernsehheft.replayed.core.storage;

import com.fernsehheft.replayed.core.data.EntityInfo;
import com.fernsehheft.replayed.core.data.EntityKind;
import com.fernsehheft.replayed.core.data.StringPool;
import com.fernsehheft.replayed.core.data.TickFrame;
import com.fernsehheft.replayed.core.data.WorldSnapshot;
import com.fernsehheft.replayed.core.death.DeathCause;
import com.fernsehheft.replayed.core.death.DeathInfo;
import com.fernsehheft.replayed.core.replay.Replay;
import com.fernsehheft.replayed.core.replay.ReplayFormat;
import com.fernsehheft.replayed.core.replay.ReplayMetadata;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Binary replay file format, gzip compressed.
 *
 * <pre>
 * int     magic "RPLY"
 * int     format version
 * --- header (readable on its own, used by the replay browser) ---
 * metadata, death info, frame count, death frame, local player id
 * --- body ---
 * string pool, entity infos, frames
 * world snapshot (version 2+, only if the header says there is one)
 * </pre>
 *
 * Strings are stored as length-prefixed UTF-8. Nullable strings are prefixed with a presence flag.
 * Readers reject files with a newer format version than they know, so old mod versions fail
 * cleanly instead of misreading data.
 */
public final class ReplayCodec {
	/** Upper bounds that protect against corrupt files allocating huge arrays. */
	private static final int MAX_STRING_BYTES = 1 << 20;
	private static final int MAX_COUNT = 1 << 20;

	private ReplayCodec() {
	}

	/** Header information that can be read without loading all frames. */
	public record Header(ReplayMetadata metadata, DeathInfo death, int frameCount, int deathFrame, int localPlayerId,
			boolean hasWorld) {
		public double durationSeconds() {
			return frameCount / 20.0;
		}
	}

	/** Thrown for files written by a newer, unknown format version. */
	public static final class UnsupportedVersionException extends IOException {
		public UnsupportedVersionException(int version) {
			super("Replay format version " + version + " is newer than supported version " + ReplayFormat.CURRENT_VERSION);
		}
	}

	// Writing ---------------------------------------------------------------------------------------

	public static void write(Replay replay, OutputStream target) throws IOException {
		GZIPOutputStream gzip = new GZIPOutputStream(target, 1 << 16);
		DataOutputStream out = new DataOutputStream(new BufferedOutputStream(gzip, 1 << 16));
		out.writeInt(ReplayFormat.MAGIC);
		out.writeInt(ReplayFormat.CURRENT_VERSION);

		writeMetadata(out, replay.metadata());
		writeDeath(out, replay.death());
		out.writeInt(replay.frameCount());
		out.writeInt(replay.deathFrame());
		out.writeInt(replay.localPlayerId());
		out.writeBoolean(replay.world() != null);

		List<String> strings = replay.strings().values();
		out.writeInt(strings.size());
		for (int i = 1; i < strings.size(); i++) {
			writeString(out, strings.get(i));
		}

		out.writeInt(replay.entities().size());
		for (EntityInfo info : replay.entities().values()) {
			writeEntity(out, info);
		}

		for (TickFrame frame : replay.frames()) {
			writeFrame(out, frame);
		}
		if (replay.world() != null) {
			writeWorld(out, replay.world());
		}
		out.flush();
		gzip.finish();
	}

	private static void writeMetadata(DataOutputStream out, ReplayMetadata metadata) throws IOException {
		writeString(out, metadata.modVersion());
		writeString(out, metadata.minecraftVersion());
		out.writeInt(metadata.dataVersion());
		writeString(out, metadata.worldName());
		writeString(out, metadata.playerName());
		writeUuid(out, metadata.playerUuid());
		out.writeLong(metadata.createdAt());
	}

	private static void writeDeath(DataOutputStream out, DeathInfo death) throws IOException {
		writeString(out, death.message());
		writeNullableString(out, death.damageTypeId());
		writeString(out, death.cause().name());
		out.writeInt(death.killerEntityId());
		out.writeInt(death.directEntityId());
		writeNullableString(out, death.killerTypeId());
		writeNullableString(out, death.killerName());
		out.writeDouble(death.x());
		out.writeDouble(death.y());
		out.writeDouble(death.z());
		writeString(out, death.dimension());
		out.writeLong(death.timestamp());
	}

	private static void writeEntity(DataOutputStream out, EntityInfo info) throws IOException {
		out.writeInt(info.entityId());
		writeUuid(out, info.uuid());
		out.writeByte(info.kind().ordinal());
		writeString(out, info.typeId());
		writeString(out, info.name());
		out.writeBoolean(info.skin() != null);
		if (info.skin() != null) {
			writeString(out, info.skin().value());
			writeNullableString(out, info.skin().signature());
		}
		out.writeInt(info.trackedData().length);
		out.write(info.trackedData());
	}

	private static void writeWorld(DataOutputStream out, WorldSnapshot world) throws IOException {
		out.writeInt(world.minX());
		out.writeInt(world.minY());
		out.writeInt(world.minZ());
		out.writeInt(world.sizeX());
		out.writeInt(world.sizeY());
		out.writeInt(world.sizeZ());
		out.writeLong(world.dayTime());
		out.writeInt(world.palette().size());
		for (String state : world.palette()) {
			writeString(out, state);
		}
		// Palette indices are small; variable-length ints keep the file compact before gzip.
		for (int block : world.blocks()) {
			writeVarInt(out, block);
		}
	}

	private static WorldSnapshot readWorld(DataInputStream in) throws IOException {
		int minX = in.readInt();
		int minY = in.readInt();
		int minZ = in.readInt();
		int sizeX = in.readInt();
		int sizeY = in.readInt();
		int sizeZ = in.readInt();
		if (sizeX <= 0 || sizeY <= 0 || sizeZ <= 0
				|| sizeX > WorldSnapshot.MAX_SIZE || sizeY > WorldSnapshot.MAX_SIZE || sizeZ > WorldSnapshot.MAX_SIZE) {
			throw new IOException("Invalid world snapshot size");
		}
		long dayTime = in.readLong();
		int paletteSize = readCount(in);
		List<String> palette = new ArrayList<>(paletteSize);
		for (int i = 0; i < paletteSize; i++) {
			palette.add(readString(in));
		}
		int[] blocks = new int[sizeX * sizeY * sizeZ];
		for (int i = 0; i < blocks.length; i++) {
			int index = readVarInt(in);
			if (index < 0 || index >= paletteSize) {
				throw new IOException("Invalid palette index " + index);
			}
			blocks[i] = index;
		}
		return new WorldSnapshot(minX, minY, minZ, sizeX, sizeY, sizeZ, palette, blocks, dayTime);
	}

	private static void writeFrame(DataOutputStream out, TickFrame frame) throws IOException {
		out.writeLong(frame.gameTime);
		out.writeInt(frame.dimension);
		out.writeInt(frame.feetBlock);
		out.writeInt(frame.eyeBlock);
		out.writeInt(frame.count);
		for (int i = 0; i < frame.count; i++) {
			out.writeInt(frame.entityId[i]);
			out.writeDouble(frame.x[i]);
			out.writeDouble(frame.y[i]);
			out.writeDouble(frame.z[i]);
			out.writeFloat(frame.yaw[i]);
			out.writeFloat(frame.pitch[i]);
			out.writeFloat(frame.headYaw[i]);
			out.writeFloat(frame.bodyYaw[i]);
			out.writeFloat(frame.walkPosition[i]);
			out.writeFloat(frame.walkSpeed[i]);
			out.writeFloat(frame.attackAnim[i]);
			out.writeFloat(frame.health[i]);
			out.writeInt(frame.pose[i]);
			out.writeByte(frame.sharedFlags[i]);
			out.writeByte(frame.livingFlags[i]);
			out.writeByte(frame.hurtTime[i]);
			out.writeShort(frame.useTicks[i]);
			for (int slot = 0; slot < TickFrame.EQUIPMENT_SLOT_COUNT; slot++) {
				out.writeInt(frame.equipment(i, slot));
			}
		}
	}

	// Reading ---------------------------------------------------------------------------------------

	/** Reads only the header. Cheap enough to list many files. */
	public static Header readHeader(InputStream source) throws IOException {
		DataInputStream in = open(source);
		return readHeaderAfterVersion(in, readVersion(in));
	}

	/** Reads a complete replay. */
	public static Replay read(InputStream source) throws IOException {
		DataInputStream in = open(source);
		int version = readVersion(in);
		Header header = readHeaderAfterVersion(in, version);

		int stringCount = readCount(in);
		List<String> strings = new ArrayList<>(stringCount);
		strings.add("");
		for (int i = 1; i < stringCount; i++) {
			strings.add(readString(in));
		}

		int entityCount = readCount(in);
		Map<Integer, EntityInfo> entities = new HashMap<>();
		for (int i = 0; i < entityCount; i++) {
			EntityInfo info = readEntity(in);
			entities.put(info.entityId(), info);
		}

		List<TickFrame> frames = new ArrayList<>(header.frameCount());
		for (int i = 0; i < header.frameCount(); i++) {
			frames.add(readFrame(in));
		}
		WorldSnapshot world = header.hasWorld() ? readWorld(in) : null;
		return new Replay(header.metadata(), StringPool.of(strings), entities, frames, header.death(),
				header.deathFrame(), header.localPlayerId(), world);
	}

	private static DataInputStream open(InputStream source) throws IOException {
		return new DataInputStream(new BufferedInputStream(new GZIPInputStream(source, 1 << 16), 1 << 16));
	}

	private static int readVersion(DataInputStream in) throws IOException {
		if (in.readInt() != ReplayFormat.MAGIC) {
			throw new IOException("Not a Replayed replay file");
		}
		int version = in.readInt();
		if (version > ReplayFormat.CURRENT_VERSION || version < 1) {
			throw new UnsupportedVersionException(version);
		}
		return version;
	}

	private static Header readHeaderAfterVersion(DataInputStream in, int version) throws IOException {
		ReplayMetadata metadata = new ReplayMetadata(
				version,
				readString(in),
				readString(in),
				in.readInt(),
				readString(in),
				readString(in),
				readUuid(in),
				in.readLong());
		DeathInfo death = new DeathInfo(
				readString(in),
				readNullableString(in),
				DeathCause.byName(readString(in)),
				in.readInt(),
				in.readInt(),
				readNullableString(in),
				readNullableString(in),
				in.readDouble(),
				in.readDouble(),
				in.readDouble(),
				readString(in),
				in.readLong());
		int frameCount = readCount(in);
		if (frameCount == 0) {
			throw new IOException("Replay has no frames");
		}
		int deathFrame = in.readInt();
		int localPlayerId = in.readInt();
		// Version 1 files have no world snapshot.
		boolean hasWorld = version >= 2 && in.readBoolean();
		return new Header(metadata, death, frameCount, deathFrame, localPlayerId, hasWorld);
	}

	private static EntityInfo readEntity(DataInputStream in) throws IOException {
		int id = in.readInt();
		UUID uuid = readUuid(in);
		EntityKind kind = EntityKind.byOrdinal(in.readUnsignedByte());
		String typeId = readString(in);
		String name = readString(in);
		EntityInfo.SkinProperty skin = null;
		if (in.readBoolean()) {
			skin = new EntityInfo.SkinProperty(readString(in), readNullableString(in));
		}
		int dataLength = in.readInt();
		if (dataLength < 0 || dataLength > MAX_STRING_BYTES) {
			throw new IOException("Invalid entity data length " + dataLength);
		}
		byte[] data = new byte[dataLength];
		in.readFully(data);
		return new EntityInfo(id, uuid, kind, typeId, name, skin, data);
	}

	private static TickFrame readFrame(DataInputStream in) throws IOException {
		TickFrame frame = new TickFrame();
		frame.gameTime = in.readLong();
		frame.dimension = in.readInt();
		frame.feetBlock = in.readInt();
		frame.eyeBlock = in.readInt();
		int count = readCount(in);
		for (int i = 0; i < count; i++) {
			int slot = frame.addEntity(in.readInt());
			frame.x[slot] = in.readDouble();
			frame.y[slot] = in.readDouble();
			frame.z[slot] = in.readDouble();
			frame.yaw[slot] = in.readFloat();
			frame.pitch[slot] = in.readFloat();
			frame.headYaw[slot] = in.readFloat();
			frame.bodyYaw[slot] = in.readFloat();
			frame.walkPosition[slot] = in.readFloat();
			frame.walkSpeed[slot] = in.readFloat();
			frame.attackAnim[slot] = in.readFloat();
			frame.health[slot] = in.readFloat();
			frame.pose[slot] = in.readInt();
			frame.sharedFlags[slot] = in.readByte();
			frame.livingFlags[slot] = in.readByte();
			frame.hurtTime[slot] = in.readByte();
			frame.useTicks[slot] = in.readShort();
			for (int equipmentSlot = 0; equipmentSlot < TickFrame.EQUIPMENT_SLOT_COUNT; equipmentSlot++) {
				frame.setEquipment(slot, equipmentSlot, in.readInt());
			}
		}
		// Shrink to the exact size, like frames built from the ring buffer.
		return frame.compactCopy();
	}

	// Primitives ------------------------------------------------------------------------------------

	private static int readCount(DataInputStream in) throws IOException {
		int count = in.readInt();
		if (count < 0 || count > MAX_COUNT) {
			throw new IOException("Invalid count " + count);
		}
		return count;
	}

	private static void writeString(DataOutputStream out, String value) throws IOException {
		byte[] bytes = (value == null ? "" : value).getBytes(StandardCharsets.UTF_8);
		out.writeInt(bytes.length);
		out.write(bytes);
	}

	private static String readString(DataInputStream in) throws IOException {
		int length = in.readInt();
		if (length < 0 || length > MAX_STRING_BYTES) {
			throw new IOException("Invalid string length " + length);
		}
		byte[] bytes = new byte[length];
		in.readFully(bytes);
		return new String(bytes, StandardCharsets.UTF_8);
	}

	private static void writeNullableString(DataOutputStream out, String value) throws IOException {
		out.writeBoolean(value != null);
		if (value != null) {
			writeString(out, value);
		}
	}

	private static String readNullableString(DataInputStream in) throws IOException {
		return in.readBoolean() ? readString(in) : null;
	}

	private static void writeVarInt(DataOutputStream out, int value) throws IOException {
		int remaining = value;
		while ((remaining & ~0x7F) != 0) {
			out.writeByte((remaining & 0x7F) | 0x80);
			remaining >>>= 7;
		}
		out.writeByte(remaining);
	}

	private static int readVarInt(DataInputStream in) throws IOException {
		int value = 0;
		for (int shift = 0; shift < 35; shift += 7) {
			int b = in.readUnsignedByte();
			value |= (b & 0x7F) << shift;
			if ((b & 0x80) == 0) {
				return value;
			}
		}
		throw new IOException("Variable-length int too long");
	}

	private static void writeUuid(DataOutputStream out, UUID uuid) throws IOException {
		UUID value = uuid == null ? new UUID(0L, 0L) : uuid;
		out.writeLong(value.getMostSignificantBits());
		out.writeLong(value.getLeastSignificantBits());
	}

	private static UUID readUuid(DataInputStream in) throws IOException {
		return new UUID(in.readLong(), in.readLong());
	}
}
