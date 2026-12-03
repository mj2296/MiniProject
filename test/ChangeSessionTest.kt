package org.jetbrains.amper.ktor

import io.ktor.client.HttpClient
import io.ktor.client.plugins.cookies.HttpCookies
import io.ktor.client.request.forms.submitForm
import io.ktor.client.request.get
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.parameters
import io.ktor.server.config.MapApplicationConfig
import io.ktor.server.testing.ApplicationTestBuilder
import io.ktor.server.testing.testApplication
import org.junit.jupiter.api.io.TempDir
import java.io.File
import java.nio.file.Path
import java.time.Clock
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.ZoneId
import kotlin.test.*

// Session 1 in data/sessions.csv: Anna McFarlane, HIST2105 Lecture,
// Mon 23 Nov 2026 10:00-11:00 in Michael Sadler RBLT (LG.X04)
class ChangeSessionTest {

    @TempDir
    lateinit var tempDir: Path

    private val sadler = "Michael Sadler RBLT (LG.X04)"
    private val newlyn = "Newlyn SR (1.02)"

    // Copies a file from data/ into a temp folder so tests never change the real data
    private fun copyOf(name: String): File {
        val copy = tempDir.resolve(name).toFile()
        File("data/$name").copyTo(copy, overwrite = true)
        return copy
    }

    private val sessions: File by lazy { copyOf("sessions.csv") }

    // A fresh store each time, so we read what is actually saved in the file
    private fun store() = TimetableStore(sessions.path)

    // Starts the app on copies of the data, with "today" fixed at Mon 23 Nov 2026
    private fun ApplicationTestBuilder.startApp() {
        environment { config = MapApplicationConfig() }
        val zone = ZoneId.of("Europe/London")
        val clock = Clock.fixed(LocalDateTime.of(2026, 11, 23, 9, 0).atZone(zone).toInstant(), zone)
        val users = UserStore(copyOf("users.csv").path)
        application {
            configureRouting(store(), clock, users)
        }
    }

    // A client that keeps the login cookie and doesn't follow redirects, so we can check them
    private suspend fun ApplicationTestBuilder.loggedInAs(username: String): HttpClient {
        val browser = createClient {
            install(HttpCookies)
            followRedirects = false
        }
        browser.submitForm("/login", parameters {
            append("username", username)
            append("password", "123")
        })
        return browser
    }

    private suspend fun HttpClient.changeRoom(id: Int, room: String): HttpResponse =
        submitForm("/sessions/$id/room", parameters { append("room", room) })

    private suspend fun HttpClient.changeTime(id: Int, date: String, start: String, finish: String): HttpResponse =
        submitForm("/sessions/$id/time", parameters {
            append("date", date)
            append("start", start)
            append("finish", finish)
        })

    // ---- TimetableStore ----

    @Test
    fun `allRooms has no duplicates and is in A-Z order`() {
        val rooms = store().allRooms()

        assertEquals(rooms.distinct(), rooms)
        assertEquals(rooms.sorted(), rooms)
        assertContains(rooms, sadler)
    }

    @Test
    fun `a room is not free if another session overlaps it`() {
        val date = LocalDate.of(2026, 11, 23)

        assertFalse(store().isRoomFree(sadler, date, LocalTime.of(10, 30), LocalTime.of(11, 30), ignoreId = 999))
        assertTrue(store().isRoomFree(sadler, date, LocalTime.of(11, 0), LocalTime.of(12, 0), ignoreId = 999))
    }

    @Test
    fun `a session does not clash with itself`() {
        val date = LocalDate.of(2026, 11, 23)

        assertTrue(store().isRoomFree(sadler, date, LocalTime.of(10, 0), LocalTime.of(11, 0), ignoreId = 1))
    }

    @Test
    fun `availableRooms leaves out the current room and rooms that are busy`() {
        // Move session 2 (in Newlyn) so it's at the same time as session 1
        store().changeTime(2, LocalDate.of(2026, 11, 23), LocalTime.of(10, 0), LocalTime.of(11, 0))

        val rooms = store().availableRooms(store().find(1)!!)

        assertFalse(sadler in rooms, "current room should not be offered")
        assertFalse(newlyn in rooms, "Newlyn is busy at that time")
        assertTrue(rooms.isNotEmpty())
    }

    @Test
    fun `changeTime saves the new date and times`() {
        val ok = store().changeTime(1, LocalDate.of(2026, 11, 24), LocalTime.of(15, 0), LocalTime.of(16, 0))

        assertTrue(ok)
        val saved = store().find(1)
        assertEquals(LocalDate.of(2026, 11, 24), saved?.date)
        assertEquals(LocalTime.of(15, 0), saved?.start_time)
        assertEquals(LocalTime.of(16, 0), saved?.finish_time)
        assertEquals(30, store().all().size)
    }

    @Test
    fun `changeTime rejects a finish before the start and unknown sessions`() {
        assertFalse(store().changeTime(1, LocalDate.of(2026, 11, 23), LocalTime.of(14, 0), LocalTime.of(13, 0)))
        assertFalse(store().changeTime(999, LocalDate.of(2026, 11, 23), LocalTime.of(9, 0), LocalTime.of(10, 0)))
        assertEquals(LocalTime.of(10, 0), store().find(1)?.start_time)
    }

    // ---- C1: change room ----

    @Test
    fun `lecturer sees the change room form for their own session`() = testApplication {
        startApp()
        val anna = loggedInAs("anna")

        val response = anna.get("/sessions/1/room")

        assertEquals(HttpStatusCode.OK, response.status)
        assertContains(response.bodyAsText(), "Change room")
    }

    @Test
    fun `room change updates what students see`() = testApplication {
        startApp()
        val anna = loggedInAs("anna")

        val response = anna.changeRoom(1, newlyn)

        assertEquals(HttpStatusCode.Found, response.status)
        assertEquals(newlyn, store().find(1)?.location)
        assertEquals(sadler, store().find(1)?.previous_location)

        val page = loggedInAs("mohammed").get("/studenttimetable?week=2026-11-23").bodyAsText()
        assertContains(page, "Moved from $sadler")
    }

    @Test
    fun `empty room is rejected`() = testApplication {
        startApp()
        val anna = loggedInAs("anna")

        val response = anna.changeRoom(1, "  ")

        assertEquals(HttpStatusCode.BadRequest, response.status)
        assertContains(response.bodyAsText(), "A room is required")
        assertEquals(sadler, store().find(1)?.location)
    }

    @Test
    fun `a room that is not in the list is rejected`() = testApplication {
        startApp()
        val anna = loggedInAs("anna")

        val response = anna.changeRoom(1, "Made Up Room")

        assertEquals(HttpStatusCode.BadRequest, response.status)
        assertEquals(sadler, store().find(1)?.location)
    }

    @Test
    fun `a lecturer cannot change another lecturer's session`() = testApplication {
        startApp()
        val anna = loggedInAs("anna")

        // Session 3 belongs to Andrew Treanor
        val response = anna.changeRoom(3, newlyn)

        assertEquals("/stafftimetable", response.headers[HttpHeaders.Location])
        assertEquals("Chemistry LT A (2.15)", store().find(3)?.location)
    }

    @Test
    fun `a student cannot change a room`() = testApplication {
        startApp()
        val mohammed = loggedInAs("mohammed")

        assertEquals("/studenttimetable", mohammed.get("/sessions/1/room").headers[HttpHeaders.Location])
        assertEquals("/studenttimetable", mohammed.changeRoom(1, newlyn).headers[HttpHeaders.Location])
        assertEquals(sadler, store().find(1)?.location)
    }

    // ---- Change time ----

    @Test
    fun `time change is saved`() = testApplication {
        startApp()
        val anna = loggedInAs("anna")

        val response = anna.changeTime(1, "2026-11-23", "15:00", "16:00")

        assertEquals(HttpStatusCode.Found, response.status)
        assertEquals(LocalTime.of(15, 0), store().find(1)?.start_time)
        assertEquals(LocalTime.of(16, 0), store().find(1)?.finish_time)
    }

    @Test
    fun `finish before start is rejected and the form keeps what was picked`() = testApplication {
        startApp()
        val anna = loggedInAs("anna")

        val response = anna.changeTime(1, "2026-11-23", "17:00", "10:00")
        val page = response.bodyAsText()

        assertEquals(HttpStatusCode.BadRequest, response.status)
        assertContains(page, "Finish time must be after the start time")
        assertTrue(Regex("""value="17:00"[^>]*selected""").containsMatchIn(page), "17:00 should still be picked")
        assertEquals(LocalTime.of(10, 0), store().find(1)?.start_time)
    }

    @Test
    fun `weekends are rejected`() = testApplication {
        startApp()
        val anna = loggedInAs("anna")

        val response = anna.changeTime(1, "2026-11-28", "10:00", "11:00")

        assertEquals(HttpStatusCode.BadRequest, response.status)
        assertContains(response.bodyAsText(), "Sessions must be on a weekday")
    }

    @Test
    fun `cannot move a session to when its room is already booked`() = testApplication {
        startApp()
        val anna = loggedInAs("anna")

        // Session 10 is in Michael Sadler RBLT on Fri 27 Nov 12:00-13:00
        val response = anna.changeTime(1, "2026-11-27", "12:00", "13:00")

        assertEquals(HttpStatusCode.BadRequest, response.status)
        assertContains(response.bodyAsText(), "is already booked at that time")
        assertEquals(LocalDate.of(2026, 11, 23), store().find(1)?.date)
    }
}
