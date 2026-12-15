package com.fernsehheft.replayed.core.playback;

import com.fernsehheft.replayed.core.config.TransitionStyle;

/**
 * Order and timing of everything that happens after a death:
 *
 * <pre>
 *   INTRO_COVER  -> the current view is covered (fade, flash, blink)
 *   INTRO_REVEAL -> the replay is revealed (or rewound, for {@link TransitionStyle#REWIND})
 *   PLAYING      -> the replay plays
 *   END_HOLD     -> the last frame stays visible for a moment
 *   OUTRO_COVER  -> the replay is covered
 *   OUTRO_REVEAL -> the respawn screen is revealed
 *   DONE
 * </pre>
 *
 * Phases of zero length are skipped. Only {@link #PLAYING} waits for the playback to finish; every
 * other phase has a fixed length in ticks. Rendering uses {@link #progress(float)} with the partial
 * tick so animations stay smooth at any frame rate.
 */
public final class ReplaySequence {
	public enum Phase {
		INTRO_COVER,
		INTRO_REVEAL,
		PLAYING,
		END_HOLD,
		OUTRO_COVER,
		OUTRO_REVEAL,
		DONE
	}

	private static final int END_HOLD_TICKS = 15;

	private final TransitionStyle intro;
	private final TransitionStyle outro;
	private final int introTicks;
	private final int outroTicks;

	private Phase phase;
	private int ticksInPhase;

	public ReplaySequence(TransitionStyle intro, int introTicks, TransitionStyle outro, int outroTicks) {
		this.intro = intro == null ? TransitionStyle.NONE : intro;
		this.outro = outro == null || !outro.usableAsOutro() ? TransitionStyle.NONE : outro;
		this.introTicks = Math.max(0, introTicks);
		this.outroTicks = Math.max(0, outroTicks);
		enter(Phase.INTRO_COVER);
	}

	/**
	 * Advances by one tick.
	 *
	 * @param playbackFinished whether the replay has reached its last frame
	 */
	public void tick(boolean playbackFinished) {
		if (phase == Phase.DONE) {
			return;
		}
		ticksInPhase++;
		if (phase == Phase.PLAYING) {
			if (playbackFinished) {
				enter(Phase.END_HOLD);
			}
		} else if (ticksInPhase >= length(phase)) {
			enter(Phase.values()[phase.ordinal() + 1]);
		}
	}

	/** Leaves the replay early: continues with the outro unless it is already running. */
	public void skipToOutro() {
		if (phase.ordinal() < Phase.OUTRO_COVER.ordinal()) {
			enter(Phase.OUTRO_COVER);
		}
	}

	/**
	 * Returns from the short hold at the end back to playing, for example after the viewer scrubbed
	 * back or restarted the replay.
	 */
	public void resumePlaying() {
		if (phase == Phase.END_HOLD) {
			phase = Phase.PLAYING;
			ticksInPhase = 0;
		}
	}

	/** Whether the viewer may control playback (pause, seek, camera) in the current phase. */
	public boolean acceptsControls() {
		return phase == Phase.PLAYING || phase == Phase.END_HOLD;
	}

	/** Ends the sequence immediately. */
	public void finish() {
		phase = Phase.DONE;
		ticksInPhase = 0;
	}

	public Phase phase() {
		return phase;
	}

	public TransitionStyle intro() {
		return intro;
	}

	public TransitionStyle outro() {
		return outro;
	}

	/** The style of the transition that is currently running, or {@code NONE}. */
	public TransitionStyle activeStyle() {
		return switch (phase) {
			case INTRO_COVER, INTRO_REVEAL -> intro;
			case OUTRO_COVER, OUTRO_REVEAL -> outro;
			default -> TransitionStyle.NONE;
		};
	}

	/** Whether the replay world (ghosts and replay camera) is visible in the current phase. */
	public boolean showsReplay() {
		return phase.ordinal() >= Phase.INTRO_REVEAL.ordinal() && phase.ordinal() <= Phase.OUTRO_COVER.ordinal();
	}

	/** Progress through the current phase in [0, 1]. */
	public float progress(float partialTick) {
		int length = length(phase);
		if (length <= 0) {
			return 1.0F;
		}
		return Math.max(0.0F, Math.min(1.0F, (ticksInPhase + partialTick) / length));
	}

	/**
	 * How much of the screen the transition covers, from 0 (nothing) to 1 (fully covered). Rises
	 * while covering and falls while revealing, eased so motion starts and ends softly.
	 */
	public float cover(float partialTick) {
		float p = smoothstep(progress(partialTick));
		return switch (phase) {
			case INTRO_COVER, OUTRO_COVER -> p;
			case INTRO_REVEAL -> intro == TransitionStyle.REWIND ? 0.0F : 1.0F - p;
			case OUTRO_REVEAL -> 1.0F - p;
			default -> 0.0F;
		};
	}

	/** Number of ticks the given phase lasts, or -1 if it waits for something else. */
	public int length(Phase of) {
		return switch (of) {
			case INTRO_COVER -> intro == TransitionStyle.NONE || intro == TransitionStyle.REWIND ? 0 : introTicks / 2;
			case INTRO_REVEAL -> switch (intro) {
				case NONE -> 0;
				case REWIND -> introTicks;
				default -> introTicks - introTicks / 2;
			};
			case PLAYING, DONE -> -1;
			case END_HOLD -> END_HOLD_TICKS;
			case OUTRO_COVER -> outro == TransitionStyle.NONE ? 0 : outroTicks / 2;
			case OUTRO_REVEAL -> outro == TransitionStyle.NONE ? 0 : outroTicks - outroTicks / 2;
		};
	}

	private void enter(Phase next) {
		Phase target = next;
		while (target != Phase.DONE && target != Phase.PLAYING && length(target) == 0) {
			target = Phase.values()[target.ordinal() + 1];
		}
		phase = target;
		ticksInPhase = 0;
	}

	public static float smoothstep(float t) {
		float x = Math.max(0.0F, Math.min(1.0F, t));
		return x * x * (3.0F - 2.0F * x);
	}
}
