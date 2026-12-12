package dev.aura.music

import dev.aura.music.ui.BackSwipeSpeed
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BackSwipeSpeedTest {
    @Test fun quickerSwipesSettleFasterOnCommitAndCancel() {
        val quick = BackSwipeSpeed().apply {
            record(.10f, 10)
            record(.40f, 50)
        }
        val slow = BackSwipeSpeed().apply {
            record(.35f, 10)
            record(.40f, 110)
        }

        for (target in listOf(0f, 1f)) {
            assertTrue(quick.settle(.40f, target, 55).durationMillis < 100)
            assertTrue(slow.settle(.40f, target, 115).durationMillis > 190)
        }
        assertEquals(quick.settle(.40f, 1f, 55).durationMillis,
            quick.settle(.60f, 0f, 55).durationMillis)
    }

    @Test fun aPauseOrMissingVelocitySettlesGently() {
        val held = BackSwipeSpeed().apply {
            record(.10f, 10)
            record(.40f, 50)
        }
        val sameFrame = BackSwipeSpeed().apply {
            record(.10f, 50)
            record(.40f, 50)
        }
        val gentle = BackSwipeSpeed().settle(.40f, 1f, 210)
        assertEquals(gentle, held.settle(.40f, 1f, 210))
        assertEquals(gentle, sameFrame.settle(.40f, 1f, 55))
    }
}
