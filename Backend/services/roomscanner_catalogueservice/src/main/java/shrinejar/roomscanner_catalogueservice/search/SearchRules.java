package shrinejar.roomscanner_catalogueservice.search;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.Map;

/** The limits every room search shares (guide, "Request and data"), whether CP asks or a provider does. */
public final class SearchRules {

    public static final int KEYWORD_MAX = 100;
    public static final int MAX_NIGHTS = 30;

    private SearchRules() {}

    /**
     * What is wrong with a stay, by field name; empty when it can be searched.
     *
     * @param today the date in the city searched
     */
    public static Map<String, String> problemsWith(LocalDate checkIn, LocalDate checkOut, LocalDate today) {
        Map<String, String> problems = new LinkedHashMap<>();
        if (checkIn.isBefore(today)) {
            problems.put("checkIn", "Must not be before today in the city's time zone");
        }
        if (!checkOut.isAfter(checkIn)) {
            problems.put("checkOut", "Must be after checkIn");
        } else if (ChronoUnit.DAYS.between(checkIn, checkOut) > MAX_NIGHTS) {
            problems.put("checkOut", "A stay is at most " + MAX_NIGHTS + " nights");
        }
        return problems;
    }
}
