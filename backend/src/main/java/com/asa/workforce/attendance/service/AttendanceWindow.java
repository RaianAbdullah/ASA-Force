package com.asa.workforce.attendance.service;

import com.asa.workforce.entity.WeeklySchedule;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZonedDateTime;

/** Checks whether an employee is allowed to check in at the current time. */
@Component
public class AttendanceWindow {
    @Value("${app.attendance.timezone:Asia/Riyadh}")
    private String timezone = "Asia/Riyadh";

    @Value("${app.attendance.early-minutes:10}")
    private int earlyMinutes = 10;

    public ZonedDateTime now() {
        return ZonedDateTime.now(ZoneId.of(timezone));
    }

    public boolean isOpen(WeeklySchedule schedule, ZonedDateTime time) {
        // 1. The employee must have a schedule for this working day.
        if (schedule == null) {
            return false;
        }
        if (!schedule.parsedWorkDays().contains(time.getDayOfWeek())) {
            return false;
        }

        // 2. The date must belong to the seven days covered by the schedule.
        LocalDate date = time.toLocalDate();
        LocalDate firstDay = schedule.getWeekStart();
        LocalDate nextWeek = firstDay.plusDays(7);
        if (date.isBefore(firstDay) || !date.isBefore(nextWeek)) {
            return false;
        }

        // 3. Check-in opens before the shift and closes at the shift end.
        ZonedDateTime shiftStart = date.atTime(schedule.getShiftStart()).atZone(time.getZone());
        ZonedDateTime shiftEnd = date.atTime(schedule.getShiftEnd()).atZone(time.getZone());
        ZonedDateTime checkInOpens = shiftStart.minusMinutes(earlyMinutes);
        if (time.isBefore(checkInOpens)) {
            return false;
        }
        if (time.isAfter(shiftEnd)) {
            return false;
        }
        return true;
    }
}
