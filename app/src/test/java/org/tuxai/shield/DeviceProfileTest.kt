package org.tuxai.shield

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.tuxai.shield.adb.DeviceProfile

class DeviceProfileTest {
    private fun profile(
        manufacturer: String,
        miui: String? = null,
        hyperOs: String? = null,
        region: String? = null,
    ) = DeviceProfile(
        manufacturer = manufacturer,
        model = "K60 Ultra",
        androidRelease = "16",
        miuiVersionName = miui,
        hyperOsVersionName = hyperOs,
        region = region,
    )

    @Test
    fun brandGateOnlyAllowsXiaomiFamily() {
        assertTrue(profile("Xiaomi").isXiaomiBrand)
        assertTrue(profile("Redmi").isXiaomiBrand)
        assertTrue(profile("POCO").isXiaomiBrand)
        assertTrue(profile("xiaomi").isXiaomiBrand)
        assertFalse(profile("samsung").isXiaomiBrand)
        assertFalse(profile("HUAWEI").isXiaomiBrand)
    }

    @Test
    fun versionLabelAndKnownFlag() {
        assertEquals("HyperOS 2.0", profile("Xiaomi", hyperOs = "OS2.0").versionLabel)
        assertTrue(profile("Xiaomi", hyperOs = "OS2.0").versionKnown)
        assertEquals("MIUI V14.0.5.0", profile("Xiaomi", miui = "V14.0.5.0").versionLabel)
        assertEquals("版本未识别", profile("Xiaomi").versionLabel)
        assertFalse(profile("Xiaomi").versionKnown)
    }

    @Test
    fun regionKeySeparatesChinaAndGlobal() {
        assertEquals("cn", profile("Xiaomi", region = "CN").regionKey)
        assertEquals("global", profile("Xiaomi", region = "GL").regionKey)
        assertEquals("global", profile("Xiaomi", region = "IN").regionKey)
        assertNull(profile("Xiaomi").regionKey)
        assertEquals("中国版", profile("Xiaomi", region = "CN").regionLabel)
    }
}
