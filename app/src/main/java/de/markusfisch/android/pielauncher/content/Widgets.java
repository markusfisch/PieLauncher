package de.markusfisch.android.pielauncher.content;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

// The widgets on the home screen and where they are.
public class Widgets {
	public static final class Widget {
		public final int id;

		// Share of the free space before the widget, from 0 to 1. So a
		// widget at an edge stays there in every orientation.
		public float x;
		public float y;
		// In density-independent pixels.
		public int width;
		public int height;

		public Widget(int id, float x, float y, int width, int height) {
			this.id = id;
			this.x = x;
			this.y = y;
			this.width = width;
			this.height = height;
		}
	}

	private static final String NAME = "widgets";
	private static final String WIDGETS = "widgets";
	private static final String WIDGET_SEPARATOR = ";";
	private static final String VALUE_SEPARATOR = ",";
	private static final float DEFAULT_X = .5f;
	private static final float DEFAULT_Y = .25f;

	private final List<Widget> widgets = new ArrayList<>();
	private final SharedPreferences preferences;

	public Widgets(Context context) {
		preferences = context.getSharedPreferences(NAME,
				Context.MODE_PRIVATE);
		widgets.addAll(parse(preferences.getString(WIDGETS, "")));
	}

	public List<Widget> getAll() {
		return widgets;
	}

	public void add(int id, int width, int height,
			int availableWidth, int availableHeight) {
		widgets.add(place(widgets, id, width, height,
				availableWidth, availableHeight));
		store();
	}

	public void replaceIds(int[] oldIds, int[] newIds) {
		replaceIds(widgets, oldIds, newIds);
		store();
	}

	public void remove(Widget widget) {
		widgets.remove(widget);
		store();
	}

	public void store() {
		preferences.edit().putString(WIDGETS, format(widgets)).apply();
	}

	public static int getOffset(float share, int size, int available) {
		return Math.round(share * Math.max(0, available - size));
	}

	// Returns the given share if there's no free space to take a share of.
	public static float getShare(int offset, int size, int available,
			float share) {
		int free = available - size;
		return free > 0
				? Math.max(0f, Math.min(1f, (float) offset / free))
				: share;
	}

	static void replaceIds(List<Widget> widgets, int[] oldIds, int[] newIds) {
		for (int i = 0, l = widgets.size(); i < l; ++i) {
			Widget widget = widgets.get(i);
			for (int j = 0; j < oldIds.length; ++j) {
				if (oldIds[j] == widget.id) {
					widgets.set(i, new Widget(newIds[j], widget.x, widget.y,
							widget.width, widget.height));
					break;
				}
			}
		}
	}

	// Creates a widget where it doesn't cover another one. If there's no
	// such place, it's put at the default position. All sizes are in
	// density-independent pixels.
	static Widget place(List<Widget> widgets, int id, int width, int height,
			int availableWidth, int availableHeight) {
		Widget widget = new Widget(id, DEFAULT_X, DEFAULT_Y, width, height);
		// A free place is always next to another widget or at an edge.
		List<Float> xs = new ArrayList<>();
		List<Float> ys = new ArrayList<>();
		xs.add(DEFAULT_X);
		ys.add(DEFAULT_Y);
		for (Widget other : widgets) {
			int left = getOffset(other.x, other.width, availableWidth);
			int top = getOffset(other.y, other.height, availableHeight);
			addShare(xs, left + other.width, width, availableWidth);
			addShare(xs, left - width, width, availableWidth);
			addShare(ys, top + other.height, height, availableHeight);
			addShare(ys, top - height, height, availableHeight);
		}
		Collections.addAll(xs, 0f, 1f);
		Collections.addAll(ys, 0f, 1f);
		for (float y : ys) {
			for (float x : xs) {
				widget.x = x;
				widget.y = y;
				if (!overlapsAny(widget, widgets, availableWidth,
						availableHeight)) {
					return widget;
				}
			}
		}
		widget.x = DEFAULT_X;
		widget.y = DEFAULT_Y;
		return widget;
	}

	private static void addShare(List<Float> shares, int offset, int size,
			int available) {
		if (offset >= 0 && offset + size <= available) {
			shares.add(getShare(offset, size, available, 0f));
		}
	}

	private static boolean overlapsAny(Widget widget, List<Widget> widgets,
			int availableWidth, int availableHeight) {
		for (Widget other : widgets) {
			if (overlaps(widget.x, widget.width, other.x, other.width,
					availableWidth) &&
					overlaps(widget.y, widget.height, other.y, other.height,
							availableHeight)) {
				return true;
			}
		}
		return false;
	}

	private static boolean overlaps(float shareA, int sizeA,
			float shareB, int sizeB, int available) {
		int a = getOffset(shareA, sizeA, available);
		int b = getOffset(shareB, sizeB, available);
		return a < b + sizeB && b < a + sizeA;
	}

	static String format(List<Widget> widgets) {
		StringBuilder sb = new StringBuilder();
		for (Widget widget : widgets) {
			if (sb.length() > 0) {
				sb.append(WIDGET_SEPARATOR);
			}
			sb.append(widget.id).append(VALUE_SEPARATOR)
					.append(widget.x).append(VALUE_SEPARATOR)
					.append(widget.y).append(VALUE_SEPARATOR)
					.append(widget.width).append(VALUE_SEPARATOR)
					.append(widget.height);
		}
		return sb.toString();
	}

	static List<Widget> parse(String s) {
		List<Widget> widgets = new ArrayList<>();
		for (String entry : s.split(WIDGET_SEPARATOR)) {
			String[] values = entry.split(VALUE_SEPARATOR);
			if (values.length != 5) {
				continue;
			}
			try {
				widgets.add(new Widget(
						Integer.parseInt(values[0]),
						Float.parseFloat(values[1]),
						Float.parseFloat(values[2]),
						Integer.parseInt(values[3]),
						Integer.parseInt(values[4])));
			} catch (NumberFormatException e) {
				// Skip the broken entry.
			}
		}
		return widgets;
	}
}
