package org.jetbrains.amper.ktor

import io.ktor.http.*
import io.ktor.server.application.*
import io.ktor.server.request.*
import io.ktor.server.sessions.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import io.ktor.server.html.*
import kotlinx.html.*
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.DayOfWeek
import java.time.temporal.TemporalAdjusters
import java.time.format.DateTimeFormatter



fun Application.configureRouting(store: TimetableStore, clock: Clock, users: UserStore) {
    configureSessions()

    routing {
        get("/") {
             val user = call.currentUser(users)
            if (user == null) {
                call.respondRedirect("/login")
                return@get
            }
            val now = LocalDateTime.now(clock)
            val event = if (user.role == "staff") store.nextSessionForStaff(user.name, now) else store.nextSession(user.modules, now)
            val today = now.toLocalDate()

            call.respondHtml {
                page("Next Session", activePath = "/", user = user) {
                    h1("text-2xl font-bold text-center mt-8") { +"Your Next Session" }
                    if (event == null) {
                        div("max-w-md mx-auto mt-8 p-6 rounded-2xl shadow bg-white text-center") {
                            p("text-gray-600") { +"No upcoming sessions" }
                        }
                    }
                    else {
                        val start = LocalDateTime.of(event.date, event.start_time)
                        val finish = LocalDateTime.of(event.date, event.finish_time)
                        val isNow = !now.isBefore(start) && now.isBefore(finish)
                        val label = if (isNow) "Now" else "Next"

                        div("max-w-md mx-auto mt-8 p-6 rounded-2xl shadow bg-white") {
                            p("text-sm font-semibold uppercase text-blue-600") { +label }
                            p("text-sm text-gray-600 mt-1") {
                                +"${dateLabel(event.date, today)} | ${event.start_time} - ${event.finish_time}"
                            }
                            h2("text-3xl font-bold mt-2") { +event.location }
                            p("text-lg font-medium text-gray-800 mt-1") { +event.module_code }
                            p("text-gray-600 mt-1") { +event.staff_member }
                        }
                    }
                }
            }
        }

        get("/login") {
            val user = call.currentUser(users)
            if (user != null) {
                call.respondRedirect(homePath(user))
                return@get
            }
            call.respondHtml {loginPage(null)}
        }

        post("/login") {
            val params = call.receiveParameters()
            val user = users.login(params["username"]?.trim() ?: "", params["password"] ?: "")
            if (user == null) {
                call.respondHtml(HttpStatusCode.Unauthorized) {loginPage("Wrong username or password")}
                return@post
            }
            call.sessions.set(UserSession(user.username))
            call.respondRedirect("/")
        }

        get("/logout") {
            call.sessions.clear<UserSession>()
            call.respondRedirect("/login")
        }
        
        get("/studenttimetable") {
            val user = call.currentUser(users)
            if (user == null) {
                call.respondRedirect("/login")
                return@get
            }
            if (user.role != "student") {
                call.respondRedirect(homePath(user))
                return@get
            }
            val today = LocalDate.now(clock)
            val thisMonday = today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
            val weekStart = call.request.queryParameters["week"]
                ?.let {runCatching {LocalDate.parse(it)}.getOrNull()}
                ?.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                ?: thisMonday
            val weekEvents = store.all().filter {it.module_code in user.modules && it.date in weekStart..weekStart.plusDays(6)}
            
            call.respondHtml {timetablePage(weekEvents, today, weekStart, user)}
        }
        
        get("/stafftimetable") {
            val user = call.currentUser(users)
            if (user == null) {
                call.respondRedirect("/login")
                return@get
            }
            if (user.role != "staff") {
                call.respondRedirect(homePath(user))
                return@get
            }
            val staff = user.name
            val today = LocalDate.now(clock)
            val weekStart = resolveWeekStart(call.request.queryParameters["week"], today)
            val staffEvents = store.forStaff(staff).filter {it.date in weekStart..weekStart.plusDays(6)}
            
            call.respondHtml {lecturerTimetablePage(staff, staffEvents, today, weekStart, user)}
        }

        get("/sessions/{id}/room") {
            val (user, event) = call.lecturerSession(store, users) ?: return@get
            call.respondHtml {changeRoomPage(user, event, store.availableRooms(event), null)}
        }

        post("/sessions/{id}/room") {
            val (user, event) = call.lecturerSession(store, users) ?: return@post
            val rooms = store.availableRooms(event)
            val room = call.receiveParameters()["room"]?.trim() ?: ""

            if (room.isEmpty()) {
                call.respondHtml(HttpStatusCode.BadRequest) {changeRoomPage(user, event, rooms, "A room is required")}
                return@post
            }
            
            if (room !in rooms || !store.changeLocation(event.id, room)) {
                call.respondHtml(HttpStatusCode.BadRequest) {changeRoomPage(user, event, rooms, "That room isn't available, please choose another")}
                return@post
            }
            call.respondRedirect("/stafftimetable?week=${event.date}")
        }

        get("/sessions/{id}/time") {
            val (user, event) = call.lecturerSession(store, users) ?: return@get
            call.respondHtml {changeTimePage(user, event, null)}
        }

        post("/sessions/{id}/time") {
            val (user, event) = call.lecturerSession(store, users) ?: return@post
            val params = call.receiveParameters()
            val date = params["date"]?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            val start = params["start"]?.let { runCatching { LocalTime.parse(it) }.getOrNull() }
            val finish = params["finish"]?.let { runCatching { LocalTime.parse(it) }.getOrNull() }

            val error = when {
                date == null || start == null || finish == null -> "Please choose a date, start and finish time"
                date.dayOfWeek == DayOfWeek.SATURDAY || date.dayOfWeek == DayOfWeek.SUNDAY -> "Sessions must be on a weekday"
                !finish.isAfter(start) -> "Finish time must be after the start time"
                start.hour < 9 || finish.hour > 18 -> "Sessions must be between 09:00 and 18:00"
                !store.isRoomFree(event.location, date, start, finish, event.id) -> "${event.location} is already booked at that time"
                else -> null
            }
            if (error != null || date == null || start == null || finish == null) {
                call.respondHtml(HttpStatusCode.BadRequest) {
                changeTimePage(
                    user, event, error,
                    date = params["date"] ?: event.date.toString(),
                    start = start?.hour ?: event.start_time.hour,
                    finish = finish?.hour ?: event.finish_time.hour
                )
                }
                return@post
            }
            store.changeTime(event.id, date, start, finish)
            call.respondRedirect("/stafftimetable?week=$date")
        }
    }
}

private fun resolveWeekStart(param: String?, today: LocalDate): LocalDate {
    return param?.let {runCatching {LocalDate.parse(it)}.getOrNull()}
    ?.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
    ?: today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY)) 
}

private fun homePath(user: User): String {
    return when (user.role) {
        "staff" -> "/stafftimetable"
        "student" -> "/studenttimetable"
        else -> "/logout"
    }
}

private suspend fun ApplicationCall.lecturerSession(store: TimetableStore, users: UserStore): Pair<User, Event>? {
    val user = currentUser(users)
    if (user == null) {
        respondRedirect("/login")
        return null
    }
    val event = parameters["id"]?.toIntOrNull()?.let { store.find(it) }
    if (user.role != "staff" || event == null || event.staff_member != user.name) {
        respondRedirect(homePath(user))
        return null
    }
    return Pair(user, event)
}   

private fun dateLabel(date: LocalDate, today: LocalDate): String {
    return when (date) {
        today -> "Today"
        today.plusDays(1) -> "Tomorrow"
        else -> date.format(DateTimeFormatter.ofPattern("EEE d MMM"))
    }
}
