package de.markusfisch.android.pielauncher.os;

import android.net.Uri;

public class PackageUri {
	public static final String SCHEME = "package";

	public static Uri forPackage(String packageName) {
		return Uri.fromParts(SCHEME, packageName, null);
	}
}
