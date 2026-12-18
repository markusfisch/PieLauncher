package de.markusfisch.android.pielauncher.content;

import android.content.Context;
import android.os.UserHandle;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import de.markusfisch.android.pielauncher.app.PieLauncherApp;
import de.markusfisch.android.pielauncher.content.Apps.AppIcon;
import de.markusfisch.android.pielauncher.preference.Preferences;

public class AppSearch {
	// A query starting with this searches the private space only.
	public static final String PRIVATE_SPACE_PREFIX = ".";

	public static final Comparator<AppIcon> appLabelComparator = (left, right) -> {
		// Fast enough to do it for every comparison.
		// Otherwise, if defaultLocale was a permanent field outside
		// this scope, we'd need to listen for configuration changes
		// because the locale may change.
		Locale defaultLocale = Locale.getDefault();
		// compareToIgnoreCase() does not take locale into account.
		int result = left.label.toLowerCase(defaultLocale).compareTo(
				right.label.toLowerCase(defaultLocale));
		return result == 0 && left.userHandle != null && right.userHandle != null
				? Integer.compare(left.userHandle.hashCode(),
						right.userHandle.hashCode())
				: result;
	};

	public static String getSubject(
			int item,
			AppIcon appIcon,
			Locale defaultLocale) {
		if (item == Preferences.SEARCH_PARAMETER_PACKAGE_NAME) {
			return appIcon.componentName.getPackageName()
					.toLowerCase(defaultLocale);
		}
		return appIcon.label.toLowerCase(defaultLocale);
	}

	public static int hammingDistance(String a, String b, int l) {
		int count = 0;
		for (int i = 0; i < l; ++i) {
			if (a.charAt(i) != b.charAt(i)) {
				++count;
			}
		}
		return count;
	}

	public static class HammingHit {
		public final int distance;
		public final AppIcon appIcon;

		HammingHit(int distance, AppIcon appIcon) {
			this.distance = distance;
			this.appIcon = appIcon;
		}
	}

	public static List<AppIcon> filterAppsBy(
			Apps repo,
			Context context,
			String query) {
		Preferences prefs = PieLauncherApp.getPrefs(context);
		return filterAppsBy(repo, context, query, prefs, prefs.getAppSorting());
	}

	public static List<AppIcon> filterAppsByFrecency(
			Apps repo,
			Context context) {
		Preferences prefs = PieLauncherApp.getPrefs(context);
		return filterAppsBy(repo, context, null, prefs,
				Preferences.APP_SORT_FRECENCY);
	}

	private static List<AppIcon> filterAppsBy(
			Apps repo,
			Context context,
			String query,
			Preferences prefs,
			int appSorting) {
		// Don't wait for indexing because the apps are only ever replaced
		// as a whole on the UI thread, so they're always consistent.
		UserHandle privateUser = AppLauncher.findPrivateProfileUser(context);
		boolean privateOnly = false;

		String pickKey = prefs.rememberSearchPicks()
				? SearchPick.getKey(query)
				: "";
		query = query == null ? "" : query.trim();
		if (privateUser != null && query.startsWith(PRIVATE_SPACE_PREFIX)) {
			query = query.substring(PRIVATE_SPACE_PREFIX.length());
			if (AppLauncher.isPrivateProfileLocked(context, privateUser)) {
				if (AppLauncher.unlockPrivateProfile(context, () -> {
					Apps.UpdateListener listener = repo.getUpdateListener();
					if (listener != null) {
						listener.onShowAllAppsOnResume();
					}
				})) {
					return null;
				}
			} else {
				privateOnly = true;
			}
		}

		Locale defaultLocale = Locale.getDefault();
		query = query.toLowerCase(defaultLocale);

		int strategy = prefs.getSearchStrictness();
		long now = System.currentTimeMillis();
		Comparator<AppIcon> appComparator = getAppComparator(
				appSorting, now);
		ArrayList<AppIcon> list = new ArrayList<>();
		ArrayList<AppSearch.HammingHit> hamming = new ArrayList<>();

		if (query.isEmpty()) {
			for (AppIcon appIcon : repo.apps.values()) {
				if (inProfile(appIcon.userHandle, privateUser, privateOnly)) {
					list.add(appIcon);
				}
			}
			switch (prefs.excludePie()) {
				case Preferences.EXCLUDE_PIE_ALL:
					list.removeAll(new HashSet<>(repo.menuSecondary));
					// Fall through.
				case Preferences.EXCLUDE_PIE_PRIMARY:
					list.removeAll(new HashSet<>(repo.menuPrimary));
					break;
			}
		} else {
			int item = prefs.getSearchParameter();
			for (Map.Entry<LauncherItemKey, AppIcon> entry : repo.apps.entrySet()) {
				AppIcon appIcon = entry.getValue();
				if (!inProfile(appIcon.userHandle, privateUser, privateOnly)) {
					continue;
				}
				String subject = AppSearch.getSubject(item, appIcon, defaultLocale);
				boolean add = false;
				switch (strategy) {
					// HAMMING includes CONTAINS for historical reasons.
					case Preferences.SEARCH_STRICTNESS_HAMMING:
					case Preferences.SEARCH_STRICTNESS_CONTAINS:
						add = subject.contains(query);
						break;
					case Preferences.SEARCH_STRICTNESS_STARTS_WITH:
						add = subject.startsWith(query);
						break;
				}
				if (add) {
					list.add(appIcon);
				} else {
					int min = Math.min(subject.length(), query.length());
					int distance = AppSearch.hammingDistance(
							subject, query, min);
					if (distance <= min >> 1) {
						hamming.add(new AppSearch.HammingHit(
								distance, appIcon));
					}
				}
			}
		}

		Collections.sort(list, appComparator);
		if (!hamming.isEmpty() && (list.isEmpty() ||
				strategy == Preferences.SEARCH_STRICTNESS_HAMMING)) {
			// Only append hamming matches as they're less likely
			// as good as exact matches.
			Collections.sort(hamming, (left, right) -> {
				int result = left.distance - right.distance;
				return result != 0
						? result
						: appComparator.compare(left.appIcon, right.appIcon);
			});
			for (AppSearch.HammingHit hit : hamming) {
				list.add(hit.appIcon);
			}
		}
		promoteSearchPicks(list, pickKey, now);
		return list;
	}

	// Moves apps that were picked for this search term before to the
	// front, while all other apps keep their order.
	private static void promoteSearchPicks(
			List<AppIcon> list,
			String pickKey,
			long now) {
		if (pickKey.isEmpty()) {
			return;
		}
		HashMap<AppIcon, Double> scores = new HashMap<>();
		for (AppIcon appIcon : list) {
			double score = SearchPick.getScore(
					appIcon.searchPicks, pickKey, now);
			if (score > 0d) {
				scores.put(appIcon, score);
			}
		}
		if (scores.isEmpty()) {
			return;
		}
		// Collections.sort() is stable.
		Collections.sort(list, (left, right) -> {
			Double l = scores.get(left);
			Double r = scores.get(right);
			return Double.compare(
					r != null ? r : 0d,
					l != null ? l : 0d);
		});
	}

	static Comparator<AppIcon> getAppComparator(int sorting, long now) {
		if (sorting != Preferences.APP_SORT_FRECENCY) {
			return appLabelComparator;
		}
		return (left, right) -> {
			int result = Frecency.compare(
					left.frecencyScore,
					left.frecencyUpdatedAt,
					right.frecencyScore,
					right.frecencyUpdatedAt,
					now);
			return result != 0
					? result
					: appLabelComparator.compare(left, right);
		};
	}

	private static boolean inProfile(
			UserHandle appProfile,
			UserHandle privateUser,
			boolean privateOnly) {
		return privateUser == null ||
				privateUser.equals(appProfile) == privateOnly;
	}
}
