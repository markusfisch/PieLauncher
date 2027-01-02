package de.markusfisch.android.pielauncher.widget;

import android.annotation.SuppressLint;
import android.annotation.TargetApi;
import android.content.Context;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.DashPathEffect;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Point;
import android.graphics.PorterDuff;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.RenderEffect;
import android.graphics.RenderNode;
import android.graphics.Shader;
import android.os.Build;
import android.os.SystemClock;
import android.text.Layout;
import android.text.StaticLayout;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.util.DisplayMetrics;
import android.util.SparseArray;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsAnimation;
import android.widget.OverScroller;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;

import de.markusfisch.android.pielauncher.R;
import de.markusfisch.android.pielauncher.activity.PickIconActivity;
import de.markusfisch.android.pielauncher.activity.PreferencesActivity;
import de.markusfisch.android.pielauncher.app.PieLauncherApp;
import de.markusfisch.android.pielauncher.content.AppLauncher;
import de.markusfisch.android.pielauncher.content.AppSearch;
import de.markusfisch.android.pielauncher.content.Apps;
import de.markusfisch.android.pielauncher.content.Database;
import de.markusfisch.android.pielauncher.content.MenuItems;
import de.markusfisch.android.pielauncher.content.Menus;
import de.markusfisch.android.pielauncher.graphics.BackgroundBlur;
import de.markusfisch.android.pielauncher.graphics.CanvasPieMenu;
import de.markusfisch.android.pielauncher.graphics.Converter;
import de.markusfisch.android.pielauncher.graphics.PieMenu;
import de.markusfisch.android.pielauncher.preference.Preferences;
import de.markusfisch.android.pielauncher.view.SystemBars;

public class AppPieView extends View {
	public interface BackgroundListener {
		// Only the wallpaper can be blurred, so what's in front of it
		// needs to fade out.
		void onBackgroundAlpha(float alpha);
	}

	public interface ListListener {
		void onOpenList(boolean resume);

		void onHideList();

		// Invoked when an icon is taken from the list to the editor.
		void onTakeIconToEditor();

		void onScrollList(int y, boolean isScrolling);

		void onDragDown(float alpha);
	}

	private static final int HAPTIC_FEEDBACK_DOWN =
			Build.VERSION.SDK_INT < Build.VERSION_CODES.M
					? HapticFeedbackConstants.KEYBOARD_TAP
					: HapticFeedbackConstants.CONTEXT_CLICK;
	private static final int HAPTIC_FEEDBACK_CONFIRM =
			Build.VERSION.SDK_INT < Build.VERSION_CODES.R
					? HAPTIC_FEEDBACK_DOWN
					: HapticFeedbackConstants.CONFIRM;
	private static final int HAPTIC_FEEDBACK_CHOICE =
			Build.VERSION.SDK_INT < Build.VERSION_CODES.UPSIDE_DOWN_CAKE
					? HAPTIC_FEEDBACK_DOWN
					: HapticFeedbackConstants.SEGMENT_TICK;
	private static final int MODE_PIE = 0;
	private static final int MODE_LIST = 1;
	private static final int MODE_EDIT = 2;
	// Icons are centered on the radius and at most .8 of it wide.
	private static final float PIE_REACH = 1.4f;
	// Time to hold an icon over a number before its menu opens.
	private static final long OPEN_MENU_DELAY = 400L;
	private static final float INACTIVE_DOT_ALPHA = .5f;
	// The number of a dragged menu must be visible under the finger.
	private static final float DRAGGED_CHIP_SCALE = 1.6f;
	// Distance to swipe to the next menu, in multiples of the touch slop.
	private static final float MENU_SWIPE_SLOPS = 6f;
	// Timing of the numbers sliding in, in units of the animation duration.
	private static final float CHIP_DELAY = .5f;
	private static final float CHIP_STAGGER = .1f;
	private static final float CHIP_SLIDE = .75f;
	private static final float UNAVAILABLE_CHIP_ALPHA = .4f;
	private static final int MAX_VISIBLE_APP_SHORTCUTS = 4;
	private static final int DEFAULT_COLUMNS = 5;
	private static final int ICON_OPTION_ADD = 0;
	private static final int ICON_OPTION_INFO = 1;
	private static final int ICON_OPTION_HIDE = 2;
	private static final int ICON_OPTION_CHANGE_ICON = 3;

	private final CanvasPieMenu<Apps.AppIcon> pieMenu = new CanvasPieMenu<>();
	private final Menus menus = PieLauncherApp.apps.menus;
	private final Fade fadePie = new Fade();
	private final Fade fadeList = new Fade();
	private final Fade fadeEdit = new Fade();
	private final ArrayList<Apps.AppIcon> backup = new ArrayList<>();
	// State of all menus when the editor was opened to be able to
	// discard all changes of an editing session.
	private final ArrayList<MenuState> session = new ArrayList<>();
	// Geometry of the menu that is currently shown.
	private final PieGeometry geometry = new PieGeometry();
	private final ArrayList<Apps.AppIcon> ungrabbedIcons = new ArrayList<>();
	private final HashMap<Apps.AppIcon, List<Apps.AppIcon>> appShortcutsCache =
			new HashMap<>();
	private final ColorMatrixColorFilter dimFilter;
	private final Paint paintList = new Paint(Paint.FILTER_BITMAP_FLAG);
	private final Paint paintDropZone = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint paintPressed = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint paintChip = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint paintDashed = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final TextPaint paintChipText = new TextPaint(
			Paint.ANTI_ALIAS_FLAG);
	private final Paint paintAction = new Paint(Paint.FILTER_BITMAP_FLAG);
	private final Paint paintAppShortcuts = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint paintAppShortcutsThumb =
			new Paint(Paint.ANTI_ALIAS_FLAG);
	private final TextPaint paintText = new TextPaint(Paint.ANTI_ALIAS_FLAG);
	private final TextPaint paintAppShortcutText =
			new TextPaint(Paint.ANTI_ALIAS_FLAG);
	private final Point touch = new Point();
	private final Rect drawRect = new Rect();
	private final Rect iconStartRect = new Rect();
	private final Rect iconCenterRect = new Rect();
	private final Rect iconEndRect = new Rect();
	private final Rect iconChangeTwistRect = new Rect();
	private final Rect iconChangeIconScaleRect = new Rect();
	private final Rect iconChangeRadiusRect = new Rect();
	// Actions of the editor while an icon is grabbed.
	private final Rect[] grabbedIconActionRects = {
			iconStartRect,
			iconCenterRect,
			iconEndRect
	};
	private final Rect[] editorActionRects = {
			iconStartRect,
			iconCenterRect,
			iconEndRect,
			iconChangeTwistRect,
			iconChangeIconScaleRect,
			iconChangeRadiusRect
	};
	private final Rect appShortcutsRect = new Rect();
	private final RectF appShortcutsCard = new RectF();
	private final Path backdropClip = new Path();
	private final RectF appShortcutsThumb = new RectF();
	private final ArrayList<String> iconOptionLabels = new ArrayList<>();
	private final ArrayList<Integer> iconOptionIds = new ArrayList<>();
	private final RectF iconOptionsCard = new RectF();
	private final RectF iconOptionsDrawnCard = new RectF();
	private final RectF iconOptionRow = new RectF();
	private final OverScroller appShortcutsScroller;
	private final Bitmap iconAdd;
	private final Bitmap iconRemove;
	private final Bitmap iconEdit;
	private final Bitmap iconHide;
	private final Bitmap iconDetails;
	private final Bitmap iconDone;
	private final Bitmap iconPreferences;
	private final Bitmap iconLaunchFirst;
	private final String loadingTip;
	private final String emptyMenuTip;
	private final String dragToOrderTip;
	private final String removeIconTip;
	private final String editAppTip;
	private final String hideAppTip;
	private final String removeAppTip;
	private final Preferences prefs;
	private final long tapOrScrollTimeout;
	private final long longPressTimeout;
	private final long doubleTapTimeout;
	private final int listPadding;
	private final int searchInputHeight;
	private final int iconSize;
	private final int iconTextPadding;
	private final int spaceBetween;
	private final int wideColumnWidth;
	private final int iconLaunchFirstHalf;
	private final int appShortcutHeight;
	private final int appShortcutIconSize;
	private final int appShortcutsVerticalPadding;
	private final int iconOptionsPadding;
	private final int iconOptionsMinWidth;
	private final int alphaAppShortcuts;
	private final int alphaAppShortcutsThumb;
	private final int translucentBackgroundColor;
	private final int alphaDropZone;
	private final int alphaPressed;
	private final int alphaText;
	private final int minFlingVelocity;
	private final int maxFlingVelocity;
	private final float maxBlurRadius;
	private final float dp;
	private final float textHeight;
	private final float textOffset;
	private final float touchSlopSq;
	private final float chipTextOffset;
	private final int chipRadius;
	private final int chipExtent;
	private final int chipStep;
	private final int chipReach;
	private final float menuSwipeDistanceSq;
	private final int chipMargin;
	private final float dotSize;
	private final float dotGap;
	private final float activeDotLength;
	private final RectF dotRect = new RectF();
	private final int chipColor;
	private final int activeChipColor;
	private final int chipTextColor;
	private final int activeChipTextColor;

	private Window window;
	private RenderNode pieRenderNode;
	private RenderNode listRenderNode;
	private RenderNode backdropNode;
	private int viewWidth;
	private int viewHeight;
	private int controlsPadding;
	private int editorCenterX;
	private int editorCenterY;
	private int actionSize;
	private int actionSizeSq;
	private int deadZoneTop;
	private int deadZoneBottom;
	private int deadZoneLeft;
	private int deadZoneRight;
	private int listFadeHeight;
	private int minRadius;
	private int medRadius;
	private int maxRadius;
	private float minIconScale;
	private int sessionOpenListWith;
	private int listSorting;
	private float dragDistance;
	private float dragProgress;
	private int maxScrollY;
	private int lastScrollY;
	private int lastInsertAt;
	private int lastSelectedIcon;
	private int currentBackgroundBlur;
	private int currentPieBlur;
	private int currentListBlur;
	private int selectedApp = -1;
	private int keyboardHeight = -1;
	private int appShortcutsScrollY;
	private int maxAppShortcutsScrollY;
	private int mode = MODE_PIE;
	// Destination chosen with + in the editor, until the list closes.
	private int pendingMenuIndex = -1;
	private ListListener listListener;
	// True if there's more than the wallpaper behind this view.
	private boolean keepBackground;
	private BackgroundListener backgroundListener;
	private float backgroundAlpha = 1f;
	private Runnable performActionRunnable;
	private List<Apps.AppIcon> appList;
	private Rect highlightedAction;
	// The row of numbers to switch menus in the editor. Kept separately
	// because the menus may change while the editor fades out.
	private int chipCount;
	private int activeChip;
	private boolean showAddChip;
	private int pressedChip = -1;
	private int draggedChip = -1;
	private int draggedChipFrom = -1;
	// True if the row is on the opposite side because the pie menu would
	// cover it.
	private boolean chipsAtStart;
	private long chipsShownAt;
	// Number the grabbed icon is held over.
	private int hoveredChip = -1;
	private long hoveredChipAt;
	// Menu the grabbed icon was taken from and its icons at that time,
	// set once the icon was dragged into another menu.
	private MenuItems originMenu;
	private final ArrayList<Apps.AppIcon> originBackup = new ArrayList<>();
	private StaticLayout emptyMenuLayout;
	private Apps.AppIcon grabbedIcon;
	private Apps.AppIcon touchedIcon;
	private Apps.AppIcon highlightedIcon;
	private Apps.AppIcon launchingIcon;
	private long highlightedFrom;
	private long grabbedIconAt;
	private long lastTapUpTime;
	private Runnable cancelTouch;
	private int profileGeneration;
	private long lastCircleAt;
	private int circleDirection;
	private final ArrayList<CanvasPieMenu.CanvasIcon> outgoingPieIcons =
			new ArrayList<>();
	private Bitmap iconChangeTwist;
	private Bitmap iconChangeIconScale;
	private Bitmap iconChangeRadius;
	private boolean neverDropped = false;
	private boolean appListIsFiltered = false;
	private long appShortcutsExpandFrom;
	private boolean appShortcutsVisible = false;
	private boolean appShortcutsTouched = false;
	private String appListQuery;
	private Apps.AppIcon appShortcutsOwner;
	private List<Apps.AppIcon> appShortcuts;
	// App whose options are shown in a card next to its icon.
	private Apps.AppIcon iconOptionsOwner;
	private long iconOptionsShownAt;
	private float iconOptionsPivotX;
	private float iconOptionsPivotY;
	private float iconOptionsScale;
	private float iconOptionsAlpha;
	private int pressedIconOption = -1;
	// True while the list and the editor move like two adjacent pages.
	private boolean paging = false;
	// From 0 (list) to 1 (editor).
	private float pagePosition;
	// Scroll position of the list if the view itself isn't scrolled
	// anymore because the mode has already changed.
	private int pageListScrollY;
	private int pageEditX;
	private int grabbedIconEditX;

	public AppPieView(Context context, AttributeSet attr) {
		super(context, attr);

		prefs = PieLauncherApp.getPrefs(context);

		Resources res = context.getResources();
		DisplayMetrics dm = res.getDisplayMetrics();
		dp = dm.density;
		float sp = dm.scaledDensity;

		pieMenu.icons = menus.getPrimary();
		pieMenu.onCircle(this::onCircle);

		controlsPadding = Math.round(80f * dp);
		listPadding = Math.round(16f * dp);
		searchInputHeight = Math.round(112f * dp);
		iconSize = Math.round(48f * dp);
		iconTextPadding = Math.round(12f * dp);
		spaceBetween = Math.round(4f * dp);
		wideColumnWidth = Math.round(100f * dp);
		appShortcutHeight = Math.round(48f * dp);
		appShortcutIconSize = Math.round(32f * dp);
		appShortcutsVerticalPadding = listPadding -
				(appShortcutHeight - appShortcutIconSize) / 2;
		maxBlurRadius = iconSize * .35f;
		iconOptionsPadding = Math.round(8f * dp);
		iconOptionsMinWidth = Math.round(160f * dp);

		loadingTip = context.getString(R.string.tip_loading);
		emptyMenuTip = context.getString(R.string.tip_empty_menu);
		dragToOrderTip = context.getString(R.string.tip_drag_to_order);
		removeIconTip = context.getString(R.string.tip_remove_icon);
		editAppTip = context.getString(R.string.change_icon);
		hideAppTip = context.getString(R.string.hide_app);
		removeAppTip = context.getString(R.string.tip_remove_app);

		paintDropZone.setColor(res.getColor(R.color.bg_drop_zone));
		paintDropZone.setStyle(Paint.Style.FILL);
		alphaDropZone = paintDropZone.getAlpha();
		paintPressed.setColor(res.getColor(R.color.bg_action_pressed));
		paintPressed.setStyle(Paint.Style.FILL);
		alphaPressed = paintPressed.getAlpha();

		paintText.setColor(res.getColor(R.color.text_color));
		alphaText = paintText.getAlpha();
		paintText.setTextAlign(Paint.Align.CENTER);
		paintText.setTextSize(14f * sp);
		textHeight = paintText.descent() - paintText.ascent();
		textOffset = (textHeight / 2) - paintText.descent();

		chipRadius = Math.round(13.5f * dp);
		// The space a number takes up is larger than its circle so it's
		// easy to hit.
		chipExtent = Math.round(20f * dp);
		chipStep = Math.round(40f * dp);
		// The numbers are close together, but there's space above and below
		// the row (or next to it in landscape orientation).
		chipReach = Math.round(28f * dp);
		chipMargin = Math.round(8f * dp);
		dotSize = 6f * dp;
		dotGap = 6f * dp;
		activeDotLength = 18f * dp;
		chipColor = res.getColor(R.color.bg_drop_zone);
		activeChipColor = res.getColor(R.color.bg_button);
		chipTextColor = res.getColor(R.color.text_color);
		activeChipTextColor = res.getColor(R.color.button_text);
		paintChipText.setTextAlign(Paint.Align.CENTER);
		paintChipText.setTextSize(11.5f * sp);
		chipTextOffset = -(paintChipText.ascent() +
				paintChipText.descent()) / 2;
		paintDashed.setColor(chipTextColor);
		paintDashed.setStyle(Paint.Style.STROKE);
		paintDashed.setStrokeWidth(1.5f * dp);
		paintDashed.setPathEffect(new DashPathEffect(
				new float[]{4f * dp, 4f * dp}, 0));

		translucentBackgroundColor = res.getColor(R.color.bg_ui);

		paintAppShortcuts.setColor(res.getColor(R.color.bg_app_shortcuts));
		paintAppShortcuts.setStyle(Paint.Style.FILL);
		alphaAppShortcuts = paintAppShortcuts.getAlpha();
		paintAppShortcutsThumb.setColor(res.getColor(R.color.separator));
		paintAppShortcutsThumb.setStyle(Paint.Style.FILL);
		alphaAppShortcutsThumb = paintAppShortcutsThumb.getAlpha();
		appShortcutsScroller = new OverScroller(context);
		paintAppShortcutText.setColor(res.getColor(R.color.text_color));
		paintAppShortcutText.setTextSize(14f * sp);

		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
			pieRenderNode = new RenderNode("PieMenu");
			listRenderNode = new RenderNode("List");
		}

		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
			backdropNode = new RenderNode("Backdrop");
			backdropNode.setRenderEffect(RenderEffect.createBlurEffect(
					maxBlurRadius, maxBlurRadius, Shader.TileMode.CLAMP));
		}

		// Set up dim filter.
		{
			float dimAmount = .5f;
			ColorMatrix colorMatrix = new ColorMatrix();
			colorMatrix.setScale(dimAmount, dimAmount, dimAmount, 1);
			dimFilter = new ColorMatrixColorFilter(colorMatrix);
		}

		iconAdd = Converter.getBitmapFromDrawable(res, R.drawable.ic_add);
		iconEdit = Converter.getBitmapFromDrawable(res, R.drawable.ic_edit);
		iconHide = Converter.getBitmapFromDrawable(res, R.drawable.ic_hide);
		iconRemove = Converter.getBitmapFromDrawable(res,
				R.drawable.ic_remove);
		iconDetails = Converter.getBitmapFromDrawable(res,
				R.drawable.ic_details);
		iconDone = Converter.getBitmapFromDrawable(res, R.drawable.ic_done);
		iconPreferences = Converter.getBitmapFromDrawable(res,
				R.drawable.ic_preferences);
		iconLaunchFirst = Converter.getBitmapFromDrawable(res,
				R.drawable.ic_launch_first);
		iconLaunchFirstHalf = iconLaunchFirst.getWidth() >> 1;

		listSorting = prefs.getAppSorting();

		ViewConfiguration configuration = ViewConfiguration.get(context);
		float touchSlop = configuration.getScaledTouchSlop();
		touchSlopSq = touchSlop * touchSlop;
		float menuSwipeDistance = touchSlop * MENU_SWIPE_SLOPS;
		menuSwipeDistanceSq = menuSwipeDistance * menuSwipeDistance;
		minFlingVelocity = configuration.getScaledMinimumFlingVelocity();
		maxFlingVelocity = configuration.getScaledMaximumFlingVelocity();
		tapOrScrollTimeout = ViewConfiguration.getTapTimeout();
		longPressTimeout = ViewConfiguration.getLongPressTimeout();
		doubleTapTimeout = ViewConfiguration.getDoubleTapTimeout();
		if (PieLauncherApp.apps.isEmpty()) {
			PieLauncherApp.apps.indexAppsAsync(context);
		}
		initTouchListener();
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
			trackKeyboardApi30();
		}
	}

	public void setWindow(Window window) {
		this.window = window;
	}

	public void setListListener(ListListener listener) {
		listListener = listener;
	}

	public void setBackgroundListener(BackgroundListener listener) {
		backgroundListener = listener;
	}

	public void setKeepBackground(boolean keep) {
		keepBackground = keep;
		invalidate();
	}

	// Returns true if a new touch may go to what's behind this view.
	// While an action is pending, the touch may just have been interrupted.
	public boolean isBackgroundTouchable() {
		return mode == MODE_PIE && performActionRunnable == null;
	}

	public void resetScroll() {
		lastScrollY = 0;
	}

	public boolean isShowingIconOptions() {
		return iconOptionsOwner != null;
	}

	public boolean dismissIconOptions() {
		if (iconOptionsOwner == null) {
			return false;
		}
		iconOptionsOwner = null;
		pressedIconOption = -1;
		touchedIcon = null;
		highlightedIcon = null;
		highlightedFrom = 0;
		invalidate();
		return true;
	}

	public void showList() {
		dismissIconOptions();
		if (mode == MODE_EDIT) {
			endEditMode();
		}
		if (mode == MODE_LIST) {
			return;
		}
		mode = MODE_LIST;
		pieMenu.addScrollShift(lastScrollY);
		scrollList(lastScrollY, false);
		setVerticalScrollBarEnabled(true);
		resetDragDownList();
		fadeList.fadeIn();
		invalidate();
	}

	public void hideList() {
		pendingMenuIndex = -1;
		dismissIconOptions();
		if (mode == MODE_EDIT) {
			endEditMode();
		}
		if (mode == MODE_PIE) {
			return;
		}
		fadeList.maxIn = dragProgress;
		fadeOutMode();
		mode = MODE_PIE;
		resetScrollWithoutAnimation();
		setVerticalScrollBarEnabled(false);
		invalidate();
	}

	public void dragDownListBy(float y) {
		if (mode != MODE_LIST) {
			return;
		}
		dragDistance -= y;
		dragProgress = clamp(1f - (dragDistance / listFadeHeight), 0f, 1f);
		invalidate();
	}

	public void showEditor() {
		editIcon(null);
		invalidate();
	}

	public boolean isHoldingIcon() {
		return grabbedIcon != null;
	}

	// Returns true if the touch is on a number that can be dragged.
	public boolean isHoldingMenu() {
		return draggedChip > -1 || canDragMenuChip(pressedChip);
	}

	// Show the list and the editor next to each other, without changing
	// the mode.
	public void startPaging() {
		resetHighlightedAction();
		if (mode == MODE_LIST) {
			ensureEditableMenu();
			resetMenuChips();
		}
		// Have the icons in place from the start so only the page moves.
		setCenter(editorCenterX, editorCenterY);
		// Use the actual center because it may have been clamped.
		pieMenu.calculate(pieMenu.getCenterX(), pieMenu.getCenterY());
		pieMenu.initSmoothing();
		setVerticalScrollBarEnabled(false);
		pagePosition = mode == MODE_EDIT ? 1f : 0f;
		pageListScrollY = 0;
		paging = true;
		invalidate();
	}

	public void setPagePosition(float position) {
		pagePosition = position;
		invalidate();
	}

	// Must be called after switching the mode to the page to stay on.
	public void stopPaging() {
		paging = false;
		pageListScrollY = 0;
		// The pages are in place already, so skip any fading.
		fadeList.set(mode == MODE_LIST);
		fadeEdit.set(mode == MODE_EDIT);
		setVerticalScrollBarEnabled(mode == MODE_LIST);
		invalidate();
	}

	public boolean isEmpty() {
		return appList == null || appList.isEmpty();
	}

	public int getIconCount() {
		return appList == null ? 0 : appList.size();
	}

	public boolean appListNotScrolled() {
		return mode != MODE_LIST || getScrollY() == 0;
	}

	public boolean inEditMode() {
		return mode == MODE_EDIT;
	}

	public boolean inListMode() {
		return mode == MODE_LIST;
	}

	public boolean isScrollingAppShortcuts() {
		return appShortcutsTouched;
	}

	public void onProfilesChanged() {
		++profileGeneration;
		if (cancelTouch != null) {
			cancelTouch.run();
		}
		if (mode == MODE_EDIT) {
			if (grabbedIcon != null) {
				rollback();
			}
			storeMenu();
			fadeEdit.fadeOut();
			mode = MODE_PIE;
			PieLauncherApp.apps.endMenuEdit(getContext());
		}
		backup.clear();
		session.clear();
		ungrabbedIcons.clear();
		releaseIcon();
		setMenu(menus.getPrimary());
		outgoingPieIcons.clear();
		launchingIcon = null;
		touchedIcon = null;
		highlightedIcon = null;
		appList = null;
		selectedApp = -1;
		appShortcutsOwner = null;
		appShortcuts = null;
		appShortcutsCache.clear();
		iconOptionsOwner = null;
		pressedIconOption = -1;
		appShortcutsVisible = false;
		appShortcutsTouched = false;
		appShortcutsScroller.forceFinished(true);
		invalidate();
	}

	// Only for the list, without changing the setting.
	public void setListSorting(int listSorting) {
		this.listSorting = listSorting;
	}

	public int getListSorting() {
		return listSorting;
	}

	public void filterAppList(String query, boolean resetScroll) {
		List<Apps.AppIcon> newAppList = AppSearch.filterAppsBy(
				PieLauncherApp.apps, getContext(), query, listSorting);
		appList = newAppList;
		// The icon the options belong to may have moved or be gone.
		dismissIconOptions();
		appListIsFiltered = !TextUtils.isEmpty(query);
		appListQuery = query;
		selectedApp = prefs.doubleSpaceLaunch()
				? (appListIsFiltered ? 0 : -1)
				: getSelectedAppFromTrailingSpace(query);
		if (resetScroll) {
			scrollList(0, false);
			lastScrollY = 0;
		}
		updateAppShortcuts();
		invalidate();
	}

	public void launchSelectedAppFromList() {
		if (selectedApp < 0 || isEmpty()) {
			return;
		}
		launchApp(getContext(), appList.get(
				clamp(selectedApp, 0, getIconCount() - 1)));
	}

	public boolean hasMenuChanges() {
		if (mode != MODE_EDIT) {
			return false;
		}
		if (prefs.openListWith() != sessionOpenListWith) {
			return true;
		}
		for (int i = session.size(), l = menus.size(); i < l; ++i) {
			if (!menus.get(i).isEmpty()) {
				return true;
			}
		}
		int current = getGeometryIndex();
		for (int i = session.size(); i-- > 0; ) {
			MenuState state = session.get(i);
			// Changes to the current geometry aren't stored yet.
			PieGeometry menuGeometry = geometry;
			if (i != current) {
				menuGeometry = new PieGeometry();
				menuGeometry.load(i);
			}
			if (!menus.get(i).equals(state.icons) ||
					!menuGeometry.equals(state.geometry)) {
				return true;
			}
		}
		return false;
	}

	// Restore the menus from before the session.
	public void discardMenuChanges() {
		if (mode != MODE_EDIT) {
			return;
		}
		for (int i = session.size(); i-- > 0; ) {
			MenuState state = session.get(i);
			MenuItems menu = menus.get(i);
			menu.clear();
			menu.addAll(state.icons);
			state.geometry.store(i);
		}
		menus.truncate(session.size());
		if (menus.indexOf(pieMenu.icons) < 0) {
			setMenu(menus.getPrimary());
		}
		if (prefs.openListWith() != sessionOpenListWith) {
			prefs.setOpenListWith(sessionOpenListWith);
		}
		// Load the restored geometry of the current menu so
		// endEditMode() stores the restored values.
		applyPiePreferences();
		updateChangePieIcons();
		// The editor stays visible until the list has slid in.
		updateMenuChips();
		invalidate();
	}

	public void endEditMode() {
		endEditMode(false);
	}

	public void endEditMode(boolean keepEmptyMenus) {
		if (mode != MODE_EDIT) {
			return;
		}
		storeMenu();
		if (keepEmptyMenus) {
			pendingMenuIndex = menus.indexOf(pieMenu.icons);
		} else {
			removeEmptyMenus();
		}
		backup.clear();
		session.clear();
		ungrabbedIcons.clear();
		releaseIcon();
		fadeOutMode();
		mode = MODE_PIE;
		PieLauncherApp.apps.endMenuEdit(getContext());
		invalidate();
		if (prefs.excludePie() != Preferences.EXCLUDE_PIE_NONE) {
			PieLauncherApp.apps.propagateUpdate();
		}
	}

	@Override
	protected void onLayout(
			boolean changed,
			int left,
			int top,
			int right,
			int bottom) {
		super.onLayout(changed, left, top, right, bottom);
		if (changed) {
			layoutView(right - left, bottom - top);
		} else if (viewWidth > 0) {
			// The padding may have changed.
			layoutEditorControls();
		}
	}

	@Override
	protected void onDraw(Canvas canvas) {
		long now = SystemClock.uptimeMillis();
		float ad = prefs.getAnimationDuration();
		float fPie = fadePie.get(now,
				// Prolong fade out to improve touch feedback.
				fadePie.isFadingOut(now) ? ad * 3f : ad);
		float fList = Math.min(fadeList.get(now, ad), dragProgress);
		float fEdit = fadeEdit.get(now, ad);
		int listX = 0;
		pageEditX = 0;
		if (paging) {
			// Both pages just move and don't fade.
			fList = fEdit = 1f;
			listX = -Math.round(pagePosition * viewWidth);
			pageEditX = listX + viewWidth;
		}
		float fMax = easeSlowerIn(Math.max(fPie, Math.max(fList, fEdit)));

		int bbr = prefs.getBackgroundBlurRadius();
		if (bbr > 0) {
			int blur = Math.round(fMax * bbr);
			if (blur != currentBackgroundBlur) {
				BackgroundBlur.setBlurRadius(window, blur);
				currentBackgroundBlur = blur;
			}
		}
		updateBackgroundAlpha(bbr > 0 && BackgroundBlur.canBlur(window)
				? 1f - clamp(fMax, 0f, 1f)
				: 1f);

		if (mode != MODE_PIE || prefs.darkenBackground() !=
				Preferences.DARKEN_BACKGROUND_NONE) {
			darkenBackground(canvas, fMax);
		}

		Canvas pieCanvas = getRecordingCanvas(pieRenderNode, canvas);
		currentPieBlur = applyBlurOut(pieRenderNode, currentPieBlur, fPie);
		boolean invalidate = drawPieMenu(pieCanvas, fPie, now, ad);
		drawRenderNode(pieRenderNode, canvas);

		// The list shows the previous apps while indexing, so only
		// show the tip there if there's nothing to show yet.
		if (PieLauncherApp.apps.isIndexing() &&
				(mode != MODE_LIST || PieLauncherApp.apps.isEmpty())) {
			drawTip(canvas, loadingTip);
		}

		int shortcutsHeight = getAppShortcutsHeight();
		boolean shortcutsWereVisible = appShortcutsVisible;
		// Hide the app shortcuts while the options of an icon are shown
		// but keep the room for them so the list doesn't move.
		appShortcutsVisible = shortcutsHeight > 0 && fList > 0 &&
				!isDraggingDownList() && iconOptionsOwner == null;

		canvas.save();
		canvas.translate(listX, -pageListScrollY);
		Canvas listCanvas = getRecordingCanvas(listRenderNode, canvas);
		currentListBlur = applyBlurOut(listRenderNode, currentListBlur, fList);
		invalidate |= drawList(listCanvas, fList, shortcutsHeight);

		if (appShortcutsVisible) {
			if (!shortcutsWereVisible) {
				appShortcutsExpandFrom = now;
			}
			if (appShortcutsExpandFrom > 0) {
				float t = ad > 0 ? (now - appShortcutsExpandFrom) / ad : 1f;
				if (t < 1f) {
					// Expand from 85% height, slightly overshooting the target.
					shortcutsHeight = Math.round(shortcutsHeight *
							(.85f + .15f * easeSpringOut(t)));
					invalidate = true;
				} else {
					appShortcutsExpandFrom = 0;
				}
			}
			updateAppShortcutsLayout(shortcutsHeight);
			drawListWithBackdrop(listRenderNode, canvas, appShortcutsCard,
					listPadding);
			invalidate |= drawAppShortcuts(canvas, fList, shortcutsHeight);
		} else if (iconOptionsOwner != null && fList > 0) {
			invalidate |= updateIconOptionsAnimation(now, ad);
			drawListWithBackdrop(listRenderNode, canvas,
					iconOptionsDrawnCard, listPadding * iconOptionsScale);
			drawIconOptions(canvas, fList);
		} else {
			drawRenderNode(listRenderNode, canvas);
		}
		canvas.restore();

		canvas.save();
		// The editor doesn't scroll with the list.
		canvas.translate(pageEditX, paging ? getScrollY() : 0);
		invalidate |= drawEditor(canvas, fEdit);
		canvas.restore();

		if (invalidate) {
			invalidate();
		}
	}

	@Override
	protected int computeVerticalScrollRange() {
		return maxScrollY + getHeight();
	}

	@Override
	protected int computeVerticalScrollOffset() {
		return getScrollY();
	}

	private void initTouchListener() {
		setOnTouchListener(new OnTouchListener() {
			private final FlingRunnable flingRunnable = new FlingRunnable();
			private final SparseArray<TouchReference> touchReferences =
					new SparseArray<>();
			private final Point expandTouch = new Point();
			private final TapFlags tapFlags = new TapFlags();

			private VelocityTracker velocityTracker;
			private int primaryId;
			private int pointerCount;
			private boolean additionalTouchMenu;
			private boolean menuChipTouched;
			// True if the first touch was in the dead zone and no touch has
			// moved since.
			private boolean edgeTouched;
			private int menuSwipeId = -1;
			private float menuSwipeX;
			private float menuSwipeY;
			private int spinId = -1;
			private double spinAngleDown;
			private double spinInitialTwist;
			private int scrollOffset;
			private int appShortcutsScrollOffset;
			private long lastActionUp;
			private long expandDownTime;
			private Runnable highlightRunnable;
			private Runnable longPressRunnable;
			// Icon that was long pressed and is waiting for the touch to
			// either move (to drag it into the pie menu) or to be lifted
			// (to show the options for it).
			private Apps.AppIcon longPressedIcon;
			// True for a touch that started while the options of an
			// icon were shown. Such a touch can only pick an option or
			// dismiss the options.
			private boolean iconOptionsTouched;
			private int touchProfileGeneration;

			{
				cancelTouch = () -> {
					cancelLongPress();
					cancelPerformAction();
					cancelSpin();
					cancelExpandPanel();
					flingRunnable.stop();
					recycleVelocityTracker();
					touchReferences.clear();
					pointerCount = 0;
				};
			}

			@SuppressLint("ClickableViewAccessibility")
			@Override
			public boolean onTouch(View v, MotionEvent event) {
				if (event.getActionMasked() == MotionEvent.ACTION_DOWN) {
					touchProfileGeneration = profileGeneration;
				} else if (touchProfileGeneration != profileGeneration) {
					return true;
				}
				touch.set(Math.round(event.getX()), Math.round(event.getY()));
				switch (event.getActionMasked()) {
					case MotionEvent.ACTION_POINTER_DOWN:
						pointerCount = event.getPointerCount();
						if (mode == MODE_PIE) {
							cancelExpandPanel();
							menuSwipeId = -1;
							if (edgeTouched) {
								int index = event.getActionIndex();
								setTouchReference(event,
										event.getPointerId(index), index);
							} else if (pickMenuChip(event)) {
								menuChipTouched = true;
							} else if (prefs.additionalTouchMenu() ==
									Preferences.ALTERNATE_MENU_NONE) {
								startSpin(event);
							} else if (prefs.additionalTouchMenu() ==
									Preferences.ALTERNATE_MENU_SECONDARY) {
								if (fadePie.isVisible()) {
									additionalTouchMenu = true;
									turnMenu(1);
									initMenuSwipe(event,
											event.getActionIndex());
								}
							} else if (fadePie.isVisible() && !additionalTouchMenu) {
								additionalTouchMenu = true;
								switchMenu(prefs.additionalTouchMenu(), 0);
							}
							invalidate();
						} else if (mode == MODE_LIST) {
							if (iconOptionsTouched) {
								break;
							}
							cancelLongPress();
							addTouch(event);
							initScroll(event);
							// Scroll the list with more than one finger.
							appShortcutsTouched = false;
						}
						break;
					case MotionEvent.ACTION_POINTER_UP:
						if (mode == MODE_PIE && !additionalTouchMenu) {
							stopSpin(event);
						} else if (mode == MODE_LIST && !iconOptionsTouched) {
							updateReferences(event);
							initScroll(event);
						}
						break;
					case MotionEvent.ACTION_DOWN:
						if (cancelPerformAction()) {
							// Ignore additional ACTION_DOWN's when there
							// is a pending action.
							break;
						}
						pointerCount = 1;
						additionalTouchMenu = false;
						menuChipTouched = false;
						edgeTouched = false;
						menuSwipeId = -1;
						addTouch(event);
						long eventTime = event.getEventTime();
						switch (mode) {
							case MODE_PIE:
								if (inDeadZone()) {
									edgeTouched = true;
									initExpandPanel(event, eventTime);
									return true;
								}
								openMenu(eventTime);
								break;
							case MODE_LIST:
								// Ignore ACTION_DOWN during animation to
								// prevent starting a long press from the
								// wrong coordinates.
								if (fadeList.isFadingIn(eventTime)) {
									return false;
								}
								if (isShowingIconOptions()) {
									iconOptionsTouched = true;
									pressedIconOption = getIconOptionAt(
											touch.x, touch.y);
									break;
								}
								initScroll(event);
								initAppShortcutsScroll();
								initLongPress(v.getContext());
								break;
							case MODE_EDIT:
								editIconAt(touch);
								break;
						}
						invalidate();
						break;
					case MotionEvent.ACTION_MOVE:
						if (mode == MODE_PIE) {
							expandPanel(v.getContext(), event);
							edgeTouched = edgeTouched && !hasMoved(event);
							spin(event);
							swipeMenus(event);
						} else if (mode == MODE_EDIT) {
							if (draggedChip > -1 || isScroll(event)) {
								dragMenuChip();
							}
						} else if (mode == MODE_LIST) {
							if (iconOptionsTouched) {
								if (pressedIconOption > -1 &&
										isScroll(event)) {
									pressedIconOption = -1;
								}
							} else if (longPressedIcon != null) {
								dragLongPressedIcon(event);
							} else {
								if (isScroll(event)) {
									cancelLongPress();
								}
								if (!scrollAppShortcuts(event)) {
									scroll(event);
								}
							}
						}
						invalidate();
						break;
					case MotionEvent.ACTION_UP:
						if (mode == MODE_LIST && iconOptionsTouched) {
							iconOptionsTouched = false;
							pickIconOption(v.getContext());
							invalidate();
							break;
						}
						if (mode == MODE_LIST && longPressedIcon != null) {
							keepIconOptions();
							invalidate();
							break;
						}
						if (mode == MODE_PIE) {
							lastActionUp = event.getEventTime();
							cancelSpin();
							cancelExpandPanel();
						} else if (mode == MODE_LIST) {
							cancelLongPress();
							cancelDragDownList();
							keepScrolling(event);
							appShortcutsTouched = false;
						}
						if (mode == MODE_PIE && isMenuSwitched() &&
								event.getPointerId(0) != primaryId) {
							fadeOutMode();
							invalidate();
						} else {
							postPerformAction(v, event);
						}
						break;
					case MotionEvent.ACTION_CANCEL:
						if (mode == MODE_PIE) {
							cancelSpin();
							cancelExpandPanel();
							fadeOutMode();
						} else if (mode == MODE_LIST) {
							cancelLongPress();
							cancelDragDownList();
							recycleVelocityTracker();
							appShortcutsTouched = false;
							iconOptionsTouched = false;
							pressedIconOption = -1;
						} else if (mode == MODE_EDIT) {
							cancelMenuDrag();
						}
						releaseIcon();
						if (mode == MODE_EDIT) {
							// The menu may have become empty.
							updateMenuChips();
						}
						invalidate();
						break;
					default:
						break;
				}
				return true;
			}

			private void addTouch(MotionEvent event) {
				int index = event.getActionIndex();
				primaryId = event.getPointerId(index);
				setTouchReference(event, primaryId, index);
			}

			private void updateReferences(MotionEvent event) {
				// Unfortunately, and contrary to the docs, some (old?) touch
				// screen drivers don't return the index of the touch that has
				// gone up in ACTION_POINTER_UP for getActionIndex() but an
				// index of a pointer that is still down.
				// So the only option is to update all references.
				for (int i = 0, l = event.getPointerCount(); i < l; ++i) {
					int id = event.getPointerId(i);
					setTouchReference(event, id, i);
				}
			}

			private void setTouchReference(
					MotionEvent event,
					int id,
					int index) {
				touchReferences.put(id, new TouchReference(
						event.getX(index),
						event.getY(index),
						// The first touch may have begun on a widget.
						event.getActionMasked() == MotionEvent.ACTION_DOWN
								? event.getDownTime()
								: event.getEventTime()));
			}

			private TouchReference getTouchReference(
					MotionEvent event,
					int index) {
				return index > -1 && index < event.getPointerCount()
						? touchReferences.get(event.getPointerId(index))
						: null;
			}

			private boolean inDeadZone() {
				switch (prefs.getDeadZone()) {
					case Preferences.DEAD_ZONE_TOP:
						return inTopDeadZone();
					case Preferences.DEAD_ZONE_BOTTOM:
						return inBottomDeadZone();
					case Preferences.DEAD_ZONE_TOP_BOTTOM:
						return inTopDeadZone() || inBottomDeadZone();
					case Preferences.DEAD_ZONE_ALL:
						return inTopDeadZone() || inBottomDeadZone() ||
								inLeftOrRightDeadZone();
					default:
						return false;
				}
			}

			private boolean inTopDeadZone() {
				return touch.y < deadZoneTop;
			}

			private boolean inBottomDeadZone() {
				return touch.y > deadZoneBottom;
			}

			private boolean inLeftOrRightDeadZone() {
				return touch.x < deadZoneLeft || touch.x > deadZoneRight;
			}

			private void openMenu(long eventTime) {
				// There may be a new menu nothing was added to. The
				// menus must not change while they are being restored.
				if (!PieLauncherApp.apps.isIndexing()) {
					removeEmptyMenus();
				}
				if (prefs.splitPieMenu() !=
						Preferences.ALTERNATE_MENU_NONE) {
					selectMenu(touch.x, touch.y);
					setCenter(touch.x, touch.y);
				} else {
					// Reset menu to primary if necessary.
					if (!isPrimaryMenu()) {
						setMenu(menus.getPrimary());
					}
					// Don't re-center for interrupted touches.
					if (eventTime - lastActionUp > 200L) {
						setCenter(touch.x, touch.y);
					}
				}
				updateMenuChips();
				showAddChip = false;
				chipsAtStart = needsMenuChipsAtStart();
				long pause = eventTime - lastActionUp;
				if (pause > 200L) {
					chipsShownAt = eventTime;
				} else {
					// Continue where the interrupted touch left off.
					chipsShownAt += pause;
				}
				fadePie.fadeIn(eventTime);
				performHapticFeedbackIfAllowed(HAPTIC_FEEDBACK_DOWN);
			}

			private void initScroll(MotionEvent event) {
				flingRunnable.stop();
				initVelocityTracker(event);
				scrollOffset = getScrollY();
			}

			private void scroll(MotionEvent event) {
				if (isDraggingDownList()) {
					if (listListener != null) {
						listListener.onDragDown(dragProgress);
					}
					return;
				}
				int index = getPrimaryIndex(event);
				TouchReference tr = getTouchReference(event, index);
				if (tr == null || isTap(tr, event.getEventTime(),
						tapOrScrollTimeout)) {
					return;
				}
				if (velocityTracker != null) {
					velocityTracker.addMovement(event);
				}
				int y = Math.round(event.getY(index));
				int scrollY = scrollOffset + (tr.scrollRef - y);
				lastScrollY = clamp(scrollY, 0, maxScrollY);
				scrollList(lastScrollY, true);
				if (lastScrollY == 0 || lastScrollY == maxScrollY) {
					// Move reference to current coordinate if no scrolling
					// (in that direction) was possible so moving into the
					// opposite direction is immediate.
					tr.scrollRef = y;
					scrollOffset = getScrollY();
				}
			}

			private void keepScrolling(MotionEvent event) {
				if (event.getPointerCount() < 2 && velocityTracker != null) {
					// 1000 means getYVelocity() will return pixels
					// per second.
					velocityTracker.computeCurrentVelocity(1000);
					if (appShortcutsTouched) {
						appShortcutsScroller.fling(
								0, appShortcutsScrollY,
								0, -Math.round(
										velocityTracker.getYVelocity()),
								0, 0,
								0, maxAppShortcutsScrollY);
						invalidate();
					} else {
						flingRunnable.start(Math.round(
								velocityTracker.getYVelocity()));
					}
					recycleVelocityTracker();
				}
			}

			private void initAppShortcutsScroll() {
				appShortcutsTouched = appShortcutsVisible &&
						maxAppShortcutsScrollY > 0 &&
						appShortcutsRect.contains(touch.x, touch.y);
				if (appShortcutsTouched) {
					appShortcutsScroller.forceFinished(true);
					appShortcutsScrollOffset = appShortcutsScrollY;
				}
			}

			private boolean scrollAppShortcuts(MotionEvent event) {
				if (!appShortcutsTouched) {
					return false;
				}
				int index = getPrimaryIndex(event);
				TouchReference tr = getTouchReference(event, index);
				if (tr == null || isTap(tr, event.getEventTime(),
						tapOrScrollTimeout)) {
					return true;
				}
				if (velocityTracker != null) {
					velocityTracker.addMovement(event);
				}
				appShortcutsScrollY = clamp(appShortcutsScrollOffset +
						tr.scrollRef - Math.round(event.getY(index)),
						0, maxAppShortcutsScrollY);
				return true;
			}

			private void initVelocityTracker(MotionEvent event) {
				recycleVelocityTracker();
				velocityTracker = VelocityTracker.obtain();
				velocityTracker.addMovement(event);
			}

			private void recycleVelocityTracker() {
				if (velocityTracker != null) {
					velocityTracker.recycle();
					velocityTracker = null;
				}
			}

			private void initExpandPanel(MotionEvent event, long eventTime) {
				if (!prefs.expandPanelInDeadZone()) {
					return;
				}
				expandDownTime = eventTime;
				expandTouch.set(touch.x, touch.y);
				initVelocityTracker(event);
			}

			private void expandPanel(Context context, MotionEvent event) {
				if (velocityTracker == null) {
					return;
				}
				velocityTracker.addMovement(event);
				velocityTracker.computeCurrentVelocity(1000);
				float vy = velocityTracker.getYVelocity();
				if (expandDownTime > 0 &&
						event.getEventTime() - expandDownTime > tapOrScrollTimeout &&
						distSq(expandTouch.x, expandTouch.y,
								touch.x, touch.y) > touchSlopSq &&
						vy > minFlingVelocity &&
						vy < maxFlingVelocity) {
					cancelExpandPanel();
					SystemBars.expandNotificationPanel(context);
				}
			}

			private void cancelExpandPanel() {
				expandDownTime = 0;
				recycleVelocityTracker();
			}

			private void initLongPress(Context context) {
				if (prefs.getIconPress() == Preferences.ICON_LOCK_MENU) {
					return;
				}
				cancelLongPress();
				final Apps.AppIcon appIcon = getListIconAt(touch.x, touch.y);
				if (appIcon == null) {
					return;
				}

				touchedIcon = appIcon;

				// Delay touch feedback to not make it feel too sensitive.
				highlightRunnable = () -> {
					highlightedIcon = appIcon;
					highlightedFrom = SystemClock.uptimeMillis();
					// Start the animation now and not only when the
					// next touch event happens to trigger a redraw.
					invalidate();
				};
				postDelayed(highlightRunnable, longPressTimeout >> 1);

				longPressRunnable = () -> {
					longPressRunnable = null;
					if (!showIconOptions(context, appIcon)) {
						cancelHighlight();
						return;
					}
					performHapticFeedbackIfAllowed(
							HapticFeedbackConstants.LONG_PRESS);
					// Keep the icon highlighted and wait for what
					// happens next. Only moving the touch changes the
					// menu so holding an icon too long by accident does
					// no harm.
					longPressedIcon = appIcon;
				};
				postDelayed(longPressRunnable, longPressTimeout);
			}

			private void dragLongPressedIcon(MotionEvent event) {
				if (prefs.getIconPress() == Preferences.ICON_PRESS_MENU ||
						!isScroll(event)) {
					return;
				}
				Apps.AppIcon appIcon = longPressedIcon;
				dismissIconOptions();
				cancelLongPress();
				// The activity may have started to drag down the list
				// with the same movement.
				cancelDragDownList();
				recycleVelocityTracker();
				addIconInteractively(appIcon);
			}

			private void keepIconOptions() {
				// Keep the icon highlighted while its options are shown.
				longPressedIcon = null;
				cancelDragDownList();
				recycleVelocityTracker();
				appShortcutsTouched = false;
			}

			private void pickIconOption(Context context) {
				int option = pressedIconOption;
				Apps.AppIcon appIcon = iconOptionsOwner;
				boolean picked = option > -1 &&
						option == getIconOptionAt(touch.x, touch.y);
				int id = picked ? iconOptionIds.get(option) : -1;
				dismissIconOptions();
				if (picked && appIcon != null) {
					performHapticFeedbackIfAllowed(HAPTIC_FEEDBACK_CONFIRM);
					performIconOption(context, appIcon, id);
				}
			}

			private void cancelLongPress() {
				longPressedIcon = null;
				cancelHighlight();
				if (longPressRunnable != null) {
					removeCallbacks(longPressRunnable);
					longPressRunnable = null;
				}
			}

			private void cancelHighlight() {
				touchedIcon = null;
				highlightedIcon = null;
				highlightedFrom = 0;
				if (highlightRunnable != null) {
					removeCallbacks(highlightRunnable);
					highlightRunnable = null;
				}
			}

			private boolean isScroll(MotionEvent event) {
				return !isTap(event, Long.MAX_VALUE);
			}

			private boolean isTap(MotionEvent event, long timeOut) {
				TouchReference tr = getTouchReference(event,
						getPrimaryIndex(event));
				return isTap(tr, event.getEventTime(), timeOut);
			}

			private boolean isTap(TouchReference tr, long time, long timeOut) {
				return tr != null &&
						time - tr.time <= timeOut &&
						distSq(tr.x, tr.y, touch.x, touch.y) <= touchSlopSq;
			}

			// Returns true if any touch isn't where it began.
			private boolean hasMoved(MotionEvent event) {
				for (int i = 0, l = event.getPointerCount(); i < l; ++i) {
					TouchReference tr = touchReferences.get(
							event.getPointerId(i));
					if (tr != null && distSq(tr.x, tr.y,
							Math.round(event.getX(i)),
							Math.round(event.getY(i))) > touchSlopSq) {
						return true;
					}
				}
				return false;
			}

			private int getPrimaryIndex(MotionEvent event) {
				int count = event.getPointerCount();
				int id = -1;
				for (int i = 0; i < count; ++i) {
					id = event.getPointerId(i);
					if (id == primaryId) {
						return i;
					}
				}
				// If the ID wasn't found, the pointer must have gone up.
				primaryId = id;
				return count - 1;
			}

			private void postPerformAction(final View v, MotionEvent event) {
				cancelPerformAction();
				// Any duration shorter than the long press timeout is
				// considered to be a press/tap.
				tapFlags.wasTap = !isMenuSwitched() && isTap(event, longPressTimeout);
				tapFlags.longPress = !isMenuSwitched() && !tapFlags.wasTap &&
						isTap(event, Long.MAX_VALUE);
				long eventTime = event.getEventTime();
				tapFlags.doubleTap = tapFlags.wasTap &&
						eventTime - lastTapUpTime < doubleTapTimeout;
				tapFlags.twoFingerEdgeTap = edgeTouched && pointerCount == 2 &&
						eventTime - event.getDownTime() <= longPressTimeout;
				lastTapUpTime = eventTime;
				final Point at = new Point(touch.x, touch.y);
				int generation = profileGeneration;
				performActionRunnable = () -> {
					if (generation != profileGeneration) {
						performActionRunnable = null;
						return;
					}
					v.performClick();
					if (performAction(v.getContext(), at, tapFlags)) {
						performHapticFeedbackIfAllowed(
								HAPTIC_FEEDBACK_CONFIRM);
					}
					performActionRunnable = null;
					resetHighlightedAction();
					invalidate();
				};
				// Wait a short time before performing the action
				// because some touch screen drivers send
				// ACTION_UP/ACTION_DOWN pairs for very short
				// touch interruptions what makes the menu jump
				// and execute multiple actions unintentionally.
				postDelayed(performActionRunnable, 16);
			}

			private boolean cancelPerformAction() {
				if (performActionRunnable != null) {
					removeCallbacks(performActionRunnable);
					performActionRunnable = null;
					return true;
				}
				return false;
			}

			// Additional touches that switched the menu aren't taps.
			private boolean isMenuSwitched() {
				return additionalTouchMenu || menuChipTouched;
			}

			// Returns true if the additional touch is on a number.
			private boolean pickMenuChip(MotionEvent event) {
				// The areas to touch are the same for the small dots.
				if (!fadePie.isVisible() || !showMenuChipsOnHome()) {
					return false;
				}
				int index = event.getActionIndex();
				int chip = getMenuChipAt(
						Math.round(event.getX(index)),
						Math.round(event.getY(index)));
				if (chip < 0) {
					return false;
				}
				int current = menus.indexOf(pieMenu.icons);
				if (chip != current && hasVisibleIcons(chip)) {
					switchMenu(menus.get(chip), chip > current ? 1 : -1);
				}
				return true;
			}

			private void initMenuSwipe(MotionEvent event, int index) {
				menuSwipeId = event.getPointerId(index);
				menuSwipeX = event.getX(index);
				menuSwipeY = event.getY(index);
			}

			// Go to the next menu each time the additional touch has moved
			// far enough, no matter in what direction.
			private void swipeMenus(MotionEvent event) {
				if (menuSwipeId < 0 || !fadePie.isVisible()) {
					return;
				}
				int index = event.findPointerIndex(menuSwipeId);
				if (index < 0) {
					return;
				}
				float dx = event.getX(index) - menuSwipeX;
				float dy = event.getY(index) - menuSwipeY;
				if (dx * dx + dy * dy >= menuSwipeDistanceSq) {
					turnMenu(1);
					initMenuSwipe(event, index);
				}
			}

			private void startSpin(MotionEvent event) {
				if (fadePie.isVisible() && spinId < 0) {
					initSpin(event, event.getActionIndex());
				}
			}

			private void spin(MotionEvent event) {
				if (!fadePie.isVisible()) {
					return;
				}
				int count = event.getPointerCount();
				// Hide pie once the primary pointer was lifted. Can only be
				// done in ACTION_MOVE since ACTION_POINTER_UP doesn't give
				// the correct index everywhere. See updateReferences().
				if (count == 1 && event.getPointerId(0) != primaryId) {
					cancelSpin();
					primaryId = -1;
					fadeOutMode();
					return;
				}
				if (count < 2) {
					cancelSpin();
					return;
				}
				for (int i = 0; i < count; ++i) {
					if (event.getPointerId(i) == spinId) {
						pieMenu.setTwist(spinInitialTwist +
								PieMenu.getAngleDifference(
										angleOf(event.getX(i), event.getY(i)),
										spinAngleDown));
						return;
					}
				}
			}

			private void stopSpin(MotionEvent event) {
				cancelSpin();
				int indexUp = event.getActionIndex();
				for (int i = 0, l = event.getPointerCount(); i < l; ++i) {
					if (i == indexUp) {
						continue;
					}
					int id = event.getPointerId(i);
					if (id == primaryId) {
						continue;
					}
					initSpin(event, i);
					break;
				}
			}

			private void cancelSpin() {
				spinId = -1;
			}

			private void initSpin(MotionEvent event, int idx) {
				spinId = event.getPointerId(idx);
				spinAngleDown = angleOf(event.getX(idx), event.getY(idx));
				spinInitialTwist = pieMenu.getTwist();
			}
		});
	}

	private void cancelDragDownList() {
		if (isDraggingDownList()) {
			resetDragDownList();
			invalidate();
			if (listListener != null) {
				listListener.onDragDown(dragProgress);
			}
		}
	}

	private boolean isDraggingDownList() {
		return dragProgress < 1f;
	}

	private void resetDragDownList() {
		dragDistance = 0f;
		dragProgress = 1f;
	}

	private void layoutView(int width, int height) {
		int viewMin = Math.min(width, height);
		int viewMax = Math.max(width, height);
		viewWidth = width;
		viewHeight = height;

		float maxIconSize = 64f * dp;
		if (Math.floor(viewMin * .28f) > maxIconSize) {
			viewMin = Math.round(maxIconSize / .28f);
		}

		maxRadius = Math.round(viewMin * .5f);
		minRadius = Math.round(maxRadius * .5f);
		medRadius = minRadius + (maxRadius - minRadius) / 2;
		minIconScale = (48f * dp) / maxIconSize;
		loadPiePreferences();

		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
				pieRenderNode != null) {
			pieRenderNode.setPosition(0, 0, viewWidth, viewHeight);
		}

		updateChangePieIcons();

		int pieBottom = viewMax / 2 + maxRadius;
		controlsPadding = (viewMax - pieBottom) / 2;

		deadZoneTop = Math.min(height / 10, Math.round(64f * dp));
		deadZoneBottom = height - deadZoneTop;
		deadZoneLeft = Math.min(width / 10, Math.round(48f * dp));
		deadZoneRight = width - deadZoneLeft;

		listFadeHeight = Math.round(viewHeight * .5f);

		layoutEditorControls();
	}

	private void layoutEditorControls() {
		boolean horizontalRow = isMenuChipRowHorizontal();
		int rowInset = horizontalRow ? getPaddingBottom() : getPaddingRight();
		int rowDistance = getMenuChipDistance(rowInset);
		int availableHeight = horizontalRow
				? viewHeight - rowDistance - chipExtent
				: viewHeight;
		// Put the actions at the sides if there's more space.
		boolean portrait = horizontalRow && availableHeight > viewWidth;
		int length = portrait ? viewHeight : viewWidth;
		int half = (portrait ? iconAdd.getHeight() : iconAdd.getWidth()) / 2;
		int reach = Math.round(maxRadius * PIE_REACH);
		int minStart = half + (portrait ? getTopInset() : getPaddingLeft());
		// Keep the actions clear of the row of numbers.
		int minEnd = portrait || !horizontalRow
				? rowDistance + chipExtent + chipReach
				: half + getPaddingRight();

		// Move the actions towards the edges if the pie menu needs space.
		int start = Math.max(minStart, (length / 2 - maxRadius) / 2);
		int end = Math.max(minEnd, (length / 2 - maxRadius) / 2);
		int missing = 2 * (reach + half) - (length - start - end);
		if (missing > 0) {
			int gain = Math.min(missing / 2, end - minEnd);
			end -= gain;
			start = Math.max(minStart, start - (missing - gain));
		}

		int max = distributeIconButtons(
				new Bitmap[]{
						iconAdd,
						iconPreferences,
						iconDone
				},
				new Rect[]{
						iconStartRect,
						iconCenterRect,
						iconEndRect
				},
				-end,
				availableHeight,
				portrait);

		distributeIconButtons(
				new Bitmap[]{
						iconChangeTwist,
						iconChangeIconScale,
						iconChangeRadius,
				},
				new Rect[]{
						iconChangeTwistRect,
						iconChangeIconScaleRect,
						iconChangeRadiusRect
				},
				start,
				availableHeight,
				portrait);

		// Calculate size of circular action buttons.
		actionSize = Math.min(iconSize, max / 2 - spaceBetween);
		actionSizeSq = actionSize * actionSize;

		editorCenterX = viewWidth >> 1;
		editorCenterY = viewHeight >> 1;
		if (portrait) {
			editorCenterY = getEditorCenter(editorCenterY, reach,
					start + half, length - end - half);
		} else {
			editorCenterX = getEditorCenter(editorCenterX, reach,
					start + half, length - end - half);
			if (horizontalRow) {
				editorCenterY = getEditorCenter(editorCenterY, reach,
						getTopInset(), viewHeight - rowDistance - chipRadius);
			}
		}
	}

	// On small screens, move the pie menu away from what is at the end, but
	// no further than halfway between start and end.
	private static int getEditorCenter(
			int center,
			int reach,
			int start,
			int end) {
		return Math.min(center, Math.max(end - reach, (start + end) / 2));
	}

	private int distributeIconButtons(
			Bitmap[] icons,
			Rect[] rects,
			int base,
			int availableHeight,
			boolean portrait) {
		int length = icons.length;
		int totalWidth = 0;
		int totalHeight = 0;
		int largestWidth = 0;
		int largestHeight = 0;

		// Initialize rects and calculate totals for both layout directions.
		for (int i = 0; i < length; ++i) {
			Bitmap icon = icons[i];
			int w = icon.getWidth();
			int h = icon.getHeight();
			rects[i].set(0, 0, w, h);
			largestWidth = Math.max(largestWidth, w);
			largestHeight = Math.max(largestHeight, h);
			totalWidth += w;
			totalHeight += h;
		}

		// Evenly distribute rects in parent.
		int spaces = length + 1;
		int max;
		if (portrait) {
			// Horizontally.
			int step = Math.round((float) (viewWidth - totalWidth) / spaces);
			max = largestWidth + step;
			int x = step;
			int y = (base > 0 ? base : viewHeight + base) - largestHeight / 2;
			for (Rect rect : rects) {
				rect.offset(x, y);
				x += step + rect.width();
			}
		} else {
			// Vertically.
			int step = Math.round((float) (availableHeight - totalHeight) / spaces);
			max = largestHeight + step;
			int x = (base > 0 ? base : viewWidth + base) - largestWidth / 2;
			int y = step;
			for (Rect rect : rects) {
				rect.offset(x, y);
				y += step + rect.height();
			}
		}

		return max;
	}

	private boolean showIconOptions(Context context, Apps.AppIcon icon) {
		if (icon == null || AppLauncher.isPrivateProfileLocked(context, icon.userHandle)) {
			return false;
		}
		iconOptionLabels.clear();
		iconOptionIds.clear();
		addIconOption(ICON_OPTION_ADD, getAddToMenuLabel(context));
		addIconOption(ICON_OPTION_INFO,
				context.getString(R.string.show_app_info));
		addIconOption(ICON_OPTION_HIDE,
				context.getString(R.string.hide_app));
		if (PieLauncherApp.iconPack.hasPacks()) {
			addIconOption(ICON_OPTION_CHANGE_ICON,
					context.getString(R.string.change_icon));
		}
		layoutIconOptions(icon.hitRect);
		iconOptionsOwner = icon;
		iconOptionsShownAt = SystemClock.uptimeMillis();
		pressedIconOption = -1;
		invalidate();
		return true;
	}

	private void addIconOption(int id, String label) {
		iconOptionIds.add(id);
		iconOptionLabels.add(label);
	}

	// Name the menu startIconEdit() is going to add the icon to.
	private String getAddToMenuLabel(Context context) {
		if (menus.size() < 2 && pendingMenuIndex < Menus.SECONDARY) {
			return context.getString(R.string.add_to_pie_menu);
		}
		int index = pendingMenuIndex >= 0 ? pendingMenuIndex :
				Math.max(Menus.PRIMARY, menus.indexOf(pieMenu.icons));
		return context.getString(R.string.add_to_menu, index + 1);
	}

	// Place the card below the icon, or above if there's not enough
	// room. All coordinates are list coordinates like the hit rects
	// of the icons.
	private void layoutIconOptions(Rect anchor) {
		float maxTextWidth = 0;
		for (String label : iconOptionLabels) {
			maxTextWidth = Math.max(maxTextWidth,
					paintAppShortcutText.measureText(label));
		}
		int width = Math.min(viewWidth - listPadding * 2,
				Math.max(iconOptionsMinWidth,
						Math.round(maxTextWidth) + listPadding * 2));
		int height = iconOptionLabels.size() * appShortcutHeight +
				iconOptionsPadding * 2;
		int left = clamp(anchor.centerX() - width / 2,
				listPadding, viewWidth - listPadding - width);
		int scrollY = getScrollY();
		int visibleTop = scrollY + searchInputHeight;
		int visibleBottom = scrollY + viewHeight - getBottomInset() -
				listPadding;
		int top;
		if (anchor.bottom + height <= visibleBottom) {
			top = anchor.bottom;
			iconOptionsPivotY = anchor.bottom;
		} else {
			top = Math.max(visibleTop, anchor.top - height);
			iconOptionsPivotY = anchor.top;
		}
		iconOptionsPivotX = anchor.centerX();
		iconOptionsCard.set(left, top, left + width, top + height);
	}

	private int getIconOptionAt(int x, int y) {
		y += getScrollY();
		if (iconOptionsOwner == null || !iconOptionsCard.contains(x, y)) {
			return -1;
		}
		int option = (int) ((y - iconOptionsCard.top - iconOptionsPadding) /
				appShortcutHeight);
		return option > -1 && option < iconOptionLabels.size()
				? option
				: -1;
	}

	private void performIconOption(Context context, Apps.AppIcon icon,
			int id) {
		switch (id) {
			case ICON_OPTION_ADD:
				addIconInteractively(icon);
				postDelayed(() -> {
					releaseIcon();
					if (mode == MODE_EDIT) {
						// The menu isn't empty anymore.
						updateMenuChips();
					}
				}, 100);
				break;
			case ICON_OPTION_INFO:
				AppLauncher.launchAppInfo(context, icon);
				break;
			case ICON_OPTION_HIDE:
				PickIconActivity.askToHide(context, icon.componentName);
				break;
			case ICON_OPTION_CHANGE_ICON:
				returnToList();
				changeIcon(context, icon);
				break;
		}
	}

	private boolean updateIconOptionsAnimation(long now, float ad) {
		float t = ad > 0
				? Math.min(1f, (now - iconOptionsShownAt) / ad)
				: 1f;
		iconOptionsAlpha = t;
		iconOptionsScale = .9f + .1f * t;
		float px = iconOptionsPivotX;
		float py = iconOptionsPivotY;
		float sc = iconOptionsScale;
		iconOptionsDrawnCard.set(
				px + (iconOptionsCard.left - px) * sc,
				py + (iconOptionsCard.top - py) * sc,
				px + (iconOptionsCard.right - px) * sc,
				py + (iconOptionsCard.bottom - py) * sc);
		return t < 1f;
	}

	private void drawIconOptions(Canvas canvas, float f) {
		float alpha = f * iconOptionsAlpha;
		float radius = listPadding * iconOptionsScale;
		paintAppShortcuts.setAlpha(Math.round(alpha * alphaAppShortcuts));
		canvas.drawRoundRect(iconOptionsDrawnCard, radius, radius,
				paintAppShortcuts);

		canvas.save();
		canvas.scale(iconOptionsScale, iconOptionsScale,
				iconOptionsPivotX, iconOptionsPivotY);
		paintAppShortcutText.setAlpha(Math.round(alpha * alphaText));
		paintPressed.setAlpha(Math.round(alpha * alphaPressed));
		float x = iconOptionsCard.left + listPadding;
		float y = iconOptionsCard.top + iconOptionsPadding;
		float maxTextWidth = iconOptionsCard.width() - listPadding * 2;
		for (int i = 0, l = iconOptionLabels.size(); i < l; ++i) {
			if (i == pressedIconOption) {
				iconOptionRow.set(iconOptionsCard.left + iconOptionsPadding,
						y,
						iconOptionsCard.right - iconOptionsPadding,
						y + appShortcutHeight);
				canvas.drawRoundRect(iconOptionRow, iconOptionsPadding,
						iconOptionsPadding, paintPressed);
			}
			CharSequence label = TextUtils.ellipsize(iconOptionLabels.get(i),
					paintAppShortcutText, maxTextWidth,
					TextUtils.TruncateAt.END);
			canvas.drawText(label, 0, label.length(), x,
					y + appShortcutHeight / 2f + textOffset,
					paintAppShortcutText);
			y += appShortcutHeight;
		}
		canvas.restore();
	}

	private void addIconInteractively(Apps.AppIcon appIcon) {
		if (!beginMenuEdit(appIcon)) {
			return;
		}
		if (pendingMenuIndex >= 0) {
			setMenu(menus.getOrCreate(pendingMenuIndex));
		}
		int scrollY = getScrollY();
		hideList();
		neverDropped = true;
		startIconEdit(appIcon);
		if (listListener != null) {
			startPaging();
			pageListScrollY = scrollY;
			listListener.onTakeIconToEditor();
		}
		invalidate();
	}

	private void editIcon(Apps.AppIcon icon) {
		if (!beginMenuEdit(icon)) {
			return;
		}
		startIconEdit(icon);
	}

	private void startIconEdit(Apps.AppIcon icon) {
		ensureEditableMenu();
		if (mode != MODE_EDIT) {
			beginSession();
			resetMenuChips();
		}
		backup.clear();
		backup.addAll(pieMenu.icons);
		pieMenu.icons.remove(icon);
		ungrabbedIcons.clear();
		ungrabbedIcons.addAll(pieMenu.icons);
		CanvasPieMenu.paint.setAlpha(255);
		grabbedIcon = icon;
		grabbedIconAt = SystemClock.uptimeMillis();
		lastInsertAt = -1;
		if (mode != MODE_EDIT) {
			fadeEdit.fadeIn();
			mode = MODE_EDIT;
		}
	}

	private void ensureEditableMenu() {
		if (menus.indexOf(pieMenu.icons) < 0) {
			setMenu(menus.getPrimary());
		}
	}

	private void beginSession() {
		session.clear();
		for (int i = 0, l = menus.size(); i < l; ++i) {
			session.add(new MenuState(i));
		}
		sessionOpenListWith = prefs.openListWith();
	}

	private boolean beginMenuEdit(Apps.AppIcon icon) {
		Context context = getContext();
		if (icon != null && AppLauncher.isPrivateProfileLocked(
				context, icon.userHandle)) {
			return false;
		}
		if (PieLauncherApp.apps.beginMenuEdit()) {
			return true;
		}
		Toaster.toast(context, R.string.editor_unavailable_while_loading);
		return false;
	}

	private void releaseIcon() {
		grabbedIcon = null;
		neverDropped = false;
		originMenu = null;
		hoveredChip = -1;
		draggedChip = -1;
	}

	private void resetScrollWithoutAnimation() {
		scrollTo(0, 0);
	}

	private void scrollList(int y, boolean isScrolling) {
		scrollTo(0, y);
		if (listListener != null) {
			listListener.onScrollList(y, isScrolling);
		}
	}

	private boolean performAction(
			Context context,
			Point at,
			TapFlags tapFlags) {
		if (mode == MODE_PIE) {
			return performPieAction(context, tapFlags);
		} else if (mode == MODE_LIST && tapFlags.wasTap) {
			return performListAction(context, at);
		} else if (mode == MODE_EDIT) {
			boolean result = performEditAction(context);
			releaseIcon();
			pieMenu.updateSmoothing();
			if (mode == MODE_EDIT) {
				// The menu may have become empty.
				updateMenuChips();
			}
			return result;
		}
		return false;
	}

	private boolean performPieAction(Context context, TapFlags tapFlags) {
		Apps.AppIcon appIcon = null;
		int index = pieMenu.getSelectedIcon();
		if (index > -1 && index < pieMenu.icons.size()) {
			appIcon = pieMenu.icons.get(index);
		}
		boolean pieVisible = fadePie.isVisible();
		fadeOutMode();
		boolean result = false;
		boolean openList = false;
		switch (prefs.openListWith()) {
			case Preferences.OPEN_LIST_WITH_ANY_TOUCH:
				openList = tapFlags.wasTap || appIcon == null;
				break;
			case Preferences.OPEN_LIST_WITH_ICON:
				result = openList =
						PieLauncherApp.apps.isDrawerIcon(appIcon);
				if (tapFlags.wasTap && !canReachDrawerIcon()) {
					openList = true;
				}
				break;
			case Preferences.OPEN_LIST_WITH_LONG_PRESS:
				openList = tapFlags.longPress;
				break;
			case Preferences.OPEN_LIST_WITH_DOUBLE_TAP:
				openList = tapFlags.doubleTap;
				break;
			case Preferences.OPEN_LIST_WITH_TWO_FINGER_EDGE_TAP:
				openList = tapFlags.twoFingerEdgeTap;
				break;
			case Preferences.OPEN_LIST_WITH_TAP:
			default:
				openList = tapFlags.wasTap;
				break;
		}
		if (openList) {
			if (listListener != null) {
				listListener.onOpenList(false);
			}
		} else if (pieVisible && appIcon != null) {
			launchApp(context, appIcon);
			result = true;
		}
		return result;
	}

	// The icon may be in a menu that can't be switched to anymore because
	// the settings have changed. There must always be a way to open the list.
	private boolean canReachDrawerIcon() {
		for (int i = menus.size(); i-- > 0; ) {
			for (Apps.AppIcon icon : menus.get(i)) {
				if (PieLauncherApp.apps.isDrawerIcon(icon)) {
					return canReachMenu(i);
				}
			}
		}
		return false;
	}

	private boolean canReachMenu(int index) {
		return index == Menus.PRIMARY ||
				prefs.circleSwapsMenus() ==
						Preferences.ALTERNATE_MENU_SECONDARY ||
				prefs.additionalTouchMenu() ==
						Preferences.ALTERNATE_MENU_SECONDARY ||
				prefs.menuNumbers() != Preferences.MENU_NUMBERS_NONE ||
				(index == Menus.SECONDARY && prefs.splitPieMenu() ==
						Preferences.ALTERNATE_MENU_SECONDARY);
	}

	private boolean performListAction(Context context, Point at) {
		if (appShortcutsVisible && appShortcutsRect.contains(at.x, at.y)) {
			return launchAppShortcutAt(context, at.x, at.y);
		}
		Apps.AppIcon appIcon = getListIconAt(at.x, at.y);
		if (appIcon == null) {
			switch (prefs.openListWith()) {
				case Preferences.OPEN_LIST_WITH_TAP:
				case Preferences.OPEN_LIST_WITH_ANY_TOUCH:
				case Preferences.OPEN_LIST_WITH_DOUBLE_TAP:
				case Preferences.OPEN_LIST_WITH_TWO_FINGER_EDGE_TAP:
					if (listListener != null) {
						listListener.onHideList();
					}
					break;
			}
			return false;
		}
		launchApp(context, appIcon);
		if (listListener != null) {
			listListener.onHideList();
		}
		return true;
	}

	private Apps.AppIcon getListIconAt(int x, int y) {
		// The app shortcuts are drawn over the list.
		if (appShortcutsVisible && appShortcutsRect.contains(x, y)) {
			return null;
		}
		y += getScrollY();
		for (int i = 0, l = getIconCount(); i < l; ++i) {
			Apps.AppIcon appIcon = appList.get(i);
			if (appIcon.hitRect.contains(x, y)) {
				return appIcon;
			}
		}
		return null;
	}

	private boolean performEditAction(Context context) {
		if (draggedChip > -1) {
			storeMenu();
			return true;
		}
		if (grabbedIcon != null) {
			int chip = getMenuChipAt(touch.x, touch.y);
			if (chip > -1) {
				dropOnMenuChip(chip);
				return true;
			}
		} else if (pressedChip > -1) {
			int chip = pressedChip;
			pressedChip = -1;
			if (getMenuChipAt(touch.x, touch.y) == chip) {
				editMenu(chip);
				return true;
			}
			return false;
		}
		// Ignore swipes that just happen to end on a button.
		if (grabbedIcon == null && (highlightedAction == null ||
				!contains(highlightedAction, touch))) {
			return false;
		}
		if (grabbedIcon == null &&
				contains(iconChangeTwistRect, touch)) {
			geometry.twist = getTwistSegment(geometry.twist +
					PieMenu.HALF_PI) * (float) PieMenu.HALF_PI;
			updateChangeTwistIcon();
			return true;
		} else if (grabbedIcon == null &&
				contains(iconChangeIconScaleRect, touch)) {
			geometry.iconScale = geometry.iconScale < 1f
					? 1f
					: minIconScale;
			updateChangeIconScaleIcon();
			return true;
		} else if (grabbedIcon == null &&
				contains(iconChangeRadiusRect, touch)) {
			geometry.radius = getNextRadius(geometry.radius);
			pieMenu.setRadius(geometry.radius);
			updateChangeRadiusIcon();
			return true;
		} else if (contains(iconStartRect, touch)) {
			if (grabbedIcon == null) {
				if (listListener != null) {
					listListener.onOpenList(false);
				}
			} else {
				removeIconFromPie(grabbedIcon,
						PieLauncherApp.apps.isDrawerIcon(grabbedIcon));
			}
			return true;
		} else if (contains(iconCenterRect, touch)) {
			if (grabbedIcon == null) {
				PreferencesActivity.start(context);
			} else {
				Apps.AppIcon icon = grabbedIcon;
				rollback();
				if (neverDropped) {
					releaseIcon();
					returnToList();
				}
				if (PieLauncherApp.iconPack.hasPacks()) {
					storeMenu();
					changeIcon(context, icon);
				} else if (PieLauncherApp.apps.isDrawerIcon(icon)) {
					removeIconFromPie(icon, true);
				} else {
					PickIconActivity.askToHide(context,
							icon.componentName);
				}
			}
			return true;
		} else if (contains(iconEndRect, touch)) {
			if (grabbedIcon == null) {
				endEditMode();
			} else {
				rollback();
				fadeOutMode();
				if (PieLauncherApp.apps.isDrawerIcon(
						grabbedIcon)) {
					removeIconFromPie(grabbedIcon, true);
				} else if (Apps.isShortcut(grabbedIcon)) {
					// The end target uninstalls apps; a pinned shortcut (e.g.
					// a PWA) has nothing to uninstall, so remove it instead.
					// Unlike launchAppInfo() this stays in-app, so we must end
					// edit mode ourselves — otherwise the view is left in
					// MODE_EDIT and the pie won't open until the activity is
					// recreated (e.g. by pressing Home).
					PieLauncherApp.apps.removePinnedShortcut(context,
							grabbedIcon);
					endEditMode();
				} else {
					// Persist changes before launching app info because
					// that can be used to uninstall an app which would
					// trigger indexing what would reset any changes.
					storeMenu();
					AppLauncher.launchAppInfo(context,
							grabbedIcon);
				}
			}
			return true;
		}
		return false;
	}

	private boolean launchAppShortcutAt(Context context, int x, int y) {
		// May have changed since appShortcutsVisible was last updated.
		if (appShortcuts == null) {
			return false;
		}
		for (Apps.AppIcon shortcut : appShortcuts) {
			if (shortcut.hitRect.contains(x, y)) {
				if (AppLauncher.launchApp(context, shortcut) &&
						listListener != null) {
					listListener.onHideList();
				}
				return true;
			}
		}
		return false;
	}

	private void launchApp(Context context, Apps.AppIcon appIcon) {
		launchingIcon = appIcon;
		if (AppLauncher.launchApp(context, appIcon)) {
			Database database = PieLauncherApp.getDatabase(context);
			database.recordLaunchAsync(appIcon);
			if (mode == MODE_LIST && appListIsFiltered &&
					prefs.rememberSearchPicks()) {
				database.recordSearchPickAsync(appListQuery, appIcon);
			}
		}
	}

	private void removeIconFromPie(Apps.AppIcon icon, boolean isDrawerIcon) {
		if (isDrawerIcon) {
			prefs.setOpenListWith(Preferences.OPEN_LIST_WITH_TAP);
			// It may have been put back into another menu.
			menus.removeIcon(icon);
		}
		if (originMenu != null) {
			// The icon is already gone from the menu it was taken from.
			// Just restore the menu it was passing through.
			originMenu = null;
			rollback();
			return;
		}
		pieMenu.icons.remove(icon);
		// Undo any rotation if the menu has not otherwise changed.
		if (sameOrder(backup, pieMenu.icons)) {
			rollback();
		}
	}

	private void rollback() {
		pieMenu.icons.clear();
		pieMenu.icons.addAll(backup);
		if (originMenu != null) {
			originMenu.clear();
			originMenu.addAll(originBackup);
			originMenu = null;
		}
	}

	private static void centerSmoothCoordinatesAt(
			List<Apps.AppIcon> icons,
			int centerX,
			int centerY) {
		for (Apps.AppIcon ic : icons) {
			ic.setStartPosition(centerX, centerY);
		}
	}

	private static boolean sameOrder(
			List<? extends PieMenu.Icon> a,
			List<? extends PieMenu.Icon> b) {
		int size = a.size();
		if (size != b.size()) {
			return false;
		}
		if (size == 0) {
			return true;
		}
		PieMenu.Icon icon = a.get(0);
		int i;
		for (i = 0; i < size; ++i) {
			if (b.get(i) == icon) {
				break;
			}
		}
		if (i >= size) {
			return false;
		}
		for (int j = 1; j < size; ++j) {
			if (a.get(j) != b.get(++i % size)) {
				return false;
			}
		}
		return true;
	}

	private void updateChangePieIcons() {
		updateChangeTwistIcon();
		updateChangeIconScaleIcon();
		updateChangeRadiusIcon();
	}

	private void updateChangeTwistIcon() {
		iconChangeTwist = Converter.getBitmapFromDrawable(getResources(),
				getDrawableForTwist(geometry.twist));
	}

	private static int getDrawableForTwist(float twist) {
		switch (getTwistSegment(twist)) {
			case 1:
				return R.drawable.ic_twist_90;
			case 2:
				return R.drawable.ic_twist_180;
			case 3:
				return R.drawable.ic_twist_270;
			default:
				return R.drawable.ic_twist_0;
		}
	}

	private static int getTwistSegment(double rad) {
		rad = (rad + PieMenu.TAU) % PieMenu.TAU;
		if (rad > 5.497 || rad < .785) {
			return 0;
		} else if (rad < 2.356) {
			return 1;
		} else if (rad < 3.926) {
			return 2;
		}
		return 3;
	}

	private void updateChangeIconScaleIcon() {
		iconChangeIconScale = Converter.getBitmapFromDrawable(getResources(),
				getDrawableForIconScale(geometry.iconScale));
	}

	private static int getDrawableForIconScale(float scale) {
		return scale == 1f
				? R.drawable.ic_icon_scale_large
				: R.drawable.ic_icon_scale_small;
	}

	private void updateChangeRadiusIcon() {
		iconChangeRadius = Converter.getBitmapFromDrawable(getResources(),
				getDrawableForRadius(geometry.radius));
	}

	private int getNextRadius(int r) {
		switch (getRadiusSegment(r)) {
			case 1:
				return maxRadius;
			case 2:
				return minRadius;
			default:
				return medRadius;
		}
	}

	private int getDrawableForRadius(int r) {
		switch (getRadiusSegment(r)) {
			case 1:
				return R.drawable.ic_radius_medium;
			case 2:
				return R.drawable.ic_radius_large;
			default:
				return R.drawable.ic_radius_small;
		}
	}

	private int getRadiusSegment(int r) {
		int dMin = Math.abs(r - minRadius);
		int dMed = Math.abs(r - medRadius);
		int dMax = Math.abs(r - maxRadius);
		if (dMin < dMed && dMin < dMax) {
			return 0;
		} else if (dMed < dMin && dMed < dMax) {
			return 1;
		}
		return 2;
	}

	private void changeIcon(Context context, Apps.AppIcon icon) {
		PickIconActivity.start(context, icon.componentName);
	}

	private void returnToList() {
		if (listListener != null) {
			listListener.onOpenList(true);
		}
	}

	private void onCircle(int direction) {
		// Dragging an icon around in the editor must not switch the menu.
		if (mode != MODE_PIE) {
			return;
		}
		if (prefs.circleSwapsMenus() ==
				Preferences.ALTERNATE_MENU_SECONDARY) {
			turnMenu(direction);
		} else {
			switchMenu(prefs.circleSwapsMenus(), direction);
		}
	}

	// Switch to the next or previous menu that has something to show.
	private void turnMenu(int direction) {
		int size = menus.size();
		int current = Math.max(Menus.PRIMARY, menus.indexOf(pieMenu.icons));
		for (int i = 1; i < size; ++i) {
			MenuItems menu = menus.get(
					(current + direction * i + size) % size);
			if (!menu.isEmpty()) {
				switchMenu(menu, direction);
				return;
			}
		}
	}

	private void switchMenu(int option, int direction) {
		List<Apps.AppIcon> icons = getAlternateMenu(option);
		if (icons == null || icons.isEmpty() || icons.equals(pieMenu.icons)) {
			return;
		}
		switchMenu(icons, direction);
	}

	private void switchMenu(List<Apps.AppIcon> icons, int direction) {
		outgoingPieIcons.clear();
		if (prefs.animateInOut() && prefs.getAnimationDuration() > 0) {
			for (Apps.AppIcon icon : pieMenu.icons) {
				CanvasPieMenu.CanvasIcon snapshot =
						new CanvasPieMenu.CanvasIcon(icon.bitmap);
				snapshot.x = icon.x;
				snapshot.y = icon.y;
				snapshot.size = icon.size;
				outgoingPieIcons.add(snapshot);
			}
			circleDirection = direction;
			lastCircleAt = SystemClock.uptimeMillis();
		}
		setMenu(icons);
		performHapticFeedbackIfAllowed(HapticFeedbackConstants.LONG_PRESS);
	}

	private void selectMenu(int x, int y) {
		boolean alternate = viewWidth > viewHeight
				? x < viewWidth >> 1
				: y < viewHeight >> 1;
		List<Apps.AppIcon> icons = alternate
				? getAlternateMenu(prefs.splitPieMenu())
				: menus.getPrimary();
		setMenu(icons == null || icons.isEmpty()
				? menus.getPrimary()
				: icons);
	}

	private List<Apps.AppIcon> getAlternateMenu(int option) {
		switch (option) {
			case Preferences.ALTERNATE_MENU_SECONDARY:
				return menus.getSecondary();
			case Preferences.ALTERNATE_MENU_ALL_APPS:
				List<Apps.AppIcon> all = AppSearch.filterAppsBy(
						PieLauncherApp.apps, getContext(), null);
				return all != null ? new ArrayList<>(all) : null;
			case Preferences.ALTERNATE_MENU_LAST_USED:
				List<Apps.AppIcon> lastUsed = AppSearch.filterAppsByFrecency(
						PieLauncherApp.apps, getContext());
				return lastUsed != null
						? new ArrayList<>(lastUsed.subList(0, Math.min(8, lastUsed.size())))
						: null;
			case Preferences.ALTERNATE_MENU_NONE:
			default:
				return null;
		}
	}

	private void setMenu(List<Apps.AppIcon> icons) {
		pieMenu.icons = icons;
		applyPiePreferences();
	}

	private boolean isPrimaryMenu() {
		return pieMenu.icons == menus.getPrimary();
	}

	// Menus that can't be edited (e.g. all apps) are shown with the
	// geometry of the secondary menu.
	private int getGeometryIndex() {
		int index = menus.indexOf(pieMenu.icons);
		return index < 0 ? Menus.SECONDARY : index;
	}

	private void setCenter(int x, int y) {
		int radius = geometry.radius;
		pieMenu.set(
				clamp(x, radius, viewWidth - radius),
				clamp(y, radius, viewHeight - radius),
				radius,
				geometry.twist,
				geometry.iconScale);
		lastSelectedIcon = -1;
		launchingIcon = null;
	}

	private void editIconAt(Point point) {
		int size = pieMenu.icons.size();
		for (int i = 0; i < size; ++i) {
			Apps.AppIcon icon = pieMenu.icons.get(i);
			double rad = icon.size * .5;
			float sizeSq = Math.round(rad * rad);
			if (distSq(point.x, point.y, icon.x, icon.y) < sizeSq) {
				editIcon(icon);
				performHapticFeedbackIfAllowed(HAPTIC_FEEDBACK_DOWN);
				return;
			}
		}
		editActionsFeedback();
	}

	private void editActionsFeedback() {
		pressedChip = getMenuChipAt(touch.x, touch.y);
		if (pressedChip > -1) {
			resetHighlightedAction();
			return;
		}
		setHighlightedAction(getActionAt(editorActionRects, touch));
	}

	private Rect getActionAt(Rect[] rects, Point point) {
		for (Rect rect : rects) {
			if (contains(rect, point)) {
				return rect;
			}
		}
		return null;
	}

	private boolean drawList(Canvas canvas, float f, int shortcutsHeight) {
		if (f <= 0) {
			return false;
		}

		// Manually draw an icon grid because GridView doesn't perform too
		// well on low-end devices and doing it manually gives us more control.
		// Stay clear of a navigation bar at the side.
		int left = getPaddingLeft() + listPadding;
		int innerWidth = viewWidth - left - getPaddingRight() - listPadding;
		int columns = Math.min(DEFAULT_COLUMNS,
				innerWidth / (iconSize + spaceBetween));
		// Add more columns if there would be too much space between them.
		columns = Math.max(columns, innerWidth / wideColumnWidth);
		if (columns < 1) {
			return false;
		}
		boolean showAppNames = showAppNames();
		int iconAndTextHeight = iconSize + (showAppNames
				? iconTextPadding + Math.round(textHeight)
				: 0);
		int cellWidth = innerWidth / columns;
		int cellHeight = iconAndTextHeight + iconTextPadding * 2;
		int wrapX = left + cellWidth * columns;
		int size = getIconCount();

		// Calculate boundaries and offsets.
		int maxTextWidth = cellWidth - iconTextPadding;
		int hpad = (cellWidth - iconSize) / 2;
		int vpad = (cellHeight - iconAndTextHeight) / 2;
		int labelX = cellWidth >> 1;
		int labelY = cellHeight - vpad - Math.round(textOffset);
		int scrollY = getScrollY() + pageListScrollY;
		int viewTop = scrollY - cellHeight;
		int viewBottom = scrollY + viewHeight;
		int x = left;
		int y = searchInputHeight + listPadding;

		// Slide in/out animation.
		if (prefs.listAnimationAppearance() ==
				Preferences.LIST_APPEARANCE_ANIMATION_SLIDE ||
				isDraggingDownList()) {
			y += Math.round((1f - f) * listFadeHeight);
		}
		paintList.setAlpha(Math.round(f * 255f));
		paintText.setAlpha(Math.round(f * alphaText));

		// Draw launch marker.
		if (selectedApp > -1 && size > 0) {
			int offset = Math.min(selectedApp, size - 1);
			int ix = x + offset % columns * cellWidth;
			int iy = y + offset / columns * cellHeight;
			canvas.drawBitmap(iconLaunchFirst,
					ix + labelX - iconLaunchFirstHalf,
					iy - listPadding,
					paintList);
		}

		// Calculate magnification of hightlighted icon.
		int magSize = Math.round(Math.max(cellWidth, cellHeight) * .2f);
		boolean invalidate = f < 1f;
		if (highlightedFrom > 0) {
			float ad = prefs.getAnimationDuration();
			if (ad > 0) {
				long now = SystemClock.uptimeMillis();
				float t = Math.min(1f, (now - highlightedFrom) / ad);
				if (t < 1f) {
					invalidate = true;
				}
				magSize = Math.round(magSize * t);
			} else {
				magSize = 0;
			}
		}

		// Draw icons.
		for (int i = 0; i < size; ++i) {
			if (y > viewTop && y < viewBottom) {
				Apps.AppIcon appIcon = appList.get(i);
				appIcon.hitRect.set(x, y, x + cellWidth, y + cellHeight);
				int ix = x + hpad;
				int iy = y + vpad;
				int mag = appIcon == highlightedIcon ? magSize : 0;
				drawRect.set(ix - mag, iy - mag,
						ix + iconSize + mag, iy + iconSize + mag);
				if (mag == 0 && appIcon == touchedIcon) {
					paintList.setColorFilter(dimFilter);
				}
				canvas.drawBitmap(appIcon.bitmap, null, drawRect, paintList);
				paintList.setColorFilter(null);
				if (showAppNames) {
					CharSequence label = TextUtils.ellipsize(appIcon.label,
							paintText, maxTextWidth, TextUtils.TruncateAt.END);
					canvas.drawText(label, 0, label.length(),
							x + labelX, y + labelY, paintText);
				}
			}
			x += cellWidth;
			if (x >= wrapX) {
				x = left;
				y += cellHeight;
			}
		}

		int maxHeight = y + listPadding + (x > left ? cellHeight : 0);
		// Make sure the last row can be scrolled above the app shortcuts.
		maxHeight += shortcutsHeight;
		int bottomInset = shortcutsHeight > 0
				? getBottomInset() + listPadding : getPaddingBottom();
		int viewHeightMinusPadding = viewHeight - bottomInset;
		maxScrollY = Math.max(maxHeight - viewHeightMinusPadding, 0);
		if (mode == MODE_LIST && scrollY > maxScrollY) {
			int newScrollY = clamp(scrollY, 0, maxScrollY);
			lastScrollY = newScrollY;
			scrollList(newScrollY, false);
		}

		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
				listRenderNode != null) {
			listRenderNode.setPosition(0, 0, viewWidth, maxHeight);
		}

		return invalidate;
	}

	private void updateAppShortcuts() {
		Apps.AppIcon app = prefs.showAppShortcuts() ? getSelectedApp() : null;
		if (app == null) {
			appShortcutsOwner = null;
			appShortcuts = null;
			if (!appListIsFiltered) {
				// Query shortcuts again for the next search because
				// apps can change them any time.
				appShortcutsCache.clear();
			}
			return;
		}
		if (app == appShortcutsOwner) {
			return;
		}
		appShortcutsOwner = app;
		appShortcuts = appShortcutsCache.get(app);
		appShortcutsScroller.forceFinished(true);
		appShortcutsScrollY = 0;
		if (appShortcuts != null) {
			return;
		}
		int generation = profileGeneration;
		PieLauncherApp.apps.loadAppShortcutsAsync(getContext(), app,
				(owner, shortcuts) -> {
					if (generation != profileGeneration ||
							AppLauncher.isPrivateProfileLocked(getContext(), owner.userHandle)) {
						return;
					}
					appShortcutsCache.put(owner, shortcuts);
					if (owner == appShortcutsOwner) {
						appShortcuts = shortcuts;
						invalidate();
					}
				});
	}

	private Apps.AppIcon getSelectedApp() {
		if (!appListIsFiltered || selectedApp < 0 || isEmpty()) {
			return null;
		}
		return appList.get(clamp(selectedApp, 0, getIconCount() - 1));
	}

	private int getAppShortcutsHeight() {
		return !prefs.showAppShortcuts() ||
				mode != MODE_LIST ||
				appShortcuts == null ||
				appShortcuts.isEmpty()
			? 0
			: Math.min(appShortcuts.size(), MAX_VISIBLE_APP_SHORTCUTS) *
					appShortcutHeight + appShortcutsVerticalPadding * 2;
	}

	private void updateAppShortcutsLayout(int shortcutsHeight) {
		int bottom = viewHeight - getBottomInset() - listPadding;
		appShortcutsRect.set(listPadding, bottom - shortcutsHeight,
				viewWidth - listPadding, bottom);
		appShortcutsCard.set(appShortcutsRect);
		appShortcutsCard.offset(0, getScrollY());
	}

	// Draw the list but replace the part behind the given card (in list
	// coordinates) with a blurred rendering.
	private void drawListWithBackdrop(RenderNode node, Canvas canvas,
			RectF card, float radius) {
		if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) {
			drawRenderNode(node, canvas);
			return;
		} else if (node == null || !canvas.isHardwareAccelerated()) {
			return;
		}
		node.endRecording();

		// Keep the offscreen blur surface close to the card, with enough
		// surrounding content to avoid artifacts at its edges.
		int margin = (int) Math.ceil(maxBlurRadius * 3f);
		int left = (int) Math.floor(card.left) - margin;
		int top = (int) Math.floor(card.top) - margin;
		backdropNode.setPosition(left, top,
				(int) Math.ceil(card.right) + margin,
				(int) Math.ceil(card.bottom) + margin);
		Canvas backdrop = backdropNode.beginRecording();
		backdrop.translate(-left, -top);
		backdrop.drawRenderNode(node);
		backdropNode.endRecording();

		// Replace the list behind the card with its blurred rendering.
		backdropClip.reset();
		backdropClip.addRoundRect(card, radius, radius, Path.Direction.CW);
		canvas.save();
		canvas.clipOutPath(backdropClip);
		canvas.drawRenderNode(node);
		canvas.restore();
		canvas.save();
		canvas.clipPath(backdropClip);
		canvas.drawRenderNode(backdropNode);
		canvas.restore();
	}

	// Draw the shortcuts of the app that would be launched by pressing
	// enter in a card at the bottom of the screen. If there are more
	// shortcuts than fit, the card scrolls.
	private boolean drawAppShortcuts(Canvas canvas, float f, int shortcutsHeight) {
		int contentHeight = appShortcuts.size() * appShortcutHeight +
				appShortcutsVerticalPadding * 2;
		maxAppShortcutsScrollY = Math.max(0, contentHeight - shortcutsHeight);
		boolean invalidate = false;
		if (appShortcutsScroller.computeScrollOffset()) {
			appShortcutsScrollY = appShortcutsScroller.getCurrY();
			invalidate = true;
		}
		appShortcutsScrollY = clamp(appShortcutsScrollY, 0,
				maxAppShortcutsScrollY);

		// Draw in view coordinates because the card doesn't scroll
		// with the list.
		int scrollY = getScrollY();
		float radius = listPadding;
		paintAppShortcuts.setAlpha(Math.round(f * alphaAppShortcuts));
		canvas.drawRoundRect(appShortcutsCard, radius, radius,
				paintAppShortcuts);

		canvas.save();
		canvas.clipRect(appShortcutsCard);
		paintAppShortcutText.setAlpha(Math.round(f * alphaText));
		int x = appShortcutsRect.left + listPadding;
		int y = appShortcutsRect.top + appShortcutsVerticalPadding -
				appShortcutsScrollY;
		int vpad = (appShortcutHeight - appShortcutIconSize) / 2;
		int textX = x + appShortcutIconSize + listPadding;
		int maxTextWidth = appShortcutsRect.right - listPadding - textX;
		for (Apps.AppIcon shortcut : appShortcuts) {
			shortcut.hitRect.set(appShortcutsRect.left, y,
					appShortcutsRect.right, y + appShortcutHeight);
			if (y + appShortcutHeight > appShortcutsRect.top &&
					y < appShortcutsRect.bottom) {
				int iy = y + scrollY + vpad;
				drawRect.set(x, iy, x + appShortcutIconSize,
						iy + appShortcutIconSize);
				canvas.drawBitmap(shortcut.bitmap, null, drawRect,
						paintList);
				CharSequence label = TextUtils.ellipsize(shortcut.label,
						paintAppShortcutText, maxTextWidth,
						TextUtils.TruncateAt.END);
				canvas.drawText(label, 0, label.length(), textX,
						y + scrollY + appShortcutHeight / 2f + textOffset,
						paintAppShortcutText);
			}
			y += appShortcutHeight;
		}
		canvas.restore();

		// Draw a scroll bar to show there are more shortcuts.
		if (maxAppShortcutsScrollY > 0) {
			int trackTop = appShortcutsRect.top + appShortcutsVerticalPadding +
					scrollY;
			int trackHeight = shortcutsHeight - appShortcutsVerticalPadding * 2;
			int thumbHeight = trackHeight * shortcutsHeight / contentHeight;
			int thumbTop = trackTop + (trackHeight - thumbHeight) *
					appShortcutsScrollY / maxAppShortcutsScrollY;
			float thumbRight = appShortcutsRect.right - listPadding / 2f;
			appShortcutsThumb.set(thumbRight - spaceBetween, thumbTop,
					thumbRight, thumbTop + thumbHeight);
			paintAppShortcutsThumb.setAlpha(Math.round(
					f * alphaAppShortcutsThumb));
			canvas.drawRoundRect(appShortcutsThumb, spaceBetween,
					spaceBetween, paintAppShortcutsThumb);
		}
		return invalidate;
	}

	private int getBottomInset() {
		int inset = getPaddingBottom();
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
			// The keyboard covers this view because it's drawn edge
			// to edge.
			inset = Math.max(inset, keyboardHeight > -1
					? keyboardHeight
					: getKeyboardHeightApi30(getRootWindowInsets()));
		}
		return inset;
	}

	@SuppressLint("UseRequiresApi")
	@TargetApi(Build.VERSION_CODES.R)
	private void trackKeyboardApi30() {
		// Move the app shortcuts together with the keyboard.
		setWindowInsetsAnimationCallback(new WindowInsetsAnimation.Callback(
				WindowInsetsAnimation.Callback.DISPATCH_MODE_CONTINUE_ON_SUBTREE) {
			@Override
			public WindowInsets onProgress(
					WindowInsets insets,
					List<WindowInsetsAnimation> animations) {
				keyboardHeight = getKeyboardHeightApi30(insets);
				invalidate();
				return insets;
			}

			@Override
			public void onEnd(WindowInsetsAnimation animation) {
				// Use the root window insets from now on.
				keyboardHeight = -1;
				invalidate();
			}
		});
	}

	@SuppressLint("UseRequiresApi")
	@TargetApi(Build.VERSION_CODES.R)
	private static int getKeyboardHeightApi30(WindowInsets insets) {
		return insets == null
				? 0
				: insets.getInsets(WindowInsets.Type.ime()).bottom;
	}

	private boolean showAppNames() {
		switch (prefs.showAppNames()) {
			case Preferences.SHOW_APP_NAMES_ALWAYS:
				return true;
			case Preferences.SHOW_APP_NAMES_SEARCH:
				return appListIsFiltered;
			default:
				return false;
		}
	}

	private boolean drawEditor(Canvas canvas, float f) {
		if (f <= 0) {
			return false;
		}

		int alpha = Math.round(f * 255f);
		CanvasPieMenu.paint.setAlpha(alpha);
		paintDropZone.setAlpha(Math.round(f * alphaDropZone));
		paintPressed.setAlpha(Math.round(f * alphaPressed));
		paintAction.setAlpha(alpha);
		paintText.setAlpha(Math.round(f * alphaText));

		boolean hasIcon = grabbedIcon != null;
		boolean invalidate = f < 1f;
		if (hasIcon) {
			invalidate |= hoverMenuChips();
		}

		// Only draw tips in portrait orientation.
		// There's probably not enough space in landscape.
		if (canvas.getWidth() < canvas.getHeight()) {
			drawTip(canvas, getTip(hasIcon));
		}

		if (hasIcon) {
			float r = actionSize;
			float ad = prefs.getAnimationDuration();
			if (ad > 0) {
				long now = SystemClock.uptimeMillis();
				float t = Math.min(1f, (now - grabbedIconAt) / ad);
				if (t < 1f) {
					invalidate = true;
				}
				r *= t;
			}
			drawAction(canvas, iconRemove, iconStartRect, r);
			drawAction(canvas, PieLauncherApp.iconPack.hasPacks()
					? iconEdit : iconHide, iconCenterRect, r);
			drawAction(canvas, iconDetails, iconEndRect, r);
			drawMenuChips(canvas, f, Float.MAX_VALUE, false, false);
		} else {
			drawAction(canvas, iconChangeTwist, iconChangeTwistRect);
			drawAction(canvas, iconChangeIconScale, iconChangeIconScaleRect);
			drawAction(canvas, iconChangeRadius, iconChangeRadiusRect);
			drawAction(canvas, iconAdd, iconStartRect);
			drawAction(canvas, iconPreferences, iconCenterRect);
			drawAction(canvas, iconDone, iconEndRect);
			drawMenuChips(canvas, f, Float.MAX_VALUE, false, false);
			if ((paging || mode == MODE_EDIT) && pieMenu.icons.isEmpty()) {
				drawEmptyMenu(canvas, alpha);
			}
		}

		setCenter(editorCenterX, editorCenterY);

		if (hasIcon) {
			// Use the actual center because it may have been clamped.
			calculateEditablePie(pieMenu.getCenterX(), pieMenu.getCenterY());
		} else {
			pieMenu.calculate(pieMenu.getCenterX(), pieMenu.getCenterY());
		}

		// Invoke drawSmoothed() first to make sure it's always run.
		return pieMenu.drawSmoothed(canvas) || invalidate;
	}

	private void drawEmptyMenu(Canvas canvas, int alpha) {
		int x = editorCenterX;
		int y = editorCenterY;
		paintDashed.setAlpha(alpha);
		canvas.drawCircle(x, y, geometry.radius, paintDashed);
		int width = Math.round(geometry.radius * 1.5f);
		if (emptyMenuLayout == null || emptyMenuLayout.getWidth() != width) {
			emptyMenuLayout = new StaticLayout(emptyMenuTip, paintText, width,
					// Because the text is centered by the paint already.
					Layout.Alignment.ALIGN_NORMAL, 1f, 0f, false);
		}
		canvas.save();
		canvas.translate(x, y - emptyMenuLayout.getHeight() * .5f);
		emptyMenuLayout.draw(canvas);
		canvas.restore();
	}

	// Returns true while the numbers are still sliding in.
	private boolean drawMenuChips(Canvas canvas, float fade, float age,
			boolean dimUnavailable, boolean asDots) {
		int total = getMenuChipTotal();
		boolean horizontalRow = isMenuChipRowHorizontal();
		float progress = 1f;
		for (int i = 0; i < total; ++i) {
			progress = Math.max(0f, Math.min(1f,
					(age - CHIP_DELAY - i * CHIP_STAGGER) / CHIP_SLIDE));
			if (progress <= 0f) {
				break;
			}
			if (i == draggedChip) {
				continue;
			}
			float slide = easeSlowerOut(progress);
			boolean active = i == activeChip;
			float f = fade * slide;
			if (dimUnavailable && !active && !hasVisibleIcons(i)) {
				f *= UNAVAILABLE_CHIP_ALPHA;
			}
			int x = getMenuChipX(i);
			int y = getMenuChipY(i);
			// Slide in from the edge of the screen.
			if (horizontalRow) {
				int edge = chipsAtStart ? -chipRadius : viewHeight + chipRadius;
				y += Math.round((1f - slide) * (edge - y));
			} else {
				int edge = chipsAtStart ? -chipRadius : viewWidth + chipRadius;
				x += Math.round((1f - slide) * (edge - x));
			}
			if (asDots) {
				drawMenuDot(canvas, i, x, y, f);
				continue;
			}
			drawMenuChip(canvas, i, x, y, f);
		}
		if (draggedChip > -1) {
			drawDraggedMenuChip(canvas, fade);
		}
		return progress < 1f;
	}

	private void drawMenuChip(Canvas canvas, int index, int x, int y,
			float f) {
		boolean active = index == activeChip;
		if (index < chipCount) {
			paintChip.setColor(active ? activeChipColor : chipColor);
			paintChip.setAlpha(Math.round(f * paintChip.getAlpha()));
			canvas.drawCircle(x, y, chipRadius, paintChip);
		} else {
			paintDashed.setAlpha(Math.round(f * 255f));
			canvas.drawCircle(x, y, chipRadius, paintDashed);
		}
		if (index == pressedChip) {
			canvas.drawCircle(x, y, chipRadius, paintPressed);
		}
		paintChipText.setColor(active ? activeChipTextColor : chipTextColor);
		paintChipText.setAlpha(Math.round(f * paintChipText.getAlpha()));
		canvas.drawText(String.valueOf(index + 1), x, y + chipTextOffset,
				paintChipText);
	}

	// Follows the finger along the row, on top of the other numbers.
	private void drawDraggedMenuChip(Canvas canvas, float f) {
		int x = getMenuChipX(draggedChip);
		int y = getMenuChipY(draggedChip);
		int last = chipCount - 1;
		if (isMenuChipRowHorizontal()) {
			x = clamp(touch.x, getMenuChipX(0), getMenuChipX(last));
		} else {
			y = clamp(touch.y, getMenuChipY(0), getMenuChipY(last));
		}
		canvas.save();
		canvas.scale(DRAGGED_CHIP_SCALE, DRAGGED_CHIP_SCALE, x, y);
		drawMenuChip(canvas, draggedChip, x, y, f);
		canvas.restore();
	}

	// Draws a dot in place of the number at the given position. The dot of
	// the active menu is longer.
	private void drawMenuDot(Canvas canvas, int index, int x, int y,
			float f) {
		float step = dotSize + dotGap;
		float extra = activeChip < 0 ? 0f : activeDotLength - dotSize;
		float start = (index - (chipCount - 1) * .5f) * step -
				dotSize * .5f - extra * .5f;
		if (activeChip > -1 && index > activeChip) {
			start += extra;
		}
		// The dots are closer together than the numbers.
		start -= getMenuChipOffset(index);
		boolean active = index == activeChip;
		float end = start + (active ? activeDotLength : dotSize);
		float radius = dotSize * .5f;
		if (isMenuChipRowHorizontal()) {
			dotRect.set(x + start, y - radius, x + end, y + radius);
		} else {
			dotRect.set(x - radius, y + start, x + radius, y + end);
		}
		// Without a number, the color of the chip is hard to see on the
		// darkened background.
		paintChip.setColor(active ? activeChipColor : chipTextColor);
		paintChip.setAlpha(Math.round(f * paintChip.getAlpha() *
				(active ? 1f : INACTIVE_DOT_ALPHA)));
		canvas.drawRoundRect(dotRect, radius, radius, paintChip);
	}

	// A menu may have only apps of a locked profile. The number of menus
	// may also have changed since the row was updated.
	private boolean hasVisibleIcons(int index) {
		return index < menus.size() && !menus.get(index).isEmpty();
	}

	// Open the menu when the grabbed icon is held over its number.
	// Returns true while waiting for that.
	private boolean hoverMenuChips() {
		long now = SystemClock.uptimeMillis();
		int chip = getMenuChipAt(touch.x, touch.y);
		if (chip != hoveredChip) {
			hoveredChip = chip;
			hoveredChipAt = now;
		}
		if (chip < 0 || chip == menus.indexOf(pieMenu.icons)) {
			return false;
		}
		if (now - hoveredChipAt >= OPEN_MENU_DELAY) {
			moveGrabbedIcon(chip);
			performHapticFeedbackIfAllowed(HAPTIC_FEEDBACK_CHOICE);
		}
		return true;
	}

	// Take the grabbed icon to another menu.
	private void moveGrabbedIcon(int index) {
		MenuItems source = menus.get(menus.indexOf(pieMenu.icons));
		// Restore the menu the icon was just passing through.
		source.clear();
		source.addAll(backup);
		if (!neverDropped && originMenu == null) {
			originMenu = source;
			originBackup.clear();
			originBackup.addAll(backup);
			source.remove(grabbedIcon);
		}
		openMenuInEditor(index);
		if (pieMenu.icons == originMenu) {
			// Back again, as if it had never left.
			backup.clear();
			backup.addAll(originBackup);
			originMenu = null;
		}
		pieMenu.icons.remove(grabbedIcon);
		ungrabbedIcons.clear();
		ungrabbedIcons.addAll(pieMenu.icons);
		lastInsertAt = -1;
	}

	private void dropOnMenuChip(int index) {
		if (index != menus.indexOf(pieMenu.icons)) {
			moveGrabbedIcon(index);
		}
		if (!pieMenu.icons.contains(grabbedIcon)) {
			pieMenu.icons.add(grabbedIcon);
			centerSmoothCoordinatesAt(pieMenu.icons,
					editorCenterX, editorCenterY);
		}
	}

	// The row is always at the end in the editor.
	private void resetMenuChips() {
		chipsAtStart = false;
		updateMenuChips();
	}

	private void updateMenuChips() {
		// Keep the row centered at the same positions throughout a drag.
		// A new menu takes the place of the dashed number.
		showAddChip = grabbedIcon == null
				? menus.canAdd()
				: getMenuChipTotal() > menus.size();
		chipCount = menus.size();
		activeChip = menus.indexOf(pieMenu.icons);
		pressedChip = -1;
	}

	private int getMenuChipTotal() {
		return chipCount + (showAddChip ? 1 : 0);
	}

	// The editor always shows the numbers.
	private boolean showMenuChipsOnHome() {
		return chipCount > 1 &&
				prefs.menuNumbers() != Preferences.MENU_NUMBERS_NONE;
	}

	private boolean useMenuDots() {
		return prefs.menuNumbers() == Preferences.MENU_NUMBERS_SMALL;
	}

	// The row is at the bottom in portrait orientation, and on the right
	// in landscape orientation, just like the actions. On (almost)
	// square screens, the actions are at the sides and the row is at the
	// bottom.
	private boolean isMenuChipRowHorizontal() {
		return viewWidth <= viewHeight;
	}

	private int getMenuChipX(int index) {
		if (isMenuChipRowHorizontal()) {
			return (viewWidth >> 1) + getMenuChipOffset(index);
		}
		return chipsAtStart
				? getMenuChipDistance(getPaddingLeft())
				: viewWidth - getMenuChipDistance(getPaddingRight());
	}

	private int getMenuChipY(int index) {
		if (!isMenuChipRowHorizontal()) {
			return (viewHeight >> 1) + getMenuChipOffset(index);
		}
		return chipsAtStart
				? getMenuChipDistance(getTopInset())
				: viewHeight - getMenuChipDistance(getPaddingBottom());
	}

	// There's no top padding because the list goes under the status bar.
	@SuppressWarnings("deprecation")
	private int getTopInset() {
		if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
			return 0;
		}
		WindowInsets insets = getRootWindowInsets();
		return insets == null ? 0 : insets.getSystemWindowInsetTop();
	}

	// Checks against the largest menu so the row stays where it is when
	// the menu is switched.
	private boolean needsMenuChipsAtStart() {
		PieGeometry menuGeometry = new PieGeometry();
		int radius = 0;
		for (int i = menus.size(); i-- > 0; ) {
			menuGeometry.load(i);
			radius = Math.max(radius, menuGeometry.radius);
		}
		int reach = Math.round(radius * PIE_REACH) + chipExtent;
		int center;
		int start;
		int end;
		if (isMenuChipRowHorizontal()) {
			center = pieMenu.getCenterY();
			start = getMenuChipDistance(getTopInset());
			end = viewHeight - getMenuChipDistance(getPaddingBottom());
		} else {
			center = pieMenu.getCenterX();
			start = getMenuChipDistance(getPaddingLeft());
			end = viewWidth - getMenuChipDistance(getPaddingRight());
		}
		// If there's not enough space on either side, use the larger one.
		return center + reach > end && center - start > end - center;
	}

	private int getMenuChipDistance(int inset) {
		return Math.max(Math.round(controlsPadding * .36f),
				inset + chipMargin + chipExtent);
	}

	private int getMenuChipOffset(int index) {
		return Math.round((index - (getMenuChipTotal() - 1) * .5f) *
				getMenuChipStep());
	}

	private int getMenuChipStep() {
		return Math.min(chipStep,
				Math.min(viewWidth, viewHeight) / Menus.MAX_MENUS);
	}

	private int getMenuChipAt(int x, int y) {
		int reach = getMenuChipStep() / 2;
		boolean horizontalRow = isMenuChipRowHorizontal();
		int reachX = horizontalRow ? reach : chipReach;
		int reachY = horizontalRow ? chipReach : reach;
		for (int i = getMenuChipTotal(); i-- > 0; ) {
			if (Math.abs(x - getMenuChipX(i)) <= reachX &&
					Math.abs(y - getMenuChipY(i)) <= reachY) {
				return i;
			}
		}
		return -1;
	}

	private boolean canDragMenuChip(int index) {
		return index > -1 && index < chipCount && chipCount > 1;
	}

	// Drag a number along the row to change the order of the menus.
	private void dragMenuChip() {
		if (draggedChip < 0) {
			int chip = pressedChip;
			if (!canDragMenuChip(chip)) {
				return;
			}
			// Show what menu is moved.
			editMenu(chip);
			pressedChip = -1;
			draggedChip = draggedChipFrom = chip;
			performHapticFeedbackIfAllowed(HAPTIC_FEEDBACK_DOWN);
		}
		int offset = isMenuChipRowHorizontal()
				? touch.x - getMenuChipX(0)
				: touch.y - getMenuChipY(0);
		int to = clamp(Math.round(offset / (float) getMenuChipStep()),
				0, chipCount - 1);
		if (menus.canMove(draggedChip, to)) {
			moveMenu(draggedChip, to);
			draggedChip = to;
			performHapticFeedbackIfAllowed(HAPTIC_FEEDBACK_CHOICE);
		}
	}

	private void cancelMenuDrag() {
		if (menus.canMove(draggedChip, draggedChipFrom)) {
			moveMenu(draggedChip, draggedChipFrom);
		}
		draggedChip = -1;
	}

	// The geometry of a menu belongs to its index and has to move too.
	private void moveMenu(int from, int to) {
		// Changes to the current geometry aren't stored yet.
		geometry.store(getGeometryIndex());
		List<PieGeometry> geometries = new ArrayList<>();
		for (int i = 0, l = menus.size(); i < l; ++i) {
			PieGeometry menuGeometry = new PieGeometry();
			menuGeometry.load(i);
			geometries.add(menuGeometry);
		}
		geometries.add(to, geometries.remove(from));
		menus.move(from, to);
		for (int i = Math.min(from, to), l = Math.max(from, to); i <= l; ++i) {
			geometries.get(i).store(i);
		}
		activeChip = menus.indexOf(pieMenu.icons);
	}

	private void editMenu(int index) {
		if (index == menus.indexOf(pieMenu.icons)) {
			return;
		}
		storeMenu();
		openMenuInEditor(index);
	}

	private void openMenuInEditor(int index) {
		geometry.store(getGeometryIndex());
		if (index >= menus.size()) {
			// Start with the look of the primary menu.
			copyGeometry(Menus.PRIMARY, index);
		}
		setMenu(menus.getOrCreate(index));
		// A rollback must not put the icons of another menu here.
		backup.clear();
		backup.addAll(pieMenu.icons);
		centerSmoothCoordinatesAt(pieMenu.icons,
				editorCenterX, editorCenterY);
		updateChangePieIcons();
		updateMenuChips();
		invalidate();
	}

	private void copyGeometry(int from, int to) {
		PieGeometry source = new PieGeometry();
		source.load(from);
		source.store(to);
	}

	// Later menus move up and take their geometry with them.
	private void removeEmptyMenus() {
		if (!menus.hasEmptyMenu()) {
			return;
		}
		List<Integer> remaining = menus.removeEmptyMenus();
		for (int i = 0, l = remaining.size(); i < l; ++i) {
			int previous = remaining.get(i);
			if (previous != i) {
				copyGeometry(previous, i);
			}
		}
		Context context = getContext();
		if (context != null) {
			PieLauncherApp.apps.store(context);
		}
	}

	private void calculateEditablePie(int centerX, int centerY) {
		int endIndex = ungrabbedIcons.size();
		double step = PieMenu.TAU / (endIndex + 1);
		double angle = PieMenu.getPositiveAngle(Math.atan2(
				touch.y - centerY,
				touch.x - centerX) - geometry.twist + step * .5);
		int insertAt = Math.min(endIndex, (int) Math.floor(angle / step));
		if (insertAt != lastInsertAt) {
			// Avoid (visible) rotation of the menu when the first item
			// changes. From the user's point of view, it is not clear
			// why the menu rotates all of a sudden. The technical
			// reason was to keep the menu unchanged when the grabbed
			// icon is a newly added icon that is removed again. To
			// prevent this, the menu is now rolled back if it has the
			// sameOrder() as before (see below).
			if (lastInsertAt == 0 && insertAt == endIndex) {
				Collections.rotate(ungrabbedIcons, 1);
			} else if (lastInsertAt == endIndex && insertAt == 0) {
				Collections.rotate(ungrabbedIcons, -1);
			}

			pieMenu.icons.clear();
			pieMenu.icons.addAll(ungrabbedIcons);
			pieMenu.icons.add(insertAt, grabbedIcon);
			pieMenu.updateSmoothing();

			if (lastInsertAt < 0) {
				pieMenu.calculate(centerX, centerY);
				grabbedIcon.x = touch.x - pageEditX;
				grabbedIcon.y = touch.y;
				pieMenu.initSmoothing();
				grabbedIconEditX = pageEditX;
			}
			lastInsertAt = insertAt;
		}

		pieMenu.calculate(touch.x, touch.y);
		// Keep the icon at the touch while the editor slides in.
		grabbedIcon.shiftPosition(grabbedIconEditX - pageEditX);
		grabbedIconEditX = pageEditX;
		grabbedIcon.x = touch.x - pageEditX;
		grabbedIcon.y = touch.y;
	}

	private Canvas getRecordingCanvas(RenderNode node, Canvas fallback) {
		if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q ||
				!fallback.isHardwareAccelerated()) {
			return fallback;
		}
		return node.beginRecording();
	}

	private void drawRenderNode(RenderNode node, Canvas canvas) {
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q &&
				node != null &&
				canvas.isHardwareAccelerated()) {
			node.endRecording();
			canvas.drawRenderNode(node);
		}
	}

	private boolean drawPieMenu(Canvas canvas, float f, long now, float ad) {
		if (f <= 0) {
			outgoingPieIcons.clear();
			return false;
		}

		boolean animateInOut = prefs.animateInOut();
		f = easeSlowerOut(f);
		pieMenu.calculate(touch.x, touch.y,
				animateInOut ? f : 1f,
				launchingIcon);

		// Draw the row first so the icons are on top of it.
		boolean sliding = false;
		if (showMenuChipsOnHome()) {
			// Don't slide in any further when the pie menu is closing.
			long until = fadePie.isFadingOut(now) ? fadePie.fadeOutFrom : now;
			float age = animateInOut && ad > 0
					? (until - chipsShownAt) / ad
					: Float.MAX_VALUE;
			activeChip = menus.indexOf(pieMenu.icons);
			canvas.save();
			canvas.translate(0, getScrollY());
			sliding = drawMenuChips(canvas, f, age, true, useMenuDots());
			canvas.restore();
		}

		boolean switching = !outgoingPieIcons.isEmpty() && animateInOut && ad > 0;
		float t = switching ? Math.max(0f, (now - lastCircleAt) / ad) : 1f;
		if (t < 1f) {
			drawCircleTransition(canvas, t, f);
		} else {
			outgoingPieIcons.clear();
			CanvasPieMenu.paint.setAlpha(Math.round(f * 255f));
			pieMenu.draw(canvas);
		}

		int selectedIcon = pieMenu.getSelectedIcon();
		if (selectedIcon != lastSelectedIcon) {
			lastSelectedIcon = selectedIcon;
			performHapticFeedbackIfAllowed(HAPTIC_FEEDBACK_CHOICE);
		}

		return f < 1f || t < 1f || sliding;
	}

	private void drawCircleTransition(Canvas canvas, float t, float f) {
		int cx = pieMenu.getCenterX();
		int cy = pieMenu.getCenterY();
		float progress = easeSlowerOut(t);
		float angle = circleDirection * 25f;
		float scale = 1f - .15f * progress;
		canvas.save();
		canvas.rotate(angle * progress, cx, cy);
		canvas.scale(scale, scale, cx, cy);
		CanvasPieMenu.paint.setAlpha(Math.round(f * (1f - progress) * 255f));
		for (int i = outgoingPieIcons.size(); i-- > 0; ) {
			CanvasPieMenu.CanvasIcon icon = outgoingPieIcons.get(i);
			icon.draw(canvas, icon.size, icon.x, icon.y);
		}
		canvas.restore();

		scale = .85f + .15f * easeSpringOut(t);
		canvas.save();
		canvas.rotate(-angle * (1f - progress), cx, cy);
		canvas.scale(scale, scale, cx, cy);
		CanvasPieMenu.paint.setAlpha(Math.round(f * progress * 255f));
		pieMenu.draw(canvas);
		canvas.restore();
	}

	private String getTip(boolean hasIcon) {
		if (!hasIcon) {
			return null;
		}
		if (hoveredChip > -1) {
			resetHighlightedAction();
			return hoveredChip == menus.indexOf(pieMenu.icons)
					? dragToOrderTip
					: getContext().getString(R.string.add_to_menu,
							hoveredChip + 1);
		}
		Rect action = getActionAt(grabbedIconActionRects, touch);
		setHighlightedAction(action);
		if (action == iconStartRect) {
			return removeIconTip;
		} else if (action == iconCenterRect) {
			return PieLauncherApp.iconPack.hasPacks()
					? editAppTip : hideAppTip;
		} else if (action == iconEndRect) {
			return removeAppTip;
		}
		return dragToOrderTip;
	}

	private void resetHighlightedAction() {
		setHighlightedAction(null);
	}

	private void setHighlightedAction(Rect rect) {
		highlightedAction = rect;
	}

	private void drawTip(Canvas canvas, String tip) {
		if (tip != null) {
			canvas.drawText(tip, viewWidth >> 1,
					controlsPadding + textOffset, paintText);
		}
	}

	private void drawAction(Canvas canvas, Bitmap icon, Rect rect) {
		drawAction(canvas, icon, rect, 0f);
	}

	private void drawAction(
			Canvas canvas,
			Bitmap icon,
			Rect rect,
			float radius) {
		boolean pressed = rect == highlightedAction;
		Paint circlePaint = null;
		if (radius > 0) {
			circlePaint = pressed ? paintPressed : paintDropZone;
		} else if (pressed) {
			radius = actionSize;
			circlePaint = paintPressed;
		}
		if (circlePaint != null) {
			canvas.drawCircle(rect.centerX(), rect.centerY(),
					radius, circlePaint);
		}
		canvas.drawBitmap(icon, null, rect, paintAction);
	}

	private void storeMenu() {
		Context context = getContext();
		if (context != null) {
			PieLauncherApp.apps.store(context);
		}
		geometry.store(getGeometryIndex());
	}

	private void applyPiePreferences() {
		loadPiePreferences();
		pieMenu.setRadiusTwistIconScale(geometry.radius, geometry.twist,
				geometry.iconScale);
	}

	private void loadPiePreferences() {
		geometry.load(getGeometryIndex());
	}

	private void fadeOutMode() {
		switch (mode) {
			case MODE_PIE:
				fadePie.fadeOut();
				break;
			case MODE_LIST:
				fadeList.fadeOut();
				break;
			case MODE_EDIT:
				fadeEdit.fadeOut();
				break;
		}
	}

	private void performHapticFeedbackIfAllowed(int feedback) {
		switch (prefs.hapticFeedback()) {
			case Preferences.HAPTIC_FEEDBACK_DISABLE_ALL:
				return;
			case Preferences.HAPTIC_FEEDBACK_DISABLE_LAUNCH:
				if (feedback == HAPTIC_FEEDBACK_CONFIRM) {
					return;
				}
				// Fall through.
			default:
				performHapticFeedback(feedback);
		}
	}

	private boolean contains(Rect rect, Point point) {
		return distSq(rect.centerX(), rect.centerY(), point.x, point.y) <
				actionSizeSq;
	}

	private static float distSq(int ax, int ay, int bx, int by) {
		float dx = ax - bx;
		float dy = ay - by;
		return dx * dx + dy * dy;
	}

	private double angleOf(float x, float y) {
		return PieMenu.getPositiveAngle(Math.atan2(
				y - pieMenu.getCenterY(),
				x - pieMenu.getCenterX()));
	}

	private int clampRadius(int r) {
		return clamp(r, minRadius, maxRadius);
	}

	private static int clamp(int value, int min, int max) {
		return Math.max(min, Math.min(max, value));
	}

	private static float clamp(float value, float min, float max) {
		return Math.max(min, Math.min(max, value));
	}

	private static int getSelectedAppFromTrailingSpace(String s) {
		int l = s == null ? 0 : s.length();
		if (l < 1) {
			return -1; // No selection.
		}
		--l;
		int i = l;
		for (; i > -1; --i) {
			if (s.charAt(i) != ' ') {
				break;
			}
		}
		return i == -1
				? l // Only spaces, so treat first space as show icon.
				: l - i; // Return number of trailing spaces.
	}

	private void darkenBackground(Canvas canvas, float f) {
		int max = (translucentBackgroundColor >> 24) & 0xff;
		int level = prefs.darkenBackground();
		if (level == Preferences.DARKEN_BACKGROUND_VERY_HEAVY) {
			// Let only half as much of the background through.
			max += (0xff - max) / 2;
		} else if (mode == MODE_PIE &&
				level == Preferences.DARKEN_BACKGROUND_LIGHT) {
			max /= 2;
		}
		int alpha = Math.round(f * max);
		if (keepBackground) {
			// Don't erase what's behind this view.
			canvas.drawColor((alpha << 24) |
					(translucentBackgroundColor & 0xffffff));
		} else if (alpha == 0) {
			canvas.drawColor(0, PorterDuff.Mode.CLEAR);
		} else {
			canvas.drawColor(
					(alpha << 24) | (translucentBackgroundColor & 0xffffff),
					PorterDuff.Mode.SRC);
		}
	}

	private void updateBackgroundAlpha(float alpha) {
		if (backgroundListener == null || backgroundAlpha == alpha) {
			return;
		}
		backgroundAlpha = alpha;
		// Don't change other views while drawing.
		post(() -> backgroundListener.onBackgroundAlpha(alpha));
	}

	private int applyBlurOut(RenderNode node, int current, float f) {
		return applyBlur(node, current, 1f - clamp(f, 0f, 1f));
	}

	private int applyBlur(RenderNode node, int current, float f) {
		if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S ||
				node == null ||
				!isHardwareAccelerated()) {
			return 0;
		}
		if (!prefs.blurMenu() || f <= 0f) {
			clearBlur(node);
			return 0;
		}
		int radius = Math.max(1, Math.round(f * maxBlurRadius));
		if (current != radius) {
			node.setRenderEffect(RenderEffect.createBlurEffect(
					radius, radius, Shader.TileMode.CLAMP));
		}
		return radius;
	}

	private void clearBlur(RenderNode node) {
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S &&
				node != null) {
			node.setRenderEffect(null);
		}
	}

	private class FlingRunnable implements Runnable {
		private final OverScroller scroller;
		private int maxY;
		private int pps;

		@Override
		public void run() {
			if (mode != MODE_LIST || !scroller.computeScrollOffset()) {
				return;
			}
			if (maxY != maxScrollY) {
				maxY = maxScrollY;
				// OverScroller.springBack() stops the animation so we
				// cannot use it and have to start a new fling instead.
				scroller.forceFinished(true);
				initFling(getScrollY());
			}
			scrollList(scroller.getCurrY(), true);
			update();
		}

		private FlingRunnable() {
			scroller = new OverScroller(getContext());
		}

		private void start(int pixelsPerSecond) {
			pps = -pixelsPerSecond;
			maxY = maxScrollY;
			initFling(getScrollY());
			update();
		}

		private void initFling(int y) {
			scroller.fling(
					0, y,
					0, pps,
					0, 0,
					0, maxY,
					0, listPadding);
		}

		private void stop() {
			scroller.forceFinished(true);
			removeCallbacks(this);
		}

		private void update() {
			invalidate();
			if (Build.VERSION.SDK_INT < Build.VERSION_CODES.JELLY_BEAN) {
				post(this);
			} else {
				postOnAnimation(this);
			}
		}
	}

	private static final class TouchReference {
		private final int x;
		private final int y;
		private final long time;

		// Required to avoid modifying y, which interferes with isTap().
		private int scrollRef;

		private TouchReference(float x, float y, long time) {
			this.x = Math.round(x);
			this.scrollRef = this.y = Math.round(y);
			this.time = time;
		}
	}

	private final class PieGeometry {
		private int radius;
		private float twist;
		private float iconScale;

		private void set(int radius, float twist, float iconScale) {
			this.radius = radius;
			this.twist = twist;
			this.iconScale = iconScale;
		}

		private void load(int menu) {
			set(clampRadius(prefs.getRadius(menu, maxRadius)),
					prefs.getTwist(menu),
					prefs.getIconScale(menu));
		}

		private void store(int menu) {
			prefs.setRadius(menu, radius);
			prefs.setTwist(menu, twist);
			prefs.setIconScale(menu, iconScale);
		}

		private boolean equals(PieGeometry other) {
			return radius == other.radius &&
					twist == other.twist &&
					iconScale == other.iconScale;
		}
	}

	private final class MenuState {
		private final List<Apps.AppIcon> icons;
		private final PieGeometry geometry = new PieGeometry();

		private MenuState(int menu) {
			icons = new ArrayList<>(menus.get(menu));
			geometry.load(menu);
		}
	}

	private static final class TapFlags {
		private boolean wasTap;
		private boolean doubleTap;
		private boolean twoFingerEdgeTap;
		private boolean longPress;
	}

	private static final class Fade {
		private long fadeInFrom;
		private long fadeInTo;
		private long fadeOutFrom;
		private float maxIn = 1f;
		private float minOut = 0f;

		private void fadeIn() {
			fadeIn(SystemClock.uptimeMillis());
		}

		private void fadeIn(long now) {
			fadeInFrom = now;
			fadeInTo = 0;
			fadeOutFrom = 0;
		}

		private void fadeOut() {
			fadeOut(SystemClock.uptimeMillis());
		}

		private void fadeOut(long now) {
			if (!isVisible()) {
				return;
			}
			fadeInFrom = 0;
			fadeInTo = 0;
			fadeOutFrom = now;
		}

		// Set to fully visible or invisible without an animation.
		private void set(boolean visible) {
			fadeInFrom = visible ? 1 : 0;
			fadeInTo = 0;
			fadeOutFrom = 0;
			maxIn = 1f;
			minOut = 0f;
		}

		private boolean isVisible() {
			return fadeInFrom > 0;
		}

		private boolean isFadingIn(long now) {
			return now < fadeInTo;
		}

		private boolean isFadingOut(long now) {
			return fadeOutFrom > 0 && fadeOutFrom <= now;
		}

		private float get(long now, float duration) {
			if (fadeInTo == 0) {
				fadeInTo = fadeInFrom + Math.round(duration);
			}
			if (duration == 0) {
				return fadeInFrom > 0 ? 1f : 0f;
			}
			if (fadeInFrom > 0) {
				float x = (now - fadeInFrom) / duration;
				maxIn = Math.min(1f, minOut + easeSlowerIn(x));
				return maxIn;
			}
			long delta = now - fadeOutFrom;
			if (delta < duration) {
				minOut = maxIn - easeSlowerOut(delta / duration);
				// Ensure < 1f so invalidate() is invoked one last time.
				minOut = Math.min(.999f, Math.max(0f, minOut));
				return minOut;
			}
			return 0;
		}
	}

	private static float easeSlowerIn(float x) {
		return x * x;
	}

	private static float easeSlowerOut(float x) {
		return 1f - (1f - x) * (1f - x);
	}

	// Slightly overshoots 1 before it settles.
	private static float easeSpringOut(float t) {
		float x = t - 1f;
		return 1f + x * x * (2.5f * x + 1.5f);
	}
}
