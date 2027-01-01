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

	@Test
	public void replacesEveryIdOnlyOnce() {
		List<Widgets.Widget> widgets = new ArrayList<>();
		widgets.add(new Widgets.Widget(1, .1f, .2f, SIZE, SIZE));
		widgets.add(new Widgets.Widget(2, .3f, .4f, SIZE, SIZE));
		widgets.add(new Widgets.Widget(9, .5f, .6f, SIZE, SIZE));
		Widgets.replaceIds(widgets, new int[]{1, 2}, new int[]{2, 3});
		assertEquals(2, widgets.get(0).id);
		assertEquals(.1f, widgets.get(0).x, DELTA);
		assertEquals(3, widgets.get(1).id);
		assertEquals(.4f, widgets.get(1).y, DELTA);
		assertEquals(9, widgets.get(2).id);
	}

	@Test
	public void newWidgetsDontCoverOthers() {
		int width = AVAILABLE / 2;
		int height = AVAILABLE / 4;
		List<Widgets.Widget> widgets = new ArrayList<>();
		for (int i = 0; i < 3; ++i) {
			widgets.add(place(widgets, width, height));
		}
		for (Widgets.Widget a : widgets) {
			for (Widgets.Widget b : widgets) {
				assertTrue(a == b || areApart(a, b));
			}
		}
	}

	@Test
	public void newWidgetIsAtTheDefaultPositionIfThereIsNoFreeSpace() {
		List<Widgets.Widget> widgets = new ArrayList<>();
		Widgets.Widget first = place(widgets, SIZE, SIZE);
		widgets.add(new Widgets.Widget(1, 0f, 0f, AVAILABLE, AVAILABLE));
		Widgets.Widget covering = place(widgets, SIZE, SIZE);
		assertEquals(first.x, covering.x, DELTA);
		assertEquals(first.y, covering.y, DELTA);
	}

	private static Widgets.Widget place(List<Widgets.Widget> widgets,
			int width, int height) {
		return Widgets.place(widgets, widgets.size(), width, height,
				AVAILABLE, AVAILABLE);
	}

	private static boolean areApart(Widgets.Widget a, Widgets.Widget b) {
		int ax = Widgets.getOffset(a.x, a.width, AVAILABLE);
		int ay = Widgets.getOffset(a.y, a.height, AVAILABLE);
		int bx = Widgets.getOffset(b.x, b.width, AVAILABLE);
		int by = Widgets.getOffset(b.y, b.height, AVAILABLE);
		return ax + a.width <= bx || bx + b.width <= ax ||
				ay + a.height <= by || by + b.height <= ay;
	}
}
