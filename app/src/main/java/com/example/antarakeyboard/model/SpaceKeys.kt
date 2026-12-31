package com.example.antarakeyboard.model

/**
 * Space keys next to each other are drawn as one wide space key, on every shape: hexagons,
 * triangles, circles and cubes span their places with one outline (`KeyView.spanCount`), the
 * classic shapes stretch it over the pieces' widths.
 */
object SpaceKeys {
    /** The keys a row draws, each as the range of the row's keys it covers (adjacent spaces are one). */
    fun runs(labels: List<String>): List<IntRange> {
        val runs = mutableListOf<IntRange>()
        labels.indices.forEach { i ->
            if (labels[i] == " " && i > 0 && labels[i - 1] == " ") {
                runs[runs.lastIndex] = runs.last().first..i
            } else {
                runs.add(i..i)
            }
        }
        return runs
    }

    /**
     * The key drawn for [keys] (one run): the first key, with the space markers of all of them,
     * so holding a space that covers both the left and the right space opens the language picker.
     */
    fun merged(keys: List<KeyConfig>): KeyConfig {
        if (keys.size < 2) return keys.first()
        val markers = keys.flatMap { it.longPressBindings }
            .filter { it == KeyMarkers.SPACE_LEFT || it == KeyMarkers.SPACE_RIGHT }
        val first = keys.first()
        return first.copy(longPressBindings = (first.longPressBindings + markers).distinct().toMutableList())
    }
}
