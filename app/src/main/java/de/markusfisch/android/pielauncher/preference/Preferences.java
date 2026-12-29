package de.markusfisch.android.pielauncher.preference;

import android.annotation.SuppressLint;
import android.annotation.TargetApi;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.ActivityInfo;
import android.hardware.display.DisplayManager;
import android.os.Build;
import android.preference.PreferenceManager;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.WindowManager;

public class Preferences {
	public static final int DEAD_ZONE_NONE = 0;
	public static final int DEAD_ZONE_TOP = 1;
	public static final int DEAD_ZONE_BOTTOM = 2;
	public static final int DEAD_ZONE_TOP_BOTTOM = 3;
	public static final int DEAD_ZONE_ALL = 4;
	public static final int OPEN_LIST_WITH_TAP = 0;
	public static final int OPEN_LIST_WITH_ANY_TOUCH = 1;
	public static final int OPEN_LIST_WITH_ICON = 2;
	public static final int OPEN_LIST_WITH_LONG_PRESS = 3;
	public static final int OPEN_LIST_WITH_DOUBLE_TAP = 4;
	public static final int OPEN_LIST_WITH_TWO_FINGER_TAP = 5;
	public static final int OPEN_LIST_WITH_FOUR_FINGER_TAP = 6;
	public static final int LIST_APPEARANCE_ANIMATION_SLIDE = 0;
	public static final int LIST_APPEARANCE_ANIMATION_FADE = 1;
	public static final int SEARCH_STRICTNESS_HAMMING = 1;
	public static final int SEARCH_STRICTNESS_CONTAINS = 2;
	public static final int SEARCH_STRICTNESS_STARTS_WITH = 3;
	public static final int SEARCH_PARAMETER_APP_LABEL = 0;
	public static final int SEARCH_PARAMETER_PACKAGE_NAME = 1;
	public static final int APP_SORT_ALPHABETICAL = 0;
	public static final int APP_SORT_FRECENCY = 1;
	public static final int SHOW_APP_NAMES_ALWAYS = 0;
	public static final int SHOW_APP_NAMES_SEARCH = 1;
	public static final int SHOW_APP_NAMES_NEVER = 2;
	public static final int ICON_PRESS_DEFAULT = 0;
	// Removed option to require a longer press. Must not be reused.
	private static final int ICON_PRESS_LONGER = 1;
	public static final int ICON_PRESS_MENU = 2;
	public static final int ICON_LOCK_MENU = 3;
	public static final int DARKEN_BACKGROUND_NONE = 0;
	public static final int DARKEN_BACKGROUND_LIGHT = 1;
	public static final int DARKEN_BACKGROUND_HEAVY = 2;
	public static final int DARKEN_BACKGROUND_MEDIUM = 3;
	public static final int CLOCK_SIZE_MEDIUM = 0;
	public static final int CLOCK_SIZE_LARGE = 1;
	public static final int CLOCK_SIZE_GIANT = 2;
	public static final int CLOCK_STYLE_WHITE = 0;
	public static final int CLOCK_STYLE_WHITE_BOLD = 1;
	public static final int CLOCK_STYLE_BLUE = 2;
	public static final int CLOCK_STYLE_TRANSLUCENT_GRAY = 3;
	public static final int CLOCK_ALIGN_CENTER = 0;
	public static final int CLOCK_ALIGN_LEFT = 1;
	public static final int CLOCK_ALIGN_RIGHT = 2;
	public static final int BEDSIDE_ROTATION_90 = 0;
	public static final int BEDSIDE_ROTATION_270 = 1;
	public static final int IMMERSIVE_MODE_DISABLED = 0;
	public static final int IMMERSIVE_MODE_STATUS_BAR = 1;
	public static final int IMMERSIVE_MODE_NAVIGATION_BAR = 2;
	public static final int IMMERSIVE_MODE_FULL = 3;
	public static final int HAPTIC_FEEDBACK_FOLLOW_SYSTEM = 0;
	public static final int HAPTIC_FEEDBACK_DISABLE_LAUNCH = 1;
	public static final int HAPTIC_FEEDBACK_DISABLE_ALL = 2;
	public static final int ALTERNATE_MENU_NONE = 0;
	public static final int ALTERNATE_MENU_SECONDARY = 1;
	public static final int ALTERNATE_MENU_ALL_APPS = 2;
	public static final int ALTERNATE_MENU_LAST_USED = 3;
	public static final int EXCLUDE_PIE_NONE = 0;
	public static final int EXCLUDE_PIE_PRIMARY = 1;
	public static final int EXCLUDE_PIE_ALL = 2;

	private static final String SKIP_SETUP = "skip_setup";
	private static final String RADIUS = "radius";
	private static final String TWIST = "twist";
	private static final String ICON_SCALE = "icon_scale";
	private static final String SECONDARY_RADIUS = "secondary_radius";
	private static final String SECONDARY_TWIST = "secondary_twist";
	private static final String SECONDARY_ICON_SCALE = "secondary_icon_scale";
	private static final String ORIENTATION = "orientation";
	private static final String DARKEN_BACKGROUND = "darken_background_level";
	private static final String BLUR_BACKGROUND_RADIUS = "background_blur_radius";
	private static final String BLUR_MENU = "blur_menu";
	private static final String DEAD_ZONE = "dead_zone";
	private static final String EXPAND_PANEL_IN_DEAD_ZONE = "expand_panel_in_dead_zone";
	private static final String IMMERSIVE_MODE = "immersive_mode_option";
	private static final String ANIMATE_IN_OUT = "animate_in_out";
	private static final String OPEN_LIST_WITH = "open_list_with";
	private static final String LIST_ANIMATION_APPEARANCE = "list_animation_appearance";
	private static final String DISPLAY_KEYBOARD = "display_keyboard";
	private static final String DOUBLE_SPACE_LAUNCH = "space_action_double_launch";
	private static final String SHOW_APP_SHORTCUTS = "show_app_shortcuts";
	private static final String AUTO_LAUNCH_MATCHING = "auto_launch_matching";
	private static final String REMEMBER_SEARCH_PICKS = "remember_search_picks";
	private static final String SEARCH_STRICTNESS = "strictness";
	private static final String SEARCH_PARAMETER = "search_parameter";
	private static final String APP_SORTING = "app_sorting";
	private static final String SHOW_APP_NAMES = "show_app_names";
	private static final String ICON_PRESS = "icon_press";
	private static final String EXCLUDE_PIE = "exclude_pie_icons";
	private static final String ICON_PACK = "icon_pack";
	private static final String HAPTIC_FEEDBACK = "haptic_feedback";
	private static final String USE_LIGHT_DIALOGS = "use_light_dialogs";
	private static final String FORCE_RELAUNCH = "force_relaunch";
	private static final String SHOW_DRAWER_ON_HOME = "show_drawer_on_home";
	private static final String SPLIT_PIE_MENU = "split_pie_menu";
	private static final String ADDITIONAL_TOUCH_MENU = "additional_touch_menu";
	private static final String CIRCLE_SWAPS_MENUS = "circle_swaps";
	private static final String SHOW_HOME_CLOCK = "show_home_clock";
	private static final String HOME_CLOCK_SIZE = "home_clock_size";
	private static final String HOME_CLOCK_STYLE = "home_clock_style";
	private static final String SHOW_HOME_CLOCK_DATE = "show_home_clock_date";
	private static final String HOME_CLOCK_ALIGNMENT = "home_clock_alignment";
	private static final String SHOW_HOME_CLOCK_SECONDS = "show_home_clock_seconds";
	private static final String BEDSIDE_CLOCK_MODE = "bedside_clock_mode";
	private static final String BEDSIDE_ROTATION = "bedside_rotation";

	private final SharedPreferences preferences;
	private final SystemSettings systemSettings;

	private boolean skipSetup = false;
	private float primaryTwist = 0f;
	private float secondaryTwist = 0f;
	private float primaryIconScale = 1f;
	private float secondaryIconScale = 1f;
	private int orientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT;
	private int darkenBackground = DARKEN_BACKGROUND_HEAVY;
	private int backgroundBlurRadius = 0;
	private boolean blurMenu = false;
	private int deadZone = DEAD_ZONE_ALL;
	private boolean expandPanelInDeadZone = true;
	private int immersiveMode = IMMERSIVE_MODE_DISABLED;
	private boolean animateInOut = true;
	private int hapticFeedback = HAPTIC_FEEDBACK_FOLLOW_SYSTEM;
	private int openListWith = OPEN_LIST_WITH_TAP;
	private int listAnimationAppearance = LIST_APPEARANCE_ANIMATION_SLIDE;
	private boolean displayKeyboard = true;
	private boolean doubleSpaceLaunch = false;
	private boolean showAppShortcuts = true;
	private boolean autoLaunchMatching = false;
	private boolean rememberSearchPicks = false;
	private int searchStrictness = SEARCH_STRICTNESS_HAMMING;
	private int searchParameter = SEARCH_PARAMETER_APP_LABEL;
	private int appSorting = APP_SORT_ALPHABETICAL;
	private int showAppNames = SHOW_APP_NAMES_SEARCH;
	private int excludePie = EXCLUDE_PIE_NONE;
	private int iconPress = ICON_PRESS_DEFAULT;
	private String iconPack;
	private boolean useLightDialogs = false;
	private boolean forceRelaunch = false;
	private boolean showDrawerOnHome = true;
	private int splitPieMenu = ALTERNATE_MENU_NONE;
	private int additionalTouchMenu = ALTERNATE_MENU_NONE;
	private int circleSwapsMenus = ALTERNATE_MENU_NONE;
	private boolean showHomeClock = true;
	private int homeClockSize = CLOCK_SIZE_LARGE;
	private int homeClockStyle = CLOCK_STYLE_WHITE;
	private boolean showHomeClockDate = true;
	private int homeClockAlignment = CLOCK_ALIGN_CENTER;
	private boolean showHomeClockSeconds = false;
	private boolean bedsideClockMode = false;
	private int bedsideRotation = BEDSIDE_ROTATION_90;

	public Preferences(Context context) {
		Context appContext = context.getApplicationContext();
		preferences = PreferenceManager.getDefaultSharedPreferences(appContext);
		systemSettings = new SystemSettings(appContext.getContentResolver());

		migrateSettings();

		DisplayMetrics dm = appContext.getResources().getDisplayMetrics();
		int defaultOrientation = dm.heightPixels > dm.widthPixels
				? ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
				: ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE;
		boolean highRefreshRate = isHighRefreshRate(appContext);

		initializeDynamicDefaults(highRefreshRate);

		skipSetup = preferences.getBoolean(SKIP_SETUP, skipSetup);
		primaryTwist = preferences.getFloat(TWIST, primaryTwist);
		secondaryTwist = preferences.getFloat(SECONDARY_TWIST, primaryTwist);
		primaryIconScale = preferences.getFloat(ICON_SCALE, primaryIconScale);
		secondaryIconScale = preferences.getFloat(SECONDARY_ICON_SCALE,
				primaryIconScale);
		orientation = preferences.getInt(ORIENTATION, defaultOrientation);
		darkenBackground = preferences.getInt(DARKEN_BACKGROUND,
				darkenBackground);
		backgroundBlurRadius = preferences.getInt(BLUR_BACKGROUND_RADIUS,
				backgroundBlurRadius);
		blurMenu = preferences.getBoolean(BLUR_MENU, highRefreshRate);
		deadZone = preferences.getInt(DEAD_ZONE, deadZone);
		expandPanelInDeadZone = preferences.getBoolean(
				EXPAND_PANEL_IN_DEAD_ZONE, expandPanelInDeadZone);
		immersiveMode = preferences.getInt(IMMERSIVE_MODE, immersiveMode);
		animateInOut = preferences.getBoolean(ANIMATE_IN_OUT, animateInOut);
		openListWith = preferences.getInt(OPEN_LIST_WITH, openListWith);
		listAnimationAppearance = preferences.getInt(LIST_ANIMATION_APPEARANCE,
				getDefaultListAnimationAppearance(highRefreshRate));
		displayKeyboard = preferences.getBoolean(DISPLAY_KEYBOARD,
				displayKeyboard);
		doubleSpaceLaunch = preferences.getBoolean(DOUBLE_SPACE_LAUNCH,
				doubleSpaceLaunch);
		showAppShortcuts = preferences.getBoolean(SHOW_APP_SHORTCUTS,
				showAppShortcuts);
		autoLaunchMatching = preferences.getBoolean(AUTO_LAUNCH_MATCHING,
				autoLaunchMatching);
		rememberSearchPicks = preferences.getBoolean(REMEMBER_SEARCH_PICKS,
				rememberSearchPicks);
		searchStrictness = preferences.getInt(SEARCH_STRICTNESS,
				searchStrictness);
		searchParameter = preferences.getInt(SEARCH_PARAMETER,
				searchParameter);
		appSorting = preferences.getInt(APP_SORTING, appSorting);
		showAppNames = preferences.getInt(SHOW_APP_NAMES, showAppNames);
		excludePie = preferences.getInt(EXCLUDE_PIE, excludePie);
		iconPress = preferences.getInt(ICON_PRESS, iconPress);
		if (iconPress == ICON_PRESS_LONGER) {
			iconPress = ICON_PRESS_DEFAULT;
		}
		iconPack = preferences.getString(ICON_PACK, iconPack);
		hapticFeedback = preferences.getInt(HAPTIC_FEEDBACK, hapticFeedback);
		useLightDialogs = preferences.getBoolean(USE_LIGHT_DIALOGS,
				isEReader(appContext));
		forceRelaunch = preferences.getBoolean(FORCE_RELAUNCH, forceRelaunch);
		showDrawerOnHome = preferences.getBoolean(SHOW_DRAWER_ON_HOME,
				showDrawerOnHome);
		splitPieMenu = preferences.getInt(SPLIT_PIE_MENU, splitPieMenu);
		additionalTouchMenu = preferences.getInt(ADDITIONAL_TOUCH_MENU,
				additionalTouchMenu);
		circleSwapsMenus = preferences.getInt(CIRCLE_SWAPS_MENUS,
				circleSwapsMenus);
		showHomeClock = preferences.getBoolean(SHOW_HOME_CLOCK,
				showHomeClock);
		homeClockSize = preferences.getInt(HOME_CLOCK_SIZE,
				homeClockSize);
		homeClockStyle = preferences.getInt(HOME_CLOCK_STYLE,
				homeClockStyle);
		showHomeClockDate = preferences.getBoolean(SHOW_HOME_CLOCK_DATE,
				showHomeClockDate);
		homeClockAlignment = preferences.getInt(HOME_CLOCK_ALIGNMENT,
				homeClockAlignment);
		showHomeClockSeconds = preferences.getBoolean(SHOW_HOME_CLOCK_SECONDS,
				showHomeClockSeconds);
		bedsideClockMode = preferences.getBoolean(BEDSIDE_CLOCK_MODE,
				bedsideClockMode);
		bedsideRotation = preferences.getInt(BEDSIDE_ROTATION,
				bedsideRotation);
	}

	public boolean skipSetup() {
		return skipSetup;
	}

	public void setSkipSetup() {
		skipSetup = true;
		put(SKIP_SETUP, true).apply();
	}

	public int getRadius(boolean primary, int preset) {
		return preferences.getInt(primary ? RADIUS : SECONDARY_RADIUS, preset);
	}

	public void setRadius(boolean primary, int radius) {
		put(primary ? RADIUS : SECONDARY_RADIUS, radius).apply();
	}

	public float getTwist(boolean primary) {
		return primary ? primaryTwist : secondaryTwist;
	}

	public void setTwist(boolean primary, float twist) {
		if (primary) {
			primaryTwist = twist;
			put(TWIST, twist).apply();
		} else {
			secondaryTwist = twist;
			put(SECONDARY_TWIST, secondaryTwist).apply();
		}
	}

	public float getIconScale(boolean primary) {
		return primary ? primaryIconScale : secondaryIconScale;
	}

	public void setIconScale(boolean primary, float iconScale) {
		if (primary) {
			primaryIconScale = iconScale;
			put(ICON_SCALE, iconScale).apply();
		} else {
			secondaryIconScale = iconScale;
			put(SECONDARY_ICON_SCALE, secondaryIconScale).apply();
		}
	}

	public int getOrientation() {
		return orientation;
	}

	public void setOrientation(int orientation) {
		this.orientation = orientation;
		put(ORIENTATION, orientation).commit();
	}

	public int darkenBackground() {
		return darkenBackground;
	}

	public void setDarkenBackground(int darkenBackground) {
		this.darkenBackground = darkenBackground;
		put(DARKEN_BACKGROUND, darkenBackground).apply();
	}

	public int getBackgroundBlurRadius() {
		return backgroundBlurRadius;
	}

	public void setBackgroundBlurRadius(int backgroundBlurRadius) {
		this.backgroundBlurRadius = backgroundBlurRadius;
		put(BLUR_BACKGROUND_RADIUS, backgroundBlurRadius).apply();
	}

	public boolean blurMenu() {
		return blurMenu;
	}

	public void setBlurMenu(boolean blurMenu) {
		this.blurMenu = blurMenu;
		put(BLUR_MENU, blurMenu).apply();
	}

	public int getDeadZone() {
		return deadZone;
	}

	public boolean expandPanelInDeadZone() {
		return expandPanelInDeadZone;
	}

	public void setDeadZone(int deadZone) {
		this.deadZone = deadZone;
		put(DEAD_ZONE, deadZone).commit();
	}

	public void setExpandPanelInDeadZone(boolean expandPanelInDeadZone) {
		this.expandPanelInDeadZone = expandPanelInDeadZone;
		put(EXPAND_PANEL_IN_DEAD_ZONE, expandPanelInDeadZone).commit();
	}

	public int getImmersiveMode() {
		return immersiveMode;
	}

	public void setImmersiveMode(int immersiveMode) {
		this.immersiveMode = immersiveMode;
		put(IMMERSIVE_MODE, immersiveMode).commit();
	}

	public boolean animateInOut() {
		return animateInOut;
	}

	public void setAnimateInOut(boolean animateInOut) {
		this.animateInOut = animateInOut;
		put(ANIMATE_IN_OUT, animateInOut).apply();
	}

	public int openListWith() {
		return openListWith;
	}

	public void setOpenListWith(int openListWith) {
		this.openListWith = openListWith;
		put(OPEN_LIST_WITH, openListWith).apply();
	}

	public int listAnimationAppearance() {
		return listAnimationAppearance;
	}

	public void setListAnimationAppearance(int listAnimationAppearance) {
		this.listAnimationAppearance = listAnimationAppearance;
		put(LIST_ANIMATION_APPEARANCE, listAnimationAppearance).apply();
	}

	public boolean displayKeyboard() {
		return displayKeyboard;
	}

	public void setDisplayKeyboard(boolean displayKeyboard) {
		this.displayKeyboard = displayKeyboard;
		put(DISPLAY_KEYBOARD, displayKeyboard).apply();
	}

	public boolean doubleSpaceLaunch() {
		return doubleSpaceLaunch;
	}

	public void setDoubleSpaceLaunch(boolean doubleSpaceLaunch) {
		this.doubleSpaceLaunch = doubleSpaceLaunch;
		put(DOUBLE_SPACE_LAUNCH, doubleSpaceLaunch).apply();
	}

	public boolean showAppShortcuts() {
		return showAppShortcuts;
	}

	public void setShowAppShortcuts(boolean showAppShortcuts) {
		this.showAppShortcuts = showAppShortcuts;
		put(SHOW_APP_SHORTCUTS, showAppShortcuts).apply();
	}

	public boolean autoLaunchMatching() {
		return autoLaunchMatching;
	}

	public void setAutoLaunchMatching(boolean autoLaunchMatching) {
		this.autoLaunchMatching = autoLaunchMatching;
		put(AUTO_LAUNCH_MATCHING, autoLaunchMatching).apply();
	}

	public boolean rememberSearchPicks() {
		return rememberSearchPicks;
	}

	public void setRememberSearchPicks(boolean rememberSearchPicks) {
		this.rememberSearchPicks = rememberSearchPicks;
		put(REMEMBER_SEARCH_PICKS, rememberSearchPicks).apply();
	}

	public int getSearchStrictness() {
		return searchStrictness;
	}

	public void setSearchStrictness(int searchStrictness) {
		this.searchStrictness = searchStrictness;
		put(SEARCH_STRICTNESS, searchStrictness).apply();
	}

	public int getSearchParameter() {
		return searchParameter;
	}

	public void setSearchParameter(int searchParameter) {
		this.searchParameter = searchParameter;
		put(SEARCH_PARAMETER, searchParameter).apply();
	}

	public int getAppSorting() {
		return appSorting;
	}

	public void setAppSorting(int appSorting) {
		this.appSorting = appSorting;
		put(APP_SORTING, appSorting).apply();
	}

	public int showAppNames() {
		return showAppNames;
	}

	public void setShowAppNames(int showAppNames) {
		this.showAppNames = showAppNames;
		put(SHOW_APP_NAMES, showAppNames).apply();
	}

	public int excludePie() {
		return excludePie;
	}

	public void setExcludePie(int excludePie) {
		this.excludePie = excludePie;
		put(EXCLUDE_PIE, excludePie).apply();
	}

	public int getIconPress() {
		return iconPress;
	}

	public void setIconPress(int iconPress) {
		this.iconPress = iconPress;
		put(ICON_PRESS, iconPress).apply();
	}

	public String getIconPack() {
		return iconPack;
	}

	public void setIconPack(String iconPack) {
		this.iconPack = iconPack;
		put(ICON_PACK, iconPack).apply();
	}

	public int hapticFeedback() {
		return hapticFeedback;
	}

	public void setHapticFeedback(int hapticFeedback) {
		this.hapticFeedback = hapticFeedback;
		put(HAPTIC_FEEDBACK, hapticFeedback).commit();
	}

	public boolean useLightDialogs() {
		return useLightDialogs;
	}

	public void setUseLightDialogs(boolean useLightDialogs) {
		this.useLightDialogs = useLightDialogs;
		put(USE_LIGHT_DIALOGS, useLightDialogs).apply();
	}

	public boolean forceRelaunch() {
		return forceRelaunch;
	}

	public void setForceRelaunch(boolean forceRelaunch) {
		this.forceRelaunch = forceRelaunch;
		put(FORCE_RELAUNCH, forceRelaunch).apply();
	}

	public boolean showDrawerOnHome() {
		return showDrawerOnHome;
	}

	public void setShowDrawerOnHome(boolean showDrawerOnHome) {
		this.showDrawerOnHome = showDrawerOnHome;
		put(SHOW_DRAWER_ON_HOME, showDrawerOnHome).apply();
	}

	public int splitPieMenu() {
		return splitPieMenu;
	}

	public void setSplitPieMenu(int splitPieMenu) {
		this.splitPieMenu = splitPieMenu;
		put(SPLIT_PIE_MENU, splitPieMenu).apply();
	}

	public int additionalTouchMenu() {
		return additionalTouchMenu;
	}

	public void setAdditionalTouchMenu(int additionalTouchMenu) {
		this.additionalTouchMenu = additionalTouchMenu;
		put(ADDITIONAL_TOUCH_MENU, additionalTouchMenu).apply();
	}

	public int circleSwapsMenus() {
		return circleSwapsMenus;
	}

	public void setCircleSwapsMenus(int circleSwapsMenus) {
		this.circleSwapsMenus = circleSwapsMenus;
		put(CIRCLE_SWAPS_MENUS, circleSwapsMenus).apply();
	}

	public boolean showHomeClock() {
		return showHomeClock;
	}

	public void setShowHomeClock(boolean showHomeClock) {
		this.showHomeClock = showHomeClock;
		put(SHOW_HOME_CLOCK, showHomeClock).apply();
	}

	public int getHomeClockSize() {
		return homeClockSize;
	}

	public void setHomeClockSize(int homeClockSize) {
		this.homeClockSize = homeClockSize;
		put(HOME_CLOCK_SIZE, homeClockSize).apply();
	}

	public int getHomeClockStyle() {
		return homeClockStyle;
	}

	public void setHomeClockStyle(int homeClockStyle) {
		this.homeClockStyle = homeClockStyle;
		put(HOME_CLOCK_STYLE, homeClockStyle).apply();
	}

	public boolean showHomeClockDate() {
		return showHomeClockDate;
	}

	public void setShowHomeClockDate(boolean showHomeClockDate) {
		this.showHomeClockDate = showHomeClockDate;
		put(SHOW_HOME_CLOCK_DATE, showHomeClockDate).apply();
	}

	public int getHomeClockAlignment() {
		return homeClockAlignment;
	}

	public void setHomeClockAlignment(int homeClockAlignment) {
		this.homeClockAlignment = homeClockAlignment;
		put(HOME_CLOCK_ALIGNMENT, homeClockAlignment).apply();
	}

	public boolean showHomeClockSeconds() {
		return showHomeClockSeconds;
	}

	public void setShowHomeClockSeconds(boolean showHomeClockSeconds) {
		this.showHomeClockSeconds = showHomeClockSeconds;
		put(SHOW_HOME_CLOCK_SECONDS, showHomeClockSeconds).apply();
	}

	public boolean bedsideClockMode() {
		return bedsideClockMode;
	}

	public void setBedsideClockMode(boolean bedsideClockMode) {
		this.bedsideClockMode = bedsideClockMode;
		put(BEDSIDE_CLOCK_MODE, bedsideClockMode).apply();
	}

	public int getBedsideRotation() {
		return bedsideRotation;
	}

	public void setBedsideRotation(int bedsideRotation) {
		this.bedsideRotation = bedsideRotation;
		put(BEDSIDE_ROTATION, bedsideRotation).apply();
	}

	public float getAnimationDuration() {
		return 200f * systemSettings.getAnimatorDurationScale();
	}

	private void initializeDynamicDefaults(boolean highRefreshRate) {
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
				!preferences.contains(BLUR_MENU)) {
			setBlurMenu(highRefreshRate);
		}
		if (!preferences.contains(LIST_ANIMATION_APPEARANCE)) {
			setListAnimationAppearance(
					getDefaultListAnimationAppearance(highRefreshRate));
		}
	}

	private static int getDefaultListAnimationAppearance(
			boolean highRefreshRate) {
		return highRefreshRate
				? LIST_APPEARANCE_ANIMATION_SLIDE
				: LIST_APPEARANCE_ANIMATION_FADE;
	}

	private void migrateSettings() {
		migrateFlag("split_pie_enabled",
				() -> setSplitPieMenu(ALTERNATE_MENU_SECONDARY));
		migrateFlag("immersive_mode",
				() -> setImmersiveMode(IMMERSIVE_MODE_FULL));
		migrateFlag("blur_background",
				() -> setBackgroundBlurRadius(20));
		migrateFlag("darken_background",
				() -> setDarkenBackground(DARKEN_BACKGROUND_HEAVY));
		migrateFlag("use_drawer_icon",
				() -> setOpenListWith(OPEN_LIST_WITH_ICON));
		migrateFlag("circle_swaps_menus",
				() -> setCircleSwapsMenus(ALTERNATE_MENU_SECONDARY));
		migrateFlag("exclude_pie",
				() -> setExcludePie(EXCLUDE_PIE_PRIMARY));
	}

	// Migrates an old boolean setting that was replaced by another one.
	private void migrateFlag(String oldKey, Runnable migrate) {
		if (preferences.getBoolean(oldKey, false)) {
			put(oldKey, false).apply();
			migrate.run();
		}
	}

	private boolean isEReader(Context context) {
		return context.getPackageManager().hasSystemFeature(
				"android.hardware.ereader.display");
	}

	private SharedPreferences.Editor put(String key, boolean value) {
		return put(editor -> editor.putBoolean(key, value));
	}

	private SharedPreferences.Editor put(String key, int value) {
		return put(editor -> editor.putInt(key, value));
	}

	private SharedPreferences.Editor put(String key, float value) {
		return put(editor -> editor.putFloat(key, value));
	}

	private SharedPreferences.Editor put(String key, String value) {
		return put(editor -> editor.putString(key, value));
	}

	private SharedPreferences.Editor put(PutListener listener) {
		SharedPreferences.Editor editor = preferences.edit();
		listener.put(editor);
		return editor;
	}

	private interface PutListener {
		void put(SharedPreferences.Editor editor);
	}

	private static boolean isHighRefreshRate(Context context) {
		float refreshRate = 60f;
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
			Display display = getDisplay(context);
			if (display != null && display.getMode() != null) {
				refreshRate = display.getMode().getRefreshRate();
			}
		} else {
			Display defaultDisplay = ((WindowManager) context.getSystemService(
					Context.WINDOW_SERVICE)).getDefaultDisplay();
			refreshRate = defaultDisplay.getRefreshRate();
		}
		return refreshRate > 61f; // Because of rounding.
	}

	@SuppressLint("UseRequiresApi")
	@TargetApi(Build.VERSION_CODES.R)
	private static Display getDisplay(Context context) {
		try {
			return context.getDisplay();
		} catch (UnsupportedOperationException e) {
			// Fall through. Thrown when the context isn't associated
			// with a display.
		}
		DisplayManager displayManager = context.getSystemService(
				DisplayManager.class);
		return displayManager == null
				? null
				: displayManager.getDisplay(Display.DEFAULT_DISPLAY);
	}
}
