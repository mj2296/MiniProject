package org.jetbrains.amper.ktor

import kotlinx.html.*
import java.time.LocalDate

fun HTML.lecturerTimetablePage(staff: String, events: List<Event>, today: LocalDate, weekStart: LocalDate, user:User?) {
    page("Staff Timetable", activePath="/stafftimetable", user = user) {
        h1(classes="text-2xl font-bold text-center mt-8") {
            +"$staff's Timetable"
        }
        timetableCard(events, today, weekStart, basePath="/stafftimetable")

         div(classes = "max-w-6xl mx-auto mt-8 mb-8 p-6 rounded-2xl shadow bg-white") {
            id = "my-sessions"
            h2(classes = "text-lg font-semibold mb-4") { +"My sessions this week" }
            if (events.isEmpty()) {
                p(classes = "text-gray-600") { +"No sessions this week" }
            }
            for (event in events.sortedWith(compareBy<Event>({ it.date }, { it.start_time }))) {
                div(classes = "flex items-center justify-between gap-4 py-2 border-t") {
                    span(classes = "text-sm") {
                        +"${event.module_code} ${event.type} – ${event.date} ${event.start_time}–${event.finish_time} – ${event.location}"
                    }
                    div(classes = "flex gap-2 shrink-0") {
                        a(href = "/sessions/${event.id}/room", classes = "px-3 py-1 rounded-lg bg-blue-600 text-white text-sm") { +"Change room" }
                        a(href = "/sessions/${event.id}/time", classes = "px-3 py-1 rounded-lg bg-indigo-600 text-white text-sm") { +"Change time" }
                    }
                }
            }
        }
    }
}