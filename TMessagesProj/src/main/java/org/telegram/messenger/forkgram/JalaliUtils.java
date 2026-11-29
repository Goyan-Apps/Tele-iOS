package org.telegram.messenger.forkgram;

import java.util.Calendar;

// Tele iOS: Jalali (Solar Hijri) calendar support – when the option is enabled
// in Tele iOS settings, Gregorian date parts are converted to the Jalali calendar
public class JalaliUtils {

    public static final String[] MONTHS = {
            "فروردین", "اردیبهشت", "خرداد", "تیر", "مرداد", "شهریور",
            "مهر", "آبان", "آذر", "دی", "بهمن", "اسفند"
    };

    private static final int[] GREGORIAN_DAY_OF_YEAR = {0, 31, 59, 90, 120, 151, 181, 212, 243, 273, 304, 334};

    public static boolean isEnabled() {
        return org.telegram.messenger.MessagesController.getGlobalMainSettings().getBoolean("forkJalaliCalendar", false);
    }

    // standard Gregorian -> Jalali conversion (all divisions are integer divisions)
    public static int[] toJalali(int gy, int gm, int gd) {
        int gy2 = gm > 2 ? gy + 1 : gy;
        int days = 355666 + 365 * gy + (gy2 + 3) / 4 - (gy2 + 99) / 100 + (gy2 + 399) / 400 + gd + GREGORIAN_DAY_OF_YEAR[gm - 1];
        int jy = -1595 + 33 * (days / 12053);
        days %= 12053;
        jy += 4 * (days / 1461);
        days %= 1461;
        if (days > 365) {
            jy += (days - 1) / 365;
            days = (days - 1) % 365;
        }
        int jm, jd;
        if (days < 186) {
            jm = 1 + days / 31;
            jd = 1 + days % 31;
        } else {
            jm = 7 + (days - 186) / 30;
            jd = 1 + (days - 186) % 30;
        }
        return new int[]{jy, jm, jd};
    }

    public static int[] fromMillis(long millis) {
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(millis);
        return toJalali(calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH) + 1, calendar.get(Calendar.DAY_OF_MONTH));
    }

    public static int currentJalaliYear() {
        return fromMillis(System.currentTimeMillis())[0];
    }

    // "1 آذر"
    public static String formatDayMonthMillis(long millis) {
        int[] j = fromMillis(millis);
        return j[2] + " " + MONTHS[j[1] - 1];
    }

    // "1 آذر 1404"
    public static String formatFullMillis(long millis) {
        int[] j = fromMillis(millis);
        return j[2] + " " + MONTHS[j[1] - 1] + " " + j[0];
    }

    // chat date headers – mirrors LocaleController.formatDateChat's year policy
    public static String formatChatDate(long dateSeconds, boolean preferShort) {
        long millis = dateSeconds * 1000L;
        int[] j = fromMillis(millis);
        boolean shortForm = preferShort
                ? j[0] == currentJalaliYear()
                : Math.abs(System.currentTimeMillis() - millis) < 31536000000L;
        return shortForm ? formatDayMonthMillis(millis) : formatFullMillis(millis);
    }
}
