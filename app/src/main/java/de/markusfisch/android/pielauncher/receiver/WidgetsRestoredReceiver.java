package de.markusfisch.android.pielauncher.receiver;

import android.annotation.SuppressLint;
import android.annotation.TargetApi;
import android.appwidget.AppWidgetManager;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;

import de.markusfisch.android.pielauncher.app.PieLauncherApp;
import de.markusfisch.android.pielauncher.content.WidgetHost;

// The system gives the widgets new IDs when it restores them from a backup,
// e.g. on a new device.
public class WidgetsRestoredReceiver extends BroadcastReceiver {
	@SuppressLint("UseRequiresApi")
	@TargetApi(Build.VERSION_CODES.LOLLIPOP)
	@Override
	public void onReceive(Context context, Intent intent) {
		if (!AppWidgetManager.ACTION_APPWIDGET_HOST_RESTORED.equals(
				intent.getAction()) ||
				intent.getIntExtra(AppWidgetManager.EXTRA_HOST_ID,
						WidgetHost.NO_ID) != WidgetHost.HOST_ID) {
			return;
		}
		int[] oldIds = intent.getIntArrayExtra(
				AppWidgetManager.EXTRA_APPWIDGET_OLD_IDS);
		int[] newIds = intent.getIntArrayExtra(
				AppWidgetManager.EXTRA_APPWIDGET_IDS);
		if (oldIds == null || newIds == null ||
				oldIds.length != newIds.length) {
			return;
		}
		PieLauncherApp.getWidgets(context).replaceIds(oldIds, newIds);

		if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) {
			return;
		}
		// Let the widgets know that they're in use again.
		AppWidgetManager manager = AppWidgetManager.getInstance(context);
		if (manager == null) {
			return;
		}
		Bundle options = new Bundle();
		options.putBoolean(
				AppWidgetManager.OPTION_APPWIDGET_RESTORE_COMPLETED, true);
		for (int id : newIds) {
			manager.updateAppWidgetOptions(id, options);
		}
	}
}
