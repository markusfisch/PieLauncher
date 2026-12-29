package de.markusfisch.android.pielauncher.activity;

import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Html;
import android.text.Spanned;
import android.text.TextUtils;
import android.util.DisplayMetrics;
import android.view.View;
import android.view.Window;
import android.widget.TextView;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import de.markusfisch.android.pielauncher.BuildConfig;
import de.markusfisch.android.pielauncher.R;
import de.markusfisch.android.pielauncher.app.PieLauncherApp;
import de.markusfisch.android.pielauncher.graphics.BackgroundBlur;
import de.markusfisch.android.pielauncher.graphics.ToolbarBackground;
import de.markusfisch.android.pielauncher.os.BatteryOptimization;
import de.markusfisch.android.pielauncher.os.DefaultLauncher;
import de.markusfisch.android.pielauncher.preference.Preferences;
import de.markusfisch.android.pielauncher.view.SystemBars;
import de.markusfisch.android.pielauncher.widget.AppPieView;
import de.markusfisch.android.pielauncher.widget.OptionsDialog;
import de.markusfisch.android.pielauncher.widget.ScrollWithListenerView;

public class PreferencesActivity extends Activity {
	private static final String WELCOME = "welcome";
	private static final String SECTION = "section";
	private static final Section[] SECTIONS = {
			new Section(R.id.section_clock,
					R.id.clock,
					R.string.category_clock,
					R.string.show_home_clock,
					R.string.home_clock_size,
					R.string.show_home_clock_seconds),
			new Section(R.id.section_bedside,
					R.id.bedside,
					R.string.category_bedside,
					R.string.bedside_clock_mode,
					R.string.bedside_rotation,
					R.string.home_clock_style),
			new Section(R.id.section_pie_menu,
					R.id.pie_menu,
					R.string.category_pie_menu,
					R.string.pie_radius,
					R.string.dead_zone,
					R.string.haptic_feedback),
			new Section(R.id.section_appearance,
					R.id.appearance,
					R.string.category_appearance,
					R.string.orientation,
					R.string.darken_background,
					R.string.icon_pack),
			new Section(R.id.section_drawer_search,
					R.id.drawer_search,
					R.string.category_drawer_search,
					R.string.app_sorting,
					R.string.show_app_names,
					R.string.search_strictness),
			new Section(R.id.section_general,
					R.id.general,
					R.string.category_general,
					R.string.use_light_dialogs,
					R.string.force_relaunch,
					R.string.app_version_title),
	};

	private final Handler handler = new Handler(Looper.getMainLooper());

	private OnBackInvokedCallback onBackInvokedCallback = null;

	private Preferences prefs;
	private ToolbarBackground toolbarBackground;
	private View disableBatteryOptimizations;
	private View defaultLauncherView;
	private boolean isWelcomeMode = false;
	private boolean isSectionMode = false;

	public static void startWelcome(Context context) {
		start(context, true);
	}

	public static void start(Context context) {
		start(context, false);
	}

	public static boolean isReady(Context context) {
		return PieLauncherApp.getPrefs(context).skipSetup() ||
				(BatteryOptimization.isIgnoringBatteryOptimizations(context) &&
						DefaultLauncher.isDefault(context));
	}

	@Override
	protected void onCreate(Bundle state) {
		super.onCreate(state);
		registerBackCallback();
		setContentView(R.layout.activity_preferences);

		prefs = PieLauncherApp.getPrefs(this);
		BackgroundBlur.setBlurRadius(getWindow(),
				prefs.getBackgroundBlurRadius());
		toolbarBackground = new ToolbarBackground(getResources());

		TextView toolbar = findViewById(R.id.toolbar);
		View skipButton = findViewById(R.id.skip);

		disableBatteryOptimizations = findViewById(
				R.id.disable_battery_optimization);
		defaultLauncherView = findViewById(R.id.make_default_launcher);

		Intent intent = getIntent();
		isWelcomeMode = intent != null &&
				intent.getBooleanExtra(WELCOME, false);
		int section = intent != null ? intent.getIntExtra(SECTION, -1) : -1;
		isSectionMode = !isWelcomeMode &&
				section > -1 && section < SECTIONS.length;

		if (isWelcomeMode) {
			toolbar.setText(R.string.welcome);
			toolbar.setCompoundDrawablesWithIntrinsicBounds(0, 0, 0, 0);

			skipButton.setOnClickListener(view -> {
				prefs.setSkipSetup();
				finish();
			});

			findViewById(R.id.sections).setVisibility(View.GONE);
		} else {
			toolbar.setOnClickListener(v -> finish());
			findViewById(R.id.welcome).setVisibility(View.GONE);

			skipButton.setVisibility(View.GONE);

			if (isSectionMode) {
				showSection(toolbar, SECTIONS[section]);
			} else {
				initSections();
			}
		}

		Window window = getWindow();
		ScrollWithListenerView scrollView = findViewById(R.id.content);
		scrollView.setOnScrollPositionListener((int y, boolean scrollable) -> {
			toolbar.setBackgroundColor(toolbarBackground.getColorForY(y));
			SystemBars.setNavigationBarColor(window,
					scrollable ? toolbarBackground.backgroundColor : 0);
		});
		SystemBars.addPaddingFromWindowInsets(toolbar, scrollView);
		SystemBars.setTransparentSystemBars(window);
	}

	@Override
	protected void onResume() {
		super.onResume();
		setRequestedOrientation(prefs.getOrientation());
		// May have been changed in a section.
		BackgroundBlur.setBlurRadius(getWindow(),
				prefs.getBackgroundBlurRadius());

		if (isSectionMode) {
			return;
		}

		// These may change while this activity is shown.
		boolean disableBatteryVisible = updateDisableBatteryOptimizations();
		boolean updateDefaultVisible = updateDefaultLauncher();
		if (disableBatteryVisible && updateDefaultVisible &&
				// Auto close in welcome mode only.
				isWelcomeMode) {
			finish();
		}

		if (isWelcomeMode) {
			// Ugly hack to hide the separator between these views when
			// defaultLauncherView is invisible.
			if (disableBatteryOptimizations.getVisibility() == View.VISIBLE &&
					defaultLauncherView.getVisibility() == View.GONE) {
				disableBatteryOptimizations.setBackgroundResource(0);
			}
		} else {
			// Separate from the list of sections that follows.
			defaultLauncherView.setBackgroundResource(
					R.drawable.bottom_border);
		}
	}

	@Override
	protected void onDestroy() {
		super.onDestroy();
		unregisterBackCallback();
	}

	private void registerBackCallback() {
		if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
				onBackInvokedCallback != null) {
			return;
		}

		onBackInvokedCallback = this::finish;
		getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
				OnBackInvokedDispatcher.PRIORITY_DEFAULT,
				onBackInvokedCallback);
	}

	private void unregisterBackCallback() {
		if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
				onBackInvokedCallback == null) {
			return;
		}

		getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(
				onBackInvokedCallback);
		onBackInvokedCallback = null;
	}

	private void initSections() {
		for (int i = 0; i < SECTIONS.length; ++i) {
			Section section = SECTIONS[i];
			StringBuilder summary = new StringBuilder();
			for (int id : section.summaryIds) {
				if (summary.length() > 0) {
					summary.append(", ");
				}
				summary.append(getString(id));
			}
			TextView tv = findViewById(section.entryId);
			tv.setText(getLabelAndValue(this, section.titleId,
					summary.toString()));
			int index = i;
			tv.setOnClickListener(v -> {
				Intent intent = new Intent(this, PreferencesActivity.class);
				intent.putExtra(SECTION, index);
				startActivity(intent);
			});
		}
	}

	private void showSection(TextView toolbar, Section section) {
		toolbar.setText(section.titleId);
		disableBatteryOptimizations.setVisibility(View.GONE);
		defaultLauncherView.setVisibility(View.GONE);
		findViewById(R.id.sections).setVisibility(View.GONE);
		findViewById(section.containerId).setVisibility(View.VISIBLE);
		initPreferences();
		findViewById(R.id.hidden_apps).setOnClickListener((view) -> {
			HiddenAppsActivity.start(this);
		});
	}

	private void initPreferences() {
		initPreference(R.id.show_home_clock,
				R.string.show_home_clock,
				() -> getYesNoOptions(
						R.string.show_home_clock_yes,
						R.string.show_home_clock_no),
				prefs::showHomeClock,
				prefs::setShowHomeClock);
		initPreference(R.id.home_clock_size,
				R.string.home_clock_size,
				PreferencesActivity::getHomeClockSizeOptions,
				prefs::getHomeClockSize,
				prefs::setHomeClockSize);
		initPreference(R.id.show_home_clock_seconds,
				R.string.show_home_clock_seconds,
				() -> getYesNoOptions(
						R.string.show_home_clock_seconds_yes,
						R.string.show_home_clock_seconds_no),
				prefs::showHomeClockSeconds,
				prefs::setShowHomeClockSeconds);
		initPreference(R.id.home_clock_style,
				R.string.home_clock_style,
				PreferencesActivity::getHomeClockStyleOptions,
				prefs::getHomeClockStyle,
				prefs::setHomeClockStyle);
		initPreference(R.id.show_home_clock_date,
				R.string.show_home_clock_date,
				() -> getYesNoOptions(
						R.string.show_home_clock_date_yes,
						R.string.show_home_clock_date_no),
				prefs::showHomeClockDate,
				prefs::setShowHomeClockDate);
		initPreference(R.id.home_clock_alignment,
				R.string.home_clock_alignment,
				PreferencesActivity::getHomeClockAlignmentOptions,
				prefs::getHomeClockAlignment,
				prefs::setHomeClockAlignment);
		initPreference(R.id.bedside_clock_mode,
				R.string.bedside_clock_mode,
				() -> getYesNoOptions(
						R.string.bedside_clock_mode_yes,
						R.string.bedside_clock_mode_no),
				prefs::bedsideClockMode,
				(value) -> {
					prefs.setBedsideClockMode(value);
					if (value) {
						prefs.setShowHomeClock(true);
					}
				});
		initPreference(R.id.bedside_rotation,
				R.string.bedside_rotation,
				PreferencesActivity::getBedsideRotationOptions,
				prefs::getBedsideRotation,
				prefs::setBedsideRotation);
		initPreference(R.id.bedside_show_seconds,
				R.string.show_home_clock_seconds,
				() -> getYesNoOptions(
						R.string.show_home_clock_seconds_yes,
						R.string.show_home_clock_seconds_no),
				prefs::showHomeClockSeconds,
				prefs::setShowHomeClockSeconds);
		initPreference(R.id.bedside_clock_style,
				R.string.home_clock_style,
				PreferencesActivity::getHomeClockStyleOptions,
				prefs::getHomeClockStyle,
				prefs::setHomeClockStyle);
		initPreference(R.id.bedside_show_date,
				R.string.show_home_clock_date,
				() -> getYesNoOptions(
						R.string.show_home_clock_date_yes,
						R.string.show_home_clock_date_no),
				prefs::showHomeClockDate,
				prefs::setShowHomeClockDate);
		initPreference(R.id.pie_radius,
				R.string.pie_radius,
				PreferencesActivity::getPieRadiusOptions,
				this::getPieRadiusSegment,
				this::setPieRadiusSegment);
		initPreference(R.id.pie_icon_scale,
				R.string.pie_icon_scale,
				PreferencesActivity::getPieIconScaleOptions,
				this::getPieIconScaleSegment,
				this::setPieIconScaleSegment);
		initPreference(R.id.orientation,
				R.string.orientation,
				PreferencesActivity::getOrientationOptions,
				prefs::getOrientation,
				prefs::setOrientation);
		initPreference(R.id.darken_background,
				R.string.darken_background,
				PreferencesActivity::getDarkenBackgroundOptions,
				prefs::darkenBackground,
				prefs::setDarkenBackground);
		if (BackgroundBlur.canBlur(getWindow())) {
			initPreference(R.id.blur_background,
					R.string.blur_background,
					PreferencesActivity::getBackgroundBlurRadiusOptions,
					prefs::getBackgroundBlurRadius,
					(value) -> {
						prefs.setBackgroundBlurRadius(value);
						BackgroundBlur.setBlurRadius(getWindow(), value);
					});
		} else {
			findViewById(R.id.blur_background).setVisibility(View.GONE);
		}
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
			initPreference(R.id.blur_menu,
					R.string.blur_menu,
					() -> getYesNoOptions(
							R.string.blur_menu_yes,
							R.string.blur_menu_no),
					prefs::blurMenu,
					prefs::setBlurMenu);
		} else {
			findViewById(R.id.blur_menu).setVisibility(View.GONE);
		}
		initPreference(R.id.dead_zone,
				R.string.dead_zone,
				PreferencesActivity::getDeadZoneOptions,
				prefs::getDeadZone,
				prefs::setDeadZone);
		initPreference(R.id.expand_panel_in_dead_zone,
				R.string.expand_panel_in_dead_zone,
				() -> getYesNoOptions(
						R.string.expand_panel_in_dead_zone_yes,
						R.string.expand_panel_in_dead_zone_no),
				prefs::expandPanelInDeadZone,
				(value) -> {
					if (value) {
						prefs.setDeadZone(Preferences.DEAD_ZONE_ALL);
					}
					prefs.setExpandPanelInDeadZone(value);
				});
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
			initPreference(R.id.immersive_mode,
					R.string.immersive_mode,
					PreferencesActivity::getImmersiveModeOptions,
					prefs::getImmersiveMode,
					prefs::setImmersiveMode);
		} else {
			findViewById(R.id.immersive_mode).setVisibility(View.GONE);
		}
		initPreference(R.id.animate_in_out,
				R.string.animate_in_out,
				() -> getYesNoOptions(
						R.string.animate_in_out_yes,
						R.string.animate_in_out_no),
				prefs::animateInOut,
				prefs::setAnimateInOut);
		initPreference(R.id.split_pie_menu,
				R.string.split_pie_menu,
				PreferencesActivity::getAlternateMenuOptions,
				prefs::splitPieMenu,
				prefs::setSplitPieMenu);
		initPreference(R.id.circle_swaps_menus,
				R.string.circle_swaps_menus,
				PreferencesActivity::getAlternateMenuOptions,
				prefs::circleSwapsMenus,
				prefs::setCircleSwapsMenus);
		initPreference(R.id.additional_touch_menu,
				R.string.additional_touch_menu,
				PreferencesActivity::getAdditionalTouchMenuOptions,
				prefs::additionalTouchMenu,
				prefs::setAdditionalTouchMenu);
		initPreference(R.id.home_button_opens_drawer,
				R.string.home_button_opens_drawer,
				() -> getYesNoOptions(
						R.string.home_button_opens_drawer_yes,
						R.string.home_button_opens_drawer_no),
				prefs::showDrawerOnHome,
				prefs::setShowDrawerOnHome);
		initPreference(R.id.open_list_with,
				R.string.open_list_with,
				PreferencesActivity::getOpenListWithOptions,
				prefs::openListWith,
				(value) -> {
					prefs.setOpenListWith(value);
					PieLauncherApp.apps.updateIconsAsync(this);
				});
		initPreference(R.id.list_animation_appearance,
				R.string.list_animation_appearance,
				PreferencesActivity::getListAnimationAppearanceOptions,
				prefs::listAnimationAppearance,
				prefs::setListAnimationAppearance);
		initPreference(R.id.display_keyboard,
				R.string.display_keyboard,
				() -> getYesNoOptions(
						R.string.display_keyboard_yes,
						R.string.display_keyboard_no),
				prefs::displayKeyboard,
				prefs::setDisplayKeyboard);
		initPreference(R.id.space_action,
				R.string.space_action,
				() -> getYesNoOptions(
						R.string.space_action_double_launch,
						R.string.space_action_move_selection),
				prefs::doubleSpaceLaunch,
				prefs::setDoubleSpaceLaunch);
		initPreference(R.id.show_app_shortcuts,
				R.string.show_app_shortcuts,
				() -> getYesNoOptions(
						R.string.show_app_shortcuts_yes,
						R.string.show_app_shortcuts_no),
				prefs::showAppShortcuts,
				prefs::setShowAppShortcuts);
		initPreference(R.id.auto_launch_matching,
				R.string.auto_launch_matching,
				() -> getYesNoOptions(
						R.string.auto_launch_matching_yes,
						R.string.auto_launch_matching_no),
				prefs::autoLaunchMatching,
				prefs::setAutoLaunchMatching);
		initPreference(R.id.remember_search_picks,
				R.string.remember_search_picks,
				() -> getYesNoOptions(
						R.string.remember_search_picks_yes,
						R.string.remember_search_picks_no),
				prefs::rememberSearchPicks,
				prefs::setRememberSearchPicks);
		initPreference(R.id.search_strictness,
				R.string.search_strictness,
				PreferencesActivity::getSearchStrictnessOptions,
				prefs::getSearchStrictness,
				prefs::setSearchStrictness);
		initPreference(R.id.search_parameter,
				R.string.search_parameter,
				PreferencesActivity::getSearchParameterOptions,
				prefs::getSearchParameter,
				prefs::setSearchParameter);
		initPreference(R.id.app_sorting,
				R.string.app_sorting,
				PreferencesActivity::getAppSortingOptions,
				prefs::getAppSorting,
				prefs::setAppSorting);
		initPreference(R.id.show_app_names,
				R.string.show_app_names,
				PreferencesActivity::getShowAppNamesOptions,
				prefs::showAppNames,
				prefs::setShowAppNames);
		initPreference(R.id.exclude_pie,
				R.string.exclude_pie,
				PreferencesActivity::getExcludePieOptions,
				prefs::excludePie,
				(value) -> {
					prefs.setExcludePie(value);
					PieLauncherApp.apps.updateIconsAsync(this);
				});
		initPreference(R.id.icon_press,
				R.string.icon_press,
				PreferencesActivity::getIconPressOptions,
				prefs::getIconPress,
				prefs::setIconPress);
		initPreference(R.id.icon_pack,
				R.string.icon_pack,
				this::getIconPackOptions,
				prefs::getIconPack,
				(value) -> {
					prefs.setIconPack(value);
					PieLauncherApp.apps.updateIconsAsync(this);
				},
				() -> PieLauncherApp.iconPack.updatePacks(
						getPackageManager()));
		initPreference(R.id.haptic_feedback,
				R.string.haptic_feedback,
				PreferencesActivity::getHapticFeedbackOptions,
				prefs::hapticFeedback,
				prefs::setHapticFeedback);
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.HONEYCOMB) {
			initPreference(R.id.use_light_dialogs,
					R.string.use_light_dialogs,
					() -> getYesNoOptions(
							R.string.use_light_dialogs_yes,
							R.string.use_light_dialogs_no),
					prefs::useLightDialogs,
					prefs::setUseLightDialogs);
		} else {
			findViewById(R.id.use_light_dialogs).setVisibility(View.GONE);
		}
		initPreference(R.id.force_relaunch,
				R.string.force_relaunch,
				() -> getYesNoOptions(
						R.string.force_relaunch_yes,
						R.string.force_relaunch_no),
				prefs::forceRelaunch,
				prefs::setForceRelaunch);
		TextView versionView = findViewById(R.id.app_version_info);
		versionView.setText(getLabelAndValue(
				this,
				R.string.app_version_title,
				getString(R.string.app_version_summary,
						BuildConfig.VERSION_NAME,
						BuildConfig.VERSION_CODE)));
	}

	private <T, G> void initPreference(
			int viewId,
			int titleId,
			GetOptionsListener<T, G> options,
			GetListener<T> getter,
			SetListener<T> setter) {
		initPreference(viewId, titleId, options, getter, setter, null);
	}

	private <T, G> void initPreference(
			int viewId,
			int titleId,
			GetOptionsListener<T, G> options,
			GetListener<T> getter,
			SetListener<T> setter,
			Initializer initializer) {
		TextView tv = findViewById(viewId);
		initPreference(tv, titleId, options, getter, setter, initializer);
	}

	private <T, G> void initPreference(
			TextView tv,
			int titleId,
			GetOptionsListener<T, G> options,
			GetListener<T> getter,
			SetListener<T> setter,
			Initializer initializer) {
		if (initializer != null) {
			// Run on the database executor because initializers may
			// change state that is also changed while indexing. As
			// that may take a while, show the current options until
			// the initializer is done.
			PieLauncherApp.getDatabase(this).execute(() -> {
				initializer.onInit();
				handler.post(() -> initPreference(
						tv, titleId, options, getter, setter, null));
			});
		}
		Map<T, G> optionsMap = options.onGetOptions();
		tv.setOnClickListener(v -> {
			CharSequence[] items = getItemsFromOptions(optionsMap);
			OptionsDialog.show(this, titleId, items, (view, which) -> {
				Set<T> keys = optionsMap.keySet();
				int i = 0;
				for (T key : keys) {
					if (i++ == which) {
						setter.onSet(key);
						updatePreference(tv, titleId,
								optionsMap.get(getter.onGet()));
						break;
					}
				}
			});
		});
		updatePreference(tv, titleId, optionsMap.get(getter.onGet()));
	}

	private <T, G> CharSequence[] getItemsFromOptions(Map<T, G> options) {
		CharSequence[] items = new CharSequence[options.size()];
		int i = 0;
		for (G value : options.values()) {
			items[i++] = getName(this, value);
		}
		return items;
	}

	private static <T> String getName(Context context, T value) {
		if (value instanceof Integer) {
			return context.getString((Integer) value);
		} else if (value instanceof String) {
			return (String) value;
		} else {
			return null;
		}
	}

	private static <T> void updatePreference(TextView tv, int labelId, T value) {
		if (value != null) {
			tv.setText(getLabelAndValue(tv.getContext(), labelId, value));
		}
	}

	@SuppressWarnings("deprecation")
	private static <T> Spanned getLabelAndValue(
			Context context,
			int labelId,
			T value) {
		String valueString = getName(context, value);
		if (valueString == null) {
			return null;
		}
		// Escape because values may come from other apps, like the
		// names of icon packs.
		String html = "<big><font color=\"#ffffff\">" +
				TextUtils.htmlEncode(context.getString(labelId)) +
				"</font></big><br/>" +
				TextUtils.htmlEncode(valueString);
		if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) {
			return Html.fromHtml(html);
		} else {
			return Html.fromHtml(html, 0);
		}
	}

	private boolean updateDisableBatteryOptimizations() {
		if (BatteryOptimization.isIgnoringBatteryOptimizations(this)) {
			disableBatteryOptimizations.setVisibility(View.GONE);
			return true;
		} else {
			disableBatteryOptimizations.setOnClickListener(v ->
					BatteryOptimization.requestDisable(
							PreferencesActivity.this));
			return false;
		}
	}

	private boolean updateDefaultLauncher() {
		if (DefaultLauncher.isDefault(this)) {
			defaultLauncherView.setVisibility(View.GONE);
			return true;
		} else {
			defaultLauncherView.setOnClickListener(v ->
					DefaultLauncher.setAsDefault(this));
			return false;
		}
	}

	private static void start(Context context, boolean welcome) {
		Intent intent = new Intent(context, PreferencesActivity.class);
		if (welcome) {
			intent.putExtra(WELCOME, true);
		}
		context.startActivity(intent);
	}

	private static Map<Integer, Integer> getOrientationOptions() {
		Map<Integer, Integer> map = new LinkedHashMap<>();
		map.put(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT,
				R.string.orientation_portrait);
		map.put(ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE,
				R.string.orientation_landscape);
		map.put(ActivityInfo.SCREEN_ORIENTATION_USER,
				R.string.orientation_user);
		return map;
	}

	private static Map<Integer, Integer> getDarkenBackgroundOptions() {
		Map<Integer, Integer> map = new LinkedHashMap<>();
		map.put(Preferences.DARKEN_BACKGROUND_NONE,
				R.string.darken_background_no);
		map.put(Preferences.DARKEN_BACKGROUND_LIGHT,
				R.string.darken_background_light);
		map.put(Preferences.DARKEN_BACKGROUND_MEDIUM,
				R.string.darken_background_medium);
		map.put(Preferences.DARKEN_BACKGROUND_HEAVY,
				R.string.darken_background_yes);
		return map;
	}

	private static Map<Integer, Integer> getHomeClockSizeOptions() {
		Map<Integer, Integer> map = new LinkedHashMap<>();
		map.put(Preferences.CLOCK_SIZE_MEDIUM,
				R.string.home_clock_size_medium);
		map.put(Preferences.CLOCK_SIZE_LARGE,
				R.string.home_clock_size_large);
		map.put(Preferences.CLOCK_SIZE_GIANT,
				R.string.home_clock_size_giant);
		return map;
	}

	private static Map<Integer, Integer> getHomeClockStyleOptions() {
		Map<Integer, Integer> map = new LinkedHashMap<>();
		map.put(Preferences.CLOCK_STYLE_WHITE,
				R.string.home_clock_style_white);
		map.put(Preferences.CLOCK_STYLE_WHITE_BOLD,
				R.string.home_clock_style_white_bold);
		map.put(Preferences.CLOCK_STYLE_BLUE,
				R.string.home_clock_style_blue);
		map.put(Preferences.CLOCK_STYLE_TRANSLUCENT_GRAY,
				R.string.home_clock_style_translucent_gray);
		return map;
	}

	private static Map<Integer, Integer> getHomeClockAlignmentOptions() {
		Map<Integer, Integer> map = new LinkedHashMap<>();
		map.put(Preferences.CLOCK_ALIGN_CENTER,
				R.string.home_clock_alignment_center);
		map.put(Preferences.CLOCK_ALIGN_LEFT,
				R.string.home_clock_alignment_left);
		map.put(Preferences.CLOCK_ALIGN_RIGHT,
				R.string.home_clock_alignment_right);
		return map;
	}

	private static Map<Integer, Integer> getBedsideRotationOptions() {
		Map<Integer, Integer> map = new LinkedHashMap<>();
		map.put(Preferences.BEDSIDE_ROTATION_90,
				R.string.bedside_rotation_90);
		map.put(Preferences.BEDSIDE_ROTATION_270,
				R.string.bedside_rotation_270);
		return map;
	}

	private static Map<Integer, Integer> getPieRadiusOptions() {
		Map<Integer, Integer> map = new LinkedHashMap<>();
		map.put(0, R.string.pie_radius_small);
		map.put(1, R.string.pie_radius_medium);
		map.put(2, R.string.pie_radius_large);
		return map;
	}

	private int getPieRadiusSegment() {
		DisplayMetrics dm = getResources().getDisplayMetrics();
		int[] presets = AppPieView.getRadiusPresets(dm);
		int current = prefs.getRadius(true, presets[2]);
		return AppPieView.getRadiusSegment(
				current, presets[0], presets[1], presets[2]);
	}

	private void setPieRadiusSegment(int segment) {
		DisplayMetrics dm = getResources().getDisplayMetrics();
		int[] presets = AppPieView.getRadiusPresets(dm);
		int index = Math.max(0, Math.min(2, segment));
		prefs.setRadius(true, presets[index]);
	}

	private static Map<Integer, Integer> getPieIconScaleOptions() {
		Map<Integer, Integer> map = new LinkedHashMap<>();
		map.put(0, R.string.pie_icon_scale_normal);
		map.put(1, R.string.pie_icon_scale_compact);
		return map;
	}

	private int getPieIconScaleSegment() {
		return prefs.getIconScale(true) < 1f ? 1 : 0;
	}

	private void setPieIconScaleSegment(int segment) {
		prefs.setIconScale(true, segment == 1 ? 0.75f : 1f);
	}

	private static Map<Integer, Integer> getBackgroundBlurRadiusOptions() {
		Map<Integer, Integer> map = new LinkedHashMap<>();
		map.put(20, R.string.background_blur_radius_medium);
		map.put(80, R.string.background_blur_radius_heavy);
		map.put(0, R.string.background_blur_radius_none);
		return map;
	}

	private static Map<Integer, Integer> getDeadZoneOptions() {
		Map<Integer, Integer> map = new LinkedHashMap<>();
		map.put(Preferences.DEAD_ZONE_NONE, R.string.dead_zone_none);
		map.put(Preferences.DEAD_ZONE_TOP, R.string.dead_zone_top);
		map.put(Preferences.DEAD_ZONE_BOTTOM, R.string.dead_zone_bottom);
		map.put(Preferences.DEAD_ZONE_TOP_BOTTOM,
				R.string.dead_zone_top_bottom);
		map.put(Preferences.DEAD_ZONE_ALL, R.string.dead_zone_all);
		return map;
	}

	private static Map<Boolean, Integer> getYesNoOptions(int yesId, int noId) {
		Map<Boolean, Integer> map = new LinkedHashMap<>();
		map.put(Boolean.TRUE, yesId);
		map.put(Boolean.FALSE, noId);
		return map;
	}

	private static Map<Integer, Integer> getImmersiveModeOptions() {
		Map<Integer, Integer> map = new LinkedHashMap<>();
		map.put(Preferences.IMMERSIVE_MODE_DISABLED,
				R.string.immersive_mode_disabled);
		map.put(Preferences.IMMERSIVE_MODE_STATUS_BAR,
				R.string.immersive_mode_status_bar);
		map.put(Preferences.IMMERSIVE_MODE_NAVIGATION_BAR,
				R.string.immersive_mode_navigation_bar);
		map.put(Preferences.IMMERSIVE_MODE_FULL,
				R.string.immersive_mode_full);
		return map;
	}

	private static Map<Integer, Integer> getAdditionalTouchMenuOptions() {
		Map<Integer, Integer> map = getAlternateMenuOptions();
		map.put(Preferences.ALTERNATE_MENU_NONE,
				R.string.additional_touch_menu_default);
		return map;
	}

	private static Map<Integer, Integer> getAlternateMenuOptions() {
		Map<Integer, Integer> map = new LinkedHashMap<>();
		map.put(Preferences.ALTERNATE_MENU_NONE,
				R.string.alternate_menu_none);
		map.put(Preferences.ALTERNATE_MENU_SECONDARY,
				R.string.alternate_menu_secondary);
		map.put(Preferences.ALTERNATE_MENU_ALL_APPS,
				R.string.alternate_menu_all_apps);
		map.put(Preferences.ALTERNATE_MENU_LAST_USED,
				R.string.alternate_menu_last_used);
		return map;
	}

	private static Map<Integer, Integer> getOpenListWithOptions() {
		Map<Integer, Integer> map = new LinkedHashMap<>();
		map.put(Preferences.OPEN_LIST_WITH_TAP,
				R.string.open_list_with_tap);
		map.put(Preferences.OPEN_LIST_WITH_ANY_TOUCH,
				R.string.open_list_with_any_touch);
		map.put(Preferences.OPEN_LIST_WITH_LONG_PRESS,
				R.string.open_list_with_long_press);
		map.put(Preferences.OPEN_LIST_WITH_DOUBLE_TAP,
				R.string.open_list_with_double_tap);
		map.put(Preferences.OPEN_LIST_WITH_TWO_FINGER_TAP,
				R.string.open_list_with_two_finger_tap);
		map.put(Preferences.OPEN_LIST_WITH_FOUR_FINGER_TAP,
				R.string.open_list_with_four_finger_tap);
		map.put(Preferences.OPEN_LIST_WITH_ICON,
				R.string.open_list_with_icon);
		return map;
	}

	private static Map<Integer, Integer> getListAnimationAppearanceOptions() {
		Map<Integer, Integer> map = new LinkedHashMap<>();
		map.put(Preferences.LIST_APPEARANCE_ANIMATION_SLIDE,
				R.string.list_animation_appearance_slide);
		map.put(Preferences.LIST_APPEARANCE_ANIMATION_FADE,
				R.string.list_animation_appearance_fade);
		return map;
	}

	private static Map<Integer, Integer> getSearchStrictnessOptions() {
		Map<Integer, Integer> map = new LinkedHashMap<>();
		map.put(Preferences.SEARCH_STRICTNESS_HAMMING,
				R.string.search_strictness_hamming);
		map.put(Preferences.SEARCH_STRICTNESS_CONTAINS,
				R.string.search_strictness_contains);
		map.put(Preferences.SEARCH_STRICTNESS_STARTS_WITH,
				R.string.search_strictness_starts_with);
		return map;
	}

	private static Map<Integer, Integer> getSearchParameterOptions() {
		Map<Integer, Integer> map = new LinkedHashMap<>();
		map.put(Preferences.SEARCH_PARAMETER_APP_LABEL,
				R.string.search_parameter_app_label);
		map.put(Preferences.SEARCH_PARAMETER_PACKAGE_NAME,
				R.string.search_parameter_package_name);
		return map;
	}

	private static Map<Integer, Integer> getAppSortingOptions() {
		Map<Integer, Integer> map = new LinkedHashMap<>();
		map.put(Preferences.APP_SORT_ALPHABETICAL,
				R.string.app_sorting_alphabetical);
		map.put(Preferences.APP_SORT_FRECENCY,
				R.string.app_sorting_frecency);
		return map;
	}

	private static Map<Integer, Integer> getShowAppNamesOptions() {
		Map<Integer, Integer> map = new LinkedHashMap<>();
		map.put(Preferences.SHOW_APP_NAMES_ALWAYS,
				R.string.show_app_names_always);
		map.put(Preferences.SHOW_APP_NAMES_SEARCH,
				R.string.show_app_names_search);
		map.put(Preferences.SHOW_APP_NAMES_NEVER,
				R.string.show_app_names_never);
		return map;
	}

	private static Map<Integer, Integer> getExcludePieOptions() {
		Map<Integer, Integer> map = new LinkedHashMap<>();
		map.put(Preferences.EXCLUDE_PIE_NONE, R.string.exclude_pie_no);
		map.put(Preferences.EXCLUDE_PIE_PRIMARY, R.string.exclude_pie_yes);
		map.put(Preferences.EXCLUDE_PIE_ALL, R.string.exclude_pie_all);
		return map;
	}

	private static Map<Integer, Integer> getIconPressOptions() {
		Map<Integer, Integer> map = new LinkedHashMap<>();
		map.put(Preferences.ICON_PRESS_DEFAULT, R.string.icon_press_default);
		map.put(Preferences.ICON_PRESS_MENU, R.string.icon_press_menu);
		map.put(Preferences.ICON_LOCK_MENU, R.string.icon_lock_menu);
		return map;
	}

	private Map<String, String> getIconPackOptions() {
		Map<String, String> map = new LinkedHashMap<>();
		map.put(null, getString(R.string.icon_pack_default));
		map.putAll(PieLauncherApp.iconPack.getIconPacks());
		return map;
	}

	private static Map<Integer, Integer> getHapticFeedbackOptions() {
		Map<Integer, Integer> map = new LinkedHashMap<>();
		map.put(Preferences.HAPTIC_FEEDBACK_FOLLOW_SYSTEM,
				R.string.haptic_feedback_follow_system);
		map.put(Preferences.HAPTIC_FEEDBACK_DISABLE_LAUNCH,
				R.string.haptic_feedback_disable_launch);
		map.put(Preferences.HAPTIC_FEEDBACK_DISABLE_ALL,
				R.string.haptic_feedback_disable_all);
		return map;
	}

	private static final class Section {
		private final int entryId;
		private final int containerId;
		private final int titleId;
		private final int[] summaryIds;

		private Section(int entryId, int containerId, int titleId,
				int... summaryIds) {
			this.entryId = entryId;
			this.containerId = containerId;
			this.titleId = titleId;
			this.summaryIds = summaryIds;
		}
	}

	private interface GetOptionsListener<T, G> {
		Map<T, G> onGetOptions();
	}

	private interface GetListener<T> {
		T onGet();
	}

	private interface SetListener<T> {
		void onSet(T value);
	}

	private interface Initializer {
		void onInit();
	}
}
