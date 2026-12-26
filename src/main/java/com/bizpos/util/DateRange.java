package com.bizpos.util;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.time.temporal.TemporalAdjusters;
import java.util.Locale;

/**
 * Resolves a report period into an inclusive {from, to} date range.
 *   weekly  - Monday to Sunday of the week that holds `date`
 *   monthly - calendar month of `date`
 *   yearly  - calendar year of `date`
 *   custom  - explicit from / to dates
 */
public final class DateRange {

    private static final DateTimeFormatter YMD = DateTimeFormatter.ISO_LOCAL_DATE;

    public record Range(String period, String from, String to, String label) {
    }

    private DateRange() {
    }

    public static String todayIn(ZoneId zone) {
        return LocalDate.now(zone).format(YMD);
    }

    public static LocalDate parseDate(String text, String fieldName) {
        if (text == null || text.isBlank()) {
            throw new ApiException(422, fieldName + " must be in YYYY-MM-DD form.", "INVALID_DATE");
        }
        try {
            return LocalDate.parse(text.trim(), YMD);
        } catch (DateTimeParseException ex) {
            throw new ApiException(422, fieldName + " must be a real date in YYYY-MM-DD form.", "INVALID_DATE");
        }
    }

    /** Parse a comma separated list of YYYY-MM months. Returns them sorted and unique. */
    public static java.util.List<String> parseMonths(String csv) {
        if (csv == null || csv.isBlank()) {
            throw new ApiException(422, "Choose at least one month.", "INVALID_MONTHS");
        }
        java.util.List<String> out = new java.util.ArrayList<>();
        for (String token : csv.split(",")) {
            String text = token.trim();
            if (text.isEmpty()) continue;
            try {
                String norm = java.time.YearMonth.parse(text).toString();
                if (!out.contains(norm)) out.add(norm);
            } catch (DateTimeParseException ex) {
                throw new ApiException(422, "Each month must be in YYYY-MM form.", "INVALID_MONTHS");
            }
        }
        if (out.isEmpty()) {
            throw new ApiException(422, "Choose at least one month.", "INVALID_MONTHS");
        }
        if (out.size() > 36) {
            throw new ApiException(422, "Choose at most 36 months.", "INVALID_MONTHS");
        }
        java.util.Collections.sort(out);
        return out;
    }

    /** English label for a YYYY-MM month, for example "January 2026". */
    public static String monthLabel(String month) {
        java.time.YearMonth ym = java.time.YearMonth.parse(month);
        return ym.getMonth().getDisplayName(java.time.format.TextStyle.FULL, Locale.ENGLISH) + " " + ym.getYear();
    }

    public static Range resolve(String periodInput, String dateInput, String fromInput, String toInput, ZoneId zone) {
        String period = periodInput == null || periodInput.isBlank() ? "monthly" : periodInput.trim().toLowerCase(Locale.ROOT);
        LocalDate base = dateInput == null || dateInput.isBlank() ? LocalDate.now(zone) : parseDate(dateInput, "Date");

        switch (period) {
            case "weekly": {
                LocalDate start = base.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
                LocalDate end = start.plusDays(6);
                return new Range("weekly", start.format(YMD), end.format(YMD),
                        "Week " + start.format(YMD) + " to " + end.format(YMD) + " (Mon-Sun)");
            }
            case "monthly": {
                LocalDate start = base.withDayOfMonth(1);
                LocalDate end = base.withDayOfMonth(base.lengthOfMonth());
                String monthName = base.getMonth().getDisplayName(java.time.format.TextStyle.FULL, Locale.ENGLISH)
                        + " " + base.getYear();
                return new Range("monthly", start.format(YMD), end.format(YMD), monthName);
            }
            case "yearly": {
                return new Range("yearly", base.getYear() + "-01-01", base.getYear() + "-12-31", "Year " + base.getYear());
            }
            case "custom": {
                if (fromInput == null || fromInput.isBlank() || toInput == null || toInput.isBlank()) {
                    throw new ApiException(422, "A custom range needs both a \"from\" and a \"to\" date.", "INVALID_RANGE");
                }
                LocalDate from = parseDate(fromInput, "From date");
                LocalDate to = parseDate(toInput, "To date");
                if (from.isAfter(to)) {
                    throw new ApiException(422, "The \"from\" date must be on or before the \"to\" date.", "INVALID_RANGE");
                }
                return new Range("custom", from.format(YMD), to.format(YMD), from.format(YMD) + " to " + to.format(YMD));
            }
            default:
                throw new ApiException(422, "Period must be weekly, monthly, yearly, or custom.", "INVALID_PERIOD");
        }
    }
}
