package de.markusfisch.android.pielauncher.content;

import org.junit.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class WidgetsTest {
	private static final float DELTA = .001f;
	private static final int SIZE = 200;
	private static final int AVAILABLE = 1000;

	@Test
	public void restoresStoredWidgets() {
		List<Widgets.Widget> widgets = new ArrayList<>();
		widgets.add(new Widgets.Widget(7, .25f, 1f, 110, 40));
		widgets.add(new Widgets.Widget(8, 0f, .5f, 250, 180));
		List<Widgets.Widget> restored = Widgets.parse(
				Widgets.format(widgets));
		assertEquals(widgets.size(), restored.size());
		for (int i = 0; i < widgets.size(); ++i) {
			Widgets.Widget expected = widgets.get(i);
			Widgets.Widget actual = restored.get(i);
			assertEquals(expected.id, actual.id);
			assertEquals(expected.x, actual.x, DELTA);
			assertEquals(expected.y, actual.y, DELTA);
			assertEquals(expected.width, actual.width);
			assertEquals(expected.height, actual.height);
		}
	}

	@Test
	public void skipsBrokenEntries() {
		assertTrue(Widgets.parse("").isEmpty());
		assertEquals(1, Widgets.parse("x,0,0,1,1;1,2;3,0,0,1,1").size());
	}

	@Test
	public void widgetAtAnEdgeStaysThere() {
		assertEquals(0, Widgets.getOffset(0f, SIZE, AVAILABLE));
		assertEquals(AVAILABLE - SIZE,
				Widgets.getOffset(1f, SIZE, AVAILABLE));
	}

	@Test
	public void shareIsTheInverseOfOffset() {
		int offset = 300;
		float share = Widgets.getShare(offset, SIZE, AVAILABLE, 0f);
		assertEquals(offset, Widgets.getOffset(share, SIZE, AVAILABLE));
	}

	@Test
	public void shareIsLimitedAndKeptWithoutFreeSpace() {
		float kept = .3f;
		assertEquals(0f, Widgets.getShare(-1, SIZE, AVAILABLE, kept), DELTA);
		assertEquals(1f, Widgets.getShare(AVAILABLE, SIZE, AVAILABLE, kept),
				DELTA);
		assertEquals(kept, Widgets.getShare(1, SIZE, SIZE, kept), DELTA);
	}
}
