package org.jetbrains.amper.ktor

import io.ktor.server.application.*
import io.ktor.server.sessions.*
import kotlinx.html.*

data class UserSession(val username: String)

// DEMO ONLY: a real app would load this from config, not the code
private val SESSION_SECRET = "comp2850-demo-secret-change-me".toByteArray()

fun Application.configureSessions() {
    install(Sessions) {
        cookie<UserSession>("user_session") {
            cookie.path = "/"
            cookie.httpOnly = true
            serializer = object : SessionSerializer<UserSession> {
                override fun serialize(session: UserSession): String = session.username
                override fun deserialize(text: String): UserSession = UserSession(text)
            }
            transform(SessionTransportTransformerMessageAuthentication(SESSION_SECRET))
        }
    }
}

fun ApplicationCall.currentUser(users: UserStore): User? {
    val session = sessions.get<UserSession>() ?: return null
    return users.find(session.username)
}

fun HTML.loginPage(error: String?) {
    page("Log in", activePath = "/login") {
        form(action = "/login", method = FormMethod.post,
             classes = "max-w-sm mx-auto mt-12 p-6 rounded-2xl shadow bg-white space-y-4") {
            attributes["onsubmit"] = "sessionStorage.setItem('loggedInTab', 'yes')"
            h1("text-2xl font-bold text-center") { +"Log in" }
            if (error != null) {
                p("p-3 rounded-lg bg-red-100 text-red-800 text-sm") { +error }
            }
            label("block text-sm font-medium") {
                +"Username"
                textInput(name = "username", classes = "mt-1 w-full border rounded-lg p-2") { required = true }
            }
            label("block text-sm font-medium") {
                +"Password"
                passwordInput(name = "password", classes = "mt-1 w-full border rounded-lg p-2") { required = true }
            }
            submitInput(classes = "w-full bg-blue-600 hover:bg-blue-700 text-white font-semibold py-2 rounded-lg") {
                value = "Log in"
            }
        }
    }
}