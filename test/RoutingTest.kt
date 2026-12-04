package org.jetbrains.amper.ktor

import io.ktor.client.HttpClient
import io.ktor.client.plugins.cookies.HttpCookies
import io.ktor.client.request.forms.submitForm
import io.ktor.client.request.get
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

class RoutingTest {

    @TempDir
    lateinit var tempDir: Path

    private val zone = ZoneId.of("Europe/London")

    private fun copyOf(name: String): File {
        val copy = tempDir.resolve(name).toFile()
        File("data/$name").copyTo(copy, overwrite = true)
        return copy
    }

    private fun store() = TimetableStore(copyOf("sessions.csv").path)

    private fun users() = UserStore(copyOf("users.csv").path)

    private fun clockAt(time: LocalDateTime): Clock =
        Clock.fixed(time.atZone(zone).toInstant(), zone)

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

    @Test
    fun `home page shows the next session`() = testApplication {
        environment { config = MapApplicationConfig() }
        application { configureRouting(store(), clockAt(LocalDateTime.of(2026, 11, 23, 9, 0)), users()) }

        val response = loggedInAs("mohammed").get("/")
        assertEquals(HttpStatusCode.OK, response.status)

        val body = response.bodyAsText()
        assertTrue(body.contains("Michael Sadler RBLT (LG.X04)"))
        assertTrue(body.contains("10:00"))
        assertTrue(body.contains("Today"))
    }

    @Test
    fun `a session the next day is labelled as tomorrow properly on the home page`() = testApplication {
        environment { config = MapApplicationConfig() }
        application { configureRouting(store(), clockAt(LocalDateTime.of(2026, 11, 23, 15, 30)), users()) }

        val response = loggedInAs("mohammed").get("/")
        assertEquals(HttpStatusCode.OK, response.status)

        val body = response.bodyAsText()
        assertTrue(body.contains("Tomorrow"))
    }

    @Test
    fun `when there are no sessions left, the home page shows an appropiate message - No upcoming sessions`() = testApplication {
        environment { config = MapApplicationConfig() }
        application { configureRouting(store(), clockAt(LocalDateTime.of(2026, 12, 12, 9, 0)), users()) }

        val response = loggedInAs("mohammed").get("/")
        assertEquals(HttpStatusCode.OK, response.status)

        val body = response.bodyAsText()
        assertTrue(body.contains("No upcoming sessions"))
    }

    @Test
    fun `a session thats in progress is labelled as now on the home page`() = testApplication {
        environment { config = MapApplicationConfig() }
        application { configureRouting(store(), clockAt(LocalDateTime.of(2026, 11, 23, 10, 30)), users()) }

        val response = loggedInAs("mohammed").get("/")
        assertEquals(HttpStatusCode.OK, response.status)

        val body = response.bodyAsText()
        assertTrue(body.contains("Now"))
    }

    @Test
    fun `home page asks you to log in first`() = testApplication {
        environment { config = MapApplicationConfig() }
        application { configureRouting(store(), clockAt(LocalDateTime.of(2026, 11, 23, 9, 0)), users()) }
        val browser = createClient { followRedirects = false }

        assertEquals("/login", browser.get("/").headers[HttpHeaders.Location])
    }

    @Test
    fun `after logging in you go to the next session page`() = testApplication {
        environment { config = MapApplicationConfig() }
        application { configureRouting(store(), clockAt(LocalDateTime.of(2026, 11, 23, 9, 0)), users()) }
        val browser = createClient {
            install(HttpCookies)
            followRedirects = false
        }

        val response = browser.submitForm("/login", parameters {
            append("username", "mohammed")
            append("password", "123")
        })

        assertEquals("/", response.headers[HttpHeaders.Location])
    }

    @Test
    fun `a student only sees the next session for their own modules`() = testApplication {
        environment { config = MapApplicationConfig() }
        application { configureRouting(store(), clockAt(LocalDateTime.of(2026, 11, 23, 9, 0)), users()) }

        // Sara only takes LUBS2560, so she should not get Mohammed's HIST2105 lecture
        val body = loggedInAs("sara").get("/").bodyAsText()

        assertTrue(body.contains("LUBS2560"))
        assertFalse(body.contains("HIST2105"))
    }

       @Test
    fun `a lecturer sees the next session they teach`() = testApplication {
        environment { config = MapApplicationConfig() }
        application { configureRouting(store(), clockAt(LocalDateTime.of(2026, 11, 23, 9, 0)), users()) }

        val body = loggedInAs("andrew").get("/").bodyAsText()

        assertTrue(body.contains("LUBS2560"))
        assertTrue(body.contains("Andrew Treanor"))
        assertFalse(body.contains("HIST2105"))
    }
}
