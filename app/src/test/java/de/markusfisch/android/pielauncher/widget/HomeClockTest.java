package de.markusfisch.android.pielauncher.widget;

import org.junit.Test;

import java.util.Calendar;
import java.util.GregorianCalendar;
import java.util.Locale;
import java.util.TimeZone;

import static org.junit.Assert.assertEquals;

public class HomeClockTest {
	@Test
	public void formatsPtBrDateWithoutPreposition() {
		TimeZone tz = TimeZone.getTimeZone("America/Sao_Paulo");
		Calendar cal = new GregorianCalendar(tz);
		cal.set(2026, Calendar.DECEMBER, 29, 5, 18, 0);
		Locale ptBr = new Locale("pt", "BR");
		String formatted = HomeClockView.formatDate(cal.getTime(), ptBr, tz);
		assertEquals("ter., 29 dez.", formatted);
	}

	@Test
	public void formatsEnglishDate() {
		TimeZone tz = TimeZone.getTimeZone("UTC");
		Calendar cal = new GregorianCalendar(tz);
		cal.set(2026, Calendar.DECEMBER, 29, 10, 0, 0);
		String formatted = HomeClockView.formatDate(cal.getTime(), Locale.US, tz);
		assertEquals("Tue, Dec 29", formatted);
	}

	@Test
	public void stripsPrepositionFromRawPtBrDate() {
		Locale ptBr = new Locale("pt", "BR");
		assertEquals("ter., 29 dez.",
				HomeClockView.formatDate("Ter., 29 de dez.", ptBr));
	}
}
