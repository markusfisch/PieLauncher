package de.markusfisch.android.pielauncher.content;

import org.junit.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.Assert.assertEquals;

public class SearchPickTest {
	private static final long NOW = 1_000_000_000_000L;
	private static final double DELTA = 1e-9;

	@Test
	public void keyIsTrimmedAndLowerCase() {
		assertEquals("fire fox", SearchPick.getKey("  Fire Fox "));
		assertEquals("", SearchPick.getKey(null));
		assertEquals("", SearchPick.getKey("   "));
	}

	@Test
	public void noPicksOrEmptyKeyHaveNoScore() {
		assertEquals(0d, SearchPick.getScore(null, "f", NOW), DELTA);
		assertEquals(0d, SearchPick.getScore(picks("fir", 1d, NOW), "",
				NOW), DELTA);
	}

	@Test
	public void picksMatchByPrefix() {
		Map<String, SearchPick> picks = picks("fir", 1d, NOW);
		assertEquals(1d, SearchPick.getScore(picks, "f", NOW), DELTA);
		assertEquals(1d, SearchPick.getScore(picks, "fir", NOW), DELTA);
		assertEquals(0d, SearchPick.getScore(picks, "fire", NOW), DELTA);
		assertEquals(0d, SearchPick.getScore(picks, "i", NOW), DELTA);
	}

	@Test
	public void scoresOfMatchingPicksAreSummed() {
		Map<String, SearchPick> picks = picks("fir", 1d, NOW);
		picks.put("fil", new SearchPick(2d, NOW));
		picks.put("mail", new SearchPick(4d, NOW));
		assertEquals(3d, SearchPick.getScore(picks, "fi", NOW), DELTA);
	}

	@Test
	public void picksDecayAndExpire() {
		long halfLifeAgo = NOW - Frecency.HALF_LIFE_MILLIS;
		assertEquals(1d, SearchPick.getScore(
				picks("fir", 2d, halfLifeAgo), "f", NOW), DELTA);
		long expired = NOW - SearchPick.MAX_AGE_MILLIS - 1L;
		assertEquals(0d, SearchPick.getScore(
				picks("fir", 2d, expired), "f", NOW), DELTA);
	}

	private static Map<String, SearchPick> picks(
			String key,
			double score,
			long updatedAt) {
		Map<String, SearchPick> picks = new HashMap<>();
		picks.put(key, new SearchPick(score, updatedAt));
		return picks;
	}
}
