package com.smartisan.music.ui.playback

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.IntSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NeedleSeekMappingTest {

    @Test
    fun `needle playback arc maps to current media position`() {
        val durationMs = 200_000L

        assertEquals(0L, needleSeekPositionFromRotation(rotationDegrees = 12f, durationMs))
        assertEquals(100_000L, needleSeekPositionFromRotation(rotationDegrees = 23.15f, durationMs))
        assertEquals(200_000L, needleSeekPositionFromRotation(rotationDegrees = 34.3f, durationMs))
    }

    @Test
    fun `needle rest arc does not seek`() {
        assertNull(needleSeekPositionFromRotation(rotationDegrees = 0f, durationMs = 200_000L))
        assertNull(needleSeekPositionFromRotation(rotationDegrees = 11.99f, durationMs = 200_000L))
        assertNull(needleSeekPositionFromRotation(rotationDegrees = 23.15f, durationMs = 0L))
    }

    @Test
    fun `needle outside seek needs deliberate movement from playable position`() {
        assertFalse(
            shouldStartNeedleSeekDrag(
                initialPositionMs = 100_000L,
                candidatePositionMs = 0L,
                maxMoveDistance = 24f,
                outsideActivationDistancePx = 36f,
            ),
        )
        assertTrue(
            shouldStartNeedleSeekDrag(
                initialPositionMs = 100_000L,
                candidatePositionMs = 0L,
                maxMoveDistance = 48f,
                outsideActivationDistancePx = 36f,
            ),
        )
        assertTrue(
            shouldStartNeedleSeekDrag(
                initialPositionMs = 100_000L,
                candidatePositionMs = 96_000L,
                maxMoveDistance = 24f,
                outsideActivationDistancePx = 36f,
            ),
        )
    }

    @Test
    fun `needle point mapping clamps to supported arc`() {
        val containerSize = IntSize(width = 360, height = 468)
        val geometry = playbackNeedleGeometry(
            containerSize = containerSize,
            densityPxPerDp = 1f,
            turntableScale = 1f,
            rotationDegrees = 0f,
        )
        // 枢轴顶部居中；远超内圈方向的点钳制到终点，停靠外侧钳制到停靠。
        val beyondEndPoint = Offset(
            x = geometry.pivot.x - 220f,
            y = geometry.pivot.y + 180f,
        )
        val beforeRestPoint = Offset(
            x = geometry.pivot.x + 220f,
            y = geometry.pivot.y + 40f,
        )

        assertEquals(180f, geometry.pivot.x, 0.001f)
        assertEquals(
            34.3f,
            needleSeekRotationFromPoint(
                point = beyondEndPoint,
                containerSize = containerSize,
                densityPxPerDp = 1f,
                turntableScale = 1f,
            ),
            0.001f,
        )
        assertEquals(
            0f,
            needleSeekRotationFromPoint(
                point = beforeRestPoint,
                containerSize = containerSize,
                densityPxPerDp = 1f,
                turntableScale = 1f,
            ),
            0.001f,
        )
    }

    @Test
    fun `needle visual rotation drops onto disc then creeps`() {
        assertEquals(0f, needleVisualRotationDegrees(0f), 0.001f)
        assertEquals(22f, needleVisualRotationDegrees(12f), 0.001f)
        assertEquals(24.676f, needleVisualRotationDegrees(34.3f), 0.001f)
    }

    @Test
    fun `needle head rests outside disc and lands on disc`() {
        val containerSize = IntSize(width = 360, height = 468)
        val center = discCenter(containerSize)
        val radius = 360f * PlaybackDiscDiameterRatio / 2f
        fun distanceFromCenter(point: Offset): Float {
            val dx = point.x - center.x
            val dy = point.y - center.y
            return kotlin.math.sqrt(dx * dx + dy * dy)
        }
        assertTrue(distanceFromCenter(needleHeadCenter(containerSize, 0f)) > radius)
        assertTrue(distanceFromCenter(needleHeadCenter(containerSize, 12f)) < radius)
        // 整首歌针头都落在黑色唱片区：中心距盘心大于封面半径、小于盘半径。
        val coverRadius = 360f * PlaybackAlbumArtDiameterRatio / 2f
        assertTrue(distanceFromCenter(needleHeadCenter(containerSize, 12f)) > coverRadius)
        assertTrue(
            distanceFromCenter(
                needleHeadCenter(containerSize, NeedlePlaybackEndRotationDegrees)
            ) > coverRadius
        )
        assertTrue(
            distanceFromCenter(
                needleHeadCenter(containerSize, NeedlePlaybackEndRotationDegrees)
            ) < radius
        )
    }

    @Test
    fun `needle hit region follows arm and head`() {
        val containerSize = IntSize(width = 360, height = 468)
        val head = needleHeadCenter(containerSize, 12f)
        val farAway = Offset(20f, 440f)

        assertTrue(
            isWithinNeedleSeekRegion(
                point = head,
                containerSize = containerSize,
                densityPxPerDp = 1f,
                turntableScale = 1f,
                rotationDegrees = 12f,
            ),
        )
        assertFalse(
            isWithinNeedleSeekRegion(
                point = farAway,
                containerSize = containerSize,
                densityPxPerDp = 1f,
                turntableScale = 1f,
                rotationDegrees = 12f,
            ),
        )
    }

    @Test
    fun `disc tap inside touch slop can toggle lyrics`() {
        val center = Offset(100f, 100f)
        val initialPosition = Offset(140f, 100f)
        val finalPosition = Offset(146f, 104f)

        assertTrue(
            isDiscTapWithinSlop(
                initialPosition = initialPosition,
                finalPosition = finalPosition,
                maxMoveDistance = 8f,
                center = center,
                radius = 80f,
                tapTouchSlop = 12f,
            ),
        )
    }

    @Test
    fun `disc movement past touch slop is scratch gesture`() {
        val center = Offset(100f, 100f)
        val initialPosition = Offset(140f, 100f)
        val finalPosition = Offset(160f, 120f)

        assertFalse(
            isDiscTapWithinSlop(
                initialPosition = initialPosition,
                finalPosition = finalPosition,
                maxMoveDistance = 28f,
                center = center,
                radius = 80f,
                tapTouchSlop = 12f,
            ),
        )
    }

    @Test
    fun `scratch start position uses playback position at drag start`() {
        assertEquals(42_000L, scratchStartPosition(positionMs = 42_000L, durationMs = 180_000L))
        assertEquals(180_000L, scratchStartPosition(positionMs = 181_500L, durationMs = 180_000L))
    }

}
