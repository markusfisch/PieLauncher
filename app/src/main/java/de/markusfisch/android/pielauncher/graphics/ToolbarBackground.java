package de.markusfisch.android.pielauncher.graphics;

import android.content.res.Resources;
import android.view.View;
import android.widget.AbsListView;

import de.markusfisch.android.pielauncher.R;

public class ToolbarBackground {
	public final int backgroundColor;

	private final float threshold;

	public ToolbarBackground(Resources res) {
		backgroundColor = res.getColor(R.color.bg_search_bar);
		threshold = res.getDisplayMetrics().density * 48f;
	}

	// Colors the toolbar according to the scroll position of a list.
	// Runs onScrolled when the first item was scrolled.
	public AbsListView.OnScrollListener newScrollListener(
			View toolbar,
			Runnable onScrolled) {
		return new AbsListView.OnScrollListener() {
			@Override
			public void onScrollStateChanged(AbsListView view, int scrollState) {
			}

			@Override
			public void onScroll(AbsListView view, int firstVisibleItem,
					int visibleItemCount, int totalItemCount) {
				if (visibleItemCount < 1) {
					return;
				}
				int y = 0xffff;
				if (firstVisibleItem == 0) {
					y = view.getChildAt(0).getTop() - view.getPaddingTop();
					if (y != 0 && onScrolled != null) {
						onScrolled.run();
					}
				}
				toolbar.setBackgroundColor(getColorForY(y));
			}
		};
	}

	public int getColorForY(int y) {
		y = Math.abs(y);
		return y > 0
				? fadeColor(backgroundColor, y / threshold)
				: 0;
	}

	private static int fadeColor(int argb, float fraction) {
		fraction = Math.max(0f, Math.min(1f, fraction));
		int alpha = (argb >> 24) & 0xff;
		int rgb = argb & 0xffffff;
		return rgb | Math.round(fraction * alpha) << 24;
	}
}
