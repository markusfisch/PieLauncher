package de.markusfisch.android.pielauncher.content;

import android.annotation.SuppressLint;
import android.annotation.TargetApi;
import android.content.ComponentName;
import android.content.Context;
import android.os.Build;
import android.os.Process;
import android.os.UserHandle;
import android.os.UserManager;

import java.util.Arrays;
import java.util.Objects;

public class LauncherItemKey {
	public final ComponentName componentName;
	public final UserHandle userHandle;

	private final int cachedHashCode;

	public static String flattenToString(
			Context context,
			ComponentName componentName,
			UserHandle userHandle) {
		return userHandle == null
				? componentName.flattenToString()
				: flattenToStringWithUserHandle(context, componentName,
				userHandle);
	}

	public static LauncherItemKey unflattenFromString(
			Context context,
			String s) {
		if (AppLauncher.HAS_LAUNCHER_APP) {
			return unflattenFromStringWithUserHandle(context, s);
		}
		ComponentName componentName = ComponentName.unflattenFromString(s);
		return componentName != null
				? new LauncherItemKey(componentName, null)
				: null;
	}

	public LauncherItemKey(
			ComponentName componentName,
			UserHandle userHandle) {
		this.componentName = componentName;
		this.userHandle = AppLauncher.HAS_LAUNCHER_APP
				? getUserHandle(userHandle)
				: null;
		this.cachedHashCode = Arrays.hashCode(
				new Object[]{componentName, this.userHandle});
	}

	@Override
	public boolean equals(Object o) {
		if (this == o) {
			return true;
		}
		if (!(o instanceof LauncherItemKey)) {
			return false;
		}
		LauncherItemKey key = (LauncherItemKey) o;
		// D8 backports Objects.equals() for older devices.
		return Objects.equals(componentName, key.componentName) &&
				Objects.equals(userHandle, key.userHandle);
	}

	@Override
	public int hashCode() {
		return cachedHashCode;
	}

	@SuppressLint("UseRequiresApi")
	@TargetApi(Build.VERSION_CODES.LOLLIPOP)
	private static UserHandle getUserHandle(UserHandle userHandle) {
		return userHandle == null ? Process.myUserHandle() : userHandle;
	}

	@SuppressLint("UseRequiresApi")
	@TargetApi(Build.VERSION_CODES.LOLLIPOP)
	private static LauncherItemKey unflattenFromStringWithUserHandle(
			Context context,
			String s) {
		int sep = s.indexOf('#');
		if (sep < 0) {
			ComponentName componentName = ComponentName.unflattenFromString(s);
			return componentName != null
					? new LauncherItemKey(componentName, null)
					: null;
		}
		if (sep + 1 >= s.length()) {
			return null;
		}
		ComponentName componentName = ComponentName.unflattenFromString(
				s.substring(0, sep));
		if (componentName == null) {
			return null;
		}
		try {
			long id = Long.parseLong(s.substring(sep + 1));
			UserManager um = getUserManager(context);
			UserHandle userHandle = um != null ? um.getUserForSerialNumber(id) : null;
			return userHandle != null ? new LauncherItemKey(componentName, userHandle) : null;
		} catch (NumberFormatException nfe) {
			return null;
		}
	}

	@SuppressLint("UseRequiresApi")
	@TargetApi(Build.VERSION_CODES.LOLLIPOP)
	private static String flattenToStringWithUserHandle(
			Context context,
			ComponentName componentName,
			UserHandle userHandle) {
		StringBuilder sb = new StringBuilder();
		sb.append(componentName.flattenToString());
		if (!Process.myUserHandle().equals(userHandle)) {
			sb.append("#");
			UserManager um = getUserManager(context);
			// An unknown serial number is dropped when restoring, just
			// like a profile that doesn't exist anymore.
			sb.append(um != null ? um.getSerialNumberForUser(userHandle) : -1L);
		}
		return sb.toString();
	}

	@SuppressLint("UseRequiresApi")
	@TargetApi(Build.VERSION_CODES.LOLLIPOP)
	private static UserManager getUserManager(Context context) {
		return (UserManager) context.getSystemService(Context.USER_SERVICE);
	}
}
