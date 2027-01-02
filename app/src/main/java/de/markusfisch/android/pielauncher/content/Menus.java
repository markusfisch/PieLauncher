package de.markusfisch.android.pielauncher.content;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Iterator;
import java.util.List;
import java.util.Set;

// All pie menus in the order they are numbered. There's always at least
// the primary menu.
public class Menus implements Iterable<MenuItems> {
	public static final int PRIMARY = 0;
	public static final int SECONDARY = 1;
	public static final int MAX_MENUS = 6;

	private static final String PRIMARY_NAME = "menu";
	private static final String SECONDARY_NAME = "menu_alt";
	private static final String NAME_PREFIX = PRIMARY_NAME + "_";

	private final List<MenuItems> menus = new ArrayList<>();

	public Menus() {
		menus.add(new MenuItems());
	}

	Menus(Collection<MenuItems> items) {
		if (items.isEmpty()) {
			throw new IllegalArgumentException("primary menu is missing");
		}
		menus.addAll(items);
		// Keep empty menus in between because the geometry of a menu
		// belongs to its index.
		for (int i = menus.size(); --i > PRIMARY && isVacant(menus.get(i)); ) {
			menus.remove(i);
		}
	}

	// Returns the name a menu is stored with. The first two names are from
	// when there were only a primary and a secondary menu.
	static String getName(int index) {
		switch (index) {
			case PRIMARY:
				return PRIMARY_NAME;
			case SECONDARY:
				return SECONDARY_NAME;
			default:
				return NAME_PREFIX + (index + 1);
		}
	}

	@Override
	public Iterator<MenuItems> iterator() {
		return menus.iterator();
	}

	public int size() {
		return menus.size();
	}

	public MenuItems get(int index) {
		return menus.get(index);
	}

	// A new menu has no stored items yet and may have been trimmed
	// while the user was picking an app from the list.
	public MenuItems getOrCreate(int index) {
		while (menus.size() <= index) {
			add();
		}
		return get(index);
	}

	public MenuItems getPrimary() {
		return menus.get(PRIMARY);
	}

	// Returns null if there's no secondary menu.
	public MenuItems getSecondary() {
		return menus.size() > SECONDARY ? menus.get(SECONDARY) : null;
	}

	// Returns -1 if the given list isn't one of the menus. Compares
	// instances because different menus may have the same items.
	public int indexOf(List<Apps.AppIcon> menu) {
		for (int i = menus.size(); i-- > 0; ) {
			if (menus.get(i) == menu) {
				return i;
			}
		}
		return -1;
	}

	public boolean canAdd() {
		return menus.size() < MAX_MENUS && !hasEmptyMenu();
	}

	public void add() {
		menus.add(new MenuItems());
	}

	// An empty menu must not become the primary one because that is never
	// removed, and filled with the initial icons when it's empty.
	public boolean canMove(int from, int to) {
		int size = menus.size();
		if (from == to || from < 0 || to < 0 || from >= size || to >= size) {
			return false;
		}
		int primary = to == PRIMARY
				? from
				: from == PRIMARY ? SECONDARY : PRIMARY;
		return primary == PRIMARY || !isVacant(menus.get(primary));
	}

	// The menus in between move up or down.
	public void move(int from, int to) {
		menus.add(to, menus.remove(from));
	}

	// Returns true if there's an empty menu besides the primary one.
	public boolean hasEmptyMenu() {
		for (int i = menus.size(); --i > PRIMARY; ) {
			if (isVacant(menus.get(i))) {
				return true;
			}
		}
		return false;
	}

	// Removes all empty menus but the primary one. Returns the previous
	// indices of the remaining menus.
	public List<Integer> removeEmptyMenus() {
		List<Integer> remaining = new ArrayList<>();
		List<MenuItems> kept = new ArrayList<>();
		for (int i = 0, l = menus.size(); i < l; ++i) {
			MenuItems menu = menus.get(i);
			if (i == PRIMARY || !isVacant(menu)) {
				remaining.add(i);
				kept.add(menu);
			}
		}
		menus.clear();
		menus.addAll(kept);
		return remaining;
	}

	// Drops all menus from the given index on.
	public void truncate(int size) {
		while (menus.size() > size) {
			menus.remove(menus.size() - 1);
		}
	}

	boolean needsSecondary() {
		MenuItems secondary = getSecondary();
		return secondary == null || isVacant(secondary);
	}

	void setSecondary(MenuItems items) {
		if (menus.size() > SECONDARY) {
			menus.get(SECONDARY).replaceWith(items);
		} else {
			menus.add(items);
		}
	}

	public void removeIcon(Apps.AppIcon icon) {
		for (MenuItems menu : menus) {
			menu.remove(icon);
		}
	}

	void removeKeys(Set<LauncherItemKey> keys) {
		for (MenuItems menu : menus) {
			menu.removeKeys(keys);
		}
	}

	// Keeps the instances of the existing menus because they may be on
	// screen.
	void replaceWith(Menus other) {
		int size = other.size();
		truncate(size);
		for (int i = 0; i < size; ++i) {
			if (i < menus.size()) {
				menus.get(i).replaceWith(other.get(i));
			} else {
				menus.add(other.get(i));
			}
		}
	}

	private static boolean isVacant(MenuItems menu) {
		return menu.isEmpty() && !menu.hasUnavailableItems();
	}
}
