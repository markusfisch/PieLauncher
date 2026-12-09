package de.markusfisch.android.pielauncher.content;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class FrecencyTest {
	private static final long NOW = 1_000_000_000_000L;
	private static final double DELTA = 1e-9;

	@Test
	public void unusedAppsHaveNoScore() {
		assertEquals(0d, Frecency.getScore(0d, NOW, NOW), DELTA);
		assertEquals(0d, Frecency.getScore(5d, 0L, NOW), DELTA);
	}

	@Test
	public void scoreHalvesEveryHalfLife() {
		assertEquals(4d, Frecency.getScore(4d, NOW, NOW), DELTA);
		assertEquals(2d, Frecency.getScore(4d,
				NOW - Frecency.HALF_LIFE_MILLIS, NOW), DELTA);
		assertEquals(1d, Frecency.getScore(4d,
				NOW - 2 * Frecency.HALF_LIFE_MILLIS, NOW), DELTA);
	}

	@Test
	public void scoreDoesNotGrowForFutureTimestamps() {
		assertEquals(4d, Frecency.getScore(4d, NOW + 1000L, NOW), DELTA);
	}

	@Test
	public void launchAddsOneToDecayedScore() {
		assertEquals(1d, Frecency.addLaunch(0d, 0L, NOW), DELTA);
		assertEquals(3d, Frecency.addLaunch(4d,
				NOW - Frecency.HALF_LIFE_MILLIS, NOW), DELTA);
	}

	@Test
	public void higherScoreComesFirst() {
		assertTrue(Frecency.compare(2d, NOW, 1d, NOW, NOW) < 0);
		assertTrue(Frecency.compare(1d, NOW, 2d, NOW, NOW) > 0);
		assertEquals(0, Frecency.compare(1d, NOW, 1d, NOW, NOW));
	}

	@Test
	public void recentLaunchBeatsOldHigherScore() {
		long old = NOW - 4 * Frecency.HALF_LIFE_MILLIS;
		// 8 halved four times is 0.5.
		assertTrue(Frecency.compare(1d, NOW, 8d, old, NOW) < 0);
	}
}
