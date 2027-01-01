package de.markusfisch.android.pielauncher.app;

import android.annotation.SuppressLint;
import android.annotation.TargetApi;
import android.app.Application;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.LauncherApps;
import android.os.Build;
import android.os.StrictMode;
import android.os.UserHandle;

import de.markusfisch.android.pielauncher.BuildConfig;
import de.markusfisch.android.pielauncher.content.Apps;
import de.markusfisch.android.pielauncher.content.Database;
import de.markusfisch.android.pielauncher.content.WidgetHost;
import de.markusfisch.android.pielauncher.content.Widgets;
import de.markusfisch.android.pielauncher.graphics.IconPack;
import de.markusfisch.android.pielauncher.os.PackageUri;
import de.markusfisch.android.pielauncher.preference.Preferences;
import de.markusfisch.android.pielauncher.receiver.ConfigurationChangedReceiver;
import de.markusfisch.android.pielauncher.receiver.ManagedProfileEventReceiver;
import de.markusfisch.android.pielauncher.receiver.PackageEventReceiver;

public class PieLauncherApp extends Application {
	public static final Apps apps = new Apps();
	public static final IconPack iconPack = new IconPack();

	private static final ConfigurationChangedReceiver configurationChangedReceiver =
			new ConfigurationChangedReceiver();
	private static final ManagedProfileEventReceiver managedProfileEventReceiver =
			new ManagedProfileEventReceiver();
	private static final PackageEventReceiver packageEventReceiver =
			new PackageEventReceiver();

	private static Preferences prefs;
	private static Database database;
	private static Widgets widgets;
	private static WidgetHost widgetHost;

	// Necessary because PreferenceManager.getDefaultSharedPreferences()
	// requires a context after encrypted storage has been unlocked.
	// The application context may be initialized before that when this
	// app is started at boot, but before the user has (initially) unlocked
	// the device (and encrypted storage with it).
	public static synchronized Preferences getPrefs(Context context) {
		if (prefs == null) {
			prefs = new Preferences(context.getApplicationContext());
		}
		return prefs;
	}

	public static synchronized Database getDatabase(Context context) {
		if (database == null) {
			database = new Database(context.getApplicationContext());
		}
		return database;
	}

	public static synchronized Widgets getWidgets(Context context) {
		if (widgets == null) {
			widgets = new Widgets(context.getApplicationContext());
		}
		return widgets;
	}

	public static synchronized WidgetHost getWidgetHost(Context context) {
		if (widgetHost == null) {
			widgetHost = new WidgetHost(context.getApplicationContext());
		}
		return widgetHost;
	}

	@Override
	public void onCreate() {
		super.onCreate();
		if (BuildConfig.DEBUG) {
			StrictMode.setThreadPolicy(new StrictMode.ThreadPolicy.Builder()
					.detectAll()
					.penaltyLog()
					.build());
			StrictMode.setVmPolicy(new StrictMode.VmPolicy.Builder()
					.detectAll()
					.penaltyLog()
					.build());
		}
		registerConfigurationChangedReceiver();
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
			registerLauncherAppsCallback();
			registerManagedEventReceiver();
		} else {
			registerPackageEventReceiver();
		}
		// Note it's not required to unregister receivers because they
		// need to be there as long as this application is running.
	}

	private void registerPackageEventReceiver() {
		IntentFilter filter = new IntentFilter();
		filter.addAction(Intent.ACTION_PACKAGE_ADDED);
		filter.addAction(Intent.ACTION_PACKAGE_REMOVED);
		filter.addAction(Intent.ACTION_PACKAGE_CHANGED);
		filter.addDataScheme(PackageUri.SCHEME);
		registerReceiver(packageEventReceiver, filter);
	}

	private void registerConfigurationChangedReceiver() {
		configurationChangedReceiver.initialize(this);
		IntentFilter filter = new IntentFilter();
		filter.addAction(Intent.ACTION_CONFIGURATION_CHANGED);
		// Add ACTION_LOCALE_CHANGED even if ACTION_CONFIGURATION_CHANGED
		// includes locale changes to avoid having to filter configuration
		// changes. ACTION_CONFIGURATION_CHANGED is sent for many events
		// and indexing apps should be kept to a minimum.
		filter.addAction(Intent.ACTION_LOCALE_CHANGED);
		registerReceiver(configurationChangedReceiver, filter);
	}

	@SuppressLint("UseRequiresApi")
	@TargetApi(Build.VERSION_CODES.LOLLIPOP)
	private void registerManagedEventReceiver() {
		IntentFilter filter = new IntentFilter();
		filter.addAction(Intent.ACTION_MANAGED_PROFILE_ADDED);
		filter.addAction(Intent.ACTION_MANAGED_PROFILE_REMOVED);
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
			// Sent for all kinds of profiles, e.g. a private space.
			filter.addAction(Intent.ACTION_PROFILE_ADDED);
			filter.addAction(Intent.ACTION_PROFILE_REMOVED);
		}
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.VANILLA_ICE_CREAM) {
			filter.addAction(Intent.ACTION_PROFILE_AVAILABLE);
			filter.addAction(Intent.ACTION_PROFILE_UNAVAILABLE);
		}
		registerReceiver(managedProfileEventReceiver, filter);
	}

	@SuppressLint("UseRequiresApi")
	@TargetApi(Build.VERSION_CODES.LOLLIPOP)
	private void registerLauncherAppsCallback() {
		LauncherApps launcherApps = (LauncherApps) getSystemService(
				LAUNCHER_APPS_SERVICE);
		launcherApps.registerCallback(new LauncherApps.Callback() {
			@Override
			public void onPackageAdded(
					String packageName,
					UserHandle user) {
				apps.updatePackageAsync(PieLauncherApp.this, packageName, user);
			}

			@Override
			public void onPackageChanged(
					String packageName,
					UserHandle user) {
				apps.updatePackageAsync(PieLauncherApp.this, packageName, user);
			}

			@Override
			public void onPackageRemoved(
					String packageName,
					UserHandle user) {
				apps.removePackageAsync(PieLauncherApp.this, packageName,
						user);
			}

			@Override
			public void onPackagesAvailable(
					String[] packageNames,
					UserHandle user,
					boolean replacing) {
				if (!replacing) {
					apps.refreshProfiles(PieLauncherApp.this);
				}
			}

			@Override
			public void onPackagesUnavailable(
					String[] packageNames,
					UserHandle user,
					boolean replacing) {
				if (!replacing) {
					apps.refreshProfiles(PieLauncherApp.this);
				}
			}
		});
	}
}
