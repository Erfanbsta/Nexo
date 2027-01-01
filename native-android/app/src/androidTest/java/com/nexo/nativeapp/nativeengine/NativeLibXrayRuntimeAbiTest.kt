package com.nexo.nativeapp.nativeengine

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Device/emulator smoke test for the exact official libXray AAR packaged in the APK.
 * JVM fakes cannot prove gomobile class names, JNI loading or ABI packaging.
 */
@RunWith(AndroidJUnit4::class)
class NativeLibXrayRuntimeAbiTest {
    @Test
    fun packagedAarLoadsTheExpectedGomobileApiSurface() {
        val binding = Class.forName("libXray.LibXray")
        val dialerController = Class.forName("libXray.DialerController")

        assertEquals(3L, binding.getField("LibXrayAPIVersion").getLong(null))
        assertNotNull(binding.getMethod("invoke", String::class.java))
        assertNotNull(binding.getMethod("registerDialerController", dialerController))
        assertNotNull(binding.getMethod("registerListenerController", dialerController))
        assertNotNull(binding.getMethod("setDNS", dialerController, String::class.java))
        assertNotNull(binding.getMethod("resetDNS"))
        // Loading Seq initializes gomobile's native bridge and therefore exercises
        // the packaged libgojni.so rather than only inspecting classes.jar.
        assertNotNull(Class.forName("go.Seq"))
    }

    @Test
    fun packagedRuntimeReportsTheExactPinnedXrayCoreVersion() {
        val api = NativeLibXrayApi()

        assertEquals(NativeLibXrayApi.EXPECTED_XRAY_VERSION, api.xrayVersion())
        assertEquals(false, api.isRunning())
    }
}
