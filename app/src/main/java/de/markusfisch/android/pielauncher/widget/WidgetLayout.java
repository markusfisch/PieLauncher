package de.markusfisch.android.pielauncher.widget;

import android.annotation.SuppressLint;
import android.annotation.TargetApi;
import android.appwidget.AppWidgetHostView;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.Context;
import android.graphics.Point;
import android.graphics.Rect;
import android.os.Build;
import android.os.SystemClock;
import android.util.AttributeSet;
import android.view.InputDevice;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.view.ViewGroup;

import java.util.ArrayList;
import java.util.List;

import de.markusfisch.android.pielauncher.app.PieLauncherApp;
import de.markusfisch.android.pielauncher.content.WidgetHost;
import de.markusfisch.android.pielauncher.content.Widgets;

// Shows the widgets behind the pie menu. Because the pie menu is above
// them and takes every touch, the widgets get theirs from handleTouch().
@SuppressLint("UseRequiresApi")
@TargetApi(Build.VERSION_CODES.JELLY_BEAN)
public class WidgetLayout extends ViewGroup {
	public interface HoldListener {
		// The touch is held on a widget. The event is the beginning of a
		// new touch at the same place.
		void onHold(MotionEvent event);
	}

	private final Widgets widgets;
	private final WidgetHost host;
	private final AppWidgetManager manager;
	private final float dp;
	private final int touchSlop;
	private final Rect layoutBounds = new Rect();
	private final Runnable holdRunnable = this::hold;

	private boolean resizing;
	private HoldListener holdListener;
	private boolean touchable;
	private View touchedView;
	private int pointerId;
	private long downTime;
	private float downX;
	private float downY;
	private float lastX;
	private float lastY;

	public WidgetLayout(Context context, AttributeSet attrs) {
		super(context, attrs);
		widgets = PieLauncherApp.getWidgets(context);
		host = PieLauncherApp.getWidgetHost(context);
		// Null if the device doesn't support widgets.
		manager = AppWidgetManager.getInstance(context);
		dp = getResources().getDisplayMetrics().density;
		touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
	}

	public boolean isSupported() {
		return WidgetHost.SUPPORTED && manager != null;
	}

	public boolean hasWidgets() {
		return getChildCount() > 0;
	}

	// Make the views match the widgets. The app a widget belongs to may
	// have been removed, or may be unavailable while it is updated.
	public void update() {
		if (!isSupported()) {
			return;
		}
		for (Widgets.Widget widget : widgets.getAll()) {
			AppWidgetProviderInfo info = manager.getAppWidgetInfo(widget.id);
			View view = findView(widget);
			if (info == null) {
				removeView(view);
			} else if (view == null) {
				// Use the application context because the host keeps
				// the view.
				view = host.createView(getContext().getApplicationContext(),
						widget.id, info);
				view.setTag(widget);
				addView(view);
			}
		}
	}

	public void addWidget(int id) {
		AppWidgetProviderInfo info = manager.getAppWidgetInfo(id);
		if (info == null) {
			host.deleteAppWidgetId(id);
			return;
		}
		Point size = getInitialSize(info);
		widgets.add(id, size.x, size.y,
				toDp(getAvailableWidth()), toDp(getAvailableHeight()));
		update();
	}

	public void removeWidget(Widgets.Widget widget) {
		removeView(findView(widget));
		widgets.remove(widget);
		host.deleteAppWidgetId(widget.id);
	}

	// Forget the widgets of apps that are gone.
	public void removeUnavailable() {
		List<Widgets.Widget> all = new ArrayList<>(widgets.getAll());
		for (Widgets.Widget widget : all) {
			if (manager.getAppWidgetInfo(widget.id) == null &&
					!host.hasWidget(widget.id)) {
				removeWidget(widget);
			}
		}
		host.deleteUnused(widgets);
	}

	// Returns false if the app of the widget isn't available.
	public boolean isShown(Widgets.Widget widget) {
		return findView(widget) != null;
	}

	// Returns the topmost widget at the given position.
	public Widgets.Widget getWidgetAt(int x, int y) {
		View view = getViewAt(x, y);
		return view == null ? null : (Widgets.Widget) view.getTag();
	}

	public void getBounds(Widgets.Widget widget, Rect rect) {
		int availableWidth = getAvailableWidth();
		int availableHeight = getAvailableHeight();
		int width = Math.min(availableWidth, toPixels(widget.width));
		int height = Math.min(availableHeight, toPixels(widget.height));
		int left = getPaddingLeft() +
				Widgets.getOffset(widget.x, width, availableWidth);
		int top = getPaddingTop() +
				Widgets.getOffset(widget.y, height, availableHeight);
		rect.set(left, top, left + width, top + height);
	}

	public void move(Widgets.Widget widget, int left, int top) {
		Rect bounds = new Rect();
		getBounds(widget, bounds);
		widget.x = Widgets.getShare(left - getPaddingLeft(),
				bounds.width(), getAvailableWidth(), widget.x);
		widget.y = Widgets.getShare(top - getPaddingTop(),
				bounds.height(), getAvailableHeight(), widget.y);
		requestLayout();
	}

	// Resizes the widget from its lower right corner.
	public void resize(Widgets.Widget widget, int width, int height) {
		AppWidgetProviderInfo info = manager.getAppWidgetInfo(widget.id);
		if (info == null) {
			return;
		}
		Rect bounds = new Rect();
		getBounds(widget, bounds);
		Point min = getMinSize(info);
		int maxWidth = getWidth() - getPaddingRight() - bounds.left;
		int maxHeight = getHeight() - getPaddingBottom() - bounds.top;
		if ((info.resizeMode & AppWidgetProviderInfo.RESIZE_HORIZONTAL) != 0) {
			widget.width = toDp(Math.min(maxWidth, Math.max(min.x, width)));
		}
		if ((info.resizeMode & AppWidgetProviderInfo.RESIZE_VERTICAL) != 0) {
			widget.height = toDp(Math.min(maxHeight,
					Math.max(min.y, height)));
		}
		// Keep the upper left corner where it is.
		move(widget, bounds.left, bounds.top);
	}

	public boolean isResizable(Widgets.Widget widget) {
		AppWidgetProviderInfo info = manager.getAppWidgetInfo(widget.id);
		return info != null &&
				info.resizeMode != AppWidgetProviderInfo.RESIZE_NONE;
	}

	// Don't let the widget adapt to every single step.
	public void setResizing(boolean resizing) {
		this.resizing = resizing;
		requestLayout();
	}

	public void setHoldListener(HoldListener listener) {
		holdListener = listener;
	}

	public void setTouchable(boolean touchable) {
		this.touchable = touchable;
	}

	// Passes the touch on to a widget. Returns false if there's no widget
	// that can use it.
	public boolean handleTouch(MotionEvent event) {
		int action = event.getActionMasked();
		if (action == MotionEvent.ACTION_DOWN) {
			cancelTouch();
			return touchable && startTouch(event);
		}
		if (touchedView == null) {
			return false;
		}
		switch (action) {
			case MotionEvent.ACTION_MOVE:
				lastX = event.getX();
				lastY = event.getY();
				float dx = lastX - downX;
				float dy = lastY - downY;
				if (dx * dx + dy * dy > touchSlop * touchSlop) {
					removeCallbacks(holdRunnable);
				}
				break;
			case MotionEvent.ACTION_POINTER_DOWN:
				removeCallbacks(holdRunnable);
				break;
			default:
				break;
		}
		sendTouch(touchedView, event);
		if (action == MotionEvent.ACTION_UP ||
				action == MotionEvent.ACTION_CANCEL) {
			removeCallbacks(holdRunnable);
			touchedView = null;
		}
		return true;
	}

	@Override
	protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
		setMeasuredDimension(
				MeasureSpec.getSize(widthMeasureSpec),
				MeasureSpec.getSize(heightMeasureSpec));
	}

	@Override
	protected void onLayout(boolean changed, int left, int top,
			int right, int bottom) {
		for (int i = 0, l = getChildCount(); i < l; ++i) {
			AppWidgetHostView view = (AppWidgetHostView) getChildAt(i);
			getBounds((Widgets.Widget) view.getTag(), layoutBounds);
			view.measure(
					MeasureSpec.makeMeasureSpec(layoutBounds.width(),
							MeasureSpec.EXACTLY),
					MeasureSpec.makeMeasureSpec(layoutBounds.height(),
							MeasureSpec.EXACTLY));
			view.layout(layoutBounds.left, layoutBounds.top,
					layoutBounds.right, layoutBounds.bottom);
			if (!resizing && !layoutBounds.isEmpty()) {
				announceSize(view, toDp(layoutBounds.width()),
						toDp(layoutBounds.height()));
			}
		}
	}

	@SuppressWarnings("deprecation")
	private static void announceSize(AppWidgetHostView view,
			int width, int height) {
		// Does nothing if the size hasn't changed.
		view.updateAppWidgetSize(null, width, height, width, height);
	}

	private boolean startTouch(MotionEvent event) {
		downX = lastX = event.getX();
		downY = lastY = event.getY();
		downTime = event.getDownTime();
		pointerId = event.getPointerId(0);
		View view = getViewAt(Math.round(downX), Math.round(downY));
		if (view == null || !sendTouch(view, event)) {
			return false;
		}
		touchedView = view;
		postDelayed(holdRunnable, ViewConfiguration.getLongPressTimeout());
		return true;
	}

	private void cancelTouch() {
		removeCallbacks(holdRunnable);
		if (touchedView == null) {
			return;
		}
		View view = touchedView;
		touchedView = null;
		MotionEvent event = obtainEvent(MotionEvent.ACTION_CANCEL);
		sendTouch(view, event);
		event.recycle();
	}

	// Takes the touch away from the widget.
	private void hold() {
		if (touchedView == null) {
			return;
		}
		cancelTouch();
		if (holdListener != null) {
			MotionEvent event = obtainEvent(MotionEvent.ACTION_DOWN);
			holdListener.onHold(event);
			event.recycle();
		}
	}

	private MotionEvent obtainEvent(int action) {
		MotionEvent.PointerProperties properties =
				new MotionEvent.PointerProperties();
		properties.id = pointerId;
		properties.toolType = MotionEvent.TOOL_TYPE_FINGER;
		MotionEvent.PointerCoords coords = new MotionEvent.PointerCoords();
		coords.x = lastX;
		coords.y = lastY;
		coords.pressure = 1f;
		coords.size = 1f;
		return MotionEvent.obtain(downTime, SystemClock.uptimeMillis(),
				action, 1,
				new MotionEvent.PointerProperties[]{properties},
				new MotionEvent.PointerCoords[]{coords},
				0, 0, 1f, 1f, 0, 0, InputDevice.SOURCE_TOUCHSCREEN, 0);
	}

	private static boolean sendTouch(View view, MotionEvent event) {
		MotionEvent local = MotionEvent.obtain(event);
		local.offsetLocation(-view.getLeft(), -view.getTop());
		boolean consumed = view.dispatchTouchEvent(local);
		local.recycle();
		return consumed;
	}

	private View findView(Widgets.Widget widget) {
		for (int i = getChildCount(); i-- > 0; ) {
			View view = getChildAt(i);
			if (view.getTag() == widget) {
				return view;
			}
		}
		return null;
	}

	private View getViewAt(int x, int y) {
		for (int i = getChildCount(); i-- > 0; ) {
			View view = getChildAt(i);
			if (x >= view.getLeft() && x < view.getRight() &&
					y >= view.getTop() && y < view.getBottom()) {
				return view;
			}
		}
		return null;
	}

	private Point getInitialSize(AppWidgetProviderInfo info) {
		int width = toDp(info.minWidth);
		int height = toDp(info.minHeight);
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
			// There's no grid, so assume the cells of a common phone. See
			// https://developer.android.com/develop/ui/views/appwidgets/layouts
			width = Math.max(width, info.targetCellWidth * 73 - 16);
			height = Math.max(height, info.targetCellHeight * 118 - 16);
		}
		return new Point(
				Math.min(width, toDp(getAvailableWidth())),
				Math.min(height, toDp(getAvailableHeight())));
	}

	private static Point getMinSize(AppWidgetProviderInfo info) {
		// The minimum for resizing is optional and only valid if it's
		// smaller than the default size.
		return new Point(
				info.minResizeWidth > 0
						? Math.min(info.minResizeWidth, info.minWidth)
						: info.minWidth,
				info.minResizeHeight > 0
						? Math.min(info.minResizeHeight, info.minHeight)
						: info.minHeight);
	}

	private int getAvailableWidth() {
		return getWidth() - getPaddingLeft() - getPaddingRight();
	}

	private int getAvailableHeight() {
		return getHeight() - getPaddingTop() - getPaddingBottom();
	}

	private int toPixels(int value) {
		return Math.round(value * dp);
	}

	private int toDp(int pixels) {
		return Math.round(pixels / dp);
	}
}
