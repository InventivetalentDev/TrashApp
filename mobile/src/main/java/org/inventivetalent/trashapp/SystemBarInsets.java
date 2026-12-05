package org.inventivetalent.trashapp;

import android.app.Activity;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

/**
 * Since the app targets Android 15 or later, it always draws behind the status and navigation bars.
 * These helpers add the size of those bars as padding, so no content is hidden behind them.
 */
public final class SystemBarInsets {

	private SystemBarInsets() {
	}

	/**
	 * Pads the activity's content below the status bar and action bar, and above the navigation bar,
	 * and fills the area behind the status bar with the theme's primary color, like the action bar
	 */
	public static void padContent(Activity activity) {
		pad(activity.findViewById(android.R.id.content), true, true);
		addStatusBarBackground(activity);
	}

	/**
	 * Without this, the window background shows behind the status bar, and its white icons are hard to read
	 */
	private static void addStatusBarBackground(Activity activity) {
		TypedValue primaryColor = new TypedValue();
		activity.getTheme().resolveAttribute(androidx.appcompat.R.attr.colorPrimary, primaryColor, true);

		View background = new View(activity);
		background.setBackgroundColor(primaryColor.data);
		ViewGroup decorView = (ViewGroup) activity.getWindow().getDecorView();
		decorView.addView(background, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, Gravity.TOP));
		ViewCompat.setOnApplyWindowInsetsListener(background, (v, windowInsets) -> {
			ViewGroup.LayoutParams params = v.getLayoutParams();
			params.height = windowInsets.getInsets(WindowInsetsCompat.Type.statusBars()).top;
			v.setLayoutParams(params);
			return windowInsets;
		});
	}

	/**
	 * Adds the system bar sizes to the view's padding on the chosen sides, and on the left and right
	 */
	public static void pad(View view, boolean top, boolean bottom) {
		int left = view.getPaddingLeft();
		int right = view.getPaddingRight();
		int topPadding = view.getPaddingTop();
		int bottomPadding = view.getPaddingBottom();
		ViewCompat.setOnApplyWindowInsetsListener(view, (v, windowInsets) -> {
			Insets bars = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars() | WindowInsetsCompat.Type.displayCutout());
			v.setPadding(left + bars.left,
					topPadding + (top ? bars.top : 0),
					right + bars.right,
					bottomPadding + (bottom ? bars.bottom : 0));
			return windowInsets;
		});
	}

}
