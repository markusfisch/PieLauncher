package de.markusfisch.android.pielauncher.widget;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Point;
import android.graphics.Rect;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;

import de.markusfisch.android.pielauncher.R;
import de.markusfisch.android.pielauncher.app.PieLauncherApp;
import de.markusfisch.android.pielauncher.content.Widgets;
import de.markusfisch.android.pielauncher.graphics.Converter;

// Draws handles over the widgets to move, resize and remove them.
public class WidgetEditor extends View {
	private static final int DRAG_NONE = 0;
	private static final int DRAG_MOVE = 1;
	private static final int DRAG_RESIZE = 2;
	private static final int DRAG_REMOVE = 3;

	private final Paint framePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint handlePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint removePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Paint iconPaint = new Paint(Paint.FILTER_BITMAP_FLAG);
	private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
	private final Rect bounds = new Rect();
	private final Rect downBounds = new Rect();
	private final RectF frame = new RectF();
	private final Widgets widgets;
	private final Bitmap removeIcon;
	private final String emptyTip;
	private final float frameRadius;
	private final int handleRadius;
	private final int handleReach;
	private final int snapDistance;

	private WidgetLayout layout;
	private Widgets.Widget selected;
	private int drag = DRAG_NONE;
	private float downX;
	private float downY;

	public WidgetEditor(Context context, AttributeSet attrs) {
		super(context, attrs);
		widgets = PieLauncherApp.getWidgets(context);

		Resources res = getResources();
		float dp = res.getDisplayMetrics().density;
		frameRadius = 16f * dp;
		handleRadius = Math.round(14f * dp);
		handleReach = Math.round(28f * dp);
		snapDistance = Math.round(8f * dp);

		framePaint.setStyle(Paint.Style.STROKE);
		framePaint.setStrokeWidth(2f * dp);
		handlePaint.setColor(res.getColor(R.color.bg_button));
		removePaint.setColor(res.getColor(R.color.bg_search_bar));
		textPaint.setColor(res.getColor(R.color.text_color));
		textPaint.setTextAlign(Paint.Align.CENTER);
		textPaint.setTextSize(14f * res.getDisplayMetrics().scaledDensity);

		removeIcon = Converter.getBitmapFromDrawable(res,
				R.drawable.ic_remove);
		emptyTip = context.getString(R.string.tip_no_widgets);
	}

	public void setLayout(WidgetLayout layout) {
		this.layout = layout;
	}

	public void select(Widgets.Widget widget) {
		selected = widget;
		drag = DRAG_NONE;
		invalidate();
	}

	public void selectLast() {
		int size = widgets.getAll().size();
		select(size > 0 ? widgets.getAll().get(size - 1) : null);
	}

	@SuppressLint("ClickableViewAccessibility")
	@Override
	public boolean onTouchEvent(MotionEvent event) {
		float x = event.getX();
		float y = event.getY();
		switch (event.getActionMasked()) {
			case MotionEvent.ACTION_DOWN:
				down(x, y);
				break;
			case MotionEvent.ACTION_MOVE:
				move(Math.round(x - downX), Math.round(y - downY));
				break;
			case MotionEvent.ACTION_UP:
				if (drag == DRAG_REMOVE &&
						isNear(getRemoveHandle(selected), x, y)) {
					layout.removeWidget(selected);
					selected = null;
				}
				finishDrag();
				break;
			case MotionEvent.ACTION_CANCEL:
				finishDrag();
				break;
			default:
				break;
		}
		invalidate();
		return true;
	}

	@Override
	protected void onDraw(Canvas canvas) {
		if (!layout.hasWidgets()) {
			canvas.drawText(emptyTip, getWidth() / 2f, getHeight() / 2f,
					textPaint);
			return;
		}
		for (Widgets.Widget widget : widgets.getAll()) {
			if (!layout.isShown(widget)) {
				continue;
			}
			layout.getBounds(widget, bounds);
			frame.set(bounds);
			framePaint.setColor(getResources().getColor(widget == selected
					? R.color.bg_button : R.color.widget_frame));
			canvas.drawRoundRect(frame, frameRadius, frameRadius, framePaint);
		}
		if (selected != null) {
			Point remove = getRemoveHandle(selected);
			canvas.drawCircle(remove.x, remove.y, handleRadius, removePaint);
			canvas.drawBitmap(removeIcon,
					remove.x - removeIcon.getWidth() / 2f,
					remove.y - removeIcon.getHeight() / 2f,
					iconPaint);
			if (layout.isResizable(selected)) {
				Point resize = getResizeHandle(selected);
				canvas.drawCircle(resize.x, resize.y, handleRadius,
						handlePaint);
			}
		}
	}

	private void down(float x, float y) {
		downX = x;
		downY = y;
		drag = DRAG_NONE;
		if (selected != null) {
			if (layout.isResizable(selected) &&
					isNear(getResizeHandle(selected), x, y)) {
				drag = DRAG_RESIZE;
				layout.setResizing(true);
			} else if (isNear(getRemoveHandle(selected), x, y)) {
				drag = DRAG_REMOVE;
			}
		}
		if (drag == DRAG_NONE) {
			selected = layout.getWidgetAt(Math.round(x), Math.round(y));
			drag = selected == null ? DRAG_NONE : DRAG_MOVE;
		}
		if (selected != null) {
			layout.getBounds(selected, downBounds);
		}
	}

	private void move(int dx, int dy) {
		if (drag == DRAG_RESIZE) {
			layout.resize(selected,
					downBounds.width() + dx,
					downBounds.height() + dy);
		} else if (drag == DRAG_MOVE) {
			int left = downBounds.left + dx;
			int centered = (layout.getPaddingLeft() + layout.getWidth() -
					layout.getPaddingRight() - downBounds.width()) / 2;
			if (Math.abs(left - centered) < snapDistance) {
				left = centered;
			}
			layout.move(selected, left, downBounds.top + dy);
		}
	}

	private void finishDrag() {
		if (drag == DRAG_RESIZE) {
			layout.setResizing(false);
		}
		if (drag == DRAG_RESIZE || drag == DRAG_MOVE) {
			widgets.store();
		}
		drag = DRAG_NONE;
	}

	private Point getRemoveHandle(Widgets.Widget widget) {
		layout.getBounds(widget, bounds);
		return keepOnScreen(bounds.left, bounds.top);
	}

	private Point getResizeHandle(Widgets.Widget widget) {
		layout.getBounds(widget, bounds);
		return keepOnScreen(bounds.right, bounds.bottom);
	}

	private Point keepOnScreen(int x, int y) {
		return new Point(
				Math.max(layout.getPaddingLeft() + handleRadius,
						Math.min(layout.getWidth() -
								layout.getPaddingRight() - handleRadius, x)),
				Math.max(layout.getPaddingTop() + handleRadius,
						Math.min(layout.getHeight() -
								layout.getPaddingBottom() - handleRadius, y)));
	}

	private boolean isNear(Point point, float x, float y) {
		float dx = point.x - x;
		float dy = point.y - y;
		return dx * dx + dy * dy <= handleReach * handleReach;
	}
}
