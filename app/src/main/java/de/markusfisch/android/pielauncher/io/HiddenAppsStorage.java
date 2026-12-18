package de.markusfisch.android.pielauncher.io;

import android.content.ComponentName;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;

import java.util.HashSet;
import java.util.Iterator;

import de.markusfisch.android.pielauncher.app.PieLauncherApp;
import de.markusfisch.android.pielauncher.content.Database;

public class HiddenAppsStorage {
	// Only access while synchronized on this.
	private final HashSet<ComponentName> componentNames = new HashSet<>();

	private boolean restored = false;

	// Runs on the database executor because restoring may read the
	// database. Indexing queued after this call sees the change.
	public void addAsync(Context context, ComponentName componentName) {
		Context appContext = context.getApplicationContext();
		PieLauncherApp.getDatabase(appContext).execute(() -> {
			// Make sure store() doesn't overwrite what hasn't been
			// restored yet.
			restore(appContext);
			synchronized (this) {
				componentNames.add(componentName);
			}
			store(appContext);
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
				// Make sure store() doesn't overwrite what hasn't been
				// restored yet.
				restore(appContext);
				synchronized (this) {
					componentNames.remove(componentName);
				}
				store(appContext);
			} finally {
				new Handler(Looper.getMainLooper()).post(onDone);
			}
		});
	}

	// Must be called on the database executor.
	public void removeAndStore(Context context, String packageName) {
		// Make sure store() doesn't overwrite what hasn't been restored yet.
		restore(context);
		synchronized (this) {
			for (Iterator<ComponentName> it = componentNames.iterator();
					it.hasNext(); ) {
				if (it.next().getPackageName().equals(packageName)) {
					it.remove();
				}
			}
		}
		store(context);
	}

	public void restore(Context context) {
		synchronized (this) {
			if (restored) {
				return;
			}
		}
		HashSet<ComponentName> snapshot = new HashSet<>();
		PieLauncherApp.getDatabase(context).restoreHiddenApps(snapshot);
		synchronized (this) {
			if (!restored) {
				componentNames.addAll(snapshot);
				restored = true;
			}
		}
	}

	public void store(Context context) {
		Database database = PieLauncherApp.getDatabase(context);
		if (Looper.myLooper() == Looper.getMainLooper()) {
			// Copy on the executor so changes queued before are included.
			database.execute(() -> database.storeHiddenApps(
					copyComponentNames()));
		} else {
			database.storeHiddenApps(copyComponentNames());
		}
	}

	public synchronized HashSet<ComponentName> copyComponentNames() {
		return new HashSet<>(componentNames);
	}
}
