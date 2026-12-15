package com.fernsehheft.replayed.core;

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
import com.fernsehheft.replayed.core.storage.ReplayCodec;
import com.fernsehheft.replayed.core.storage.ReplayLibrary;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.zip.GZIPOutputStream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReplayStorageTest {
	@TempDir
	Path directory;

	@Test
	void replaySurvivesARoundTrip() throws IOException {
		Replay original = sampleReplay();
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		ReplayCodec.write(original, bytes);

		Replay copy = ReplayCodec.read(new ByteArrayInputStream(bytes.toByteArray()));
		assertEquals(original.metadata().worldName(), copy.metadata().worldName());
		assertEquals(original.metadata().playerUuid(), copy.metadata().playerUuid());
		assertEquals(original.death(), copy.death());
		assertEquals(original.frameCount(), copy.frameCount());
		assertEquals(original.deathFrame(), copy.deathFrame());
		assertEquals("minecraft:iron_sword", copy.strings().get(copy.frame(1).equipment(0, 0)));

		EntityInfo zombie = copy.entity(7);
		assertEquals(EntityKind.LIVING, zombie.kind());
		assertArrayEquals(new byte[]{1, 2, 3}, zombie.trackedData());
		assertEquals("skin-value", copy.entity(1).skin().value());
		assertNull(copy.entity(1).skin().signature());

		TickFrame frame = copy.frame(1);
		int slot = frame.slotOf(7);
		assertEquals(5.5, frame.x[slot]);
		assertEquals(42.0F, frame.yaw[slot]);
		assertEquals(2, frame.count);
	}

	@Test
	void worldSnapshotSurvivesARoundTrip() throws IOException {
		int[] blocks = new int[2 * 3 * 4];
		blocks[new WorldSnapshot(0, 0, 0, 2, 3, 4, List.of("a"), new int[24], 0).index(1, 2, 3)] = 1;
		WorldSnapshot world = new WorldSnapshot(-10, 60, 5, 2, 3, 4,
				List.of("minecraft:air", "minecraft:oak_stairs[facing=north,half=bottom,shape=straight,waterlogged=false]"),
				blocks, 6000L);
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		ReplayCodec.write(sampleReplay().withWorld(world), bytes);

		assertTrue(ReplayCodec.readHeader(new ByteArrayInputStream(bytes.toByteArray())).hasWorld());
		WorldSnapshot copy = ReplayCodec.read(new ByteArrayInputStream(bytes.toByteArray())).world();
		assertEquals(-10, copy.minX());
		assertEquals(6000L, copy.dayTime());
		assertEquals("minecraft:air", copy.blockAt(0, 0, 0));
		assertEquals(world.blockAt(1, 2, 3), copy.blockAt(1, 2, 3));
		assertTrue(copy.blockAt(1, 2, 3).startsWith("minecraft:oak_stairs"));
	}

	@Test
	void versionOneFilesStillLoad() throws IOException {
		// Hand-written version 1 file: like version 2, but without the world flag in the header.
		Replay replay = sampleReplay();
		ByteArrayOutputStream current = new ByteArrayOutputStream();
		ReplayCodec.write(replay, current);
		byte[] raw = new java.util.zip.GZIPInputStream(new ByteArrayInputStream(current.toByteArray())).readAllBytes();
		int headerEnd = headerLength(raw);
		ByteArrayOutputStream v1 = new ByteArrayOutputStream();
		try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(v1))) {
			out.write(raw, 0, 4);
			out.writeInt(1);
			out.write(raw, 8, headerEnd - 8);
			out.write(raw, headerEnd + 1, raw.length - headerEnd - 1);
		}
		Replay loaded = ReplayCodec.read(new ByteArrayInputStream(v1.toByteArray()));
		assertEquals(replay.frameCount(), loaded.frameCount());
		assertNull(loaded.world());
	}

	/** Position of the "has world" flag in an uncompressed version 2 file. */
	private static int headerLength(byte[] raw) throws IOException {
		java.io.DataInputStream in = new java.io.DataInputStream(new ByteArrayInputStream(raw));
		in.skipBytes(8);
		// metadata: 4 strings with int length, int, 2 longs (uuid), long; interleaved as written
		skipString(in); skipString(in); in.readInt(); skipString(in); skipString(in); in.readLong(); in.readLong(); in.readLong();
		// death: string, nullable string, string, int, int, nullable, nullable, 3 doubles, string, long
		skipString(in); skipNullable(in); skipString(in); in.readInt(); in.readInt(); skipNullable(in); skipNullable(in);
		in.readDouble(); in.readDouble(); in.readDouble(); skipString(in); in.readLong();
		in.readInt(); in.readInt(); in.readInt();
		return raw.length - in.available();
	}

	private static void skipString(java.io.DataInputStream in) throws IOException {
		in.skipBytes(in.readInt());
	}

	private static void skipNullable(java.io.DataInputStream in) throws IOException {
		if (in.readBoolean()) {
			skipString(in);
		}
	}

	@Test
	void headerCanBeReadAlone() throws IOException {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		ReplayCodec.write(sampleReplay(), bytes);
		ReplayCodec.Header header = ReplayCodec.readHeader(new ByteArrayInputStream(bytes.toByteArray()));
		assertEquals(2, header.frameCount());
		assertEquals(DeathCause.MOB, header.death().cause());
		assertEquals(ReplayFormat.CURRENT_VERSION, header.metadata().formatVersion());
	}

	@Test
	void newerFormatVersionsAreRejected() throws IOException {
		ByteArrayOutputStream bytes = new ByteArrayOutputStream();
		try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(bytes))) {
			out.writeInt(ReplayFormat.MAGIC);
			out.writeInt(ReplayFormat.CURRENT_VERSION + 1);
		}
		assertThrows(ReplayCodec.UnsupportedVersionException.class,
				() -> ReplayCodec.readHeader(new ByteArrayInputStream(bytes.toByteArray())));
	}

	@Test
	void libraryListsRenamesAndDeletes() throws IOException {
		ReplayLibrary library = new ReplayLibrary(directory);
		Path first = library.save(sampleReplay());
		Path second = library.save(sampleReplay());
		assertTrue(first.getFileName().toString().endsWith("_My-World_mob.rpl.gz"), first.toString());
		assertFalse(first.equals(second), "saving twice must not overwrite");
		Files.writeString(directory.resolve("broken" + ReplayFormat.FILE_EXTENSION), "not a replay");

		List<ReplayLibrary.Entry> entries = library.list();
		assertEquals(3, entries.size());
		assertEquals(2, entries.stream().filter(ReplayLibrary.Entry::isReadable).count());

		Path renamed = library.rename(first, "Creeper got me / again!");
		assertEquals("Creeper-got-me-again", ReplayLibrary.displayName(renamed));
		assertEquals(2, library.load(renamed).frameCount());

		library.delete(renamed);
		assertFalse(Files.exists(renamed));
		assertEquals(2, library.list().size());
	}

	private static Replay sampleReplay() {
		StringPool strings = new StringPool();
		int dimension = strings.intern("minecraft:overworld");
		int sword = strings.intern("minecraft:iron_sword");
		int pose = strings.intern("STANDING");
		UUID player = UUID.randomUUID();

		TickFrame first = frame(dimension, pose, 0L, sword, 0.0);
		TickFrame second = frame(dimension, pose, 1L, sword, 5.5);
		return new Replay(
				new ReplayMetadata(ReplayFormat.CURRENT_VERSION, "0.3.0", "1.21.11", 4671, "My World", "Tester", player, 1000L),
				strings,
				Map.of(
						1, new EntityInfo(1, player, EntityKind.LOCAL_PLAYER, "minecraft:player", "Tester",
								new EntityInfo.SkinProperty("skin-value", null), null),
						7, new EntityInfo(7, UUID.randomUUID(), EntityKind.LIVING, "minecraft:zombie", "Zombie", null, new byte[]{1, 2, 3})),
				List.of(first, second),
				new DeathInfo("Tester was slain by Zombie", "minecraft:mob_attack", DeathCause.MOB, 7, -1,
						"minecraft:zombie", "Zombie", 1, 2, 3, "minecraft:overworld", 1_700_000_000_000L),
				1,
				1,
				null);
	}

	private static TickFrame frame(int dimension, int pose, long time, int item, double zombieX) {
		TickFrame frame = new TickFrame();
		frame.gameTime = time;
		frame.dimension = dimension;
		int player = frame.addEntity(1);
		frame.pose[player] = pose;
		frame.setEquipment(player, 0, item);
		int zombie = frame.addEntity(7);
		frame.x[zombie] = zombieX;
		frame.yaw[zombie] = 42.0F;
		frame.pose[zombie] = pose;
		return frame;
	}
}
