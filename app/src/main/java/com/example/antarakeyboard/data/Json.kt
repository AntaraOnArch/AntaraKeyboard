package com.example.antarakeyboard.data

import com.google.gson.Gson

/** The one Gson of the app (thread-safe): layouts, binds, saved layouts and emoji settings are JSON. */
internal object Json {
    val gson = Gson()
}
