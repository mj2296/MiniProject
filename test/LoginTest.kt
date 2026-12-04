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
import java.time.LocalDateTime
import java.time.ZoneId
import kotlin.test.*

class LoginTest {

    @TempDir
    lateinit var tempDir: Path

    // Copies a file from data/ into a temp folder so tests never change the real data
    private fun copyOf(name: String): File {
        val copy = tempDir.resolve(name).toFile()
        File("data/$name").copyTo(copy, overwrite = true)
        return copy
    }

    private fun users() = UserStore(copyOf("users.csv").path)

    // Starts the app on copies of the data, with "today" fixed at Mon 23 Nov 2026
    private fun ApplicationTestBuilder.startApp() {
        environment { config = MapApplicationConfig() }
        val zone = ZoneId.of("Europe/London")
        val clock = Clock.fixed(LocalDateTime.of(2026, 11, 23, 9, 0).atZone(zone).toInstant(), zone)
        application {
            configureRouting(TimetableStore(copyOf("sessions.csv").path), clock, users())
        }
    }

    // A client that keeps the login cookie and doesn't follow redirects, so we can check them
    private fun ApplicationTestBuilder.browser(): HttpClient = createClient {
        install(HttpCookies)
        followRedirects = false
    }

    private suspend fun HttpClient.logIn(username: String, password: String = "123"): HttpResponse =
        submitForm("/login", parameters {
            append("username", username)
            append("password", password)
        })

    // ---- UserStore ----

    @Test
    fun `all skips the comment and header lines`() {
        val all = users().all()

        assertEquals(4, all.size)
        assertEquals("mohammed", all[0].username)
    }

    @Test
    fun `student modules are split into a list`() {
        val mohammed = users().find("mohammed")

        assertEquals(listOf("HIST2105", "HIST2210", "HIST1050"), mohammed?.modules)
    }

    @Test
    fun `staff have an empty module list`() {
        val anna = users().find("anna")

        assertNotNull(anna)
        assertEquals("staff", anna.role)
        assertTrue(anna.modules.isEmpty())
    }

    @Test
    fun `login returns the user when the password is right`() {
        assertEquals("Anna McFarlane", users().login("anna", "123")?.name)
    }

    @Test
    fun `login returns null for a wrong password or unknown user`() {
        assertNull(users().login("anna", "wrong"))
        assertNull(users().login("nobody", "123"))
    }

    // ---- Routes ----

    @Test
    fun `wrong password shows an error and does not log in`() = testApplication {
        startApp()
        val browser = browser()

        val response = browser.logIn("mohammed", "wrong")

        assertEquals(HttpStatusCode.Unauthorized, response.status)
        assertContains(response.bodyAsText(), "Wrong username or password")
        assertEquals("/login", browser.get("/studenttimetable").headers[HttpHeaders.Location])
    }

    @Test
    fun `students and staff are sent to their own timetable after logging in`() = testApplication {
        startApp()

        assertEquals("/studenttimetable", browser().logIn("mohammed").headers[HttpHeaders.Location])
        assertEquals("/stafftimetable", browser().logIn("anna").headers[HttpHeaders.Location])
    }

    @Test
    fun `timetables need you to be logged in`() = testApplication {
        startApp()
        val browser = browser()

        assertEquals("/login", browser.get("/studenttimetable").headers[HttpHeaders.Location])
        assertEquals("/login", browser.get("/stafftimetable").headers[HttpHeaders.Location])
    }

    @Test
    fun `a student only sees their own modules`() = testApplication {
        startApp()
        val browser = browser()
        browser.logIn("mohammed")

        val page = browser.get("/studenttimetable?week=2026-11-23").bodyAsText()

        assertContains(page, "HIST2105")
        assertFalse(page.contains("LUBS2560"), "Mohammed doesn't take LUBS2560")
    }

    @Test
    fun `a student cannot open the staff timetable`() = testApplication {
        startApp()
        val browser = browser()
        browser.logIn("mohammed")

        val response = browser.get("/stafftimetable")

        assertEquals(HttpStatusCode.Found, response.status)
        assertEquals("/studenttimetable", response.headers[HttpHeaders.Location])
    }

    @Test
    fun `a lecturer only sees their own sessions`() = testApplication {
        startApp()
        val browser = browser()
        browser.logIn("anna")

        val page = browser.get("/stafftimetable?week=2026-11-23").bodyAsText()

        assertContains(page, "Anna McFarlane's Timetable")
        assertFalse(page.contains("LUBS2560"), "LUBS2560 is Andrew's module")
    }

    @Test
    fun `logging out ends the session`() = testApplication {
        startApp()
        val browser = browser()
        browser.logIn("mohammed")

        browser.get("/logout")

        assertEquals("/login", browser.get("/studenttimetable").headers[HttpHeaders.Location])
    }
}
