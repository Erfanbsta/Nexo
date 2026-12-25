package com.nexo.nativeapp.nativeengine

import android.content.ComponentName
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class NativeXrayVpnServiceManifestTest {
    @Test
    fun systemCanBindVpnServiceButBindingRemainsPermissionProtected() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val component = ComponentName(context, NativeXrayVpnService::class.java)
        val serviceInfo = context.packageManager.getServiceInfo(component, 0)

        assertTrue("Android must be able to bind the VpnService", serviceInfo.exported)
        assertEquals("android.permission.BIND_VPN_SERVICE", serviceInfo.permission)
    }
}
