package org.jetbrains.amper.ktor

import kotlinx.html.*

fun HTML.changeTimePage(
    user: User,
    event: Event,
    error: String?,
   
    date: String = event.date.toString(),
    start: Int = event.start_time.hour,
    finish: Int = event.finish_time.hour
) {
    page("Change time", activePath = "/stafftimetable", user = user) {
        form(action = "/sessions/${event.id}/time", method = FormMethod.post,
             classes = "max-w-md mx-auto mt-12 p-6 rounded-2xl shadow bg-white space-y-4") {
            h1("text-2xl font-bold text-center") { +"Change time" }
            sessionSummary(event)
            if (error != null) {
                p("p-3 rounded-lg bg-red-100 text-red-800 text-sm") { +error }
            }
            label("block text-sm font-medium") {
                +"Date"
                dateInput(name = "date", classes = "mt-1 w-full border rounded-lg p-2") {
                    value = date
                }
            }
            label("block text-sm font-medium") {
                +"Start"
                hourSelect("start", 9..17, start)
            }
            label("block text-sm font-medium") {
                +"Finish"
                hourSelect("finish", 10..18, finish)
            }
            submitInput(classes = "w-full bg-blue-600 hover:bg-blue-700 text-white font-semibold py-2 rounded-lg") {
                value = "Send time change"
            }
            a(href = "/stafftimetable?week=${event.date}", classes = "block text-center text-sm text-blue-600") { +"Cancel" }
        }
    }
}


private fun FlowContent.hourSelect(fieldName: String, hours: IntRange, current: Int) {
    select("mt-1 w-full border rounded-lg p-2") {
        name = fieldName
        for (hour in hours) {
            val text = "%02d:00".format(hour)
            option {
                value = text
                selected = hour == current
                +text
            }
        }
    }
}