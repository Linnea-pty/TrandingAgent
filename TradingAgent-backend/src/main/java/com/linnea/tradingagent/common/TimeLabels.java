package com.linnea.tradingagent.common;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

public final class TimeLabels {

    private static final DateTimeFormatter HHMM = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter MD_HM = DateTimeFormatter.ofPattern("MM-dd HH:mm");

    private TimeLabels() {
    }

    public static String hhmm(LocalDateTime time) {
        return HHMM.format(time == null ? LocalDateTime.now() : time);
    }

    public static String hhmm() {
        return hhmm(LocalDateTime.now());
    }

    public static String mdhm(LocalDateTime time) {
        return MD_HM.format(time == null ? LocalDateTime.now() : time);
    }

    public static String date(LocalDateTime time) {
        return time == null ? "" : time.toLocalDate().toString();
    }
}
