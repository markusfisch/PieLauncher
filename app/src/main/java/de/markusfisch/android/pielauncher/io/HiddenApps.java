package de.markusfisch.android.pielauncher.io;

import android.content.ComponentName;

import java.util.HashSet;
import java.util.Iterator;
import java.util.Set;

// Not thread-safe. HiddenAppsStorage hands out copies.
public class HiddenApps {
	private final HashSet<ComponentName> componentNames = new HashSet<>();
	// Entries that hide all launcher activities of their package, so an
	// app that switches to another one (e.g. to change its icon) stays
	// hidden.
	private final HashSet<ComponentName> packageEntries = new HashSet<>();

	public HiddenApps() {
	}

	public HiddenApps(HiddenApps source) {
		componentNames.addAll(source.componentNames);
		packageEntries.addAll(source.packageEntries);
	}

	public Set<ComponentName> getComponentNames() {
		return componentNames;
	}

	public boolean hidesPackage(ComponentName componentName) {
		return packageEntries.contains(componentName);
	}

	public boolean contains(ComponentName componentName) {
		if (componentNames.contains(componentName)) {
			return true;
		}
		String packageName = componentName.getPackageName();
		for (ComponentName entry : packageEntries) {
			if (entry.getPackageName().equals(packageName)) {
				return true;
			}
		}
		return false;
	}

	public void add(ComponentName componentName, boolean hidePackage) {
		componentNames.add(componentName);
		if (hidePackage) {
			packageEntries.add(componentName);
		} else {
			packageEntries.remove(componentName);
		}
	}

	public void remove(ComponentName componentName) {
		componentNames.remove(componentName);
		packageEntries.remove(componentName);
	}

	public void removePackage(String packageName) {
		for (Iterator<ComponentName> it = componentNames.iterator();
				it.hasNext(); ) {
			ComponentName componentName = it.next();
			if (componentName.getPackageName().equals(packageName)) {
				it.remove();
				packageEntries.remove(componentName);
			}
		}
	}
}
