package cn.edu.bupt.cloud

import cn.edu.bupt.cloud.domain.SchedulePlanner
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalTime

class SchedulePlannerTimePointerTest {

    @Test
    fun mapsDaytimeAndBreakTimesToExpectedSlotPositions() {
        assertEquals(0.0f, SchedulePlanner.currentTimeSlotPosition(LocalTime.of(7, 30)), 1e-3f)
        assertEquals(0.0f, SchedulePlanner.currentTimeSlotPosition(LocalTime.of(8, 0)), 1e-3f)
        assertEquals(0.5f, SchedulePlanner.currentTimeSlotPosition(LocalTime.of(8, 22, 30)), 1e-3f)
        assertEquals(1.0f, SchedulePlanner.currentTimeSlotPosition(LocalTime.of(8, 45)), 1e-3f)
        assertEquals(1.0f, SchedulePlanner.currentTimeSlotPosition(LocalTime.of(8, 47)), 1e-3f)
        assertEquals(5.0f, SchedulePlanner.currentTimeSlotPosition(LocalTime.of(12, 30)), 1e-3f)
        assertEquals(9.5f, SchedulePlanner.currentTimeSlotPosition(LocalTime.of(16, 57, 30)), 1e-3f)
        assertEquals(14.0f, SchedulePlanner.currentTimeSlotPosition(LocalTime.of(21, 30)), 1e-3f)
    }
}
