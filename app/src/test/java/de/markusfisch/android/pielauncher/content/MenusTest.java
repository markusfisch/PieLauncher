package de.markusfisch.android.pielauncher.content;

import android.content.ComponentName;
import android.graphics.Bitmap;

import org.junit.Test;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class MenusTest {
	private static final String PACKAGE_NAME = "test";
	private static final int THIRD = Menus.SECONDARY + 1;

	private final Apps.AppIcon a = createIcon("a");
	private final Apps.AppIcon b = createIcon("b");

	@Test
	public void startsWithPrimaryMenuOnly() {
		Menus menus = new Menus();
		assertEquals(1, menus.size());
		assertNull(menus.getSecondary());
		assertTrue(menus.needsSecondary());
	}

	@Test
	public void namesAreUnique() {
		Set<String> names = new HashSet<>();
		for (int i = 0; i < Menus.MAX_MENUS; ++i) {
			names.add(Menus.getName(i));
		}
		assertEquals(Menus.MAX_MENUS, names.size());
	}

	@Test
	public void trailingEmptyMenusAreDropped() {
		Menus menus = createMenus(menu(a), menu(b), menu(), menu());
		assertEquals(THIRD, menus.size());
	}

	@Test
	public void emptyMenuInBetweenKeepsItsIndex() {
		MenuItems third = menu(b);
		Menus menus = createMenus(menu(a), menu(), third);
		assertEquals(THIRD, menus.indexOf(third));
		assertTrue(menus.needsSecondary());
	}

	@Test
	public void emptyPrimaryMenuIsKept() {
		assertEquals(1, createMenus(menu(), menu()).size());
	}

	@Test
	public void menuWithUnavailableItemsIsKept() {
		MenuItems locked = menu();
		locked.remember(a.getKey(), true, null);
		Menus menus = createMenus(menu(b), locked);
		assertSame(locked, menus.getSecondary());
		assertFalse(menus.needsSecondary());
	}

	@Test
	public void indexOfTellsEqualMenusApart() {
		MenuItems primary = menu(a);
		MenuItems secondary = menu(a);
		Menus menus = createMenus(primary, secondary);
		assertEquals(Menus.PRIMARY, menus.indexOf(primary));
		assertEquals(Menus.SECONDARY, menus.indexOf(secondary));
		assertEquals(-1, menus.indexOf(menu(a)));
	}

	@Test
	public void replaceKeepsInstancesAndAdaptsSize() {
		Menus menus = createMenus(menu(a), menu(a));
		MenuItems primary = menus.getPrimary();
		MenuItems secondary = menus.getSecondary();

		menus.replaceWith(createMenus(menu(b), menu(b), menu(b)));
		assertEquals(THIRD + 1, menus.size());
		assertSame(primary, menus.getPrimary());
		assertSame(secondary, menus.getSecondary());
		assertEquals(menu(b), secondary);

		menus.replaceWith(createMenus(menu(a)));
		assertEquals(1, menus.size());
		assertEquals(menu(a), primary);
	}

	@Test
	public void pendingMenuCanBeFilledAfterIndexing() {
		Menus menus = createMenus(menu(a), menu(b));
		menus.add();
		int destination = menus.size() - 1;
		menus.replaceWith(createMenus(menu(b), menu(a), menu()));
		assertEquals(THIRD, menus.size());

		menus.getOrCreate(destination).add(b);
		assertEquals(menu(b), menus.getPrimary());
		assertEquals(menu(a), menus.getSecondary());
		assertEquals(menu(b), menus.get(THIRD));
		assertSame(menus.get(THIRD), menus.getOrCreate(destination));
	}

	@Test
	public void removingEmptyMenusReturnsPreviousIndices() {
		MenuItems third = menu(b);
		Menus menus = createMenus(menu(), menu(), third);
		assertTrue(menus.hasEmptyMenu());
		assertFalse(menus.canAdd());
		assertEquals(Arrays.asList(Menus.PRIMARY, THIRD),
				menus.removeEmptyMenus());
		assertSame(third, menus.getSecondary());
		assertFalse(menus.hasEmptyMenu());
	}

	@Test
	public void menusCanBeAddedUpToTheMaximum() {
		Menus menus = createMenus(menu(a));
		while (menus.canAdd()) {
			menus.add();
			menus.get(menus.size() - 1).add(b);
		}
		assertEquals(Menus.MAX_MENUS, menus.size());
	}

	@Test
	public void movingMenuShiftsTheOnesInBetween() {
		MenuItems first = menu(a);
		MenuItems second = menu(b);
		MenuItems third = menu(a, b);
		Menus menus = createMenus(first, second, third);
		assertTrue(menus.canMove(Menus.PRIMARY, THIRD));
		menus.move(Menus.PRIMARY, THIRD);
		assertSame(second, menus.getPrimary());
		assertSame(third, menus.getSecondary());
		assertSame(first, menus.get(THIRD));
		assertTrue(menus.canMove(THIRD, Menus.PRIMARY));
		menus.move(THIRD, Menus.PRIMARY);
		assertSame(first, menus.getPrimary());
		assertSame(second, menus.getSecondary());
		assertSame(third, menus.get(THIRD));
	}

	@Test
	public void emptyMenuCannotBecomePrimary() {
		Menus menus = createMenus(menu(a), menu(), menu(b));
		assertFalse(menus.canMove(Menus.SECONDARY, Menus.PRIMARY));
		assertFalse(menus.canMove(Menus.PRIMARY, Menus.SECONDARY));
		assertTrue(menus.canMove(Menus.SECONDARY, THIRD));
		assertTrue(menus.canMove(THIRD, Menus.PRIMARY));
	}

	@Test
	public void menuCannotBeMovedOutOfBounds() {
		Menus menus = createMenus(menu(a), menu(b));
		assertFalse(menus.canMove(Menus.PRIMARY, Menus.PRIMARY));
		assertFalse(menus.canMove(Menus.PRIMARY, menus.size()));
		assertFalse(menus.canMove(-1, Menus.PRIMARY));
	}

	private static Menus createMenus(MenuItems... items) {
		return new Menus(Arrays.asList(items));
	}

	private static MenuItems menu(Apps.AppIcon... icons) {
		MenuItems items = new MenuItems();
		items.addAll(Arrays.asList(icons));
		return items;
	}

	private static Apps.AppIcon createIcon(String name) {
		return new Apps.AppIcon(new ComponentName(PACKAGE_NAME, name),
				name, (Bitmap) null, null);
	}
}
