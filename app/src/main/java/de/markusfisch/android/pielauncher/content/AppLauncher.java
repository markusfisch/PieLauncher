package de.markusfisch.android.pielauncher.content;

import android.annotation.SuppressLint;
import android.annotation.TargetApi;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.LauncherActivityInfo;
import android.content.pm.LauncherApps;
import android.content.pm.LauncherUserInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;
import android.os.Process;
import android.os.UserHandle;
import android.os.UserManager;
import android.provider.Settings;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import de.markusfisch.android.pielauncher.R;
import de.markusfisch.android.pielauncher.content.Apps.AppIcon;
import de.markusfisch.android.pielauncher.os.PackageUri;
import de.markusfisch.android.pielauncher.widget.Toaster;

public class AppLauncher {
	public static final boolean HAS_LAUNCHER_APP =
			Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP;

	// Whether a profile is private never changes, so querying it once is
	// enough. Must be cleared when profiles are added or removed because
	// Android may reuse user IDs.
	private static final Map<UserHandle, Boolean> privateProfiles =
			new HashMap<>();

	private static LauncherApps launcherApps;
	private static UserManager userManager;

	public static void clearProfileCache() {
		synchronized (privateProfiles) {
			privateProfiles.clear();
		}
	}

	public static ComponentName getLaunchComponentForPackageName(
			Context context,
			String packageName) {
		Intent intent = getLaunchIntent(context, packageName);
		return intent != null ? intent.getComponent() : null;
	}

	public static boolean launchPackage(Context context, String packageName) {
		Intent intent = getLaunchIntent(context, packageName);
		if (intent != null) {
			context.startActivity(intent);
			return true;
		}
		return false;
	}

	public static Intent getLaunchIntent(Context context, String packageName) {
		PackageManager pm = context.getPackageManager();
		return pm != null ? pm.getLaunchIntentForPackage(packageName) : null;
	}

	public static boolean launchApp(Context context, AppIcon icon) {
		if (Apps.isShortcut(icon)) {
			return launchShortcut(context, icon);
		}
		if (HAS_LAUNCHER_APP) {
			return launchAppWithLauncherApp(context, icon);
		}
		return launchPackage(context, icon.componentName.getPackageName());
	}

	public static void launchAppInfo(Context context, AppIcon icon) {
		if (Apps.isShortcut(icon)) {
			// A pinned shortcut has no app-info page of its own; show the
			// owning app (e.g. the browser that created the PWA) instead.
			launchAppInfo(context, icon.shortcutPackage);
			return;
		}
		if (!HAS_LAUNCHER_APP) {
			launchAppInfo(context, icon.componentName.getPackageName());
			return;
		}
		try {
			getLauncherApps(context).startAppDetailsActivity(
					icon.componentName,
					icon.userHandle,
					icon.rect,
					null);
		} catch (Exception e) {
			// E.g. ActivityNotFoundException or SecurityException if the
			// app or its profile isn't available anymore.
			Toaster.toast(context, R.string.activity_not_enabled);
		}
	}

	public static void launchAppInfo(Context context, String packageName) {
		Intent intent = new Intent(
				Settings.ACTION_APPLICATION_DETAILS_SETTINGS);
		intent.addCategory(Intent.CATEGORY_DEFAULT);
		intent.setData(PackageUri.forPackage(packageName));
		try {
			context.startActivity(intent);
		} catch (Exception e) {
			// Some devices don't have an app details activity.
			Toaster.toast(context, R.string.activity_not_enabled);
		}
	}

	@SuppressLint("UseRequiresApi")
	@TargetApi(Build.VERSION_CODES.LOLLIPOP)
	public static boolean launchAppWithLauncherApp(
			Context context, AppIcon icon) {
		LauncherApps la = getLauncherApps(context);
		UserManager um = getUserManager(context);
		if (icon.componentName == null || icon.userHandle == null) {
			return false;
		}
		try {
			if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
					!um.isUserUnlocked(icon.userHandle) &&
					isPrivateProfile(la, icon.userHandle)) {
				Toaster.toast(context, R.string.user_profile_locked);
				return false;
			}
			la.startMainActivity(
					icon.componentName,
					icon.userHandle,
					icon.rect,
					null);
			return true;
		} catch (Exception e) {
			// The stored component may have changed (e.g. app rotated its
			// activity alias). Try the first launcher activity we can find.
			ComponentName componentName = findEnabledActivity(
					la,
					icon.componentName.getPackageName(),
					icon.userHandle);
			if (componentName == null ||
					componentName.equals(icon.componentName)) {
				Toaster.toast(context, R.string.activity_not_enabled);
				return false;
			}
			icon.componentName = componentName;
			try {
				la.startMainActivity(
						icon.componentName,
						icon.userHandle,
						icon.rect,
						null);
				return true;
			} catch (Exception e2) {
				Toaster.toast(context, R.string.activity_not_enabled);
				return false;
			}
		}
	}

	@SuppressLint("UseRequiresApi")
	@TargetApi(Build.VERSION_CODES.LOLLIPOP)
	public static LauncherApps getLauncherApps(Context context) {
		if (launcherApps == null) {
			launcherApps = (LauncherApps) context.getApplicationContext().getSystemService(
					Context.LAUNCHER_APPS_SERVICE);
		}
		return launcherApps;
	}

	@SuppressLint("UseRequiresApi")
	@TargetApi(Build.VERSION_CODES.LOLLIPOP)
	public static UserManager getUserManager(Context context) {
		if (userManager == null) {
			userManager = (UserManager) context.getApplicationContext().getSystemService(
					Context.USER_SERVICE);
		}
		return userManager;
	}

	@SuppressLint("UseRequiresApi")
	@TargetApi(Build.VERSION_CODES.N)
	public static ComponentName findEnabledActivity(
			LauncherApps la,
			String packageName,
			UserHandle userHandle) {
		// getActivityList() already returns only enabled launcher activities,
		// so an additional isActivityEnabled() check is redundant — and on
		// some ROMs it returns false negatives that skip every result.
		List<LauncherActivityInfo> list =
				getActivityList(la, packageName, userHandle);
		return list.isEmpty() ? null : list.get(0).getComponentName();
	}

	@SuppressLint("UseRequiresApi")
	@TargetApi(Build.VERSION_CODES.LOLLIPOP)
	public static List<LauncherActivityInfo> getActivityList(
			LauncherApps la,
			String packageName,
			UserHandle userHandle) {
		try {
			return la.getActivityList(packageName, userHandle);
		} catch (Exception e) {
			// Throws on some Android versions for private profiles.
			return new ArrayList<>();
		}
	}

	public static List<ResolveInfo> queryLauncherActivities(
			PackageManager pm,
			String packageName) {
		Intent intent = new Intent(Intent.ACTION_MAIN, null);
		intent.addCategory(Intent.CATEGORY_LAUNCHER);
		if (packageName != null) {
			intent.setPackage(packageName);
		}
		return pm.queryIntentActivities(intent, 0);
	}

	// Whether no profile that can be queried has another launcher
	// activity of the same package.
	@SuppressLint("UseRequiresApi")
	@TargetApi(Build.VERSION_CODES.LOLLIPOP)
	public static boolean isOnlyLauncherActivity(
			Context context,
			ComponentName componentName) {
		String packageName = componentName.getPackageName();
		if (!HAS_LAUNCHER_APP) {
			for (ResolveInfo info : queryLauncherActivities(
					context.getPackageManager(), packageName)) {
				if (!componentName.equals(
						Apps.getComponentName(info.activityInfo))) {
					return false;
				}
			}
			return true;
		}
		LauncherApps la = getLauncherApps(context);
		for (UserHandle profile : getProfiles(getUserManager(context))) {
			for (LauncherActivityInfo info :
					getActivityList(la, packageName, profile)) {
				if (!componentName.equals(info.getComponentName())) {
					return false;
				}
			}
		}
		return true;
	}

	// Whether any profile may still have launcher activities of the
	// package. A paused or locked profile can't be queried, so it is
	// assumed to have them.
	@SuppressLint("UseRequiresApi")
	@TargetApi(Build.VERSION_CODES.LOLLIPOP)
	public static boolean mayHavePackageInAnyProfile(
			Context context,
			String packageName) {
		if (!HAS_LAUNCHER_APP) {
			// There is only one profile.
			return false;
		}
		LauncherApps la = getLauncherApps(context);
		UserManager um = getUserManager(context);
		for (UserHandle profile : getProfiles(um)) {
			if (isPrivateProfileLocked(context, profile) ||
					(Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
							!um.isUserUnlocked(profile)) ||
					!getActivityList(la, packageName, profile).isEmpty()) {
				return true;
			}
		}
		return false;
	}

	public static boolean unlockPrivateProfile(
			Context context,
			Runnable onResume) {
		if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) {
			return false;
		}
		UserHandle privateUser = findPrivateProfileUser(context);
		if (privateUser == null) {
			Toaster.toast(context, R.string.private_space_not_available);
			return false;
		}
		if (!isPrivateProfileLocked(context, privateUser)) {
			return false;
		}
		UserManager um = getUserManager(context);
		if (um == null) {
			Toaster.toast(context, R.string.private_space_unlock_failed);
			return false;
		}
		Toaster.toast(context, R.string.private_space_unlocking);
		try {
			um.requestQuietModeEnabled(false, privateUser);
			if (onResume != null) {
				onResume.run();
			}
			return true;
		} catch (SecurityException e) {
			Toaster.toast(context, R.string.private_space_unlock_failed);
		}
		return false;
	}

	public static boolean isPrivateProfileLocked(
			Context context,
			UserHandle userHandle) {
		if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N ||
				userHandle == null) {
			return false;
		}
		UserManager um = getUserManager(context);
		return um != null && um.isQuietModeEnabled(userHandle);
	}

	public static boolean isPrivateProfile(
			LauncherApps la,
			UserHandle userHandle) {
		if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM ||
				la == null || userHandle == null) {
			return false;
		}
		synchronized (privateProfiles) {
			Boolean cached = privateProfiles.get(userHandle);
			if (cached != null) {
				return cached;
			}
		}
		boolean isPrivate;
		try {
			LauncherUserInfo info = la.getLauncherUserInfo(userHandle);
			if (info == null) {
				// Access to this profile may be granted later.
				return false;
			}
			isPrivate = "android.os.usertype.profile.PRIVATE"
					.equals(info.getUserType());
		} catch (Exception e) {
			// Don't cache because this may be a temporary failure.
			return false;
		}
		synchronized (privateProfiles) {
			privateProfiles.put(userHandle, isPrivate);
		}
		return isPrivate;
	}

	public static UserHandle findPrivateProfileUser(Context context) {
		if (!HAS_LAUNCHER_APP) {
			return null;
		}
		LauncherApps la = getLauncherApps(context);
		UserManager um = getUserManager(context);
		for (UserHandle profile : getProfiles(um)) {
			if (isPrivateProfile(la, profile)) {
				return profile;
			}
		}
		return null;
	}

	public static List<UserHandle> getProfiles(UserManager um) {
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP &&
				um != null) {
			List<UserHandle> profiles = um.getUserProfiles();
			if (profiles != null) {
				return profiles;
			}
		}
		return new ArrayList<>();
	}

	@SuppressLint("UseRequiresApi")
	private static boolean launchShortcut(Context context, AppIcon icon) {
		if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N_MR1) {
			return false;
		}
		LauncherApps la = getLauncherApps(context);
		if (la == null || icon.shortcutPackage == null) {
			return false;
		}
		UserHandle user = icon.userHandle != null
				? icon.userHandle
				: Process.myUserHandle();
		try {
			la.startShortcut(icon.shortcutPackage, icon.shortcutId,
					icon.rect, null, user);
			return true;
		} catch (Exception e) {
			// e.g. IllegalStateException when this isn't the default launcher,
			// or ActivityNotFoundException if the shortcut no longer exists.
			Toaster.toast(context, R.string.activity_not_enabled);
			return false;
		}
	}
}
