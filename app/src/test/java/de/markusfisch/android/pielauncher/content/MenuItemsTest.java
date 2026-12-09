package de.markusfisch.android.pielauncher.content;

import android.content.ComponentName;
import android.graphics.Bitmap;

import org.junit.Test;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;

import static org.junit.Assert.assertEquals;

// ComponentName is only a stub in unit tests whose equals() always
// returns false. LauncherItemKey still works because it compares the
// same ComponentName instances by identity first, so every item gets
// exactly one ComponentName here.
public class MenuItemsTest {
	private final Item a = new Item("a");
	private final Item b = new Item("b");
	private final Item c = new Item("c");
	private final Item hidden = new Item("hidden");
	private final Item added = new Item("added");

	@Test
	public void newMenuKeepsVisibleOrder() {
		MenuItems menu = new MenuItems();
		menu.add(a.icon);
		menu.add(b.icon);
		assertKeys(menu, a, b);
	}

	@Test
	public void unchangedMenuKeepsStoredOrder() {
		MenuItems menu = restore(a, b, c);
		assertKeys(menu, a, b, c);
	}

	@Test
	public void hiddenItemKeepsItsSlot() {
		MenuItems menu = restore(a, hidden, b);
		assertKeys(menu, a, hidden, b);
	}

	@Test
	public void reorderedItemsFillVisibleSlots() {
		MenuItems menu = restore(a, hidden, b);
		menu.clear();
		menu.add(b.icon);
		menu.add(a.icon);
		assertKeys(menu, b, hidden, a);
	}

	@Test
	public void removedItemFreesItsSlot() {
		MenuItems menu = restore(a, hidden, b);
		menu.remove(a.icon);
		assertKeys(menu, hidden, b);
	}

	@Test
	public void addedItemIsAppended() {
		MenuItems menu = restore(a, hidden);
		menu.add(added.icon);
		assertKeys(menu, a, hidden, added);
	}

	@Test
	public void removedKeysAreDropped() {
		MenuItems menu = restore(a, hidden, b);
		menu.removeKeys(new HashSet<>(
				Arrays.asList(a.key, hidden.key)));
		assertEquals(Arrays.asList(b.icon), menu);
		assertKeys(menu, b);
	}

	// Simulates Database.restoreMenu(): the item named "hidden" belongs
	// to an unavailable profile, all others are visible.
	private MenuItems restore(Item... items) {
		MenuItems menu = new MenuItems();
		for (Item item : items) {
			boolean isHidden = item == hidden;
			menu.remember(item.key, isHidden, isHidden ? null : item.icon);
			if (!isHidden) {
				menu.add(item.icon);
			}
		}
		return menu;
	}

	private static void assertKeys(MenuItems menu, Item... expected) {
		LauncherItemKey[] keys = new LauncherItemKey[expected.length];
		for (int i = 0; i < expected.length; ++i) {
			keys[i] = expected[i].key;
		}
		List<LauncherItemKey> actual = menu.snapshotKeys();
		assertEquals(Arrays.asList(keys), actual);
	}

	private static final class Item {
		private final ComponentName componentName;
		private final LauncherItemKey key;
		private final Apps.AppIcon icon;

		private Item(String name) {
			componentName = new ComponentName("test", name);
			key = new LauncherItemKey(componentName, null);
			icon = new Apps.AppIcon(componentName, name,
					(Bitmap) null, null);
		}
	}
}
