package de.markusfisch.android.pielauncher.widget;

import android.os.Build;
import android.os.SystemClock;
import android.view.MotionEvent;
import android.view.VelocityTracker;
import android.view.View;
import android.view.ViewConfiguration;

import de.markusfisch.android.pielauncher.app.PieLauncherApp;

// Moves between two adjacent pages with a horizontal swipe. The pages
// follow the touch and snap to the nearest page when it's lifted.
public class PageSwipe {
	public static final int FIRST_PAGE = 0;
	public static final int SECOND_PAGE = 1;

	public interface Listener {
		// Return false to not swipe with the touch that begins with the
		// given event.
		boolean canSwipe(MotionEvent event);

		int getCurrentPage();

		// Called before the pages begin to move. Return false to
		// leave the touch alone.
		boolean onSwipeStart();

		// Position is between FIRST_PAGE and SECOND_PAGE.
		void onSwipe(float position);

		void onSwipeEnd(int fromPage, int toPage);
	}

	private static final int STATE_IGNORE = 0;
	private static final int STATE_PENDING = 1;
	private static final int STATE_DRAGGING = 2;
	private static final int STATE_CONSUME = 3;

	private final View view;
	private final Listener listener;
	private final int touchSlop;
	private final int maxVelocity;
	private final float minVelocity;
	private final Runnable settleRunnable = new Runnable() {
		@Override
		public void run() {
			float t = settleDuration > 0
					? (SystemClock.uptimeMillis() - settleStart) /
							settleDuration
					: 1f;
			if (t >= 1f) {
				end(settleTo);
				return;
			}
			float r = 1f - Math.max(0f, t);
			moveTo(settleTo + (settleFrom - settleTo) * r * r * r);
			postOnAnimation(this);
		}
	};

	private VelocityTracker velocityTracker;
	private int state = STATE_IGNORE;
	private int pointerId;
	private float downX;
	private float downY;
	private float dragX;
	private float dragPosition;
	private boolean swiping;
	private boolean slidingIn;
	private int fromPage;
	private float position;
	private float settleFrom;
	private int settleTo;
	private long settleStart;
	private float settleDuration;

	public PageSwipe(View view, Listener listener) {
		this.view = view;
		this.listener = listener;

		ViewConfiguration vc = ViewConfiguration.get(view.getContext());
		touchSlop = vc.getScaledTouchSlop();
		maxVelocity = vc.getScaledMaximumFlingVelocity();
		minVelocity = 400f *
				view.getResources().getDisplayMetrics().density;
	}

	// Returns true while the pages are moving.
	public boolean isSwiping() {
		return swiping && !slidingIn;
	}

	// Let the page that is current already slide in. In contrast to a
	// swipe, this is just an animation and leaves the touch alone.
	public void slideIn() {
		abort();
		ignoreTouch();
		fromPage = listener.getCurrentPage();
		position = fromPage == FIRST_PAGE ? SECOND_PAGE : FIRST_PAGE;
		swiping = true;
		slidingIn = true;
		settle(fromPage, 0f);
	}

	// Move to the given page without a touch. Returns false if that's
	// not possible.
	public boolean swipeTo(int page) {
		finishSlideIn();
		if (!swiping) {
			fromPage = listener.getCurrentPage();
			if (fromPage == page || !listener.onSwipeStart()) {
				return false;
			}
			position = fromPage;
			swiping = true;
		}
		consumeTouch();
		settle(page, 0f);
		return true;
	}

	// Return to the page the swipe started from without an animation.
	public void abort() {
		finishSlideIn();
		if (swiping) {
			consumeTouch();
			end(fromPage);
		}
	}

	// Returns true if the event belongs to a swipe and must not be
	// processed any further.
	public boolean onTouchEvent(MotionEvent event) {
		switch (event.getActionMasked()) {
			case MotionEvent.ACTION_DOWN:
				return down(event);
			case MotionEvent.ACTION_POINTER_DOWN:
				if (state == STATE_PENDING) {
					// Leave gestures with multiple fingers alone.
					ignoreTouch();
				}
				break;
			case MotionEvent.ACTION_MOVE:
				move(event);
				break;
			case MotionEvent.ACTION_POINTER_UP:
				pointerUp(event);
				break;
			case MotionEvent.ACTION_UP:
			case MotionEvent.ACTION_CANCEL:
				return up(event);
			default:
				break;
		}
		return isConsuming();
	}

	private void finishSlideIn() {
		if (slidingIn) {
			end(fromPage);
		}
	}

	private boolean isConsuming() {
		return state == STATE_DRAGGING || state == STATE_CONSUME;
	}

	private boolean down(MotionEvent event) {
		finishSlideIn();
		recycleVelocityTracker();
		state = STATE_IGNORE;
		if (!swiping && !listener.canSwipe(event)) {
			return false;
		}
		velocityTracker = VelocityTracker.obtain();
		velocityTracker.addMovement(event);
		pointerId = event.getPointerId(0);
		downX = event.getX();
		downY = event.getY();
		if (swiping) {
			// Catch the pages while they're still moving.
			view.removeCallbacks(settleRunnable);
			startDrag(downX);
			return true;
		}
		fromPage = listener.getCurrentPage();
		position = fromPage;
		state = STATE_PENDING;
		return false;
	}

	private void move(MotionEvent event) {
		if (state != STATE_PENDING && state != STATE_DRAGGING) {
			return;
		}
		int index = event.findPointerIndex(pointerId);
		if (index < 0) {
			return;
		}
		velocityTracker.addMovement(event);
		float x = event.getX(index);
		if (state == STATE_PENDING) {
			detectSwipe(x - downX, event.getY(index) - downY);
		}
		if (state == STATE_DRAGGING) {
			moveTo(dragPosition + (dragX - x) / Math.max(1, view.getWidth()));
		}
	}

	private void detectSwipe(float dx, float dy) {
		float ax = Math.abs(dx);
		float ay = Math.abs(dy);
		if (ax > touchSlop && ax > ay * 2f) {
			boolean forward = dx < 0;
			if (forward != (fromPage == FIRST_PAGE) ||
					listener.getCurrentPage() != fromPage ||
					!listener.onSwipeStart()) {
				ignoreTouch();
				return;
			}
			swiping = true;
			// Start from where the swipe was detected so the pages
			// don't jump.
			startDrag(downX + (forward ? -touchSlop : touchSlop));
		} else if (ay > touchSlop) {
			// It's vertical scrolling until the touch is lifted.
			ignoreTouch();
		}
	}

	private void startDrag(float x) {
		dragX = x;
		dragPosition = position;
		state = STATE_DRAGGING;
	}

	private void pointerUp(MotionEvent event) {
		int index = event.getActionIndex();
		if (state != STATE_DRAGGING ||
				event.getPointerId(index) != pointerId) {
			return;
		}
		// Continue with another finger.
		int next = index == 0 ? 1 : 0;
		pointerId = event.getPointerId(next);
		velocityTracker.clear();
		startDrag(event.getX(next));
	}

	private boolean up(MotionEvent event) {
		boolean consuming = isConsuming();
		if (state == STATE_DRAGGING) {
			if (event.getActionMasked() == MotionEvent.ACTION_CANCEL) {
				settle(fromPage, 0f);
			} else {
				velocityTracker.addMovement(event);
				// Pixels per second.
				velocityTracker.computeCurrentVelocity(1000, maxVelocity);
				float velocity = velocityTracker.getXVelocity(pointerId);
				int toPage = Math.round(position);
				if (Math.abs(velocity) >= minVelocity) {
					toPage = velocity < 0 ? SECOND_PAGE : FIRST_PAGE;
				}
				settle(toPage, Math.abs(velocity));
			}
		}
		ignoreTouch();
		return consuming;
	}

	private void ignoreTouch() {
		state = STATE_IGNORE;
		recycleVelocityTracker();
	}

	private void consumeTouch() {
		// Swallow the remaining events of a touch that may still be
		// down. The next touch resets the state.
		state = STATE_CONSUME;
		recycleVelocityTracker();
	}

	private void recycleVelocityTracker() {
		if (velocityTracker != null) {
			velocityTracker.recycle();
			velocityTracker = null;
		}
	}

	private void settle(int page, float velocity) {
		view.removeCallbacks(settleRunnable);
		settleFrom = position;
		settleTo = page;
		settleStart = SystemClock.uptimeMillis();
		settleDuration = PieLauncherApp.getPrefs(
				view.getContext()).getAnimationDuration();
		if (velocity >= minVelocity) {
			// Continue with the speed of the touch. The factor is the
			// initial slope of the easing function.
			settleDuration = Math.min(settleDuration,
					3000f * Math.abs(settleTo - settleFrom) *
							view.getWidth() / velocity);
		}
		settleRunnable.run();
	}

	private void end(int page) {
		view.removeCallbacks(settleRunnable);
		moveTo(page);
		swiping = false;
		slidingIn = false;
		listener.onSwipeEnd(fromPage, page);
	}

	private void moveTo(float newPosition) {
		position = Math.max(FIRST_PAGE, Math.min(SECOND_PAGE, newPosition));
		listener.onSwipe(position);
	}

	private void postOnAnimation(Runnable runnable) {
		if (Build.VERSION.SDK_INT < Build.VERSION_CODES.JELLY_BEAN) {
			view.post(runnable);
		} else {
			view.postOnAnimation(runnable);
		}
	}
}
