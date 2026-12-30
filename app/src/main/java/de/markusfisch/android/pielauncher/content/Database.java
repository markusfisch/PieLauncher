package de.markusfisch.android.pielauncher.content;

import android.annotation.SuppressLint;
import android.annotation.TargetApi;
import android.content.ComponentName;
import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.SQLException;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Looper;
import android.os.UserHandle;
import android.os.UserManager;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import de.markusfisch.android.pielauncher.BuildConfig;
import de.markusfisch.android.pielauncher.app.PieLauncherApp;
import de.markusfisch.android.pielauncher.graphics.Converter;
import de.markusfisch.android.pielauncher.graphics.IconPack;
import de.markusfisch.android.pielauncher.io.HiddenApps;

public class Database {
	private static final String APPS = "apps";
	private static final String COMPONENT_NAME = "component_name";
	private static final String PACKAGE_NAME = "package_name";
	private static final String USER_SERIAL = "user_serial";
	private static final String LABEL = "label";
	private static final String ICON = "icon";
	private static final String UPDATED_AT = "updated_at";
	private static final long NO_USER = -1L;
	private static final String APP_USAGE = "app_usage";
	private static final String SCORE = "score";
	private static final String SEARCH_PICKS = "search_picks";
	private static final String QUERY = "query";

	private static final String MENU_ITEMS = "menu_items";
	private static final String MENU_NAME = "menu_name";
	private static final String POSITION = "position";
	private static final String ITEM_KEY = "item_key";

	private static final String HIDDEN_APPS = "hidden_apps";
	private static final String HIDE_PACKAGE = "hide_package";

	private static final String PINNED_SHORTCUTS = "pinned_shortcuts";
	private static final String OWNER_PACKAGE = "owner_package";
	private static final String SHORTCUT_ID = "shortcut_id";

	private static final String ICON_MAPPING_SETS = "icon_mapping_sets";
	private static final String ICON_MAPPINGS = "icon_mappings";
	private static final String ICON_PACK = "icon_pack";
	private static final String ICON_PACKAGE = "icon_package";
	private static final String DRAWABLE_NAME = "drawable_name";

	private static final String META = "meta";
	private static final String META_KEY = "meta_key";
	private static final String META_VALUE = "meta_value";
	private static final String META_TRUE = "1";
	private static final String FILES_MIGRATED = "files_migrated";
	private static final String MENUS_MIGRATED = "menus_migrated";
	private static final String HIDDEN_APPS_FILE = "hidden";
	private static final String MAPPINGS_FILE = "mappings";
	private static final String MAPPINGS_PREFIX = MAPPINGS_FILE + "-";
	private static final String SEPARATOR = ";";

	private final OpenHelper openHelper;
	private final ExecutorService executor =
			Executors.newSingleThreadExecutor();
	private final Context context;

	public Database(Context context) {
		this.context = context.getApplicationContext();
		openHelper = new OpenHelper(this.context);
		execute(this::migrateFiles);
		execute(this::migrateMenus);
	}

	public static boolean isMainThread() {
		return Looper.myLooper() == Looper.getMainLooper();
	}

	public void execute(Runnable task) {
		executor.execute(() -> {
			try {
				task.run();
			} catch (RuntimeException e) {
				// An uncaught exception would kill the process. Because
				// most tasks run on every launch (e.g. indexing), a
				// persistent error like a full disk would make the
				// launcher crash over and over again.
				if (BuildConfig.DEBUG) {
					throw e;
				}
			}
		});
	}

	public MenuItems restoreMenu(String name, AppSnapshot allApps) {
		MenuItems icons = new MenuItems();
		boolean aliasesChanged = false;
		HiddenApps hiddenApps = PieLauncherApp.apps.hiddenAppsStorage.copy();
		Cursor cursor = openHelper.getReadableDatabase().query(MENU_ITEMS,
				new String[]{ITEM_KEY},
				MENU_NAME + "=?",
				new String[]{name},
				null,
				null,
				POSITION);
		try {
			while (cursor.moveToNext()) {
				LauncherItemKey key = LauncherItemKey.unflattenFromString(
						context, cursor.getString(0));
				if (key == null || key.componentName == null) {
					continue;
				}
				boolean locked = AppLauncher.isPrivateProfileLocked(
						context, key.userHandle);
				if (locked) {
					allApps.markUnavailable(key.userHandle);
				}
				boolean hidden = locked ||
						allApps.unavailableProfiles.contains(key.userHandle);
				Apps.AppIcon icon = hidden ? null : allApps.get(key);
				// A persisted cache can predate an unlock, installation or
				// migration.
				hidden |= icon == null && allApps.provisional;
				if (icon == null && !hidden) {
					icon = findNewAlias(allApps, key, hiddenApps);
					aliasesChanged |= icon != null;
				}
				// Old and new aliases may both have been in the menu.
				if (icon != null && icons.contains(icon)) {
					aliasesChanged = true;
					continue;
				}
				if (hidden || icon != null) {
					// Alias reconciliation can resolve an old key to a new
					// component.
					icons.remember(
							hidden ? key : icon.getKey(),
							hidden, icon);
				}
				if (icon != null) {
					icons.add(icon);
				}
			}
		} finally {
			cursor.close();
		}
		if (aliasesChanged) {
			storeMenu(name, icons);
		}
		return icons;
	}

	private static Apps.AppIcon findNewAlias(
			Map<LauncherItemKey, Apps.AppIcon> allApps,
			LauncherItemKey oldKey,
			HiddenApps hiddenApps) {
		String packageName = oldKey.componentName.getPackageName();
		// Shortcut IDs are independent items, not activity aliases.
		if (Apps.SHORTCUT_PACKAGE.equals(packageName) ||
				hiddenApps.contains(oldKey.componentName)) {
			return null;
		}
		Apps.AppIcon match = null;
		for (Map.Entry<LauncherItemKey, Apps.AppIcon> entry : allApps.entrySet()) {
			LauncherItemKey key = entry.getKey();
			boolean sameUser = key.userHandle == oldKey.userHandle ||
					(key.userHandle != null && key.userHandle.equals(
							oldKey.userHandle));
			if (!packageName.equals(key.componentName.getPackageName()) ||
					!sameUser) {
				continue;
			}
			// Multiple launcher activities make the replacement ambiguous.
			if (match != null && match != entry.getValue()) {
				return null;
			}
			match = entry.getValue();
		}
		if (match != null && hiddenApps.contains(match.componentName)) {
			return null;
		}
		return match;
	}

	public void storeMenus(Menus menus) {
		for (int i = 0; i < Menus.MAX_MENUS; ++i) {
			// Clear menus that don't exist anymore.
			storeMenu(Menus.getName(i), i < menus.size()
					? menus.get(i)
					: new MenuItems());
		}
	}

	public void storeMenu(String name, List<Apps.AppIcon> icons) {
		List<LauncherItemKey> keys;
		if (icons instanceof MenuItems) {
			keys = ((MenuItems) icons).snapshotKeys();
		} else {
			keys = new ArrayList<>(icons.size());
			for (Apps.AppIcon icon : icons) {
				keys.add(icon.getKey());
			}
		}
		if (isMainThread()) {
			execute(() -> storeMenuKeys(name, keys));
		} else {
			storeMenuKeys(name, keys);
		}
	}

	private void storeMenuKeys(String name, List<LauncherItemKey> keys) {
		SQLiteDatabase db = openHelper.getWritableDatabase();
		db.beginTransaction();
		try {
			db.delete(MENU_ITEMS, MENU_NAME + "=?", new String[]{name});
			int position = 0;
			for (LauncherItemKey key : keys) {
				ContentValues values = new ContentValues();
				values.put(MENU_NAME, name);
				values.put(POSITION, position++);
				values.put(ITEM_KEY, LauncherItemKey.flattenToString(
						context, key.componentName, key.userHandle));
				db.insertOrThrow(MENU_ITEMS, null, values);
			}
			db.setTransactionSuccessful();
		} finally {
			db.endTransaction();
		}
	}

	public void restoreHiddenApps(HiddenApps hiddenApps) {
		Cursor cursor = openHelper.getReadableDatabase().query(HIDDEN_APPS,
				new String[]{COMPONENT_NAME, HIDE_PACKAGE},
				null, null, null, null, null);
		try {
			while (cursor.moveToNext()) {
				ComponentName componentName =
						ComponentName.unflattenFromString(cursor.getString(0));
				if (componentName != null) {
					hiddenApps.add(componentName, cursor.getInt(1) != 0);
				}
			}
		} finally {
			cursor.close();
		}
	}

	public void storeHiddenApps(HiddenApps hiddenApps) {
		if (isMainThread()) {
			HiddenApps snapshot = new HiddenApps(hiddenApps);
			execute(() -> storeHiddenApps(snapshot));
			return;
		}
		SQLiteDatabase db = openHelper.getWritableDatabase();
		db.beginTransaction();
		try {
			db.delete(HIDDEN_APPS, null, null);
			for (ComponentName componentName :
					hiddenApps.getComponentNames()) {
				ContentValues values = new ContentValues();
				values.put(COMPONENT_NAME, componentName.flattenToString());
				values.put(HIDE_PACKAGE,
						hiddenApps.hidesPackage(componentName) ? 1 : 0);
				db.insertOrThrow(HIDDEN_APPS, null, values);
			}
			db.setTransactionSuccessful();
		} finally {
			db.endTransaction();
		}
	}

	public void restorePinnedShortcuts(AppSnapshot apps) {
		Cursor cursor = openHelper.getReadableDatabase().query(PINNED_SHORTCUTS,
				new String[]{COMPONENT_NAME, USER_SERIAL, OWNER_PACKAGE,
						SHORTCUT_ID, LABEL, ICON},
				null, null, null, null, null);
		try {
			while (cursor.moveToNext()) {
				ComponentName componentName =
						ComponentName.unflattenFromString(cursor.getString(0));
				String ownerPackage = cursor.getString(2);
				String shortcutId = cursor.getString(3);
				String label = cursor.getString(4);
				byte[] icon = cursor.getBlob(5);
				if (componentName == null || ownerPackage == null ||
						shortcutId == null || label == null || icon == null) {
					continue;
				}
				Bitmap bitmap = BitmapFactory.decodeByteArray(
						icon, 0, icon.length);
				if (bitmap == null) {
					continue;
				}
				try {
					Drawable mappedIcon = PieLauncherApp.iconPack.getIcon(
							componentName);
					if (mappedIcon != null) {
						Bitmap mappedBitmap = Converter.getBitmapFromDrawable(
								mappedIcon);
						if (mappedBitmap != null) {
							bitmap = mappedBitmap;
						}
					}
				} catch (RuntimeException e) {
					// Keep the stored icon of the shortcut.
				}
				UserHandle userHandle = null;
				long serialNumber = cursor.getLong(1);
				if (AppLauncher.HAS_LAUNCHER_APP && serialNumber != NO_USER) {
					userHandle = getUserForSerialNumber(serialNumber);
					if (userHandle == null) {
						continue;
					}
					if (AppLauncher.isPrivateProfileLocked(context, userHandle)) {
						apps.markUnavailable(userHandle);
						continue;
					}
				}
				Apps.AppIcon appIcon = new Apps.AppIcon(
						componentName, label, bitmap, userHandle);
				appIcon.shortcutPackage = ownerPackage;
				appIcon.shortcutId = shortcutId;
				apps.put(new LauncherItemKey(componentName, userHandle),
						appIcon);
			}
		} finally {
			cursor.close();
		}
	}

	public void storePinnedShortcut(Apps.AppIcon appIcon) {
		if (isMainThread()) {
			Apps.AppIcon snapshot = copyIcon(appIcon);
			execute(() -> storePinnedShortcut(snapshot));
			return;
		}
		byte[] icon = getIconBlob(appIcon);
		if (icon == null) {
			return;
		}
		ContentValues values = new ContentValues();
		values.put(COMPONENT_NAME, appIcon.componentName.flattenToString());
		putUserSerial(values, appIcon.userHandle);
		values.put(OWNER_PACKAGE, appIcon.shortcutPackage);
		values.put(SHORTCUT_ID, appIcon.shortcutId);
		values.put(LABEL, appIcon.label);
		values.put(ICON, icon);
		openHelper.getWritableDatabase().insertWithOnConflict(
				PINNED_SHORTCUTS, null, values,
				SQLiteDatabase.CONFLICT_REPLACE);
	}

	public void removePinnedShortcut(Apps.AppIcon appIcon) {
		if (isMainThread()) {
			Apps.AppIcon snapshot = copyIcon(appIcon);
			execute(() -> removePinnedShortcut(snapshot));
			return;
		}
		deleteForUser(openHelper.getWritableDatabase(), PINNED_SHORTCUTS,
				COMPONENT_NAME, appIcon.componentName.flattenToString(),
				appIcon.userHandle);
	}

	public void restoreIconMappings(String packageName,
			Map<ComponentName, IconPack.PackAndDrawable> mappings) {
		mappings.clear();
		String iconPack = normalizeIconPack(packageName);
		SQLiteDatabase db = openHelper.getReadableDatabase();
		if (!hasIconMappingSet(db, iconPack) &&
				!iconPack.isEmpty() && hasIconMappingSet(db, "")) {
			iconPack = "";
		}
		Cursor cursor = db.query(ICON_MAPPINGS,
				new String[]{COMPONENT_NAME, ICON_PACKAGE, DRAWABLE_NAME},
				ICON_PACK + "=?",
				new String[]{iconPack},
				null, null, null);
		try {
			while (cursor.moveToNext()) {
				ComponentName componentName =
						ComponentName.unflattenFromString(cursor.getString(0));
				if (componentName != null) {
					mappings.put(componentName,
							new IconPack.PackAndDrawable(
									cursor.getString(1), cursor.getString(2)));
				}
			}
		} finally {
			cursor.close();
		}
		if (iconPack.isEmpty() && packageName != null &&
				!packageName.isEmpty()) {
			storeIconMappings(packageName, mappings);
		}
	}

	public void storeIconMappings(
			String packageName,
			Map<ComponentName, IconPack.PackAndDrawable> mappings) {
		if (isMainThread()) {
			Map<ComponentName, IconPack.PackAndDrawable> snapshot =
					new HashMap<>(mappings);
			execute(() -> storeIconMappings(packageName, snapshot));
			return;
		}
		String iconPack = normalizeIconPack(packageName);
		SQLiteDatabase db = openHelper.getWritableDatabase();
		db.beginTransaction();
		try {
			ContentValues setValues = new ContentValues();
			setValues.put(ICON_PACK, iconPack);
			db.insertWithOnConflict(ICON_MAPPING_SETS, null, setValues,
					SQLiteDatabase.CONFLICT_IGNORE);
			db.delete(ICON_MAPPINGS, ICON_PACK + "=?", new String[]{iconPack});
			for (Map.Entry<ComponentName, IconPack.PackAndDrawable> entry :
					mappings.entrySet()) {
				ContentValues values = new ContentValues();
				values.put(ICON_PACK, iconPack);
				values.put(COMPONENT_NAME,
						entry.getKey().flattenToString());
				values.put(ICON_PACKAGE, entry.getValue().packageName);
				values.put(DRAWABLE_NAME, entry.getValue().drawableName);
				db.insertOrThrow(ICON_MAPPINGS, null, values);
			}
			db.setTransactionSuccessful();
		} finally {
			db.endTransaction();
		}
	}

	private void migrateFiles() {
		SQLiteDatabase db = openHelper.getWritableDatabase();
		if (hasMetaValue(db, FILES_MIGRATED)) {
			return;
		}
		db.beginTransaction();
		try {
			// Menus were stored in files named like the menus.
			migrateMenu(db, Menus.getName(Menus.PRIMARY));
			migrateMenu(db, Menus.getName(Menus.SECONDARY));
			migrateHiddenApps(db);
			migrateIconMappings(db);
			setMetaValue(db, FILES_MIGRATED);
			db.setTransactionSuccessful();
		} catch (IOException e) {
			// Retry the migration on the next process start.
		} finally {
			db.endTransaction();
		}
	}

	// There always used to be a secondary menu, filled with some apps,
	// even if it was never used. Remove it if no setting makes use of it.
	private void migrateMenus() {
		SQLiteDatabase db = openHelper.getWritableDatabase();
		if (!hasMetaValue(db, FILES_MIGRATED) ||
				hasMetaValue(db, MENUS_MIGRATED)) {
			return;
		}
		boolean keepSecondary = PieLauncherApp.getPrefs(context)
				.usesSecondaryMenu();
		db.beginTransaction();
		try {
			if (!keepSecondary) {
				db.delete(MENU_ITEMS, MENU_NAME + "=?",
						new String[]{Menus.getName(Menus.SECONDARY)});
			}
			setMetaValue(db, MENUS_MIGRATED);
			db.setTransactionSuccessful();
		} finally {
			db.endTransaction();
		}
	}

	private void migrateMenu(SQLiteDatabase db, String fileName)
			throws IOException {
		db.delete(MENU_ITEMS, MENU_NAME + "=?", new String[]{fileName});
		int position = 0;
		for (String itemKey : readLines(fileName)) {
			ContentValues values = new ContentValues();
			values.put(MENU_NAME, fileName);
			values.put(POSITION, position++);
			values.put(ITEM_KEY, itemKey);
			db.insertOrThrow(MENU_ITEMS, null, values);
		}
	}

	private void migrateHiddenApps(SQLiteDatabase db) throws IOException {
		for (String line : readLines(HIDDEN_APPS_FILE)) {
			ComponentName componentName = ComponentName.unflattenFromString(line);
			if (componentName == null) {
				componentName = AppLauncher.getLaunchComponentForPackageName(
						context, line);
			}
			if (componentName == null) {
				continue;
			}
			ContentValues values = new ContentValues();
			values.put(COMPONENT_NAME, componentName.flattenToString());
			db.insertWithOnConflict(HIDDEN_APPS, null, values,
					SQLiteDatabase.CONFLICT_IGNORE);
		}
	}

	private void migrateIconMappings(SQLiteDatabase db) throws IOException {
		for (String fileName : context.fileList()) {
			if (!MAPPINGS_FILE.equals(fileName) &&
					!fileName.startsWith(MAPPINGS_PREFIX)) {
				continue;
			}
			String iconPack = MAPPINGS_FILE.equals(fileName)
					? ""
					: fileName.substring(MAPPINGS_PREFIX.length());
			ContentValues setValues = new ContentValues();
			setValues.put(ICON_PACK, iconPack);
			db.insertWithOnConflict(ICON_MAPPING_SETS, null, setValues,
					SQLiteDatabase.CONFLICT_IGNORE);
			for (String line : readLines(fileName)) {
				String[] parts = line.split(SEPARATOR);
				if (parts.length < 3) {
					continue;
				}
				ComponentName componentName =
						ComponentName.unflattenFromString(parts[0]);
				if (componentName == null) {
					componentName =
							AppLauncher.getLaunchComponentForPackageName(
									context, parts[0]);
				}
				if (componentName == null) {
					continue;
				}
				ContentValues values = new ContentValues();
				values.put(ICON_PACK, iconPack);
				values.put(COMPONENT_NAME,
						componentName.flattenToString());
				values.put(ICON_PACKAGE, parts[1]);
				values.put(DRAWABLE_NAME, parts[2]);
				db.insertWithOnConflict(ICON_MAPPINGS, null, values,
						SQLiteDatabase.CONFLICT_REPLACE);
			}
		}
	}

	private List<String> readLines(String fileName) throws IOException {
		ArrayList<String> lines = new ArrayList<>();
		BufferedReader reader;
		try {
			reader = new BufferedReader(new InputStreamReader(
					context.openFileInput(fileName)));
		} catch (FileNotFoundException e) {
			return lines;
		}
		try {
			String line;
			while ((line = reader.readLine()) != null) {
				lines.add(line);
			}
		} finally {
			reader.close();
		}
		return lines;
	}

	private static String normalizeIconPack(String packageName) {
		return packageName != null ? packageName : "";
	}

	private static boolean hasIconMappingSet(
			SQLiteDatabase db,
			String iconPack) {
		Cursor cursor = db.query(ICON_MAPPING_SETS,
				new String[]{ICON_PACK},
				ICON_PACK + "=?",
				new String[]{iconPack},
				null, null, null);
		try {
			return cursor.moveToFirst();
		} finally {
			cursor.close();
		}
	}

	private static void setMetaValue(SQLiteDatabase db, String key) {
		ContentValues values = new ContentValues();
		values.put(META_KEY, key);
		values.put(META_VALUE, META_TRUE);
		db.insertOrThrow(META, null, values);
	}

	private static boolean hasMetaValue(SQLiteDatabase db, String key) {
		Cursor cursor = db.query(META,
				new String[]{META_VALUE},
				META_KEY + "=?",
				new String[]{key},
				null, null, null);
		try {
			return cursor.moveToFirst();
		} finally {
			cursor.close();
		}
	}

	public void restoreApps(AppSnapshot apps) {
		apps.provisional = true;
		SQLiteDatabase db = openHelper.getReadableDatabase();
		Cursor cursor = db.query(APPS,
				new String[]{COMPONENT_NAME, USER_SERIAL, LABEL, ICON},
				null,
				null,
				null,
				null,
				null);
		try {
			while (cursor.moveToNext()) {
				ComponentName componentName =
						ComponentName.unflattenFromString(cursor.getString(0));
				String label = cursor.getString(2);
				byte[] icon = cursor.getBlob(3);
				if (componentName == null || label == null || icon == null) {
					continue;
				}
				Bitmap bitmap = BitmapFactory.decodeByteArray(
						icon, 0, icon.length);
				UserHandle userHandle = null;
				long serialNumber = cursor.getLong(1);
				if (AppLauncher.HAS_LAUNCHER_APP && serialNumber != NO_USER) {
					userHandle = getUserForSerialNumber(serialNumber);
					if (userHandle == null) {
						continue;
					}
					if (AppLauncher.isPrivateProfileLocked(context, userHandle)) {
						apps.markUnavailable(userHandle);
						continue;
					}
				}
				if (bitmap == null) {
					continue;
				}
				Apps.AppIcon appIcon = new Apps.AppIcon(
						componentName,
						label,
						bitmap,
						userHandle);
				apps.put(new LauncherItemKey(componentName, userHandle),
						appIcon);
			}
		} finally {
			cursor.close();
		}
		restoreFrecency(apps);
		restoreSearchPicks(apps);
	}

	public void restoreFrecency(Map<LauncherItemKey, Apps.AppIcon> apps) {
		for (Apps.AppIcon appIcon : apps.values()) {
			appIcon.frecencyScore = 0d;
			appIcon.frecencyUpdatedAt = 0L;
		}
		Cursor cursor = openHelper.getReadableDatabase().query(APP_USAGE,
				new String[]{COMPONENT_NAME, USER_SERIAL, SCORE, UPDATED_AT},
				null, null, null, null, null);
		try {
			while (cursor.moveToNext()) {
				Apps.AppIcon appIcon = getAppIcon(apps,
						cursor.getString(0), cursor.getLong(1));
				if (appIcon != null) {
					appIcon.frecencyScore = cursor.getDouble(2);
					appIcon.frecencyUpdatedAt = cursor.getLong(3);
				}
			}
		} finally {
			cursor.close();
		}
	}

	public void restoreSearchPicks(Map<LauncherItemKey, Apps.AppIcon> apps) {
		for (Apps.AppIcon appIcon : apps.values()) {
			appIcon.searchPicks = null;
		}
		long minUpdatedAt = System.currentTimeMillis() -
				SearchPick.MAX_AGE_MILLIS;
		Cursor cursor = openHelper.getReadableDatabase().query(SEARCH_PICKS,
				new String[]{QUERY, COMPONENT_NAME, USER_SERIAL, SCORE,
						UPDATED_AT},
				UPDATED_AT + ">=?",
				new String[]{String.valueOf(minUpdatedAt)},
				null, null, null);
		try {
			while (cursor.moveToNext()) {
				Apps.AppIcon appIcon = getAppIcon(apps,
						cursor.getString(1), cursor.getLong(2));
				if (appIcon == null) {
					continue;
				}
				if (appIcon.searchPicks == null) {
					appIcon.searchPicks = new HashMap<>();
				}
				appIcon.searchPicks.put(cursor.getString(0), new SearchPick(
						cursor.getDouble(3), cursor.getLong(4)));
			}
		} finally {
			cursor.close();
		}
	}

	public void recordLaunchAsync(Apps.AppIcon appIcon) {
		long now = System.currentTimeMillis();
		double score = Frecency.addLaunch(
				appIcon.frecencyScore, appIcon.frecencyUpdatedAt, now);
		ContentValues values = new ContentValues();
		values.put(COMPONENT_NAME, appIcon.componentName.flattenToString());
		values.put(PACKAGE_NAME, appIcon.componentName.getPackageName());
		values.put(SCORE, score);
		values.put(UPDATED_AT, now);
		appIcon.frecencyScore = score;
		appIcon.frecencyUpdatedAt = now;
		UserHandle user = appIcon.userHandle;
		execute(() -> {
			try {
				putUserSerial(values, user);
				openHelper.getWritableDatabase().insertWithOnConflict(
						APP_USAGE, null, values, SQLiteDatabase.CONFLICT_REPLACE);
			} catch (SQLException | IllegalStateException e) {
				// Usage stats are best-effort; do not crash if storage fails.
			}
		});
	}

	public void recordSearchPickAsync(
			String query,
			Apps.AppIcon appIcon) {
		String key = SearchPick.getKey(query);
		if (key.isEmpty()) {
			return;
		}
		if (appIcon.searchPicks == null) {
			appIcon.searchPicks = new HashMap<>();
		}
		long now = System.currentTimeMillis();
		SearchPick pick = appIcon.searchPicks.get(key);
		if (pick == null) {
			pick = new SearchPick(0d, 0L);
			appIcon.searchPicks.put(key, pick);
		}
		pick.score = Frecency.addLaunch(pick.score, pick.updatedAt, now);
		pick.updatedAt = now;
		ContentValues values = new ContentValues();
		values.put(QUERY, key);
		values.put(COMPONENT_NAME, appIcon.componentName.flattenToString());
		values.put(PACKAGE_NAME, appIcon.componentName.getPackageName());
		values.put(SCORE, pick.score);
		values.put(UPDATED_AT, now);
		UserHandle user = appIcon.userHandle;
		execute(() -> {
			try {
				putUserSerial(values, user);
				SQLiteDatabase db = openHelper.getWritableDatabase();
				db.beginTransaction();
				try {
					db.insertWithOnConflict(SEARCH_PICKS, null, values,
							SQLiteDatabase.CONFLICT_REPLACE);
					db.delete(SEARCH_PICKS, UPDATED_AT + "<?", new String[]{
							String.valueOf(now - SearchPick.MAX_AGE_MILLIS)});
					db.setTransactionSuccessful();
				} finally {
					db.endTransaction();
				}
			} catch (SQLException | IllegalStateException e) {
				// Usage stats are best-effort; do not crash if storage fails.
			}
		});
	}

	public void replaceAllApps(Map<LauncherItemKey, Apps.AppIcon> apps) {
		List<ContentValues> rows = prepareApps(apps);
		SQLiteDatabase db = openHelper.getWritableDatabase();
		db.beginTransaction();
		try {
			db.delete(APPS, null, null);
			insertApps(db, rows);
			db.setTransactionSuccessful();
		} finally {
			db.endTransaction();
		}
	}

	public void replacePackage(
			String packageName,
			UserHandle userHandle,
			Map<LauncherItemKey, Apps.AppIcon> apps) {
		List<ContentValues> rows = prepareApps(
				Apps.getPackageApps(apps, packageName, userHandle));
		SQLiteDatabase db = openHelper.getWritableDatabase();
		db.beginTransaction();
		try {
			deleteForUser(db, APPS, PACKAGE_NAME, packageName, userHandle);
			insertApps(db, rows);
			db.setTransactionSuccessful();
		} finally {
			db.endTransaction();
		}
	}

	public void removePackage(String packageName, UserHandle userHandle) {
		SQLiteDatabase db = openHelper.getWritableDatabase();
		db.beginTransaction();
		try {
			deleteForUser(db, APPS, PACKAGE_NAME, packageName, userHandle);
			deleteForUser(db, APP_USAGE, PACKAGE_NAME, packageName,
					userHandle);
			deleteForUser(db, SEARCH_PICKS, PACKAGE_NAME, packageName,
					userHandle);
			deleteForUser(db, PINNED_SHORTCUTS, OWNER_PACKAGE, packageName,
					userHandle);
			db.setTransactionSuccessful();
		} finally {
			db.endTransaction();
		}
	}

	private List<ContentValues> prepareApps(
			Map<LauncherItemKey, Apps.AppIcon> apps) {
		List<ContentValues> rows = new ArrayList<>(apps.size());
		long now = System.currentTimeMillis();
		for (Apps.AppIcon appIcon : apps.values()) {
			// Pinned shortcuts share the apps map but are persisted in their
			// own table, so keep them out of the app cache.
			if (Apps.SHORTCUT_PACKAGE.equals(
					appIcon.componentName.getPackageName())) {
				continue;
			}
			byte[] icon = getIconBlob(appIcon);
			if (icon == null) {
				continue;
			}
			ContentValues values = new ContentValues();
			values.put(COMPONENT_NAME, appIcon.componentName.flattenToString());
			values.put(PACKAGE_NAME, appIcon.componentName.getPackageName());
			putUserSerial(values, appIcon.userHandle);
			values.put(LABEL, appIcon.label);
			values.put(ICON, icon);
			values.put(UPDATED_AT, now);
			rows.add(values);
		}
		return rows;
	}

	private static void insertApps(SQLiteDatabase db, List<ContentValues> rows) {
		for (ContentValues values : rows) {
			db.insertWithOnConflict(APPS, null, values,
					SQLiteDatabase.CONFLICT_REPLACE);
		}
	}

	// Deletes the rows of the given user only, or of all users if
	// userHandle is null.
	private void deleteForUser(
			SQLiteDatabase db,
			String table,
			String column,
			String value,
			UserHandle userHandle) {
		if (AppLauncher.HAS_LAUNCHER_APP && userHandle != null) {
			db.delete(table,
					column + "=? AND " + USER_SERIAL + "=?",
					new String[]{
							value,
							String.valueOf(getSerialNumberForUser(userHandle))
					});
		} else {
			db.delete(table, column + "=?", new String[]{value});
		}
	}

	private static Apps.AppIcon copyIcon(Apps.AppIcon icon) {
		Apps.AppIcon copy = new Apps.AppIcon(icon.componentName, icon.label,
				icon.bitmap, icon.userHandle);
		copy.shortcutPackage = icon.shortcutPackage;
		copy.shortcutId = icon.shortcutId;
		copy.iconBytes = icon.iconBytes;
		return copy;
	}

	private static byte[] getIconBlob(Apps.AppIcon appIcon) {
		if (appIcon.iconBytes != null) {
			return appIcon.iconBytes;
		}
		ByteArrayOutputStream out = new ByteArrayOutputStream();
		if (!appIcon.bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)) {
			return null;
		}
		appIcon.iconBytes = out.toByteArray();
		return appIcon.iconBytes;
	}

	private Apps.AppIcon getAppIcon(
			Map<LauncherItemKey, Apps.AppIcon> apps,
			String flattenedComponentName,
			long serialNumber) {
		ComponentName componentName =
				ComponentName.unflattenFromString(flattenedComponentName);
		if (componentName == null) {
			return null;
		}
		UserHandle userHandle = null;
		if (AppLauncher.HAS_LAUNCHER_APP && serialNumber != NO_USER) {
			userHandle = getUserForSerialNumber(serialNumber);
			if (userHandle == null) {
				return null;
			}
		}
		return apps.get(new LauncherItemKey(componentName, userHandle));
	}

	private void putUserSerial(ContentValues values, UserHandle userHandle) {
		if (AppLauncher.HAS_LAUNCHER_APP && userHandle != null) {
			values.put(USER_SERIAL, getSerialNumberForUser(userHandle));
		} else {
			values.put(USER_SERIAL, NO_USER);
		}
	}

	@SuppressLint("UseRequiresApi")
	@TargetApi(Build.VERSION_CODES.LOLLIPOP)
	private long getSerialNumberForUser(UserHandle userHandle) {
		UserManager um = AppLauncher.getUserManager(context);
		return um != null ? um.getSerialNumberForUser(userHandle) : -1L;
	}

	@SuppressLint("UseRequiresApi")
	@TargetApi(Build.VERSION_CODES.LOLLIPOP)
	private UserHandle getUserForSerialNumber(long serialNumber) {
		UserManager um = AppLauncher.getUserManager(context);
		return um != null ? um.getUserForSerialNumber(serialNumber) : null;
	}

	private static class OpenHelper extends SQLiteOpenHelper {
		OpenHelper(Context context) {
			super(context, "app_cache.db", null, 6);
		}

		@Override
		public void onCreate(SQLiteDatabase db) {
			createAppsTables(db);
			createStorageTables(db);
			createUsageTables(db);
			createShortcutsTable(db);
			createSearchPicksTable(db);
			addHidePackageColumn(db);
		}

		private static void createAppsTables(SQLiteDatabase db) {
			db.execSQL("CREATE TABLE " + APPS + " (" +
					COMPONENT_NAME + " TEXT NOT NULL," +
					PACKAGE_NAME + " TEXT NOT NULL," +
					USER_SERIAL + " INTEGER NOT NULL," +
					LABEL + " TEXT NOT NULL," +
					ICON + " BLOB NOT NULL," +
					UPDATED_AT + " INTEGER NOT NULL," +
					"PRIMARY KEY (" + COMPONENT_NAME + "," +
					USER_SERIAL + "));");
			db.execSQL("CREATE INDEX apps_package_name ON " + APPS +
					" (" + PACKAGE_NAME + ");");
		}

		private static void createStorageTables(SQLiteDatabase db) {
			db.execSQL("CREATE TABLE " + MENU_ITEMS + " (" +
					MENU_NAME + " TEXT NOT NULL," +
					POSITION + " INTEGER NOT NULL," +
					ITEM_KEY + " TEXT NOT NULL," +
					"PRIMARY KEY (" + MENU_NAME + "," + POSITION + "));");
			db.execSQL("CREATE TABLE " + HIDDEN_APPS + " (" +
					COMPONENT_NAME + " TEXT PRIMARY KEY NOT NULL);");
			db.execSQL("CREATE TABLE " + ICON_MAPPING_SETS + " (" +
					ICON_PACK + " TEXT PRIMARY KEY NOT NULL);");
			db.execSQL("CREATE TABLE " + ICON_MAPPINGS + " (" +
					ICON_PACK + " TEXT NOT NULL," +
					COMPONENT_NAME + " TEXT NOT NULL," +
					ICON_PACKAGE + " TEXT NOT NULL," +
					DRAWABLE_NAME + " TEXT NOT NULL," +
					"PRIMARY KEY (" + ICON_PACK + "," +
					COMPONENT_NAME + "));");
			db.execSQL("CREATE TABLE " + META + " (" +
					META_KEY + " TEXT PRIMARY KEY NOT NULL," +
					META_VALUE + " TEXT NOT NULL);");
		}

		private static void createUsageTables(SQLiteDatabase db) {
			db.execSQL("CREATE TABLE " + APP_USAGE + " (" +
					COMPONENT_NAME + " TEXT NOT NULL," +
					PACKAGE_NAME + " TEXT NOT NULL," +
					USER_SERIAL + " INTEGER NOT NULL," +
					SCORE + " REAL NOT NULL," +
					UPDATED_AT + " INTEGER NOT NULL," +
					"PRIMARY KEY (" + COMPONENT_NAME + "," +
					USER_SERIAL + "));");
			db.execSQL("CREATE INDEX app_usage_package_name ON " +
					APP_USAGE + " (" + PACKAGE_NAME + ");");
		}

		private static void createSearchPicksTable(SQLiteDatabase db) {
			db.execSQL("CREATE TABLE " + SEARCH_PICKS + " (" +
					QUERY + " TEXT NOT NULL," +
					COMPONENT_NAME + " TEXT NOT NULL," +
					PACKAGE_NAME + " TEXT NOT NULL," +
					USER_SERIAL + " INTEGER NOT NULL," +
					SCORE + " REAL NOT NULL," +
					UPDATED_AT + " INTEGER NOT NULL," +
					"PRIMARY KEY (" + QUERY + "," + COMPONENT_NAME + "," +
					USER_SERIAL + "));");
			db.execSQL("CREATE INDEX search_picks_package_name ON " +
					SEARCH_PICKS + " (" + PACKAGE_NAME + ");");
		}

		private static void createShortcutsTable(SQLiteDatabase db) {
			db.execSQL("CREATE TABLE " + PINNED_SHORTCUTS + " (" +
					COMPONENT_NAME + " TEXT NOT NULL," +
					USER_SERIAL + " INTEGER NOT NULL," +
					OWNER_PACKAGE + " TEXT NOT NULL," +
					SHORTCUT_ID + " TEXT NOT NULL," +
					LABEL + " TEXT NOT NULL," +
					ICON + " BLOB NOT NULL," +
					"PRIMARY KEY (" + COMPONENT_NAME + "," +
					USER_SERIAL + "));");
		}

		// Existing entries keep hiding only their component because it's
		// unknown whether their package had other launcher activities
		// when they were hidden.
		private static void addHidePackageColumn(SQLiteDatabase db) {
			db.execSQL("ALTER TABLE " + HIDDEN_APPS + " ADD COLUMN " +
					HIDE_PACKAGE + " INTEGER NOT NULL DEFAULT 0;");
		}

		@Override
		public void onUpgrade(
				SQLiteDatabase db,
				int oldVersion,
				int newVersion) {
			if (oldVersion < 2) {
				createStorageTables(db);
			}
			if (oldVersion < 3) {
				createUsageTables(db);
			}
			if (oldVersion < 4) {
				createShortcutsTable(db);
			}
			if (oldVersion < 5) {
				createSearchPicksTable(db);
			}
			if (oldVersion < 6) {
				addHidePackageColumn(db);
			}
		}

		@Override
		public void onDowngrade(
				SQLiteDatabase db,
				int oldVersion,
				int newVersion) {
		}
	}
}
