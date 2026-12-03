package org.jetbrains.amper.ktor

import kotlinx.html.*
import java.time.LocalDate

fun HTML.lecturerTimetablePage(staff: String, events: List<Event>, today: LocalDate, weekStart: LocalDate) {
    page("Staff Timetable", activePath="/stafftimetable") {
        h1(classes="text-2xl font-bold text-center mt-8") {
            +"$staff's Timetable"
        }
        timetableCard(events, today, weekStart, basePath="/stafftimetable")
    }
}