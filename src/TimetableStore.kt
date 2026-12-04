package org.jetbrains.amper.ktor

import java.io.File
import java.time.LocalDate
import java.time.LocalTime
import java.time.LocalDateTime

class TimetableStore(private val path: String) {

    fun all(): List<Event> {
        val lines = File(path).readLines().drop(1).filter { it.isNotBlank() }

        return lines.map { line ->
            val fields = line.split(",")

            Event(
                id = fields[0].toInt(),
                staff_member = fields[1],
                module_code = fields[2],
                type = fields[3],
                date = LocalDate.parse(fields[4]),
                start_time = LocalTime.parse(fields[5]),
                finish_time = LocalTime.parse(fields[6]),
                location = fields[7],
                previous_location = fields[8].ifEmpty { null }
            )
        }
    }

    fun find(id: Int): Event? {
        return all().firstOrNull { it.id == id }
    }

    fun changeLocation(id: Int, newLocation: String): Boolean {
        if (newLocation.contains(",")) return false

        val event = find(id) ?: return false

        val updatedEvent = event.copy(
            previous_location = event.location,
            location = newLocation
        )

        val events = all().map {
            if (it.id == id) updatedEvent else it
        }

        val header = "id,staff_member,module_code,type,date,start_time,finish_time,location,previous_location"

        val lines = events.map {
            "${it.id},${it.staff_member},${it.module_code},${it.type},${it.date},${it.start_time},${it.finish_time},${it.location},${it.previous_location ?: ""}"
        }

        File(path).writeText((listOf(header) + lines).joinToString("\n"))

        return true
    }

    fun nextSession(modules: List<String>, now: LocalDateTime): Event? {
        return all()
            .filter { it.module_code in modules }
            .filter { LocalDateTime.of(it.date, it.finish_time).isAfter(now) }
            .sortedBy { LocalDateTime.of(it.date, it.start_time) }
            .firstOrNull() 
    }
    fun nextSessionForStaff(name: String, now: LocalDateTime): Event? {
        return forStaff(name)
            .filter { LocalDateTime.of(it.date, it.finish_time).isAfter(now) }
            .sortedBy { LocalDateTime.of(it.date, it.start_time) }
            .firstOrNull()
    }
    fun forStaff(name: String) : List<Event> {
        return all().filter {it.staff_member.equals(name, ignoreCase=true)}
    }

    
    fun allRooms(): List<String> {
        return all().flatMap { listOfNotNull(it.location, it.previous_location) }.distinct().sorted()
    }

   
    fun isRoomFree(room: String, date: LocalDate, start: LocalTime, finish: LocalTime, ignoreId: Int): Boolean {
        return all().none {
            it.id != ignoreId && it.location == room && it.date == date &&
                it.start_time < finish && start < it.finish_time
        }
    }

   
    fun availableRooms(event: Event): List<String> {
        return allRooms().filter {
            it != event.location && isRoomFree(it, event.date, event.start_time, event.finish_time, event.id)
        }
    }

    fun changeTime(id: Int, newDate: LocalDate, newStart: LocalTime, newFinish: LocalTime): Boolean {
        if (!newFinish.isAfter(newStart)) return false
        find(id) ?: return false

        val events = all().map {
            if (it.id == id) it.copy(date = newDate, start_time = newStart, finish_time = newFinish) else it
        }
        save(events)
        return true
    }

    private fun save(events: List<Event>) {
        val header = "id,staff_member,module_code,type,date,start_time,finish_time,location,previous_location"
        val lines = events.map {
            "${it.id},${it.staff_member},${it.module_code},${it.type},${it.date},${it.start_time},${it.finish_time},${it.location},${it.previous_location ?: ""}"
        }
        File(path).writeText((listOf(header) + lines).joinToString("\n"))
    }
}