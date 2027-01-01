package de.markusfisch.android.pielauncher.adapter;

import android.appwidget.AppWidgetProviderInfo;
import android.content.Context;
import android.graphics.drawable.Drawable;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.ImageView;
import android.widget.TextView;

import java.util.List;

import de.markusfisch.android.pielauncher.R;

public class WidgetProviderAdapter extends
		ArrayAdapter<WidgetProviderAdapter.Provider> {
	public static class Provider {
		public final AppWidgetProviderInfo info;
		public final String appName;
		public final String name;
		public final Drawable icon;

		public Provider(AppWidgetProviderInfo info, String appName,
				String name, Drawable icon) {
			this.info = info;
			this.appName = appName;
			this.name = name;
			this.icon = icon;
		}
	}

	public WidgetProviderAdapter(Context context, List<Provider> providers) {
		super(context, 0, providers);
	}

	@Override
	public View getView(int position, View convertView, ViewGroup parent) {
		if (convertView == null) {
			convertView = LayoutInflater
					.from(parent.getContext())
					.inflate(R.layout.item_hidden_app, parent, false);
		}
		Provider provider = getItem(position);
		if (provider != null) {
			TextView nameView = convertView.findViewById(R.id.name);
			nameView.setText(provider.name.equals(provider.appName)
					? provider.name
					: provider.name + "\n" + provider.appName);
			ImageView iconView = convertView.findViewById(R.id.icon);
			iconView.setImageDrawable(provider.icon);
		}
		return convertView;
	}
}
