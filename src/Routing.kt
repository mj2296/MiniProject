package org.jetbrains.amper.ktor

import io.ktor.server.application.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.server.html.*
import java.time.Clock
import java.time.LocalDate
import java.time.DayOfWeek
import java.time.temporal.TemporalAdjusters

fun Application.configureRouting(store: TimetableStore, clock: Clock) {
    routing {
        get("/") {
            call.respondText("Timetable app is running")
        }
        
        get("/studenttimetable") {
            val today = LocalDate.now(clock)
            val thisMonday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            val weekStart = call.request.queryParameters["week"]
                ?.let {runCatching {LocalDate.parse(it)}.getOrNull()}
                ?.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                ?: thisMonday
            val weekEvents = store.all().filter {it.date in weekStart..weekStart.plusDays(6)}
            
            call.respondHtml {timetablePage(weekEvents, today, weekStart)}
        }
        
        get("/stafftimetable") {
            val staff = "Anna McFarlane"
            val today = LocalDate.now(clock)
            val weekStart = resolveWeekStart(call.request.queryParameters["week"], today)
            val staffEvents = store.forStaff(staff).filter {it.date in weekStart..weekStart.plusDays(6)}
            
            call.respondHtml {lecturerTimetablePage(staff, staffEvents, today, weekStart)}
        }
    }
}

private fun resolveWeekStart(param: String?, today: LocalDate): LocalDate {
    return param?.let {runCatching {LocalDate.parse(it)}.getOrNull()}
    ?.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    ?: today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) 
}
