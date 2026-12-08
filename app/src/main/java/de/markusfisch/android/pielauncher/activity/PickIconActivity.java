package de.markusfisch.android.pielauncher.activity;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.view.Window;
import android.widget.AbsListView;
import android.widget.EditText;
import android.widget.GridView;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import de.markusfisch.android.pielauncher.R;
import de.markusfisch.android.pielauncher.adapter.PickIconAdapter;
import de.markusfisch.android.pielauncher.app.PieLauncherApp;
import de.markusfisch.android.pielauncher.content.Apps;
import de.markusfisch.android.pielauncher.graphics.BackgroundBlur;
import de.markusfisch.android.pielauncher.graphics.IconPack;
import de.markusfisch.android.pielauncher.graphics.ToolbarBackground;
import de.markusfisch.android.pielauncher.view.SoftKeyboard;
import de.markusfisch.android.pielauncher.view.SystemBars;
import de.markusfisch.android.pielauncher.widget.Dialog;
import de.markusfisch.android.pielauncher.widget.OptionsDialog;
import de.markusfisch.android.pielauncher.widget.Toaster;

public class PickIconActivity extends Activity {
	public interface OnHideListener {
		void onHide();
	}

	private static final String COMPONENT_NAME = "package_name";

	private final Handler handler = new Handler(Looper.getMainLooper());
	private final ExecutorService executor =
			Executors.newSingleThreadExecutor();

	private SoftKeyboard kb;
	private ToolbarBackground toolbarBackground;
	private View progressView;
	private String iconPackPackageName;
	private GridView gridView;
	private EditText searchInput;
	private ArrayList<String> drawableNames;
	private PickIconAdapter iconAdapter;

	public static void start(Context context, ComponentName componentName) {
		Intent intent = new Intent(context, PickIconActivity.class);
		intent.putExtra(COMPONENT_NAME, componentName);
		context.startActivity(intent);
	}

	public static void askToHide(Context context, ComponentName componentName) {
		askToHide(context, componentName, null);
	}

	public static void askToHide(
			Context context,
			ComponentName componentName,
			OnHideListener hideListener) {
		if (Apps.SHORTCUT_PACKAGE.equals(componentName.getPackageName())) {
			Toaster.toast(context, R.string.cannot_hide_shortcut);
			return;
		}
		Dialog.newDialog(context)
				.setTitle(R.string.hide_app)
				.setMessage(R.string.want_to_hide_app)
				.setPositiveButton(android.R.string.ok, (d, w) -> {
					PieLauncherApp.apps.hiddenAppsStorage.addAndStore(context,
							componentName);
					PieLauncherApp.apps.updateIconsAsync(context);
					if (hideListener != null) {
						hideListener.onHide();
					}
				})
				.setNegativeButton(android.R.string.cancel, (d, w) -> {
				})
				.show();
	}

	@Override
	protected void onCreate(Bundle state) {
		super.onCreate(state);

		Intent intent = getIntent();
		ComponentName componentName;
		if (intent == null || (componentName =
				getComponentNameFromIntent(intent)) == null) {
			finish();
			return;
		}

		setContentView(R.layout.activity_pick_icon);

		BackgroundBlur.setBlurRadius(getWindow(),
				PieLauncherApp.getPrefs(this).getBackgroundBlurRadius());
		kb = new SoftKeyboard(this);
		toolbarBackground = new ToolbarBackground(getResources());
		View toolbar = findViewById(R.id.toolbar);
		progressView = findViewById(R.id.progress);

		IconPack.MappingSet mappingSet = PieLauncherApp.iconPack.getMappingSet();
		iconPackPackageName = mappingSet.packageName;
		if (iconPackPackageName == null) {
			IconPack.Pack pack = PieLauncherApp.iconPack.getFirstPack();
			if (pack != null) {
				iconPackPackageName = pack.packageName;
			}
		}
		if (iconPackPackageName == null) {
			finish();
			return;
		}

		initGridView(componentName, mappingSet.packageName);
		initSearch();
		initHide(componentName);
		initReset(componentName, mappingSet);
		initSwitchPack();

		Window window = getWindow();
		gridView.setOnScrollListener(new AbsListView.OnScrollListener() {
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
					View child = view.getChildAt(firstVisibleItem);
					y = child.getTop() - view.getPaddingTop();
					if (y != 0) {
						kb.hideFrom(searchInput);
					}
				}
				toolbar.setBackgroundColor(toolbarBackground.getColorForY(y));
			}
		});
		SystemBars.addPaddingFromWindowInsets(toolbar, gridView);
		SystemBars.setTransparentSystemBars(window);
		SystemBars.setNavigationBarColor(window,
				toolbarBackground.backgroundColor);
	}

	@Override
	protected void onDestroy() {
		super.onDestroy();
		executor.shutdownNow();
	}

	private void initGridView(ComponentName componentName, String mappingSetKey) {
		gridView = findViewById(R.id.icons);
		gridView.setOnItemClickListener((parent, view, position, id) -> {
			PieLauncherApp.iconPack.addMappingAsync(this,
					mappingSetKey,
					iconPackPackageName,
					componentName,
					iconAdapter.getItem(position));
			PieLauncherApp.apps.updateIconsAsync(this);
			finish();
		});
		loadPack(iconPackPackageName);
	}

	private void initSearch() {
		searchInput = findViewById(R.id.search);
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
				if (iconAdapter == null) {
					return;
				}
				iconAdapter.clear();
				String query = e.toString();
				Locale defaultLocale = Locale.getDefault();
				for (int i = 0, size = drawableNames.size(); i < size; ++i) {
					if (drawableNames.get(i).toLowerCase(defaultLocale)
							.contains(query.toLowerCase(defaultLocale))) {
						iconAdapter.add(drawableNames.get(i));
					}
				}
			}
		});
		searchInput.post(searchInput::requestFocus);
	}

	private void initReset(ComponentName componentName,
			IconPack.MappingSet mappingSet) {
		View resetButton = findViewById(R.id.reset);
		if (mappingSet.hasMapping(componentName)) {
			resetButton.setOnClickListener((v) -> {
				askToRestore(componentName, mappingSet.packageName);
			});
		} else {
			resetButton.setVisibility(View.INVISIBLE);
		}
	}

	private void askToRestore(ComponentName componentName, String mappingSetKey) {
		new AlertDialog.Builder(this)
				.setTitle(R.string.change_icon)
				.setMessage(R.string.want_to_restore_icon)
				.setPositiveButton(android.R.string.ok, (d, w) -> {
					PieLauncherApp.iconPack.removeMappingAsync(this,
							mappingSetKey, componentName);
					PieLauncherApp.apps.updateIconsAsync(this);
					finish();
				})
				.setNeutralButton(R.string.all, (d, w) -> {
					PieLauncherApp.iconPack.clearMappingsAsync(this, mappingSetKey);
					PieLauncherApp.apps.updateIconsAsync(this);
					finish();
				})
				.setNegativeButton(android.R.string.cancel, (d, w) -> {
				})
				.show();
	}

	private void initHide(ComponentName componentName) {
		View hideButton = findViewById(R.id.hide_app);
		if (PieLauncherApp.apps.isDrawerPackageName(
				componentName.getPackageName())) {
			hideButton.setVisibility(View.INVISIBLE);
		} else {
			hideButton.setOnClickListener((v) -> askToHide(
					this, componentName, this::finish));
		}
	}

	private void initSwitchPack() {
		View switchButton = findViewById(R.id.switch_pack);
		HashMap<String, String> map = PieLauncherApp.iconPack.getIconPacks();
		if (!map.isEmpty()) {
			List<String> packageNames = new ArrayList<>(map.keySet());
			List<String> names = new ArrayList<>(map.values());
			switchButton.setOnClickListener((v) -> {
				OptionsDialog.show(this, R.string.icon_pack,
						names.toArray(new CharSequence[0]),
						(view, which) -> {
							loadPack(packageNames.get(which));
						});
			});
		} else {
			switchButton.setVisibility(View.GONE);
		}
	}

	private void loadPack(String packageName) {
		if (iconPackPackageName == null) {
			return;
		}
		progressView.setVisibility(View.VISIBLE);
		executor.execute(() -> {
			IconPack.Pack pack = PieLauncherApp.iconPack.getPack(packageName);
			ArrayList<String> names = pack != null
					? pack.getDrawableNames()
					: null;
			// Only change state on the UI thread so the current grid and
			// the search always match the selected pack.
			handler.post(() -> {
				progressView.setVisibility(View.GONE);
				if (pack == null) {
					return;
				}
				iconPackPackageName = packageName;
				drawableNames = names;
				iconAdapter = new PickIconAdapter(this,
						iconPackPackageName,
						new ArrayList<>(drawableNames));
				gridView.setAdapter(iconAdapter);
				searchInput.getText().clear();
			});
		});
	}

	private static ComponentName getComponentNameFromIntent(Intent intent) {
		if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
			//noinspection deprecation
			return intent.getParcelableExtra(COMPONENT_NAME);
		} else {
			return intent.getParcelableExtra(COMPONENT_NAME,
					ComponentName.class);
		}
	}
}
