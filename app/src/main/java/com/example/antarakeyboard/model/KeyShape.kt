package com.example.antarakeyboard.model

enum class KeyShape {
    HEX,
    HEX_TALL,
    HEX_HALF_LEFT,
    HEX_HALF_RIGHT,
    TRIANGLE,
    CIRCLE,
    CUBE,

    /**
     * Classic-2 (shown under that name; the stored name stays): iPhone-like phone keyboard,
     * keys of different widths, side buttons, number row off by default.
     */
    CLASSIC,

    /**
     * Classic-1 (shown under that name; the stored name stays): Samsung-like phone keyboard,
     * `?` next to the space, number row on by default. The default shape of a new install.
     */
    CLASSIC_NUMBERS;

    /** A classic layout (fixed rows, full-width rows, keys of different widths, see ClassicLayouts). */
    val isClassic: Boolean
        get() = this == CLASSIC || this == CLASSIC_NUMBERS

    /** The shape a key is drawn with: classic layouts use the cube's rounded square. */
    val drawShape: KeyShape
        get() = if (isClassic) CUBE else this
}
