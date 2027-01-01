package de.markusfisch.android.pielauncher.activity;

import android.annotation.SuppressLint;
import android.annotation.TargetApi;
import android.app.Activity;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.os.Build;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import de.markusfisch.android.pielauncher.R;
import de.markusfisch.android.pielauncher.adapter.WidgetProviderAdapter;
import de.markusfisch.android.pielauncher.app.PieLauncherApp;
import de.markusfisch.android.pielauncher.content.WidgetHost;
import de.markusfisch.android.pielauncher.widget.Dialog;
import de.markusfisch.android.pielauncher.widget.Toaster;

// Lets the user pick a widget, asks for the permission to show it, and
// opens its settings if it has some.
@SuppressLint("UseRequiresApi")
@TargetApi(Build.VERSION_CODES.JELLY_BEAN)
class WidgetPicker {
	interface Listener {
		void onWidgetPicked(int id);
	}

	private static final int REQUEST_BIND = 1;
	private static final int REQUEST_CONFIGURE = 2;

	private final Activity activity;
	private final WidgetHost host;
	private final AppWidgetManager manager;
	private final Listener listener;

	WidgetPicker(Activity activity, Listener listener) {
		this.activity = activity;
		this.listener = listener;
		host = PieLauncherApp.getWidgetHost(activity);
		manager = AppWidgetManager.getInstance(activity);
	}

	void show() {
		WidgetProviderAdapter adapter = new WidgetProviderAdapter(activity,
				getProviders());
		Dialog.newDialog(activity)
				.setTitle(R.string.add_widget)
				.setAdapter(adapter, (dialog, which) -> {
					WidgetProviderAdapter.Provider provider =
							adapter.getItem(which);
					if (provider != null) {
						bind(provider.info);
					}
				})
				.show();
	}

	// Returns true if the result was for this class.
	boolean onActivityResult(int requestCode, int resultCode) {
		if (requestCode != REQUEST_BIND && requestCode != REQUEST_CONFIGURE) {
			return false;
		}
		if (host.pendingId == WidgetHost.NO_ID) {
			return true;
		}
		if (resultCode != Activity.RESULT_OK) {
			cancel();
		} else if (requestCode == REQUEST_BIND) {
			configure();
		} else {
			finish();
		}
		return true;
	}

	private List<WidgetProviderAdapter.Provider> getProviders() {
		PackageManager pm = activity.getPackageManager();
		List<WidgetProviderAdapter.Provider> providers = new ArrayList<>();
		for (AppWidgetProviderInfo info : manager.getInstalledProviders()) {
			if (!isForHomeScreen(info)) {
				continue;
			}
			try {
				ApplicationInfo app = pm.getApplicationInfo(
						info.provider.getPackageName(), 0);
				providers.add(new WidgetProviderAdapter.Provider(info,
						pm.getApplicationLabel(app).toString(),
						getLabel(info, pm),
						pm.getApplicationIcon(app)));
			} catch (PackageManager.NameNotFoundException e) {
				// Has just been removed.
			}
		}
		Collections.sort(providers, (left, right) -> {
			int result = left.appName.compareToIgnoreCase(right.appName);
			return result != 0
					? result
					: left.name.compareToIgnoreCase(right.name);
		});
		return providers;
	}

	private static boolean isForHomeScreen(AppWidgetProviderInfo info) {
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
				(info.widgetFeatures & AppWidgetProviderInfo
						.WIDGET_FEATURE_HIDE_FROM_PICKER) != 0) {
			return false;
		}
		return Build.VERSION.SDK_INT < Build.VERSION_CODES.JELLY_BEAN_MR1 ||
				(info.widgetCategory & AppWidgetProviderInfo
						.WIDGET_CATEGORY_HOME_SCREEN) != 0;
	}

	@SuppressWarnings("deprecation")
	private static String getLabel(AppWidgetProviderInfo info,
			PackageManager pm) {
		String label = Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP
				? info.loadLabel(pm)
				: info.label;
		return label == null ? "" : label;
	}

	private void bind(AppWidgetProviderInfo info) {
		host.pendingId = host.allocateAppWidgetId();
		if (manager.bindAppWidgetIdIfAllowed(host.pendingId, info.provider)) {
			configure();
			return;
		}
		Intent intent = new Intent(AppWidgetManager.ACTION_APPWIDGET_BIND);
		intent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, host.pendingId);
		intent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_PROVIDER,
				info.provider);
		try {
			activity.startActivityForResult(intent, REQUEST_BIND);
		} catch (RuntimeException e) {
			fail();
		}
	}

	private void configure() {
		AppWidgetProviderInfo info = manager.getAppWidgetInfo(host.pendingId);
		if (info == null) {
			fail();
			return;
		}
		if (info.configure == null || isConfigurationOptional(info)) {
			finish();
			return;
		}
		try {
			if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
				host.startAppWidgetConfigureActivityForResult(activity,
						host.pendingId, 0, REQUEST_CONFIGURE, null);
			} else {
				Intent intent = new Intent(
						AppWidgetManager.ACTION_APPWIDGET_CONFIGURE);
				intent.setComponent(info.configure);
				intent.putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,
						host.pendingId);
				activity.startActivityForResult(intent, REQUEST_CONFIGURE);
			}
		} catch (RuntimeException e) {
			fail();
		}
	}

	private static boolean isConfigurationOptional(
			AppWidgetProviderInfo info) {
		if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
			return false;
		}
		int optional = AppWidgetProviderInfo.WIDGET_FEATURE_RECONFIGURABLE |
				AppWidgetProviderInfo.WIDGET_FEATURE_CONFIGURATION_OPTIONAL;
		return (info.widgetFeatures & optional) == optional;
	}

	private void finish() {
		int id = host.pendingId;
		host.pendingId = WidgetHost.NO_ID;
		listener.onWidgetPicked(id);
	}

	private void cancel() {
		host.deleteAppWidgetId(host.pendingId);
		host.pendingId = WidgetHost.NO_ID;
	}

	private void fail() {
		cancel();
		Toaster.toast(activity, R.string.cannot_add_widget);
	}
}
