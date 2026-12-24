package com.nexo.nativeapp

import android.os.Build
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Honest Native build/runtime readiness information; never implies a working VPN tunnel. */
@Composable
fun NativeAboutScreen(onBack: () -> Unit) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("About Nexo", style = MaterialTheme.typography.headlineLarge)
            Text("Native Android preparation build", style = MaterialTheme.typography.titleMedium)
            Text("App version: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            Text("Android API: ${Build.VERSION.SDK_INT}")
            Text("Device release: ${Build.VERSION.RELEASE}")
            Text("Native profile storage, import/export, settings and migration tools are available for preparation.")
            Text(
                "VPN readiness: not production-ready. Native Xray-to-TUN startup, authenticated traffic, " +
                    "DNS/routing policy application, reconnect and no-leak behavior have not passed acceptance.",
                color = MaterialTheme.colorScheme.error,
                style = MaterialTheme.typography.bodyMedium,
            )
            Text(
                "The existing Flutter VPN remains the sole active tunnel owner. This build does not start " +
                    "a second VPN service and does not switch connection ownership.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Text("Native debug builds are not production releases. Do not use this page as proof of a secure tunnel.")
            Button(onClick = onBack) { Text("Back") }
        }
    }
}
