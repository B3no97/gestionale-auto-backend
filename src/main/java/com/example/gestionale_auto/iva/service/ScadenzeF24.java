package com.example.gestionale_auto.iva.service;

import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.MonthDay;
import java.util.Set;

/** Calendar adjustment for statutory F24 deadlines falling on weekends or Italian national holidays. */
public final class ScadenzeF24 {
    private static final Set<MonthDay> FESTIVITA_FISSE = Set.of(
        MonthDay.of(1, 1), MonthDay.of(1, 6), MonthDay.of(4, 25), MonthDay.of(5, 1),
        MonthDay.of(6, 2), MonthDay.of(8, 15), MonthDay.of(11, 1), MonthDay.of(12, 8),
        MonthDay.of(12, 25), MonthDay.of(12, 26)
    );

    private ScadenzeF24() {}

    public static LocalDate prossimoGiornoLavorativo(LocalDate data) {
        LocalDate result = data;
        while (result.getDayOfWeek() == DayOfWeek.SATURDAY
                || result.getDayOfWeek() == DayOfWeek.SUNDAY
                || FESTIVITA_FISSE.contains(MonthDay.from(result))
                || lunediPasqua(result.getYear()).equals(result)) {
            result = result.plusDays(1);
        }
        return result;
    }

    private static LocalDate lunediPasqua(int year) {
        int a = year % 19;
        int b = year / 100;
        int c = year % 100;
        int d = b / 4;
        int e = b % 4;
        int f = (b + 8) / 25;
        int g = (b - f + 1) / 3;
        int h = (19 * a + b - d - g + 15) % 30;
        int i = c / 4;
        int k = c % 4;
        int l = (32 + 2 * e + 2 * i - h - k) % 7;
        int m = (a + 11 * h + 22 * l) / 451;
        int month = (h + l - 7 * m + 114) / 31;
        int day = ((h + l - 7 * m + 114) % 31) + 1;
        return LocalDate.of(year, month, day).plusDays(1);
    }
}
