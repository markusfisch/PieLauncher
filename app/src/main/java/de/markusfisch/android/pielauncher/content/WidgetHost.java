package de.markusfisch.android.pielauncher.content;

import android.appwidget.AppWidgetHost;
import android.content.Context;
import android.os.Build;

import java.util.HashSet;
import java.util.Set;

// There must be only one host because the system sends the updates just
// to the last one that started listening.
public class WidgetHost extends AppWidgetHost {
	// Widgets can only be bound from JELLY_BEAN on.
	public static final boolean SUPPORTED =
			Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN;
	public static final int NO_ID = -1;

	public static final int HOST_ID = 7575;

	// The widget that is being set up in another activity. It's here
	// because the home activity may be recreated in the meantime.
	public int pendingId = NO_ID;

	// A new activity starts before the previous one stops.
	private int listeners;

	public WidgetHost(Context context) {
		super(context, HOST_ID);
	}

	@Override
	public void startListening() {
		if (++listeners > 1) {
			return;
		}
		try {
			super.startListening();
		} catch (RuntimeException e) {
			// The updates of all widgets may be too large for a single
			// transaction. Later updates will come through nevertheless.
		}
	}

	@Override
	public void stopListening() {
		if (--listeners > 0) {
			return;
		}
		try {
			super.stopListening();
		} catch (RuntimeException e) {
			// Nothing to do if the system service is gone.
		}
	}

	// Returns true if the system still has the widget, even if its app isn't
	// available (yet), e.g. because a new device is still being set up.
	public boolean hasWidget(int id) {
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
			for (int existing : getAppWidgetIds()) {
				if (existing == id) {
					return true;
				}
			}
		}
		return false;
	}

	// Release widgets that were never added, e.g. because the app was
	// stopped while a widget was being set up.
	public void deleteUnused(Widgets widgets) {
		if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) {
			return;
		}
		Set<Integer> used = new HashSet<>();
		used.add(pendingId);
		for (Widgets.Widget widget : widgets.getAll()) {
			used.add(widget.id);
		}
		for (int id : getAppWidgetIds()) {
			if (!used.contains(id)) {
				deleteAppWidgetId(id);
			}
		}
	}
}
