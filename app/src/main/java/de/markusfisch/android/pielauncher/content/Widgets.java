package de.markusfisch.android.pielauncher.content;

import android.content.Context;
import android.content.SharedPreferences;

import java.util.ArrayList;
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

	public boolean isEmpty() {
		return widgets.isEmpty();
	}

	public void add(Widget widget) {
		widgets.add(widget);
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
