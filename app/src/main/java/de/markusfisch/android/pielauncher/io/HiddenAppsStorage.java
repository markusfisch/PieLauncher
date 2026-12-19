package de.markusfisch.android.pielauncher.io;

import android.content.ComponentName;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import de.markusfisch.android.pielauncher.app.PieLauncherApp;
import de.markusfisch.android.pielauncher.content.AppLauncher;
import de.markusfisch.android.pielauncher.content.Database;

public class HiddenAppsStorage {
	private interface Change {
		void apply(HiddenApps hiddenApps);
	}

	// Only access while synchronized on this.
	private final HiddenApps hiddenApps = new HiddenApps();

	private boolean restored = false;

	// Runs on the database executor because restoring may read the
	// database. Indexing queued after this call sees the change.
	public void addAsync(Context context, ComponentName componentName) {
		Context appContext = context.getApplicationContext();
		PieLauncherApp.getDatabase(appContext).execute(() -> {
			boolean hidePackage = AppLauncher.isOnlyLauncherActivity(
					appContext, componentName);
			changeAndStore(appContext,
					apps -> apps.add(componentName, hidePackage));
		});
	}

	// Runs on the database executor like addAsync() and invokes onDone
	// on the UI thread when done.
	public void removeAsync(
			Context context,
			ComponentName componentName,
			Runnable onDone) {
		Context appContext = context.getApplicationContext();
		PieLauncherApp.getDatabase(appContext).execute(() -> {
			try {
				changeAndStore(appContext,
						apps -> apps.remove(componentName));
			} finally {
				new Handler(Looper.getMainLooper()).post(onDone);
			}
		});
	}

	// Must be called on the database executor.
	public void removeAndStore(Context context, String packageName) {
		changeAndStore(context, apps -> apps.removePackage(packageName));
	}

	public void restore(Context context) {
		synchronized (this) {
			if (restored) {
				return;
			}
		}
		HiddenApps snapshot = new HiddenApps();
		PieLauncherApp.getDatabase(context).restoreHiddenApps(snapshot);
		synchronized (this) {
			if (!restored) {
				for (ComponentName componentName :
						snapshot.getComponentNames()) {
					hiddenApps.add(componentName,
							snapshot.hidesPackage(componentName));
				}
				restored = true;
			}
		}
	}

	public void store(Context context) {
		Database database = PieLauncherApp.getDatabase(context);
		if (Database.isMainThread()) {
			// Copy on the executor so changes queued before are included.
			database.execute(() -> database.storeHiddenApps(copy()));
		} else {
			database.storeHiddenApps(copy());
		}
	}

	public synchronized HiddenApps copy() {
		return new HiddenApps(hiddenApps);
	}

	private void changeAndStore(Context context, Change change) {
		// Make sure store() doesn't overwrite what hasn't been restored yet.
		restore(context);
		synchronized (this) {
			change.apply(hiddenApps);
		}
		store(context);
	}
}
