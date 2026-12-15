package com.fernsehheft.replayed.core;

import com.fernsehheft.replayed.core.data.StringPool;
import com.fernsehheft.replayed.core.data.TickFrame;
import com.fernsehheft.replayed.core.record.FrameRingBuffer;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

class FrameRingBufferTest {
	@Test
	void keepsOnlyTheNewestFramesInOrder() {
		FrameRingBuffer buffer = new FrameRingBuffer(3);
		for (int tick = 1; tick <= 5; tick++) {
			buffer.next().gameTime = tick;
		}
		assertEquals(3, buffer.size());
		assertEquals(3, buffer.get(0).gameTime);
		assertEquals(4, buffer.get(1).gameTime);
		assertEquals(5, buffer.get(2).gameTime);
		assertEquals(5, buffer.newest().gameTime);
	}

	@Test
	void reusesFrameObjects() {
		FrameRingBuffer buffer = new FrameRingBuffer(2);
		TickFrame first = buffer.next();
		buffer.next();
		assertSame(first, buffer.next(), "the oldest frame is overwritten in place");
	}

	@Test
	void snapshotIsIndependentOfTheBuffer() {
		FrameRingBuffer buffer = new FrameRingBuffer(2);
		TickFrame frame = buffer.next();
		frame.gameTime = 7;
		int slot = frame.addEntity(42);
		frame.x[slot] = 1.5;

		List<TickFrame> snapshot = buffer.snapshot();
		buffer.next();
		buffer.next();

		assertEquals(1, snapshot.size());
		assertNotSame(frame, snapshot.get(0));
		assertEquals(7, snapshot.get(0).gameTime);
		assertEquals(42, snapshot.get(0).entityId[0]);
		assertEquals(1.5, snapshot.get(0).x[0]);
	}

	@Test
	void framesGrowWhenManyEntitiesAreRecorded() {
		TickFrame frame = new TickFrame();
		for (int i = 0; i < 100; i++) {
			int slot = frame.addEntity(i);
			frame.setEquipment(slot, 0, i);
		}
		assertEquals(100, frame.count);
		assertEquals(57, frame.slotOf(57));
		assertEquals(99, frame.equipment(99, 0));
		assertEquals(-1, frame.slotOf(1000));
	}

	@Test
	void stringPoolReservesIndexZeroForEmpty() {
		StringPool pool = new StringPool();
		int stone = pool.intern("minecraft:stone");
		assertEquals(1, stone);
		assertEquals(0, pool.intern(""));
		assertEquals(stone, pool.intern("minecraft:stone"));
		StringPool copy = StringPool.of(pool.values());
		assertEquals("minecraft:stone", copy.get(stone));
		assertEquals(stone, copy.intern("minecraft:stone"));
	}
}
