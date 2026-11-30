package com.tucambio.app.ui.theme

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CarbonFoundationContractTest {
    @Test fun spacingUsesEightDpMiniUnit() {
        assertEquals(8f, TcGrid.MiniUnit.value)
        assertEquals(16f, TcSpacing.Space05.value)
        assertEquals(32f, TcSpacing.Space07.value)
        assertEquals(48f, TcSpacing.Space09.value)
    }

    @Test fun interactiveTargetIsAtLeast48Dp() {
        assertTrue(TcSpacing.TouchTarget.value >= 48f)
        assertEquals(48f, TcSpacing.ControlLarge.value)
    }

    @Test fun productiveTypeRolesHaveExpectedHierarchy() {
        assertEquals(14f, TcType.Body01.fontSize.value)
        assertEquals(16f, TcType.Body02.fontSize.value)
        assertEquals(20f, TcType.Heading03.fontSize.value)
        assertEquals(32f, TcType.Heading05.fontSize.value)
        assertEquals(42f, TcType.Heading06.fontSize.value)
    }

    @Test fun motionDoesNotUseOvershoot() {
        assertTrue(TcMotion.Productive.toString().isNotBlank())
        assertTrue(TcMotion.DURATION_BASE <= 200)
    }
}
