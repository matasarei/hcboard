package net.matasar.keyboard.ui

import kotlin.test.Test
import kotlin.test.assertEquals

class EmojiBalloonTest {

    @Test
    fun `balloon centers under a middle button and points straight at it`() {
        val p = placeAnchoredBalloon(
            anchorCenterX = 500f,
            balloonWidthPx = 300f,
            rootWidthPx = 1000f,
            marginPx = 16f,
            pointerInsetPx = 24f,
        )
        assertEquals(350f, p.leftPx)
        assertEquals(150f, p.pointerXInBalloonPx)
    }

    @Test
    fun `balloon clamps to left and right edges while pointer tracks button center`() {
        val left = placeAnchoredBalloon(
            anchorCenterX = 40f,
            balloonWidthPx = 300f,
            rootWidthPx = 400f,
            marginPx = 12f,
            pointerInsetPx = 24f,
        )
        assertEquals(12f, left.leftPx)
        assertEquals(28f, left.pointerXInBalloonPx)

        val right = placeAnchoredBalloon(
            anchorCenterX = 360f,
            balloonWidthPx = 300f,
            rootWidthPx = 400f,
            marginPx = 12f,
            pointerInsetPx = 24f,
        )
        assertEquals(88f, right.leftPx)
        assertEquals(272f, right.pointerXInBalloonPx)
    }

    @Test
    fun `pointer stays inside balloon corners even when anchor is at the extreme edge`() {
        val extremeLeft = placeAnchoredBalloon(
            anchorCenterX = 0f,
            balloonWidthPx = 300f,
            rootWidthPx = 400f,
            marginPx = 12f,
            pointerInsetPx = 24f,
        )
        assertEquals(12f, extremeLeft.leftPx)
        assertEquals(24f, extremeLeft.pointerXInBalloonPx)

        val extremeRight = placeAnchoredBalloon(
            anchorCenterX = 400f,
            balloonWidthPx = 300f,
            rootWidthPx = 400f,
            marginPx = 12f,
            pointerInsetPx = 24f,
        )
        assertEquals(88f, extremeRight.leftPx)
        assertEquals(276f, extremeRight.pointerXInBalloonPx)
    }

    @Test
    fun `balloon stays inside SideRoom insets on a narrowed board`() {
        val narrowedRight = placeAnchoredBalloon(
            anchorCenterX = 140f,
            balloonWidthPx = 240f,
            rootWidthPx = 400f,
            marginPx = 8f,
            pointerInsetPx = 24f,
            leftInsetPx = 100f,
            rightInsetPx = 0f,
        )
        assertEquals(108f, narrowedRight.leftPx)
        assertEquals(32f, narrowedRight.pointerXInBalloonPx)
    }
}
