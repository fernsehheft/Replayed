package com.fernsehheft.replayed.core;

import com.fernsehheft.replayed.core.data.EntityInfo;
import com.fernsehheft.replayed.core.data.EntityKind;
import com.fernsehheft.replayed.core.data.StringPool;
import com.fernsehheft.replayed.core.data.TickFrame;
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
				1);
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
