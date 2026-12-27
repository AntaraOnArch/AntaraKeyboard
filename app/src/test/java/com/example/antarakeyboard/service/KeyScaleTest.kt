package com.example.antarakeyboard.service

import org.junit.Assert.assertEquals
import org.junit.Test

class KeyScaleTest {

    @Test
    fun honeycombOverlapGrowsWithHexTips() {
        // 100 px hexagon, tips 25 px; at 140 % the tips grow by 10 px
        assertEquals(30, KeyScale.honeycombOverlap(20, 100f, 1.4f))
        // shorter hexagons need less overlap
        assertEquals(10, KeyScale.honeycombOverlap(20, 100f, 0.6f))
        assertEquals(20, KeyScale.honeycombOverlap(20, 100f, 1f))
    }

    @Test
    fun slidersAreClampedToTheirRanges() {
        assertEquals(KeyScale.MIN, KeyScale.clamp(0.1f), 0.0001f)
        assertEquals(KeyScale.MAX, KeyScale.clamp(5f), 0.0001f)
        assertEquals(KeyScale.ROW_SPACING_MIN_DP, KeyScale.clampRowSpacing(-100))
        assertEquals(KeyScale.ROW_SPACING_MAX_DP, KeyScale.clampRowSpacing(100))
        assertEquals(0, KeyScale.clampRowSpacing(0))
    }

    @Test
    fun theHandleMovesInTheSlidersSteps() {
        assertEquals(1.05f, KeyScale.snap(1.06f), 0.0001f)
        assertEquals(KeyScale.MAX, KeyScale.snap(3f), 0.0001f)
        assertEquals(KeyScale.MIN, KeyScale.snap(0.1f), 0.0001f)
    }

    @Test
    fun theKeyboardsTopEdgeFollowsTheFinger() {
        // 400 px tall at 100 %, 300 px more per 1.0: 30 px up = +10 %, 60 px down = −20 %
        assertEquals(1.1f, KeyScale.handleScale(430f, 400f, 1f, 300f, current = 1f), 0.0001f)
        assertEquals(0.8f, KeyScale.handleScale(340f, 400f, 1f, 300f, current = 1f), 0.0001f)
        // Just past the middle between two steps: stays, so a trembling finger doesn't flip
        assertEquals(1f, KeyScale.handleScale(408f, 400f, 1f, 300f, current = 1f), 0.0001f)
        assertEquals(1.05f, KeyScale.handleScale(412f, 400f, 1f, 300f, current = 1f), 0.0001f)
    }

    @Test
    fun howFastTheKeyboardGrowsIsMeasured() {
        // Not drawn at another height yet: the guess
        assertEquals(250f, KeyScale.pxPerScale(1f, 400f, 1f, 400f, guess = 250f), 0.0001f)
        // Drawn 30 px taller at 110 %: 300 px per 1.0
        assertEquals(300f, KeyScale.pxPerScale(1f, 400f, 1.1f, 430f, guess = 250f), 0.01f)
        // Capped at the screen limit (no longer grows): the guess, never a jump
        assertEquals(250f, KeyScale.pxPerScale(1f, 400f, 1.3f, 401f, guess = 250f), 0.0001f)
    }
}
