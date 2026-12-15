package com.fernsehheft.replayed.core.playback;

/**
 * Playback position, speed and pause state of a replay.
 *
 * <p>The position is measured in frames (ticks) and may be fractional when playing slower or faster
 * than normal speed. The platform advances the timeline once per client tick; rendering then
 * interpolates between the previous and the current position like vanilla does for entities.
 */
public final class PlaybackTimeline {
	/** Selectable playback speeds, slowest first. */
	public static final float[] SPEEDS = {0.25F, 0.5F, 1.0F, 2.0F};

	private final int frameCount;
	private double position;
	private float speed = 1.0F;
	private boolean paused;

	public PlaybackTimeline(int frameCount) {
		this.frameCount = Math.max(1, frameCount);
	}

	/** Advances the playback by one client tick. Does nothing while paused or finished. */
	public void tick() {
		if (!paused && !isFinished()) {
			position = Math.min(lastFrame(), position + speed);
		}
	}

	public double position() {
		return position;
	}

	public int frameCount() {
		return frameCount;
	}

	public int lastFrame() {
		return frameCount - 1;
	}

	/** Progress in [0, 1]. */
	public double progress() {
		return frameCount <= 1 ? 1.0 : position / lastFrame();
	}

	public boolean isFinished() {
		return position >= lastFrame();
	}

	public boolean isPaused() {
		return paused;
	}

	public void setPaused(boolean paused) {
		this.paused = paused;
	}

	public void togglePaused() {
		paused = !paused;
	}

	public float speed() {
		return speed;
	}

	public void setSpeed(float speed) {
		this.speed = Math.max(0.01F, speed);
	}

	/** Moves to the next entry of {@link #SPEEDS}, wrapping around after the fastest one. */
	public void cycleSpeed() {
		for (int i = 0; i < SPEEDS.length; i++) {
			if (SPEEDS[i] > speed + 1.0E-4F) {
				speed = SPEEDS[i];
				return;
			}
		}
		speed = SPEEDS[0];
	}

	/**
	 * Steps to the next slower ({@code direction < 0}) or faster ({@code direction > 0}) entry of
	 * {@link #SPEEDS}, stopping at the ends.
	 */
	public void stepSpeed(int direction) {
		int current = 0;
		for (int i = 0; i < SPEEDS.length; i++) {
			if (Math.abs(SPEEDS[i] - speed) < Math.abs(SPEEDS[current] - speed)) {
				current = i;
			}
		}
		int next = Math.max(0, Math.min(SPEEDS.length - 1, current + Integer.signum(direction)));
		speed = SPEEDS[next];
	}

	/** Jumps to the given frame position (clamped). */
	public void seek(double framePosition) {
		position = Math.max(0.0, Math.min(lastFrame(), framePosition));
	}

	/** Jumps to the given progress in [0, 1]. */
	public void seekProgress(double progress) {
		seek(progress * lastFrame());
	}

	public void restart() {
		position = 0.0;
		paused = false;
	}
}
