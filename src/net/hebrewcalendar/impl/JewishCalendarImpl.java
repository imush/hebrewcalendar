package net.hebrewcalendar.impl;

import net.hebrewcalendar.data.YearCheshvanKislevType;
import net.hebrewcalendar.data.ParshiotYearType;

import net.hebrewcalendar.CalendarType;
import net.hebrewcalendar.IDate;
import net.hebrewcalendar.JewishCalendar;
import net.hebrewcalendar.JewishMoment;
import net.hebrewcalendar.JewishSpecialDay;
import net.hebrewcalendar.data.Parsha;
import net.hebrewcalendar.JewishCalendar.Season;
import java.util.List;

import net.hebrewcalendar.data.JewishMonth;

/**
 * Implementation of the Hebrew (Jewish) calendar.
 * Singleton access via {@link #INSTANCE}; use through the {@link net.hebrewcalendar.ICalendar#JEWISH} constant.
 */
public class JewishCalendarImpl
    extends AbstractCalendar<JewishCalendar>
    implements JewishCalendar
{
    public static final JewishCalendarImpl INSTANCE = new JewishCalendarImpl();

    private JewishCalendarImpl() {}

    private static final boolean[] LEAP_CYCLE = new boolean[] {
        true, false, false,
        true, false, false,
        true, false,
        true, false, false,
        true, false, false,
        true, false, false,
        true, false };


    /* ---------------------------------------------------------------------
       The molad, in chalakim

       A chelek ("part") is 1/1080 of an hour, so a day holds 25920 of them.
       Counting in chalakim makes the molad one line of integer arithmetic,
       because the calendar defines it as the first molad plus a whole number
       of mean lunar months. That needs no object, no carrying and no loop --
       which matters, because the molad is the hot path, reached twice for
       every date converted.
       ------------------------------------------------------------------- */

    private static final int CHALAKIM_PER_HOUR   = 1080;
    private static final int CHALAKIM_PER_DAY    = 24 * CHALAKIM_PER_HOUR;      // 25920
    /** The mean lunar month the calendar is defined with: 29d 12h 793p. */
    private static final int MEAN_MONTH_CHALAKIM =
        29 * CHALAKIM_PER_DAY + 12 * CHALAKIM_PER_HOUR + 793;                   // 765433
    /** Molad tohu (BaHaRaD): day 2, 5 hours, 204 chalakim. */
    private static final int MOLAD_TOHU_CHALAKIM =
        2 * CHALAKIM_PER_DAY + 5 * CHALAKIM_PER_HOUR + 204;                     // 57444

    /* The three dehiyot, as the time of day from which each starts to apply,
       in chalakim into the day. As thresholds they are one comparison each,
       where testing the hour and then the chalakim takes two. */
    /** Molad zaken: the molad falls at or after midday. */
    private static final int DEHIYAH_ZAKEN      = 18 * CHALAKIM_PER_HOUR;       // 19440
    /** GaTaRaD: in a common year, a Tuesday molad at or after 9h 204p. */
    private static final int DEHIYAH_GATARAD    = 9 * CHALAKIM_PER_HOUR + 204;  //  9924
    /** BeTU'TeKaPoT: after a leap year, a Monday molad at or after 15h 589p. */
    private static final int DEHIYAH_BETUTAKPOT = 15 * CHALAKIM_PER_HOUR + 589; // 16789

    /**
     * Whole months from the first molad to the molad of this year's Tishrei.
     *
     * A 19-year Metonic cycle holds 235 months: twelve in each of its
     * nineteen years plus a thirteenth in each of its seven leap years. So
     * across the {@code year - 1} elapsed years the count is twelve apiece,
     * plus one for every elapsed leap year -- and a cycle's leap years are
     * those where {@code 7*year mod 19} falls below 7, which makes the
     * running count of them exactly {@code (7*yr + 1) / 19}. Closed form, so
     * the loop over the years of the cycle is not needed.
     */
    static long monthsBeforeYear(final int year)
    {
        int yr = year - 1;
        /* Year 1 is the first Hebrew year and its Tishrei is the first molad.
           Earlier years are not dates; counting no elapsed months for them is
           what the previous loop did. */
        if (yr < 0) yr = 0;
        return 12L * yr + (7L * yr + 1) / 19;
    }

    /** The molad of the given month, as chalakim since the start of day 0. */
    long moladChalakim(final int year, final int month)
    {
        final int monthsPastThisYear =
            month > 6 ? month - 7 : month - 1 + (isLeap(year) ? 7 : 6);
        return MOLAD_TOHU_CHALAKIM
             + MEAN_MONTH_CHALAKIM * (monthsBeforeYear(year) + monthsPastThisYear);
    }

    @Override
    public final boolean isLeap(final int year)
    {
        return LEAP_CYCLE[year%19];
    }

    /**
     * @param year year
     * @param month month number (see {@link net.hebrewcalendar.JewishMonth} for Hebrew month numberings).
     * @return length of Jewish month, 29 or 30 days.
     */
    @Override
    public final int monthLength(final int year, final int month)
    {
        JewishMonth m = JewishMonth.forMonth(month, isLeap(year));
        if (m == null) throw new IllegalArgumentException("invalid month " + month);
        switch(m) {
            case NISAN:
            case SIVAN:
            case AV:
            case TISHREI:
            case SHVAT:
            case ADAR_I:
                return 30;

            case TEVET:
            case IYAR:
            case TAMUZ:
            case ELUL:
            case ADAR_II:
                return 29;

            case ADAR:
                return 29;
            case CHESHVAN:
                return getYearType(year) == YearCheshvanKislevType.FULL ? 30 : 29;
            case KISLEV:
                return getYearType(year) == YearCheshvanKislevType.SHORT ? 29 : 30;
            default:
                throw new IllegalStateException("Bad month " + month);
        }
    }

    /**
     * Month length when the year's length in days is already known.
     *
     * Only Cheshvan and Kislev vary, and the year length says which way: a
     * year runs 353/354/355 days, or 383/384/385 when it is a leap year, and
     * those three cases are exactly SHORT / NORMAL / FULL. A caller walking
     * the months of one year works the length out once and passes it here,
     * instead of making {@link #monthLength(int, int)} rediscover it -- which
     * costs two molad computations -- at every Cheshvan and Kislev.
     *
     * {@code yearLength} is only consulted for those two months, so a caller
     * that cannot reach them may pass anything.
     */
    final int monthLength(final int year, final int month, final int yearLength)
    {
        JewishMonth m = JewishMonth.forMonth(month, isLeap(year));
        if (m == null) throw new IllegalArgumentException("invalid month " + month);
        switch(m) {
            case CHESHVAN:
                return (yearLength == 355 || yearLength == 385) ? 30 : 29;
            case KISLEV:
                return (yearLength == 353 || yearLength == 383) ? 29 : 30;
            default:
                return monthLength(year, month);
        }
    }

    /**
     * Returns the molad (conjunction) time for the given year and month.
     * @param year year
     * @param month month
     * @return the {@link JewishTime.Moment} in absolute days, hours and parts from the epoch.
     */
    JewishTime.Moment molad(final int year, final int month)
    {
        final long c = moladChalakim(year, month);
        return new JewishTime.Moment(c / CHALAKIM_PER_DAY,
                                     (int)(c % CHALAKIM_PER_DAY) / CHALAKIM_PER_HOUR,
                                     (int)(c % CHALAKIM_PER_HOUR));
    }

    long absDayRoshHashana(final int year)
    {
        final long molad = moladChalakim(year, 7);

        long candidate = molad / CHALAKIM_PER_DAY;
        /* how far into that day the molad falls */
        final int timeOfDay = (int)(molad % CHALAKIM_PER_DAY);

        // dehiyot
        int dw = (int)((candidate - 1)%7)+1;
        /* Each dehiyah postpones by the same single day, so any one suffices.
           The weekday and time are tested before isLeap on purpose: those are
           comparisons on values already in hand, while isLeap costs a
           remainder and an array read, so short-circuiting reaches it only on
           the Mondays and Tuesdays that could qualify. That ordering also
           keeps isLeap(year - 1) away from year 0, where it would index the
           leap cycle at -1. */
        if ( /* molad zoken */
            timeOfDay >= DEHIYAH_ZAKEN ||
            /* gatra"d b'shanah pdhutah b'rosh */
            (dw == 3 && timeOfDay >= DEHIYAH_GATARAD && !isLeap(year)) ||
            /*Dehiyyah BeTU'TeKaPoT*/
            (dw == 2 && timeOfDay >= DEHIYAH_BETUTAKPOT && year > 0 && isLeap(year-1))
         ) {
            // increment day of week
            dw = (dw == 7 ? 1 : dw+1);
            candidate++;
        }

        /* lo ad"u */
        if (dw == 1 || dw == 4 || dw == 6) {
            candidate++;
        }

        return candidate;
    }

    @Override
    public final CalendarType getType()
    {
        return CalendarType.HEBREW;
    }

    @Override
    public final int monthsInYear(int year)
    {
        return isLeap(year) ? 13 : 12;
    }

    @Override
    final long absDay(final IDate<JewishCalendar> date)
    {
        // search for abs day last RoshHashana
        final int year = date.getYear();
        final int month = date.getMonth();
        long toReturn = absDayRoshHashana(year)-1;
        int m = 7;
        /* The walk starts at Tishrei, so it only reaches a month whose length
           depends on the year once it gets as far as Cheshvan. Tishrei and
           Cheshvan themselves therefore pay nothing for the year length. */
        final int yearLen = (month == 7 || month == 8) ? 0 : yearLength(year);
        while (m != month) {
            toReturn += monthLength(date.getYear(), m, yearLen);
            final int[] nextYM = nextYearMonth(year, m);
            m = nextYM[1];
            if (nextYM[0] != year)
                throw new IllegalStateException(
                    "ran through whole year without finding month " + month);
        }
        toReturn += date.getDay();
        return toReturn;
    }

    @Override
    final int[] nextYearMonth(int year, int month)
    {
        if (month == 6)
            return new int[] {year+1, 7};
        if (month < monthsInYear(year))
            return new int[] {year, month+1};
        else
            return new int[] {year, 1};

    }

    @Override
    final int[] prevYearMonth(int year, int month)
    {
        if (month == 7)
            return new int[] {year-1, 6};
        if (month > 1)
            return new int[] {year, month -1};
        return new int[] {year, monthsInYear(year)};
    }

    final long getStart()
    {
        return 0;
    }

    /**
     * Day of the year on which each month ends, for each shape of year.
     *
     * Rows are the six possible year lengths -- 353/354/355 for a common year
     * and 383/384/385 for a leap one -- indexed by
     * {@code (leap ? 3 : 0) + (yearLength - (leap ? 383 : 353))}, which works
     * because the excess over the shortest year is exactly how many of
     * Cheshvan and Kislev are long. Columns are the month ordinal counted
     * from Tishrei, so {@code [p-1]} is the last day of the p'th month. A
     * common year has only twelve months, so its thirteenth column repeats
     * the twelfth and is never chosen, the day of the year never exceeding
     * the twelfth.
     */
    private static final short[][] MONTH_END = {
        /* 353 */ { 30, 59, 88, 117, 147, 176, 206, 235, 265, 294, 324, 353, 353 },
        /* 354 */ { 30, 59, 89, 118, 148, 177, 207, 236, 266, 295, 325, 354, 354 },
        /* 355 */ { 30, 60, 90, 119, 149, 178, 208, 237, 267, 296, 326, 355, 355 },
        /* 383 */ { 30, 59, 88, 117, 147, 177, 206, 236, 265, 295, 324, 354, 383 },
        /* 384 */ { 30, 59, 89, 118, 148, 178, 207, 237, 266, 296, 325, 355, 384 },
        /* 385 */ { 30, 60, 90, 119, 149, 179, 208, 238, 267, 297, 326, 356, 385 }
    };

    @Override
    @SuppressWarnings("unchecked")
    final DateImpl<JewishCalendar> fromAbs(final long absDayFromBeginning)
    {
        /* Estimate the year from the mean year, then settle it.
         *
         * A mean lunar month is 765433 chalakim and a day is 25920, so a mean
         * year of 235/19 months is 235*765433/19 chalakim. Inverting that
         * turns elapsed days into elapsed years:
         *
         *     days * 25920 * 19 / (235 * 765433) = days * 492480 / 179876755
         *
         * Rosh Hashana tracks the mean molad to within the two days the
         * dehiyot can add, so the estimate is at most a year out. Both
         * corrections below are bounded loops, so the answer is right however
         * the estimate lands; it only decides how often they run, which in
         * practice is not at all.
         *
         * This used to skip to the start of the estimated 19-year cycle and
         * then call addDays with the remainder -- as much as 6939 days,
         * walked one month at a time, every step asking for a month length
         * that cost two molad computations at Cheshvan and Kislev.
         */
        int year = (int)(((absDayFromBeginning - 2) * 492480L) / 179876755L) + 1;
        if (year < 1) year = 1;

        /* Keep both of the year's boundaries: the start gives the day of the
           year, and the next year's start gives the year's length, so neither
           has to be worked out again below. */
        long rosh = absDayRoshHashana(year);
        while (year > 1 && rosh > absDayFromBeginning) {
            year--;
            rosh = absDayRoshHashana(year);
        }
        long roshNext = absDayRoshHashana(year + 1);
        while (roshNext <= absDayFromBeginning) {
            year++;
            rosh = roshNext;
            roshNext = absDayRoshHashana(year + 1);
        }

        final int yearLen = (int)(roshNext - rosh);
        int dayOfYear = (int)(absDayFromBeginning - rosh + 1);

        /* Resolve the day of the year straight out of MONTH_END.
         *
         * A month averages 29.5 days, so scaling by 2/59 estimates the
         * ordinal to within one either way; the two corrections then settle
         * it and normally do not run. They terminate because each row
         * increases and ends at yearLen, which is as large as dayOfYear gets.
         *
         * Only the six real year lengths have a row. Any other value means a
         * day outside the calendar, which the old walk made no promise about
         * either; clamping keeps the lookup in bounds and still leaves
         * dayOfYear at or below zero, so DateImpl rejects the date as before.
         */
        final boolean leap = isLeap(year);
        int excess = yearLen - (leap ? 383 : 353);
        if (excess < 0) excess = 0;
        else if (excess > 2) excess = 2;
        final short[] end = MONTH_END[(leap ? 3 : 0) + excess];

        int p = (2 * dayOfYear + 57) / 59;
        if (p < 1) p = 1;
        while (p > 1 && end[p - 2] >= dayOfYear) p--;
        while (p < 13 && end[p - 1] < dayOfYear) p++;
        if (p > 1) dayOfYear -= end[p - 2];

        /* Ordinal back to this library's month numbering, which starts at
           Nisan: the first six ordinals are Tishrei..Adar (or Adar I), a leap
           year's seventh is Adar II, and the rest run Nisan..Elul. */
        final int month = p <= 6 ? p + 6
                        : (leap && p == 7) ? 13
                        : p - 6 - (leap ? 1 : 0);

        return new DateImpl<>((JewishCalendar) this, year, month, dayOfYear);
    }

    /** Days in a Hebrew year: the gap between two consecutive new years. */
    final int yearLength(final int year)
    {
        return (int)(absDayRoshHashana(year + 1) - absDayRoshHashana(year));
    }

    YearCheshvanKislevType getYearType(final int year)
    {
        /* absDay of 1 Tishrei is absDayRoshHashana, so ask for it directly
           rather than building two dates and dispatching through absDay. */
        final int yearLength = yearLength(year);

        final int excessLength = isLeap(year) ? yearLength - 383 : yearLength - 353;

        switch(excessLength) {
            case 0: return YearCheshvanKislevType.SHORT;
            case 1: return YearCheshvanKislevType.NORMAL;
            case 2: return YearCheshvanKislevType.FULL;
            default:
                throw new IllegalStateException("Invalid year length " + yearLength + " for year=" + year);
        }
    }

    @Override
    public final int getSefira(final IDate<JewishCalendar> date)
    {
        final int m0 = date.getMonth();
        if (m0 > 3 || (m0 == 3 && date.getDay() > 5) || (m0 == 1 && date.getDay() < 16))
            return 0;
        final IDate<JewishCalendar> pesach;
        try {
            pesach = JewishSpecialDay.FIRST_DAY_PESACH.getPrevOccurrence(date, true);
        } catch(NoSuchHolidayException nshe) {
            throw new IllegalArgumentException("Cannot find pesach preceding " + date);
        }
        return (int)(absDay(date) - absDay(pesach));
    }

    @Override
    public final DateImpl<JewishCalendar> firstDayOfYear(final int year)
    {
        return fromYMD(year, 7 ,1);
    }

    @Override
    public final JewishMoment moladOfMonth(final int year, final int month)
    {
        return molad(year, month);
    }

    @Override
    public final IDate<JewishCalendar> fromMoment(final JewishMoment moment)
    {
        return fromAbs(moment.getDay());
    }

    @Override
    public final JewishMoment getTekufatRavAda(final int hebrewYear, final Season season)
    {
        return TekufaCalc.getTekufaTime(TekufaCalc.RAV_ADA, hebrewYear, season.getIndex());
    }

    @Override
    public final JewishMoment getTekufatShmuel(final int hebrewYear, final Season season)
    {
        return TekufaCalc.getTekufaTime(TekufaCalc.SHMUEL, hebrewYear, season.getIndex());
    }

    @Override
    public final List<Parsha> getParsha(final IDate<JewishCalendar> date, final boolean inIsrael)
    {
        return Parshiot.getParsha(date, inIsrael);
    }

    @Override
    public final IDate<JewishCalendar> anniversaryFor(final IDate<JewishCalendar> originalDate, final int year)
    {
        int month = originalDate.getMonth();
        final int day   = originalDate.getDay();
        final boolean origIsLeap   = isLeap(originalDate.getYear());
        final boolean targetIsLeap = isLeap(year);

        if (month == 12 && !origIsLeap && targetIsLeap)
            month = 13;  // non-leap Adar → Adar II in leap year
        else if (month == 13 && !targetIsLeap)
            month = 12;  // Adar II → Adar in non-leap year

        try {
            return fromYMD(year, month, day);
        } catch (IllegalStateException e) {
            // Cheshvan 30 or Kislev 30 not present in this year → Rosh Chodesh of next month
            final int[] next = nextYearMonth(year, month);
            return fromYMD(next[0], next[1], 1);
        }
    }

    @Override
    public final IDate<JewishCalendar> yahrzeitFor(final IDate<JewishCalendar> deathDate, final int year)
    {
        int month = deathDate.getMonth();
        final int day   = deathDate.getDay();

        if (month == 13 && !isLeap(year))
            month = 12;  // Adar II → Adar in non-leap year

        // For 30 Cheshvan or 30 Kislev the behaviour depends on whether that day existed
        // in the year immediately following death (first yahrzeit year):
        // - It existed: observe on the 30th when the target year has it; otherwise 1st of next month
        //   (falls through to the standard try/catch below — same as anniversaryFor).
        // - It did not: always the last day of that month in the target year (29 or 30).
        if (day == 30 && (month == JewishMonth.CHESHVAN.ordinal() + 1
                       || month == JewishMonth.KISLEV.ordinal() + 1)) {
            final int firstYear = deathDate.getYear() + 1;
            if (monthLength(firstYear, month) != 30) {
                return fromYMD(year, month, monthLength(year, month));
            }
            // first year had the 30th: fall through to standard try/catch
        }

        try {
            return fromYMD(year, month, day);
        } catch (IllegalStateException e) {
            final int[] next = nextYearMonth(year, month);
            return fromYMD(next[0], next[1], 1);
        }
    }
}
