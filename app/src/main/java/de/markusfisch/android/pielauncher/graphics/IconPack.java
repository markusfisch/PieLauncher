package de.markusfisch.android.pielauncher.graphics;

import android.annotation.SuppressLint;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.content.res.Resources;
import android.content.res.Resources.NotFoundException;
import android.content.res.XmlResourceParser;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.util.Xml;

import org.xmlpull.v1.XmlPullParser;
import org.xmlpull.v1.XmlPullParserException;

import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import de.markusfisch.android.pielauncher.app.PieLauncherApp;
import de.markusfisch.android.pielauncher.content.Database;

public class IconPack {
	private static final String COMPONENT_INFO_PREFIX = "ComponentInfo{";
	private static final String COMPONENT_INFO_SUFFIX = "}";

	public static class Pack {
		public final String packageName;
		public final String name;
		public final Resources resources;

		public Pack(String packageName, String name, Resources resources) {
			this.packageName = packageName;
			this.name = name;
			this.resources = resources;
		}

		public Drawable getDrawable(String drawableName) {
			if (drawableName == null) {
				return null;
			}
			@SuppressLint("DiscouragedApi")
			int id = resources.getIdentifier(drawableName, "drawable",
					packageName);
			try {
				return id > 0 ? resources.getDrawable(id) : null;
			} catch (RuntimeException e) {
				// Not only NotFoundException; a broken drawable in a
				// pack must not break indexing.
				return null;
			}
		}

		public ArrayList<String> getDrawableNames() {
			LinkedHashMap<String, String> map = new LinkedHashMap<>();
			loadComponentAndDrawableNames(map);
			return new ArrayList<>(new LinkedHashSet<>(map.values()));
		}

		public void loadComponentAndDrawableNames(
				LinkedHashMap<String, String> map) {
			int size = map.size();
			loadAppFilterFromAssets(map);
			// Some packs (e.g. Lawnicons) don't ship assets/appfilter.xml
			// but only res/xml/appfilter.xml.
			if (map.size() == size) {
				loadAppFilterFromResources(map);
			}
		}

		private void loadAppFilterFromAssets(
				LinkedHashMap<String, String> map) {
			InputStream is = null;
			try {
				is = resources.getAssets().open("appfilter.xml");
				XmlPullParser parser = Xml.newPullParser();
				parser.setInput(new InputStreamReader(is));
				parseAppFilter(parser, map);
			} catch (XmlPullParserException | IOException e) {
				// Ignore.
			} finally {
				if (is != null) {
					try {
						is.close();
					} catch (IOException e) {
						// Ignore.
					}
				}
			}
		}

		private void loadAppFilterFromResources(
				LinkedHashMap<String, String> map) {
			@SuppressLint("DiscouragedApi")
			int id = resources.getIdentifier("appfilter", "xml",
					packageName);
			if (id == 0) {
				return;
			}
			XmlResourceParser parser = null;
			try {
				parser = resources.getXml(id);
				parseAppFilter(parser, map);
			} catch (XmlPullParserException | IOException |
					NotFoundException e) {
				// Ignore.
			} finally {
				if (parser != null) {
					parser.close();
				}
			}
		}

		private static void parseAppFilter(
				XmlPullParser parser,
				LinkedHashMap<String, String> map)
				throws XmlPullParserException, IOException {
			for (int eventType = parser.getEventType();
					eventType != XmlPullParser.END_DOCUMENT;
					eventType = parser.next()) {
				if (eventType == XmlPullParser.START_TAG &&
						"item".equals(parser.getName())) {
					String component = parser.getAttributeValue(
							null, "component");
					if (component == null) {
						component = parser.getAttributeValue(
								null, "activity");
					}
					if (component == null || component.isEmpty()) {
						continue;
					}
					String drawable = parser.getAttributeValue(
							null, "drawable");
					if (drawable == null || drawable.isEmpty()) {
						continue;
					}
					ComponentName cn = parseComponent(component);
					if (cn != null) {
						map.put(cn.flattenToShortString(), drawable);
					} else {
						map.put(component, drawable);
					}
				}
			}
		}
	}

	public static class PackAndDrawable implements Serializable {
		public final String packageName;
		public final String drawableName;

		public PackAndDrawable(String packageName, String drawableName) {
			this.packageName = packageName;
			this.drawableName = drawableName;
		}
	}

	private interface MappingsChange {
		void apply(HashMap<ComponentName, PackAndDrawable> mappings);
	}

	public static final class MappingSet {
		public final String packageName;
		private final Map<ComponentName, PackAndDrawable> mappings;

		private MappingSet(String packageName,
				Map<ComponentName, PackAndDrawable> mappings) {
			this.packageName = packageName;
			this.mappings = mappings;
		}

		public boolean hasMapping(ComponentName componentName) {
			return mappings.containsKey(componentName);
		}
	}

	// All changes happen on the database executor. Other threads only
	// read, which is why state is replaced instead of changed in place.
	private volatile Map<String, Pack> packs = Collections.emptyMap();
	private volatile MappingSet mappingSet =
			new MappingSet(null, Collections.emptyMap());
	private volatile Pack selectedPack;

	// Only used on the database executor.
	private Map<String, String> componentToDrawableNames =
			Collections.emptyMap();

	public boolean hasPacks() {
		return !packs.isEmpty();
	}

	public Pack getPack(String packageName) {
		return packs.get(packageName);
	}

	public Pack getFirstPack() {
		Iterator<Pack> it = packs.values().iterator();
		return it.hasNext() ? it.next() : null;
	}

	// Must be called on the database executor.
	public void restoreMappings(Context context) {
		String packageName = getSelectedIconPackageName();
		HashMap<ComponentName, PackAndDrawable> restored = new HashMap<>();
		PieLauncherApp.getDatabase(context).restoreIconMappings(packageName,
				restored);
		mappingSet = new MappingSet(packageName, restored);
	}

	public MappingSet getMappingSet() {
		return mappingSet;
	}

	public void addMappingAsync(
			Context context,
			String mappingSetKey,
			String iconPackageName,
			ComponentName componentName,
			String drawableName) {
		changeMappingsAsync(context, mappingSetKey, (m) -> m.put(componentName,
				new PackAndDrawable(iconPackageName, drawableName)));
	}

	public void removeMappingAsync(
			Context context,
			String mappingSetKey,
			ComponentName componentName) {
		changeMappingsAsync(context, mappingSetKey,
				(m) -> m.remove(componentName));
	}

	public void clearMappingsAsync(Context context, String mappingSetKey) {
		changeMappingsAsync(context, mappingSetKey, HashMap::clear);
	}

	public String getSelectedIconPackageName() {
		Pack pack = selectedPack;
		return pack != null ? pack.packageName : null;
	}

	public HashMap<String, String> getIconPacks() {
		HashMap<String, String> map = new HashMap<>();
		for (Pack pack : packs.values()) {
			map.put(pack.packageName, pack.name);
		}
		return map;
	}

	// Must be called on the database executor.
	public void updatePacks(PackageManager pm) {
		LinkedHashMap<String, Pack> found = new LinkedHashMap<>();
		for (String theme : new String[]{
				"org.adw.launcher.THEMES",
				"com.gau.go.launcherex.theme"
		}) {
			for (ResolveInfo info : queryIntentActivities(
					pm, new Intent(theme))) {
				String packageName = info.activityInfo.packageName;
				try {
					found.put(packageName, new Pack(
							packageName,
							pm.getApplicationLabel(getApplicationInfo(
									pm, packageName)).toString(),
							pm.getResourcesForApplication(packageName)));
				} catch (PackageManager.NameNotFoundException e) {
					// Ignore.
				}
			}
		}
		packs = Collections.unmodifiableMap(found);
	}

	// Must be called on the database executor.
	public void selectPack(PackageManager pm, String packageName) {
		if (pm == null) {
			selectedPack = null;
			componentToDrawableNames = Collections.emptyMap();
			return;
		}
		// Always update because packs may have been added/removed.
		updatePacks(pm);
		Pack pack = packageName == null || packageName.isEmpty()
				? null
				: packs.get(packageName);
		LinkedHashMap<String, String> names = new LinkedHashMap<>();
		if (pack != null) {
			// Always reload packages and drawables as the pack may have
			// been updated.
			pack.loadComponentAndDrawableNames(names);
		}
		componentToDrawableNames = names;
		selectedPack = pack;
	}

	// Must be called on the database executor.
	public Drawable getIcon(ComponentName componentName) {
		String drawableName = null;
		PackAndDrawable pad = mappingSet.mappings.get(componentName);
		if (pad != null) {
			if (selectedPack != null &&
					pad.packageName.equals(selectedPack.packageName)) {
				drawableName = pad.drawableName;
			} else {
				Pack pack = packs.get(pad.packageName);
				if (pack != null) {
					return pack.getDrawable(pad.drawableName);
				}
			}
		}
		if (selectedPack == null) {
			return null;
		}
		if (drawableName == null) {
			drawableName = componentToDrawableNames.get(
					componentName.flattenToShortString());
		}
		return selectedPack.getDrawable(drawableName);
	}

	private void changeMappingsAsync(Context context,
			String mappingSetKey, MappingsChange change) {
		Context appContext = context.getApplicationContext();
		Database database = PieLauncherApp.getDatabase(appContext);
		database.execute(() -> {
			MappingSet active = mappingSet;
			boolean isActive = Objects.equals(mappingSetKey, active.packageName);
			HashMap<ComponentName, PackAndDrawable> changed = new HashMap<>();
			if (isActive) {
				changed.putAll(active.mappings);
			} else {
				database.restoreIconMappings(mappingSetKey, changed);
			}
			change.apply(changed);
			database.storeIconMappings(mappingSetKey, changed);
			if (isActive) {
				mappingSet = new MappingSet(mappingSetKey, changed);
			}
		});
	}

	private static ComponentName parseComponent(String s) {
		if (s == null) {
			return null;
		}
		if (s.startsWith(COMPONENT_INFO_PREFIX) &&
				s.endsWith(COMPONENT_INFO_SUFFIX)) {
			s = s.substring(COMPONENT_INFO_PREFIX.length(),
					s.length() - COMPONENT_INFO_SUFFIX.length());
		}
		return ComponentName.unflattenFromString(s);
	}

	private static List<ResolveInfo> queryIntentActivities(
			PackageManager pm,
			Intent intent) {
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
			return pm.queryIntentActivities(intent,
					PackageManager.ResolveInfoFlags.of(
							PackageManager.GET_META_DATA));
		} else {
			return pm.queryIntentActivities(intent,
					PackageManager.GET_META_DATA);
		}
	}

	private static ApplicationInfo getApplicationInfo(
			PackageManager pm,
			String packageName)
			throws PackageManager.NameNotFoundException {
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
			return pm.getApplicationInfo(packageName,
					PackageManager.ApplicationInfoFlags.of(
							PackageManager.GET_META_DATA));
		} else {
			return pm.getApplicationInfo(packageName,
					PackageManager.GET_META_DATA);
		}
	}
}
