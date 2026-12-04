package org.jetbrains.amper.ktor

import java.io.File

data class User(
val username: String, 
val password: String,
val name: String,
val role: String,
val modules: List<String>
)

class UserStore(private val path: String) {
fun all(): List<User>{
    val lines = File(path).readLines().filter{it.isNotBlank() && !it.startsWith("#")}.drop(1)

return lines.map {line -> 
    val fields = line.split(",")
    User(username = fields[0],
        password = fields[1],
        name = fields[2],
        role = fields[3],
        modules = fields[4].split(";").filter { it.isNotBlank() }
        )
    }
}


    fun login(username: String, password: String): User? {
        return all().firstOrNull { it.username == username && it.password == password }
    }

    fun find(username: String): User? {
        return all().firstOrNull { it.username == username }
    }
}