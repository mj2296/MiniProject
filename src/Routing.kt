package org.jetbrains.amper.ktor

import io.ktor.server.application.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import java.time.Clock

fun Application.configureRouting(store: TimetableStore, clock: Clock) {
    routing {
        get("/") {
            call.respondText("Timetable app is running")
        }
    }
}
