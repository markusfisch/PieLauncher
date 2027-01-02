package de.markusfisch.android.pielauncher.activity;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.GestureDetector;
import android.view.Menu;
import android.view.MenuItem;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.ImageView;
import android.window.OnBackInvokedCallback;
import android.window.OnBackInvokedDispatcher;

import de.markusfisch.android.pielauncher.R;
import de.markusfisch.android.pielauncher.app.PieLauncherApp;
import de.markusfisch.android.pielauncher.content.AppSearch;
import de.markusfisch.android.pielauncher.content.Apps;
import de.markusfisch.android.pielauncher.graphics.ToolbarBackground;
import de.markusfisch.android.pielauncher.preference.Preferences;
import de.markusfisch.android.pielauncher.view.SoftKeyboard;
import de.markusfisch.android.pielauncher.view.SystemBars;
import de.markusfisch.android.pielauncher.widget.AppPieView;
import de.markusfisch.android.pielauncher.widget.Dialog;
import de.markusfisch.android.pielauncher.widget.PageSwipe;
import de.markusfisch.android.pielauncher.widget.Toaster;
import de.markusfisch.android.pielauncher.widget.WidgetEditor;
import de.markusfisch.android.pielauncher.widget.WidgetLayout;

public class HomeActivity extends Activity {
	private static final String DOUBLE_SPACE = "  ";
	// Some keyboards auto-replace two spaces with this.
	private static final String PERIOD_SPACE = ". ";
	private static final String EDIT_WIDGETS = "edit_widgets";

	private Preferences prefs;
	private SoftKeyboard kb;
	private GestureDetector gestureDetector;
	private PageSwipe pageSwipe;
	private ToolbarBackground toolbarBackground;
	private AppPieView pieView;
	private EditText searchInput;
	private ImageView listButton;
	private WidgetLayout widgetLayout;
	private WidgetEditor widgetEditor;
	private View widgetEditorView;
	private WidgetPicker widgetPicker;
	private boolean updateAfterTextChange = true;
	private boolean showAllAppsOnResume = false;
	private int immersiveMode = Preferences.IMMERSIVE_MODE_DISABLED;
	private long pausedAt = 0L;
	private OnBackInvokedCallback onBackInvokedCallback = null;

	private final Apps.UpdateListener updateListener = new Apps.UpdateListener() {
		@Override
		public void onUpdate() {
			updateAppList(false);
		}

		@Override
		public void onProfilesChanged() {
			pageSwipe.abort();
			if (searchInput.getText().toString().trim().startsWith(
					AppSearch.PRIVATE_SPACE_PREFIX)) {
				clearSearchSilently();
			}
			pieView.onProfilesChanged();
		}

		@Override
		public void onShowAllAppsOnResume() {
			showAllAppsOnResume = true;
		}
	};

	// Goes back to the home screen because that's where the widgets are.
	public static void editWidgets(Context context) {
		Intent intent = new Intent(context, HomeActivity.class);
		intent.putExtra(EDIT_WIDGETS, true);
		context.startActivity(intent);
	}

	@SuppressLint("GestureBackNavigation")
	@Override
	public void onBackPressed() {
		handleBack();
	}

	private void handleBack() {
		if (isEditingWidgets()) {
			hideWidgetEditor();
			return;
		}
		if (pageSwipe.isSwiping()) {
			pageSwipe.swipeTo(PageSwipe.FIRST_PAGE);
			return;
		}
		if (pieView.dismissIconOptions()) {
			return;
		}
		if (pieView.inEditMode()) {
			if (pieView.hasMenuChanges()) {
				askToDiscardMenuChanges();
			} else {
				leaveEditMode(false);
			}
		} else {
			hideAllApps();
		}
	}

	private void askToDiscardMenuChanges() {
		Dialog.newDialog(this)
				.setMessage(R.string.discard_menu_changes)
				.setPositiveButton(R.string.save_menu_changes,
						(dialog, which) -> leaveEditMode(false))
				.setNegativeButton(R.string.discard,
						(dialog, which) -> leaveEditMode(true))
				.show();
	}

	private void leaveEditMode(boolean discard) {
		// The editor may have been closed while the dialog was shown.
		if (!pieView.inEditMode()) {
			return;
		}
		if (discard) {
			pieView.discardMenuChanges();
		}
		slideToDrawer();
	}

	@Override
	public boolean dispatchTouchEvent(MotionEvent ev) {
		if (ev == null) {
			return false;
		}
		if (pageSwipe.onTouchEvent(ev)) {
			return true;
		}
		if (ev.getActionMasked() == MotionEvent.ACTION_DOWN) {
			widgetLayout.setTouchable(pieView.isBackgroundTouchable() &&
					!isEditingWidgets());
		}
		if (widgetLayout.handleTouch(ev)) {
			return true;
		}
		// A touch while the options of an icon are shown can only pick
		// an option or dismiss them.
		if (pieView.inListMode() && !pieView.isShowingIconOptions() &&
				gestureDetector.onTouchEvent(ev)) {
			return true;
		}
		try {
			return super.dispatchTouchEvent(ev);
		} catch (IllegalStateException e) {
			// Never saw this happen on any of my devices but had two reports
			// from Google so it's probably better to catch and ignore this
			// exception than letting the launcher crash.
			return false;
		}
	}

	@Override
	protected void onCreate(Bundle state) {
		super.onCreate(state);

		prefs = PieLauncherApp.getPrefs(this);
		kb = new SoftKeyboard(this);
		gestureDetector = new GestureDetector(this, new FlingListener(
				ViewConfiguration.get(this).getScaledMinimumFlingVelocity()));

		setContentView(R.layout.activity_home);
		registerBackCallback();
		if (!PreferencesActivity.isReady(this)) {
			PreferencesActivity.startWelcome(this);
		}

		toolbarBackground = new ToolbarBackground(getResources());
		pieView = findViewById(R.id.pie);
		searchInput = findViewById(R.id.search);
		listButton = findViewById(R.id.list_button);
		widgetLayout = findViewById(R.id.widgets);
		widgetEditor = findViewById(R.id.widget_handles);
		widgetEditorView = findViewById(R.id.widget_editor);
		View widgetActions = findViewById(R.id.widget_actions);
		ViewGroup.MarginLayoutParams widgetActionsParams =
				(ViewGroup.MarginLayoutParams) widgetActions.getLayoutParams();
		int widgetActionsMargin = widgetActionsParams.bottomMargin;

		pageSwipe = new PageSwipe(pieView, new DrawerAndEditor());

		initPieView();
		initListButton();
		initSearchInput();
		initWidgets();

		ViewGroup.MarginLayoutParams listButtonParams =
				(ViewGroup.MarginLayoutParams) listButton.getLayoutParams();
		int leftMargin = listButtonParams.leftMargin;
		int rightMargin = listButtonParams.rightMargin;
		SystemBars.listenForWindowInsets(pieView,
				(left, top, right, bottom) -> {
					pieView.setPadding(
							left,
							// Never set a top padding because the list should
							// appear under the status bar.
							0,
							right,
							bottom);
					widgetLayout.setPadding(left, top, right, bottom);
					widgetActionsParams.setMargins(left, 0, right,
							widgetActionsMargin + bottom);
					widgetActions.setLayoutParams(widgetActionsParams);
					// Stay clear of a navigation bar at the side.
					listButtonParams.leftMargin = leftMargin + left;
					listButtonParams.rightMargin = rightMargin + right;
					listButton.setLayoutParams(listButtonParams);
				});

		immersiveMode = prefs.getImmersiveMode();
		SystemBars.setTransparentSystemBars(getWindow(), immersiveMode);

		// We may have been started with a request to pin a shortcut, e.g. when
		// a browser adds a PWA to the home screen. No-op for regular launches.
		PieLauncherApp.apps.acceptPinRequest(this, getIntent());
		handleEditWidgets(getIntent());
	}

	@Override
	protected void onActivityResult(int requestCode, int resultCode,
			Intent data) {
		if (widgetPicker == null ||
				!widgetPicker.onActivityResult(requestCode, resultCode)) {
			super.onActivityResult(requestCode, resultCode, data);
		}
	}

	@Override
	public boolean onCreateOptionsMenu(Menu menu) {
		getMenuInflater().inflate(R.menu.home, menu);
		return true;
	}

	@Override
	public boolean onOptionsItemSelected(MenuItem item) {
		if (item.getItemId() == R.id.preferences) {
			showPreferences();
		}
		return super.onOptionsItemSelected(item);
	}

	@Override
	protected void onNewIntent(Intent intent) {
		super.onNewIntent(intent);
		// A shortcut-pin request (e.g. adding a PWA from a browser) arrives
		// here while the launcher is already running. Handle it and return so
		// the home-gesture logic below doesn't act on this unrelated intent.
		if (Apps.isPinItemRequest(intent)) {
			PieLauncherApp.apps.acceptPinRequest(this, intent);
			return;
		}
		if (handleEditWidgets(intent)) {
			return;
		}
		hideWidgetEditor();
		// Because this activity has the launch mode "singleTask", it'll get
		// an onNewIntent() when the activity is re-launched.
		if (intent != null &&
				(intent.getFlags() & Intent.FLAG_ACTIVITY_BROUGHT_TO_FRONT) !=
						Intent.FLAG_ACTIVITY_BROUGHT_TO_FRONT) {
			if (isGestureNavigationEnabled()) {
				if (Build.VERSION.SDK_INT ==
						Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
					// Deal with the gesture navigation/recent apps bug in
					// Android 14:
					// * make the home gesture twice
					// * enter list of recent apps
					// * now an empty, broken screen is in recent apps
					finish();
				} else {
					resetHomeState();
				}
				return;
			}
			// If this activity is re-launched but _not_ brought to front,
			// the home button was pressed while this activity was on screen.
			if (pieView.inEditMode()) {
				pieView.endEditMode();
			} else if (prefs.showDrawerOnHome() &&
					!isSearchVisible() &&
					// Only show all apps if the activity was recently paused
					// (by pressing the home button) and _not_ if onPause()
					// was triggered by pressing the overview button and
					// *then* the home button.
					SystemClock.uptimeMillis() - pausedAt < 100) {
				// onNewIntent() is always followed by onResume()
				showAllAppsOnResume = true;
			}
		}
	}

	@Override
	public void onWindowFocusChanged(boolean hasFocus) {
		super.onWindowFocusChanged(hasFocus);
		// On some devices, after unlock, the activity resumes normally but
		// WindowManager never issues a draw command to its Surface. Forcing
		// an invalidate here triggers a redraw when the window regains focus.
		if (hasFocus) {
			getWindow().getDecorView().invalidate();
		}
	}

	@Override
	public void onRestart() {
		super.onRestart();
		if (prefs.forceRelaunch()) {
			finish();
		}
	}

	@Override
	protected void onStart() {
		super.onStart();
		setRequestedOrientation(prefs.getOrientation());
		if (widgetLayout.isSupported()) {
			updateWidgets();
			PieLauncherApp.getWidgetHost(this).startListening();
		}
	}

	@Override
	protected void onStop() {
		super.onStop();
		if (widgetLayout.isSupported()) {
			PieLauncherApp.getWidgetHost(this).stopListening();
		}
	}

	@Override
	protected void onResume() {
		super.onResume();
		updateSystemBars();
		if (showAllAppsOnResume) {
			showAllApps();
			showAllAppsOnResume = false;
		} else {
			hideAllApps();
		}
	}

	@Override
	protected void onPause() {
		super.onPause();
		pageSwipe.abort();
		pausedAt = SystemClock.uptimeMillis();
	}

	@Override
	protected void onDestroy() {
		unregisterBackCallback();
		pieView.endEditMode();
		// A new instance may already have registered its listener because
		// a finishing activity is destroyed after its successor is created.
		if (PieLauncherApp.apps.getUpdateListener() == updateListener) {
			PieLauncherApp.apps.setUpdateListener(null);
		}
		super.onDestroy();
	}

	private void initPieView() {
		pieView.setWindow(getWindow());
		pieView.setListListener(new AppPieView.ListListener() {
			@Override
			public void onOpenList(boolean resume) {
				showAllAppsOnResume = resume;
				if (pieView.inEditMode()) {
					slideToDrawer();
				} else {
					showAllApps();
				}
			}

			@Override
			public void onHideList() {
				hideAllApps();
			}

			@Override
			public void onTakeIconToEditor() {
				kb.hideFrom(searchInput);
				pageSwipe.slideIn();
			}

			@Override
			public void onScrollList(int y, boolean isScrolling) {
				// The position is negative when a fling goes over the top.
				if (y <= 0) {
					restoreListButton();
				} else if (isScrolling) {
					hideKeyboardAndListButton();
				}
				searchInput.setBackgroundColor(
						toolbarBackground.getColorForY(y));
			}

			@Override
			public void onDragDown(float alpha) {
				if (alpha < 1f) {
					hideKeyboardAndListButton();
				} else {
					restoreListButton();
				}
				searchInput.setBackgroundColor(0);
				setAlpha(searchInput, alpha);
			}
		});
		PieLauncherApp.apps.setUpdateListener(updateListener);
	}

	private void initListButton() {
		listButton.setOnClickListener(v -> {
			if (canChangeListSorting()) {
				toggleListSorting();
			} else {
				showPreferences();
			}
		});
		listButton.setOnLongClickListener(v -> {
			if (canChangeListSorting()) {
				showPreferences();
			} else {
				// There's no swiping to the editor then.
				slideToEditor();
			}
			return true;
		});
	}

	// Without swiping to the editor, where the settings are too, a tap must
	// open the settings.
	private boolean canChangeListSorting() {
		return prefs.getIconPress() != Preferences.ICON_LOCK_MENU;
	}

	private void toggleListSorting() {
		pieView.setListSorting(isListSortedByName()
				? Preferences.APP_SORT_FRECENCY
				: Preferences.APP_SORT_ALPHABETICAL);
		updateListButton();
		updateAppList(true);
	}

	private boolean isListSortedByName() {
		return pieView.getListSorting() == Preferences.APP_SORT_ALPHABETICAL;
	}

	private void updateListButton() {
		if (!canChangeListSorting()) {
			listButton.setImageResource(R.drawable.ic_preferences);
			listButton.setContentDescription(getString(R.string.preferences));
			return;
		}
		boolean byName = isListSortedByName();
		listButton.setImageResource(byName
				? R.drawable.ic_sort_name
				: R.drawable.ic_sort_frecency);
		listButton.setContentDescription(getString(R.string.app_sorting) +
				" " + getString(byName
						? R.string.app_sorting_alphabetical
						: R.string.app_sorting_frecency));
	}

	private void initSearchInput() {
		searchInput.addTextChangedListener(new TextWatcher() {
			@Override
			public void onTextChanged(CharSequence s, int start,
					int before, int count) {
			}

			@Override
			public void beforeTextChanged(CharSequence s, int start,
					int count, int after) {
			}

			@Override
			public void afterTextChanged(Editable e) {
				if (!updateAfterTextChange) {
					return;
				} else if (e.length() > 0) {
					hideListButton();
				}
				String s = e.toString();
				if (s.equals("..")) {
					e.clear();
					showPreferences();
					return;
				} else if (s.equals(",,")) {
					e.clear();
					slideToEditor();
					return;
				}
				// Replace PERIOD_SPACE before updateAppList().
				if (endsWithDoubleSpace(e)) {
					pieView.launchSelectedAppFromList();
				}
				updateAppList(true);
				// Check icon count after the list was updated.
				if (prefs.autoLaunchMatching() &&
						pieView.getIconCount() == 1) {
					pieView.launchSelectedAppFromList();
				}
			}
		});
		searchInput.setOnEditorActionListener((v, actionId, event) -> {
			switch (actionId) {
				case EditorInfo.IME_ACTION_GO:
				case EditorInfo.IME_ACTION_SEND:
				case EditorInfo.IME_ACTION_DONE:
				case EditorInfo.IME_ACTION_NEXT:
				case EditorInfo.IME_ACTION_SEARCH:
				case EditorInfo.IME_NULL:
					if (!searchInput.getText().toString().isEmpty()) {
						pieView.launchSelectedAppFromList();
					}
					hideAllApps();
					return true;
				default:
					return false;
			}
		});
	}

	private void initWidgets() {
		widgetEditor.setLayout(widgetLayout);
		// Continue with the pie menu when a widget is held.
		widgetLayout.setHoldListener(super::dispatchTouchEvent);
		if (!widgetLayout.isSupported()) {
			return;
		}
		pieView.setBackgroundListener(
				alpha -> setAlpha(widgetLayout, alpha));
		widgetPicker = new WidgetPicker(this, id -> {
			widgetLayout.addWidget(id);
			updateWidgets();
			widgetEditor.selectLast();
		});
		findViewById(R.id.add_widget).setOnClickListener(
				v -> widgetPicker.show());
		findViewById(R.id.widgets_done).setOnClickListener(
				v -> hideWidgetEditor());
	}

	private void updateWidgets() {
		widgetLayout.update();
		pieView.setKeepBackground(widgetLayout.hasWidgets());
	}

	private boolean handleEditWidgets(Intent intent) {
		if (intent == null || !intent.getBooleanExtra(EDIT_WIDGETS, false) ||
				!widgetLayout.isSupported()) {
			return false;
		}
		// Don't open the editor again when the activity is recreated.
		intent.removeExtra(EDIT_WIDGETS);
		resetHomeState();
		widgetLayout.removeUnavailable();
		updateWidgets();
		widgetEditor.select(null);
		widgetEditorView.setVisibility(View.VISIBLE);
		return true;
	}

	private boolean isEditingWidgets() {
		return widgetEditorView.getVisibility() == View.VISIBLE;
	}

	private void hideWidgetEditor() {
		if (isEditingWidgets()) {
			widgetEditorView.setVisibility(View.GONE);
			// All widgets may have been removed.
			updateWidgets();
		}
	}

	private boolean endsWithDoubleSpace(Editable e) {
		boolean doubleSpaceLaunch = prefs.doubleSpaceLaunch();
		String s = e.toString();
		String suffix = doubleSpaceLaunch && s.endsWith(DOUBLE_SPACE)
				? DOUBLE_SPACE
				// PERIOD_SPACE means a new, different search result.
				: s.endsWith(PERIOD_SPACE) ? PERIOD_SPACE : null;
		if (suffix != null) {
			updateAfterTextChange = false;
			e.clear();
			e.append(s.substring(0, s.length() - suffix.length()));
			if (!doubleSpaceLaunch) {
				// Restore the two spaces for moving the selection.
				e.append(DOUBLE_SPACE);
			}
			updateAfterTextChange = true;
			return doubleSpaceLaunch;
		}
		return false;
	}

	private void updateSystemBars() {
		int newImmersiveMode = prefs.getImmersiveMode();
		if (immersiveMode != newImmersiveMode) {
			immersiveMode = newImmersiveMode;
			SystemBars.setSystemUIVisibility(getWindow(), immersiveMode);
		}
	}

	private void showPreferences() {
		// Hide searchInput to avoid inactive InputConnection.
		hideAllApps();
		PreferencesActivity.start(this);
		showAllAppsOnResume = true;
	}

	private void showEditor() {
		hideAllApps();
		pieView.showEditor();
	}

	private void slideToEditor() {
		pieView.dismissIconOptions();
		pageSwipe.swipeTo(PageSwipe.SECOND_PAGE);
	}

	private void slideToDrawer() {
		if (!pageSwipe.swipeTo(PageSwipe.FIRST_PAGE)) {
			pieView.endEditMode(true);
			showDrawer();
		}
	}

	// Show the button again when it isn't in the way anymore.
	private void restoreListButton() {
		if (isSearchVisible() && searchInput.length() == 0) {
			listButton.setVisibility(View.VISIBLE);
		}
	}

	private void hideListButton() {
		if (listButton.getVisibility() == View.VISIBLE) {
			listButton.setVisibility(View.GONE);
		}
	}

	private void showAllApps() {
		if (!isSearchVisible()) {
			pieView.setListSorting(prefs.getAppSorting());
		}
		showDrawer();
	}

	// Keeps the sorting of the list.
	private void showDrawer() {
		pageSwipe.abort();
		if (isSearchVisible()) {
			return;
		}
		prepareAllApps();
		openAllApps();
	}

	private void openAllApps() {
		if (prefs.displayKeyboard()) {
			kb.showFor(searchInput);
		}
		pieView.showList();
	}

	private void prepareAllApps() {
		searchInput.setVisibility(View.VISIBLE);
		updateListButton();
		listButton.setVisibility(View.VISIBLE);
		setAlpha(searchInput, 1f);

		clearSearchSilently();

		updateAppList(true);
	}

	// Clear the search input without filtering the list.
	private void clearSearchSilently() {
		updateAfterTextChange = false;
		searchInput.getText().clear();
		updateAfterTextChange = true;
	}

	private void setAlpha(View view, float alpha) {
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.HONEYCOMB) {
			view.setAlpha(alpha);
		}
	}

	private void setTranslationX(View view, float x) {
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.HONEYCOMB) {
			view.setTranslationX(x);
		}
	}

	private void hideAllApps() {
		pageSwipe.abort();
		if (isSearchVisible()) {
			searchInput.setVisibility(View.GONE);
			hideKeyboardAndListButton();
		}
		// Ensure the pie menu is initially hidden because on some devices
		// there's not always a matching ACTION_UP/_CANCEL event for every
		// ACTION_DOWN event.
		pieView.hideList();
	}

	private void resetHomeState() {
		showAllAppsOnResume = false;
		pieView.endEditMode();
		hideAllApps();
	}

	private void hideKeyboardAndListButton() {
		kb.hideFrom(searchInput);
		hideListButton();
	}

	private boolean isSearchVisible() {
		return searchInput.getVisibility() == View.VISIBLE;
	}

	private boolean isGestureNavigationEnabled() {
		return Settings.Secure.getInt(getContentResolver(),
				"navigation_mode", 0) == 2;
	}

	private void updateAppList(boolean resetScroll) {
		pieView.filterAppList(searchInput.getText().toString(), resetScroll);
	}

	private void registerBackCallback() {
		if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
				onBackInvokedCallback != null) {
			return;
		}

		onBackInvokedCallback = this::handleBack;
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

	// The app drawer and, to the right of it, the editor.
	private class DrawerAndEditor implements PageSwipe.Listener {
		@Override
		public boolean canSwipe(MotionEvent event) {
			// This setting is there to keep users out of the editor.
			if (prefs.getIconPress() == Preferences.ICON_LOCK_MENU) {
				return false;
			}
			if (pieView.inListMode()) {
				return !pieView.isShowingIconOptions() &&
						// Swiping in the search input moves the cursor.
						event.getY() >= searchInput.getBottom();
			}
			return pieView.inEditMode();
		}

		@Override
		public int getCurrentPage() {
			return pieView.inEditMode()
					? PageSwipe.SECOND_PAGE
					: PageSwipe.FIRST_PAGE;
		}

		@Override
		public boolean onSwipeStart() {
			boolean fromEditor = pieView.inEditMode();
			if ((!fromEditor && !pieView.inListMode()) ||
					pieView.isHoldingIcon() ||
					pieView.isHoldingMenu() ||
					pieView.isShowingIconOptions()) {
				return false;
			}
			if (!fromEditor && PieLauncherApp.apps.isIndexing()) {
				// Stay in the list because the editor wouldn't open.
				Toaster.toast(HomeActivity.this,
						R.string.editor_unavailable_while_loading);
				return false;
			}
			cancelTouch();
			if (fromEditor) {
				prepareAllApps();
			} else {
				kb.hideFrom(searchInput);
			}
			pieView.startPaging();
			return true;
		}

		@Override
		public void onSwipe(float position) {
			float x = -Math.round(position * pieView.getWidth());
			setTranslationX(searchInput, x);
			setTranslationX(listButton, x);
			pieView.setPagePosition(position);
		}

		@Override
		public void onSwipeEnd(int fromPage, int toPage) {
			setTranslationX(searchInput, 0f);
			setTranslationX(listButton, 0f);
			if (toPage == PageSwipe.SECOND_PAGE) {
				searchInput.setVisibility(View.GONE);
				hideListButton();
				if (fromPage != toPage) {
					showEditor();
				}
			} else if (fromPage != toPage) {
				// Keep a new menu because the next app goes there.
				pieView.endEditMode(true);
				openAllApps();
			}
			pieView.stopPaging();
			if (toPage == PageSwipe.SECOND_PAGE && !pieView.inEditMode()) {
				// Indexing began during the swipe.
				showAllApps();
			}
		}

		// Take the touch away from the views and the gesture detector.
		private void cancelTouch() {
			long now = SystemClock.uptimeMillis();
			MotionEvent cancel = MotionEvent.obtain(now, now,
					MotionEvent.ACTION_CANCEL, 0f, 0f, 0);
			gestureDetector.onTouchEvent(cancel);
			HomeActivity.super.dispatchTouchEvent(cancel);
			cancel.recycle();
		}
	}

	private class FlingListener extends GestureDetector.SimpleOnGestureListener {
		private final int minimumVelocity;

		private FlingListener(int minimumVelocity) {
			this.minimumVelocity = minimumVelocity;
		}

		@Override
		public boolean onScroll(
				MotionEvent e1,
				MotionEvent e2,
				float distanceX,
				float distanceY) {
			if (pieView.appListNotScrolled() &&
					!pieView.isScrollingAppShortcuts() &&
					Math.abs(distanceY) > Math.abs(distanceX)) {
				pieView.dragDownListBy(distanceY);
			}
			return false;
		}

		@Override
		public boolean onFling(
				MotionEvent e1,
				MotionEvent e2,
				float velocityX,
				float velocityY) {
			if (pieView.appListNotScrolled() &&
					!pieView.isScrollingAppShortcuts() &&
					velocityY > velocityX &&
					velocityY >= minimumVelocity &&
					e1 != null && e2 != null &&
					e2.getY() - e1.getY() > 0) {
				pieView.resetScroll();
				hideAllApps();
				return true;
			}
			return false;
		}
	}
}
