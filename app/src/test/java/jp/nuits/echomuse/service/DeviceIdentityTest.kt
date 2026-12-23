package jp.nuits.echomuse.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DeviceIdentityTest {

    @Test fun checkersKeepsEchoIdentity() {
        // Real values read from the user's Echo Show 5 (1st gen, checkers).
        val identity = EchoMuseRuntime.deviceIdentity("Amzn", "Echo Show 5", "checkers")
        assertEquals("Echo Show 5", identity.displayName)
        assertEquals("echo-show-5-cronos", identity.modelId)
        assertEquals("Amazon Echo Show 5 2nd Gen", identity.modelName)
    }

    @Test fun cronosKeepsEchoIdentity() {
        val identity = EchoMuseRuntime.deviceIdentity("Amazon", "Echo Show 5", "cronos")
        assertEquals("Echo Show 5", identity.displayName)
        assertEquals("echo-show-5-cronos", identity.modelId)
    }

    @Test fun oppoPresentsManufacturerAndModel() {
        // Real values read from the user's OPPO Reno5 A (CPH2199).
        val identity = EchoMuseRuntime.deviceIdentity("OPPO", "CPH2199", "OP4F2BL1")
        assertEquals("OPPO CPH2199", identity.displayName)
        assertEquals("OPPO CPH2199", identity.modelName)
        assertEquals("oppo-cph2199", identity.modelId)
    }

    @Test fun modelAlreadyContainingMakerIsNotDuplicated() {
        val identity = EchoMuseRuntime.deviceIdentity("OPPO", "OPPO Reno5 A", "OP4F2BL1")
        assertEquals("OPPO Reno5 A", identity.displayName)
        assertEquals("oppo-reno5-a", identity.modelId)
    }

    @Test fun blankBuildValuesFallBackToGenericName() {
        val identity = EchoMuseRuntime.deviceIdentity(null, null, null)
        assertEquals("Android Device", identity.displayName)
        assertEquals("android-device", identity.modelId)
    }

    @Test fun descriptionCarriesIdentityAndMatchingGuide() {
        val echo = EchoMuseRuntime.buildDeviceDescription(
            "node",
            EchoMuseRuntime.deviceIdentity("Amzn", "Echo Show 5", "checkers"),
        )
        assertEquals("Echo Show 5", echo.displayName)
        assertEquals("Amazon Echo Show 5 2nd Gen", echo.modelName)
        assertTrue(echo.guide.startsWith("# Amazon Echo Show 5 (2nd Gen)"))

        val phone = EchoMuseRuntime.buildDeviceDescription(
            "node",
            EchoMuseRuntime.deviceIdentity("OPPO", "CPH2199", "OP4F2BL1"),
        )
        assertEquals("OPPO CPH2199", phone.displayName)
        assertEquals("OPPO CPH2199", phone.modelName)
        assertTrue(phone.guide.startsWith("# OPPO CPH2199"))
        assertTrue(phone.guide.contains("echomuse.health"))
        assertTrue(phone.guide.toByteArray(Charsets.UTF_8).size in 1..4096)
    }
}
