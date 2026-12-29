package de.markusfisch.android.pielauncher.widget;

import android.annotation.SuppressLint;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.os.Build;
import android.text.TextPaint;
import android.text.format.DateFormat;
import android.util.AttributeSet;
import android.util.DisplayMetrics;
import android.view.MotionEvent;
import android.view.View;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.TimeZone;

import de.markusfisch.android.pielauncher.preference.Preferences;

public class HomeClockView extends View {
	private final TextPaint timePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
	private final TextPaint datePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
	private final TextPaint shadowPaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
	private final TextPaint measurePaint = new TextPaint(Paint.ANTI_ALIAS_FLAG);
	private final Rect timeBounds = new Rect();
	private final Rect dateBounds = new Rect();
	private final Date currentDate = new Date();
	private final float dp;
	private final float sp;

	private SimpleDateFormat timeFormat;
	private SimpleDateFormat dateFormat;
	private Locale lastLocale;
	private boolean lastIs24Hour;
	private boolean clockEnabled = true;
	private boolean showDate = true;
	private boolean showSeconds = false;
	private boolean bedsideMode = false;
	private int bedsideRotation = Preferences.BEDSIDE_ROTATION_90;
	private int clockSize = Preferences.CLOCK_SIZE_LARGE;
	private int clockStyle = Preferences.CLOCK_STYLE_WHITE;
	private int clockAlignment = Preferences.CLOCK_ALIGN_CENTER;
	private int shadowColor = 0x99000000;
	private boolean listening = false;
	private float overlayAlpha = 1f;

	private int insetLeft;
	private int insetTop;
	private int insetRight;
	private int insetBottom;

	private String currentTimeText = "";
	private String currentDateText = "";
	private boolean layoutDirty = true;
	private int lastWidth;
	private int lastHeight;

	private float timeSizePx;
	private float dateSizePx;
	private float dateGapPx;
	private float normalX;
	private float normalTimeBaseline;
	private float normalDateBaseline;
	private float bedsideCx;
	private float bedsideCy;
	private float bedsideTimeBaseline;
	private float bedsideDateBaseline;

	private final Runnable secondTickRunnable = new Runnable() {
		@Override
		public void run() {
			if (!listening || !clockEnabled || !showSeconds || overlayAlpha <= 0.01f) {
				return;
			}
			updateClockText();
			scheduleNextSecond();
		}
	};

	private final BroadcastReceiver timeReceiver = new BroadcastReceiver() {
		@Override
		public void onReceive(Context context, Intent intent) {
			String action = intent == null ? null : intent.getAction();
			if (Intent.ACTION_TIMEZONE_CHANGED.equals(action) ||
					Intent.ACTION_LOCALE_CHANGED.equals(action) ||
					Intent.ACTION_TIME_CHANGED.equals(action)) {
				resetFormatters();
			}
			updateClockText();
		}
	};

	public HomeClockView(Context context) {
		this(context, null);
	}

	public HomeClockView(Context context, AttributeSet attrs) {
		super(context, attrs);
		setClickable(false);
		setFocusable(false);
		setLongClickable(false);

		DisplayMetrics dm = context.getResources().getDisplayMetrics();
		dp = dm.density;
		sp = dm.scaledDensity;

		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
			timePaint.setFontFeatureSettings("tnum");
			datePaint.setLetterSpacing(0.02f);
		}
		resetFormatters();
		updateClockText();
	}

	@Override
	public boolean dispatchTouchEvent(MotionEvent ev) {
		// Never intercept or consume touches so pie gestures work everywhere.
		return false;
	}

	@Override
	@SuppressLint("ClickableViewAccessibility")
	public boolean onTouchEvent(MotionEvent event) {
		return false;
	}

	@Override
	protected void onSizeChanged(int w, int h, int oldw, int oldh) {
		super.onSizeChanged(w, h, oldw, oldh);
		if (w != lastWidth || h != lastHeight) {
			lastWidth = w;
			lastHeight = h;
			layoutDirty = true;
		}
	}

	@Override
	protected void onDetachedFromWindow() {
		stopListening();
		super.onDetachedFromWindow();
	}

	@Override
	protected void onDraw(Canvas canvas) {
		if (!clockEnabled || overlayAlpha <= 0.01f) {
			return;
		}
		int w = getWidth();
		int h = getHeight();
		if (w <= 0 || h <= 0) {
			return;
		}
		if (layoutDirty) {
			recomputeLayout(w, h);
		}
		if (bedsideMode) {
			drawBedside(canvas);
		} else {
			drawNormal(canvas);
		}
	}

	public void applySystemInsets(int left, int top, int right, int bottom) {
		if (left != insetLeft || top != insetTop ||
				right != insetRight || bottom != insetBottom) {
			insetLeft = left;
			insetTop = top;
			insetRight = right;
			insetBottom = bottom;
			layoutDirty = true;
			invalidate();
		}
	}

	public void refreshPreferences(Preferences prefs) {
		if (prefs == null) {
			return;
		}
		clockEnabled = prefs.showHomeClock();
		if (!clockEnabled) {
			stopListening();
			setVisibility(View.GONE);
			return;
		}

		clockSize = prefs.getHomeClockSize();
		clockStyle = prefs.getHomeClockStyle();
		clockAlignment = prefs.getHomeClockAlignment();
		showDate = prefs.showHomeClockDate();
		showSeconds = prefs.showHomeClockSeconds();
		bedsideMode = prefs.bedsideClockMode();
		bedsideRotation = prefs.getBedsideRotation();

		applyStylePaint();
		resetFormatters();
		updateClockText();
		layoutDirty = true;
		applyAlphaAndVisibility();
		if (listening) {
			updateSecondScheduler();
		}
		invalidate();
	}

	public void setOverlayFraction(float overlayFraction) {
		if (!clockEnabled) {
			return;
		}
		float target = Math.max(0f, Math.min(1f, 1f - overlayFraction));
		if (Math.abs(target - overlayAlpha) <= 0.005f) {
			return;
		}
		boolean wasHidden = overlayAlpha <= 0.01f;
		overlayAlpha = target;
		if (wasHidden && overlayAlpha > 0.01f) {
			updateClockText();
		}
		applyAlphaAndVisibility();
		if (listening) {
			updateSecondScheduler();
		}
	}

	public void startListening() {
		if (!clockEnabled) {
			return;
		}
		updateClockText();
		if (!listening) {
			Context context = getContext();
			if (context != null) {
				IntentFilter filter = new IntentFilter();
				filter.addAction(Intent.ACTION_TIME_TICK);
				filter.addAction(Intent.ACTION_TIME_CHANGED);
				filter.addAction(Intent.ACTION_TIMEZONE_CHANGED);
				filter.addAction(Intent.ACTION_LOCALE_CHANGED);
				if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
					context.registerReceiver(timeReceiver, filter,
							Context.RECEIVER_NOT_EXPORTED);
				} else {
					context.registerReceiver(timeReceiver, filter);
				}
				listening = true;
			}
		}
		updateSecondScheduler();
	}

	public void stopListening() {
		removeCallbacks(secondTickRunnable);
		if (!listening) {
			return;
		}
		Context context = getContext();
		if (context != null) {
			try {
				context.unregisterReceiver(timeReceiver);
			} catch (IllegalArgumentException ignored) {
				// Receiver was already unregistered.
			}
		}
		listening = false;
	}

	private void updateSecondScheduler() {
		removeCallbacks(secondTickRunnable);
		if (listening && clockEnabled && showSeconds && overlayAlpha > 0.01f) {
			scheduleNextSecond();
		}
	}

	private void scheduleNextSecond() {
		long now = System.currentTimeMillis();
		long delayMs = 1000L - (now % 1000L);
		if (delayMs < 20L) {
			delayMs += 1000L;
		}
		postDelayed(secondTickRunnable, delayMs);
	}

	private void drawNormal(Canvas canvas) {
		drawTextWithShadow(canvas, currentTimeText, normalX, normalTimeBaseline,
				timePaint, 8f * dp, 2f * dp);
		if (showDate && !currentDateText.isEmpty()) {
			drawTextWithShadow(canvas, currentDateText, normalX, normalDateBaseline,
					datePaint, 4f * dp, 1.5f * dp);
		}
	}

	private void drawBedside(Canvas canvas) {
		float degrees = bedsideRotation == Preferences.BEDSIDE_ROTATION_270
				? -90f
				: 90f;
		canvas.save();
		canvas.rotate(degrees, bedsideCx, bedsideCy);
		drawTextWithShadow(canvas, currentTimeText, bedsideCx, bedsideTimeBaseline,
				timePaint, 10f * dp, 2.5f * dp);
		if (showDate && !currentDateText.isEmpty()) {
			drawTextWithShadow(canvas, currentDateText, bedsideCx, bedsideDateBaseline,
					datePaint, 5f * dp, 1.5f * dp);
		}
		canvas.restore();
	}

	private void drawTextWithShadow(
			Canvas canvas,
			String text,
			float x,
			float y,
			TextPaint paint,
			float shadowRadius,
			float shadowDy) {
		if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
			shadowPaint.set(paint);
			shadowPaint.clearShadowLayer();
			shadowPaint.setColor(shadowColor);
			canvas.drawText(text, x, y + shadowDy, shadowPaint);
		} else {
			paint.setShadowLayer(shadowRadius, 0f, shadowDy, shadowColor);
		}
		canvas.drawText(text, x, y, paint);
	}

	private void recomputeLayout(int width, int height) {
		layoutDirty = false;
		if (bedsideMode) {
			recomputeBedsideLayout(width, height);
		} else {
			recomputeNormalLayout(width, height);
		}
	}

	private void recomputeNormalLayout(int width, int height) {
		float sideMargin = clockSize == Preferences.CLOCK_SIZE_GIANT
				? Math.max(width * 0.035f, 12f * dp)
				: 24f * dp;
		float padLeft = insetLeft + sideMargin;
		float padRight = insetRight + sideMargin;
		float availW = Math.max(80f, width - padLeft - padRight);
		float padTop = insetTop > 0
				? insetTop + 20f * dp
				: 32f * dp;

		String refTime = getReferenceTimeString();
		if (clockSize == Preferences.CLOCK_SIZE_GIANT) {
			timeSizePx = fitTextSize(timePaint, refTime, currentTimeText,
					availW * 0.98f, height * 0.30f);
			dateSizePx = clamp(timeSizePx * 0.22f, 15f * sp, 22f * sp);
			dateGapPx = Math.max(6f * dp, timeSizePx * 0.05f);
		} else {
			float baseTimeSp = clockSize == Preferences.CLOCK_SIZE_MEDIUM
					? 52f
					: 68f;
			float baseDateSp = clockSize == Preferences.CLOCK_SIZE_MEDIUM
					? 15f
					: 17f;
			timeSizePx = fitTextSize(timePaint, refTime, currentTimeText,
					availW * 0.98f, baseTimeSp * sp);
			dateSizePx = baseDateSp * sp;
			dateGapPx = 4f * dp;
		}
		dateSizePx = fitTextSize(datePaint, currentDateText, currentDateText,
				availW * 0.96f, dateSizePx);

		Paint.Align align;
		switch (clockAlignment) {
			case Preferences.CLOCK_ALIGN_LEFT:
				align = Paint.Align.LEFT;
				normalX = padLeft;
				break;
			case Preferences.CLOCK_ALIGN_RIGHT:
				align = Paint.Align.RIGHT;
				normalX = width - padRight;
				break;
			case Preferences.CLOCK_ALIGN_CENTER:
			default:
				align = Paint.Align.CENTER;
				normalX = padLeft + availW * 0.5f;
				break;
		}
		timePaint.setTextAlign(align);
		datePaint.setTextAlign(align);
		timePaint.setTextSize(timeSizePx);
		datePaint.setTextSize(dateSizePx);

		timePaint.getTextBounds("8", 0, 1, timeBounds);
		float timeHeight = timeBounds.height() > 0
				? timeBounds.height()
				: -timePaint.ascent() * 0.72f;
		float timeTopOffset = timeBounds.top < 0
				? -timeBounds.top
				: timeHeight;
		normalTimeBaseline = padTop + timeTopOffset;

		datePaint.getTextBounds("Ag", 0, 2, dateBounds);
		float dateTopOffset = dateBounds.top < 0
				? -dateBounds.top
				: -datePaint.ascent() * 0.75f;
		normalDateBaseline = normalTimeBaseline +
				Math.max(0, timeBounds.bottom) + dateGapPx + dateTopOffset;
	}

	private void recomputeBedsideLayout(int width, int height) {
		float sideMargin = Math.max(width * 0.04f, 16f * dp);
		float topBottomMargin = Math.max(height * 0.04f, 16f * dp);
		float safeLeft = insetLeft + sideMargin;
		float safeRight = insetRight + sideMargin;
		float safeTop = insetTop + topBottomMargin;
		float safeBottom = insetBottom + topBottomMargin;

		float availShort = Math.max(80f, width - safeLeft - safeRight);
		float availLong = Math.max(80f, height - safeTop - safeBottom);

		bedsideCx = safeLeft + availShort * 0.5f;
		bedsideCy = safeTop + availLong * 0.5f;

		String refTime = getReferenceTimeString();
		float maxVerticalTextSize = availShort * (showDate ? 0.66f : 0.84f);
		timeSizePx = fitTextSize(timePaint, refTime, currentTimeText,
				availLong * 0.96f, maxVerticalTextSize);
		dateGapPx = Math.max(8f * dp, timeSizePx * 0.07f);
		dateSizePx = clamp(availShort * 0.085f, 16f * sp, 28f * sp);
		dateSizePx = fitTextSize(datePaint, currentDateText, currentDateText,
				availLong * 0.90f, dateSizePx);

		timePaint.setTextAlign(Paint.Align.CENTER);
		datePaint.setTextAlign(Paint.Align.CENTER);
		timePaint.setTextSize(timeSizePx);
		datePaint.setTextSize(dateSizePx);

		timePaint.getTextBounds("8", 0, 1, timeBounds);
		float digitH = timeBounds.height() > 0
				? timeBounds.height()
				: -timePaint.ascent() * 0.72f;
		float digitTopOffset = timeBounds.top < 0
				? -timeBounds.top
				: digitH;

		float dateH = 0f;
		float dateTopOffset = 0f;
		if (showDate && !currentDateText.isEmpty()) {
			datePaint.getTextBounds("Ag", 0, 2, dateBounds);
			dateH = dateBounds.height() > 0
					? dateBounds.height()
					: -datePaint.ascent() * 0.75f;
			dateTopOffset = dateBounds.top < 0
					? -dateBounds.top
					: dateH;
		}

		float totalBlockH = digitH + (showDate && !currentDateText.isEmpty()
				? dateGapPx + dateH
				: 0f);
		float blockTop = bedsideCy - totalBlockH * 0.5f;
		bedsideTimeBaseline = blockTop + digitTopOffset;
		bedsideDateBaseline = blockTop + digitH + dateGapPx + dateTopOffset;
	}

	private float fitTextSize(
			TextPaint sourcePaint,
			String referenceText,
			String liveText,
			float maxWidthPx,
			float maxSizePx) {
		if (maxWidthPx <= 0f || maxSizePx <= 0f) {
			return maxSizePx;
		}
		String sample = (referenceText == null || referenceText.isEmpty())
				? liveText
				: referenceText;
		if (sample == null || sample.isEmpty()) {
			return maxSizePx;
		}

		measurePaint.set(sourcePaint);
		measurePaint.setTextSize(100f);
		float w100 = measurePaint.measureText(sample);
		if (liveText != null && !liveText.isEmpty()) {
			w100 = Math.max(w100, measurePaint.measureText(liveText));
		}
		if (w100 <= 0f) {
			return maxSizePx;
		}

		float target = Math.min(maxSizePx, 100f * (maxWidthPx / w100) * 0.985f);
		// Refinement pass for non-linear font hinting at target size.
		measurePaint.setTextSize(target);
		float actualW = measurePaint.measureText(sample);
		if (liveText != null && !liveText.isEmpty()) {
			actualW = Math.max(actualW, measurePaint.measureText(liveText));
		}
		if (actualW > maxWidthPx && actualW > 0f) {
			target *= (maxWidthPx / actualW) * 0.985f;
		}
		return Math.max(8f * sp, target);
	}

	private String getReferenceTimeString() {
		if (lastIs24Hour) {
			return showSeconds ? "88:88:88" : "88:88";
		}
		return showSeconds ? "18:88:88" : "18:88";
	}

	private void applyStylePaint() {
		int timeColor;
		int dateColor;
		Typeface timeTypeface;
		Typeface dateTypeface = createFont("sans-serif-medium", Typeface.NORMAL);
		switch (clockStyle) {
			case Preferences.CLOCK_STYLE_WHITE_BOLD:
				timeColor = 0xffffffff;
				dateColor = 0xebffffff;
				shadowColor = 0x99000000;
				timeTypeface = createFont("sans-serif", Typeface.BOLD);
				break;
			case Preferences.CLOCK_STYLE_BLUE:
				timeColor = 0xff0088ff;
				dateColor = 0xf2ffffff;
				shadowColor = 0xb3000000;
				timeTypeface = createFont("sans-serif-medium", Typeface.NORMAL);
				break;
			case Preferences.CLOCK_STYLE_TRANSLUCENT_GRAY:
				timeColor = 0xb8e6ebf0;
				dateColor = 0xa6dce2e8;
				shadowColor = 0x80000000;
				timeTypeface = createFont("sans-serif-light", Typeface.NORMAL);
				break;
			case Preferences.CLOCK_STYLE_WHITE:
			default:
				timeColor = 0xffffffff;
				dateColor = 0xebffffff;
				shadowColor = 0x99000000;
				timeTypeface = createFont("sans-serif-light", Typeface.NORMAL);
				break;
		}
		timePaint.setTypeface(timeTypeface);
		timePaint.setColor(timeColor);
		datePaint.setTypeface(dateTypeface);
		datePaint.setColor(dateColor);
	}

	private void applyAlphaAndVisibility() {
		if (!clockEnabled) {
			setVisibility(View.GONE);
			return;
		}
		if (overlayAlpha <= 0.01f) {
			setVisibility(View.INVISIBLE);
		} else {
			if (getVisibility() != View.VISIBLE) {
				setVisibility(View.VISIBLE);
			}
			if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.HONEYCOMB) {
				setAlpha(overlayAlpha);
			}
		}
	}

	private void resetFormatters() {
		Context context = getContext();
		boolean is24Hour = context != null && DateFormat.is24HourFormat(context);
		Locale locale = Locale.getDefault();
		lastIs24Hour = is24Hour;
		lastLocale = locale;
		TimeZone tz = TimeZone.getDefault();
		String timePattern = is24Hour
				? (showSeconds ? "HH:mm:ss" : "HH:mm")
				: (showSeconds ? "h:mm:ss" : "h:mm");
		timeFormat = new SimpleDateFormat(timePattern, locale);
		timeFormat.setTimeZone(tz);
		dateFormat = new SimpleDateFormat(getDatePattern(locale), locale);
		dateFormat.setTimeZone(tz);
	}

	private void updateClockText() {
		Context context = getContext();
		boolean is24Hour = context != null && DateFormat.is24HourFormat(context);
		Locale locale = Locale.getDefault();
		if (timeFormat == null || dateFormat == null ||
				is24Hour != lastIs24Hour || !locale.equals(lastLocale)) {
			resetFormatters();
			layoutDirty = true;
		}
		currentDate.setTime(System.currentTimeMillis());
		String nextTime = timeFormat.format(currentDate);
		String nextDate = formatDate(dateFormat.format(currentDate), locale);
		if (!nextTime.equals(currentTimeText) || !nextDate.equals(currentDateText)) {
			currentTimeText = nextTime;
			currentDateText = nextDate;
			invalidate();
		}
	}

	private static String getDatePattern(Locale locale) {
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN_MR2) {
			String best = DateFormat.getBestDateTimePattern(locale, "MMMEd");
			if (best != null && !best.isEmpty()) {
				return best;
			}
		}
		return "EEE, d MMM";
	}

	public static String formatDate(String raw, Locale locale) {
		if (raw == null || raw.isEmpty()) {
			return "";
		}
		if (locale != null && "pt".equals(locale.getLanguage())) {
			return raw.toLowerCase(locale).replace(" de ", " ");
		}
		return raw;
	}

	public static String formatDate(Date date, Locale locale, TimeZone timeZone) {
		Locale effective = locale == null ? Locale.getDefault() : locale;
		String pattern = "pt".equals(effective.getLanguage())
				? "EEE, d MMM"
				: ("en".equals(effective.getLanguage()) ? "EEE, MMM d" : "EEE, d MMM");
		SimpleDateFormat sdf = new SimpleDateFormat(pattern, effective);
		if (timeZone != null) {
			sdf.setTimeZone(timeZone);
		}
		return formatDate(sdf.format(date), effective);
	}

	private static float clamp(float value, float min, float max) {
		return Math.max(min, Math.min(max, value));
	}

	private static Typeface createFont(String family, int style) {
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.JELLY_BEAN) {
			return Typeface.create(family, style);
		}
		return Typeface.create(Typeface.SANS_SERIF, style);
	}
}
