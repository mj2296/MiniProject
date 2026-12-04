package org.jetbrains.amper.ktor

import kotlinx.html.*

fun HTML.changeRoomPage(user: User, event: Event, rooms: List<String>, error: String?) {
    page("Change room", activePath = "/stafftimetable", user = user) {
        form(action = "/sessions/${event.id}/room", method = FormMethod.post,
             classes = "max-w-md mx-auto mt-12 p-6 rounded-2xl shadow bg-white space-y-4") {
            h1("text-2xl font-bold text-center") { +"Change room" }
            sessionSummary(event)
            if (error != null) {
                p("p-3 rounded-lg bg-red-100 text-red-800 text-sm") { +error }
            }
            if (rooms.isEmpty()) {
                p("text-sm text-gray-600") { +"No other rooms are free at this time." }
            } else {
                label("block text-sm font-medium") {
                    +"New room (only rooms free at this time are listed)"
                    select("mt-1 w-full border rounded-lg p-2") {
                        name = "room"
                        option {
                            value = ""
                            +"-- Choose a room --"
                        }
                        for (room in rooms) {
                            option {
                                value = room
                                +room
                            }
                        }
                    }
                }
                submitInput(classes = "w-full bg-blue-600 hover:bg-blue-700 text-white font-semibold py-2 rounded-lg") {
                    value = "Send room change"
                }
            }
            a(href = "/stafftimetable?week=${event.date}", classes = "block text-center text-sm text-blue-600") { +"Cancel" }
        }
    }
}


fun FlowContent.sessionSummary(event: Event) {
    div("text-sm text-gray-700 space-y-1") {
        p {
            strong { +"${event.module_code} ${event.type}" }
        }
        p { +"${event.date}, ${event.start_time}–${event.finish_time}" }
        p { +"Room: ${event.location}" }
    }
}