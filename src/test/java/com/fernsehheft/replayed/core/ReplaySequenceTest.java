package com.fernsehheft.replayed.core;

import com.fernsehheft.replayed.core.config.TransitionStyle;
import com.fernsehheft.replayed.core.playback.ReplaySequence;
import com.fernsehheft.replayed.core.playback.ReplaySequence.Phase;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReplaySequenceTest {
	@Test
	void fadeRunsThroughAllPhases() {
		ReplaySequence sequence = new ReplaySequence(TransitionStyle.FADE, 10, TransitionStyle.FADE, 10);
		assertEquals(Phase.INTRO_COVER, sequence.phase());
		assertFalse(sequence.showsReplay());
		tick(sequence, 5, false);
		assertEquals(Phase.INTRO_REVEAL, sequence.phase());
		assertTrue(sequence.showsReplay());
		assertEquals(1.0F, sequence.cover(0.0F), 1.0E-6F, "fully covered when the reveal starts");
		tick(sequence, 5, false);
		assertEquals(Phase.PLAYING, sequence.phase());
		tick(sequence, 100, false);
		assertEquals(Phase.PLAYING, sequence.phase(), "playing waits for the replay to end");
		tick(sequence, 1, true);
		assertEquals(Phase.END_HOLD, sequence.phase());
		tick(sequence, 15, true);
		assertEquals(Phase.OUTRO_COVER, sequence.phase());
		tick(sequence, 5, true);
		assertEquals(Phase.OUTRO_REVEAL, sequence.phase());
		assertFalse(sequence.showsReplay());
		tick(sequence, 5, true);
		assertEquals(Phase.DONE, sequence.phase());
	}

	@Test
	void noneSkipsTransitions() {
		ReplaySequence sequence = new ReplaySequence(TransitionStyle.NONE, 10, TransitionStyle.NONE, 10);
		assertEquals(Phase.PLAYING, sequence.phase());
		tick(sequence, 1, true);
		tick(sequence, 15, true);
		assertEquals(Phase.DONE, sequence.phase());
	}

	@Test
	void rewindRevealsImmediately() {
		ReplaySequence sequence = new ReplaySequence(TransitionStyle.REWIND, 30, TransitionStyle.FLASH, 10);
		assertEquals(Phase.INTRO_REVEAL, sequence.phase());
		assertTrue(sequence.showsReplay());
		assertEquals(0.0F, sequence.cover(0.5F));
		tick(sequence, 30, false);
		assertEquals(Phase.PLAYING, sequence.phase());
	}

	@Test
	void rewindIsNotAllowedAsOutro() {
		ReplaySequence sequence = new ReplaySequence(TransitionStyle.NONE, 10, TransitionStyle.REWIND, 10);
		assertEquals(TransitionStyle.NONE, sequence.outro());
	}

	@Test
	void skipJumpsToOutro() {
		ReplaySequence sequence = new ReplaySequence(TransitionStyle.FADE, 10, TransitionStyle.BLINK, 10);
		sequence.skipToOutro();
		assertEquals(Phase.OUTRO_COVER, sequence.phase());
		sequence.skipToOutro();
		assertEquals(Phase.OUTRO_COVER, sequence.phase());
	}

	private static void tick(ReplaySequence sequence, int ticks, boolean finished) {
		for (int i = 0; i < ticks; i++) {
			sequence.tick(finished);
		}
	}
}
