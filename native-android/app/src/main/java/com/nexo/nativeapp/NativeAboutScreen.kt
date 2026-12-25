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
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.foundation.shape.RoundedCornerShape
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
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp)) {
                Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Native Android VPN client", style = MaterialTheme.typography.titleLarge)
                    Text("App version: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
                    Text("Android API: ${Build.VERSION.SDK_INT}")
                    Text("Device release: ${Build.VERSION.RELEASE}")
                    Text("Native profile storage, import/export, encrypted migration, subscriptions and the Xray VPN runtime are included.")
                }
            }
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(24.dp)) {
                Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Beta readiness", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "The Native connection path is integrated, but production readiness is not yet accepted. Real-device traffic, DNS, IPv4/IPv6, routing, reconnect, lifecycle recovery and no-leak tests remain required.",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                    )
                    Text("This app contains no Flutter or Dart runtime. A successful APK build does not replace real-device network acceptance.", style = MaterialTheme.typography.bodyMedium)
                    Text("Native debug builds are not production releases. Do not use this page as proof of a secure tunnel.")
                }
            }
            Button(onClick = onBack) { Text("Back") }
        }
    }
}
