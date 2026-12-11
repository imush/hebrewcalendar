package net.hebrewcalendar;
import net.hebrewcalendar.data.Parsha;

import java.util.ArrayList;
import java.util.List;

/**
 * Extension of {@link ICalendar} with Hebrew-calendar-specific operations
 * such as sefira counting, tekufa (solar season) calculations, and Torah reading schedule.
 */
public interface JewishCalendar
    extends ICalendar<JewishCalendar>
{
    /**
     * The four Jewish solar seasons (tekufot), in calendar order starting from spring.
     */
    enum Season {
        /** Tekufat Nisan — vernal equinox (spring). */
        NISAN(0),
        /** Tekufat Tammuz — summer solstice. */
        TAMMUZ(1),
        /** Tekufat Tishrei — autumnal equinox (fall). */
        TISHREI(2),
        /** Tekufat Tevet — winter solstice. */
        TEVET(3);

        private final int index;
        Season(int index) { this.index = index; }

        /** Returns the 0-based ordinal used in tekufa offset arithmetic. */
        public int getIndex() { return index; }
    }

    /**
     * Get sefira count for the day; return 0 where not applicable
     * @param date day to test
     * @return sefira count (1-49), or 0 if it is not between Pesach and Shavuot
     */
    int getSefira(IDate<JewishCalendar> date);

    /**
     * Returns the molad (lunar conjunction) time for the given Hebrew year and month.
     *
     * <p>The returned {@link JewishMoment} uses Jewish calendar time units:
     * day count from the epoch, hours (0–23 from 6 pm), chalakim (0–1079), regaim (0–75).
     * Convert to civil time by adding 18 hours (6 pm offset) to the hour component.
     *
     * @param year  Hebrew year
     * @param month Hebrew month number (see {@link net.hebrewcalendar.data.JewishMonth JewishMonth})
     * @return the molad time as an {@link JewishMoment}
     */
    JewishMoment moladOfMonth(int year, int month);

    /**
     * Returns the Hebrew date whose day component equals that of the given moment.
     *
     * @param moment a {@link JewishMoment} such as a molad or tekufa time
     * @return the corresponding Hebrew {@link IDate}
     */
    IDate<JewishCalendar> fromMoment(JewishMoment moment);

    /**
     * Returns the time of the requested tekufa according to Rav Ada bar Ahavah.
     *
     * <p>Rav Ada's solar year equals 235/19 lunar months. The epoch (first Tekufat Nisan,
     * year 1) is derived by subtracting 9h 642p from the first Molad Nisan.
     *
     * @param hebrewYear Hebrew year number
     * @param season     one of the four {@link Season} values
     * @return the {@link JewishMoment} of that tekufa
     */
    JewishMoment getTekufatRavAda(int hebrewYear, Season season);

    /**
     * Returns the time of the requested tekufa according to Shmuel.
     *
     * <p>Shmuel's solar year is exactly 365 days and 6 hours (the Julian year).
     * One season = 91d 7h 540p. Governs the 28-year Birkat HaChama cycle
     * and the start of Tal u'Matar in the diaspora.
     *
     * @param hebrewYear Hebrew year number
     * @param season     one of the four {@link Season} values
     * @return the {@link JewishMoment} of that tekufa
     */
    JewishMoment getTekufatShmuel(int hebrewYear, Season season);

    /**
     * Returns {@code true} if the given Hebrew year is a Birkat HaChama year.
     *
     * <p>Birkat HaChama is recited once every 28 years, when Tekufat Nisan according
     * to Shmuel falls on Wednesday at the same hour as at Creation. Years satisfying
     * {@code hebrewYear % 28 == 1} are Birkat HaChama years.
     * The most recent occurrence was year 5769 (April 8, 2009).
     *
     * @param hebrewYear Hebrew year number
     * @return {@code true} if Birkat HaChama is recited this year
     */
    default boolean isBirkatHaChamaYear(int hebrewYear) {
        return hebrewYear % 28 == 1;
    }

    /**
     * Returns the weekly Torah reading (parsha) for the given Shabbat date.
     *
     * @param date     a Hebrew date that falls on a Saturday
     * @param inIsrael true for Eretz Israel schedule, false for Diaspora
     * @return list of 1 {@link Parsha} (regular week) or 2 (double portion);
     *         empty list on a Shabbat that falls on Yom Tov or Chol Hamoed
     */
    List<Parsha> getParsha(IDate<JewishCalendar> date, boolean inIsrael);

    /**
     * Returns the special maftir Torah readings for the given Shabbat date.
     *
     * <p>Returns an empty list if the date is not Shabbat. Otherwise, returns the
     * names of any applicable special readings: Rosh Chodesh, Chanukah, Yom Tov,
     * Chol Hamoed, or one of the four Arba Parshiyot (Shekalim, Zachor, Para, Hachodesh).
     * Note that there is only one case where there is more than one special maftir:
     * Shabbat Rosh Chodesh Tevet on Chanukkah. This does not happen every year.
     *
     * @param date     Hebrew date to check
     * @param inIsrael true for Eretz Israel schedule, false for Diaspora
     * @return list of special maftir names; empty if not Shabbat or no special reading
     */
    default List<String> specialMaftir(final IDate<JewishCalendar> date, final boolean inIsrael) {
        if (date.getDayOfWeek() != 7) return List.of();
        final List<String> result = new ArrayList<>();
        boolean chanukahAdded = false;
        for (JewishSpecialDay sd : JewishSpecialDay.values()) {
            if (!sd.applies(inIsrael) || !sd.matches(date)) continue;
            if (sd == JewishSpecialDay.ROSH_CHODESH) {
                result.add(sd.getName());
            } else if (sd.isChanukah()) {
                if (!chanukahAdded) { result.add("Chanukah"); chanukahAdded = true; }
            } else if (sd.isYomTov()) {
                result.add(sd.getName());
            } else if (sd.isCholHamoed()) {
                result.add(sd.getName());
            } else if (sd.isArbaParshiyot()) {
                result.add(sd.getName());
            }
        }
        return result;
    }

    /**
     * Returns the Hebrew anniversary of {@code originalDate} in {@code targetYear},
     * applying birthday fallback rules:
     * <ul>
     *   <li>Adar (month 12) from a non-leap year → Adar II (month 13) in a leap target year</li>
     *   <li>Adar II (month 13) → Adar (month 12) in a non-leap target year</li>
     *   <li>Cheshvan 30 or Kislev 30 or Adar I 30, if that day does not exist in the target year →
     *       1st of the following month</li>
     * </ul>
     *
     * @param originalDate the original date (e.g., a birth date; must be a Hebrew calendar date)
     * @param targetYear   the Hebrew target year
     * @return the anniversary date in the target year
     */
    IDate<JewishCalendar> anniversaryFor(IDate<JewishCalendar> originalDate, int targetYear);

    /**
     * Returns the Hebrew yahrzeit of {@code deathDate} in {@code targetYear},
     * applying yahrzeit fallback rules:
     * <ul>
     *   <li>Adar II (month 13) → Adar (month 12) in a non-leap target year</li>
     *   <li>Adar (month 12) from any year → remains Adar I (month 12) in a leap target year
     *       (unlike anniversaryFor, which maps it to Adar II)</li>
     *   <li>30 Cheshvan or 30 Kislev: behaviour is determined by whether that day existed in
     *       {@code deathDate.getYear() + 1} (the first yahrzeit year):
     *       <ul>
     *         <li>If it existed: observe on the 30th when the target year has it; otherwise
     *             1st of the following month (1 Kislev for 30 Cheshvan; 1 Tevet for 30 Kislev).
     *             Identical to the standard overflow used by anniversaryFor.</li>
     *         <li>If it did not: always the last day of that month in the target year —
     *             30 if the month is full in that year, 29 otherwise (never overflows to the
     *             1st of the following month, unlike anniversaryFor).</li>
     *       </ul></li>
     *   <li>Any other date that does not exist in the target year → 1st of the following month</li>
     * </ul>
     *
     * @param deathDate  the original death date (must be a Hebrew calendar date)
     * @param targetYear the Hebrew target year
     * @return the yahrzeit date in the target year
     */
    IDate<JewishCalendar> yahrzeitFor(IDate<JewishCalendar> deathDate, int targetYear);
}
