package com.nexo.nativeapp

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.selection.toggleable
import androidx.compose.ui.semantics.Role
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.TextButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalContext
import android.content.Intent
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import com.nexo.nativeapp.data.AppPreferencesRepository
import com.nexo.nativeapp.data.NativeNetworkPreferences
import com.nexo.nativeapp.nativeengine.NativeXrayDnsPolicy
import com.nexo.nativeapp.nativeengine.NativeXrayRoutingPolicy
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch

/**
 * Editable Native DNS, routing, split-tunnel and subscription preferences.
 * Package exclusions and the selected DNS resolver are applied to the next Native
 * session. User-entered routing rules remain persisted until their Xray semantics
 * and live-network behavior are validated.
 */
@Composable
fun NativeNetworkSettingsScreen(
    preferences: AppPreferencesRepository,
    onBack: () -> Unit,
) {
    val dnsMode by preferences.migratedDnsMode.collectAsState(initial = null)
    val routingRules by preferences.migratedRoutingRules.collectAsState(initial = null)
    val customDns by preferences.migratedCustomDns.collectAsState(initial = "" to "")
    val networkPreferences by preferences.nativeNetworkPreferences.collectAsState(
        initial = NativeNetworkPreferences(null, null, null, null),
    )
    val blockedApps by preferences.blockedApplications.collectAsState(initial = emptyList())
    val userAgent by preferences.migratedSubscriptionUserAgent.collectAsState(initial = null)
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val launchableApps by produceState(initialValue = emptyList<Pair<String, String>>(), key1 = context) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                context.packageManager.queryIntentActivities(
                    Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER),
                    0,
                ).mapNotNull { resolve ->
                    val packageName = resolve.activityInfo?.packageName ?: return@mapNotNull null
                    if (packageName == context.packageName) return@mapNotNull null
                    packageName to resolve.loadLabel(context.packageManager).toString()
                }.distinctBy { it.first }.sortedBy { it.second.lowercase() }
            }.getOrDefault(emptyList())
        }
    }
    var appPickerOpen by remember { mutableStateOf(false) }
    var appSearchQuery by remember { mutableStateOf("") }
    val dnsOptions = listOf("profile" to "Profile default", "cloudflare" to "Cloudflare", "google" to "Google", "quad9" to "Quad9", "custom" to "Custom DoH")
    var dnsValue by remember(dnsMode) { mutableStateOf(dnsOptions.firstOrNull { it.first == dnsMode }?.first ?: "profile") }
    var dnsMenuExpanded by remember { mutableStateOf(false) }
    var rulesValue by remember(routingRules) { mutableStateOf(routingRules.orEmpty()) }
    var endpointValue by remember(customDns.first) { mutableStateOf(customDns.first) }
    var bootstrapValue by remember(customDns.second) { mutableStateOf(customDns.second) }
    var blockedValue by remember(blockedApps) { mutableStateOf(blockedApps.joinToString("\n")) }
    var userAgentValue by remember(userAgent) { mutableStateOf(userAgent.orEmpty()) }
    var status by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    if (appPickerOpen) {
        val selected = blockedValue.lineSequence().map(String::trim).filter(String::isNotEmpty).toSet()
        AlertDialog(
            onDismissRequest = { if (!busy) appPickerOpen = false },
            title = { Text("Exclude installed apps") },
            text = {
                if (launchableApps.isEmpty()) {
                    Text("No launchable apps could be listed. You can still enter package names manually.")
                } else {
                    Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                        TextField(
                            value = appSearchQuery,
                            onValueChange = { appSearchQuery = it.take(100) },
                            label = { Text("Search apps") },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            enabled = !busy,
                        )
                        if (selected.size >= 256) Text("Maximum of 256 excluded apps reached.", style = MaterialTheme.typography.bodySmall)
                        launchableApps.filter { (packageName, label) ->
                            appSearchQuery.isBlank() || label.contains(appSearchQuery, ignoreCase = true) ||
                                packageName.contains(appSearchQuery, ignoreCase = true)
                        }.forEach { (packageName, label) ->
                            Row(
                                Modifier.fillMaxWidth()
                                    .toggleable(
                                        value = packageName in selected,
                                        enabled = !busy,
                                        role = Role.Checkbox,
                                        onValueChange = { checked ->
                                            blockedValue = updateExcludedPackageNames(blockedValue, packageName, checked)
                                        },
                                    )
                                    .padding(vertical = 4.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Checkbox(checked = packageName in selected, onCheckedChange = null)
                                Column(Modifier.weight(1f)) {
                                    Text(label, style = MaterialTheme.typography.bodyMedium)
                                    Text(packageName, style = MaterialTheme.typography.bodySmall)
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { appPickerOpen = false }) { Text("Done") } },
        )
    }

    Surface(Modifier.fillMaxSize(), color = androidx.compose.ui.graphics.Color.Transparent, contentColor = MaterialTheme.colorScheme.onBackground) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 18.dp, vertical = 20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Network settings", style = MaterialTheme.typography.headlineLarge)
            Text(
                "Native VPN is the only app runtime. Excluded apps are applied when a new tunnel starts. " +
                    "DNS resolver selection, including Custom DoH, is applied to the next Xray session. " +
                    "Custom Proxy/Direct/Block rules are applied to Native VPN traffic before imported profile rules. " +
                    "The subscription User-Agent is used for Native HTTPS source fetches.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp)) {
            Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("DNS", style = MaterialTheme.typography.titleLarge)
            Column {
                TextField(
                    value = dnsOptions.first { it.first == dnsValue }.second,
                    onValueChange = {},
                    readOnly = true,
                    label = { Text("Resolver mode") },
                    modifier = Modifier.fillMaxWidth(),
                )
                DropdownMenu(expanded = dnsMenuExpanded, onDismissRequest = { dnsMenuExpanded = false }) {
                    dnsOptions.forEach { (value, label) ->
                        DropdownMenuItem(
                            text = { Text(label) },
                            onClick = { dnsValue = value; dnsMenuExpanded = false },
                        )
                    }
                }
                Button(enabled = !busy, onClick = { dnsMenuExpanded = true }) { Text("Choose DNS mode") }
            }
            if (dnsValue == "custom") {
                Text("Custom DoH uses an HTTPS resolver URL. Its numeric bootstrap IP pins the resolver hostname before Xray starts.", style = MaterialTheme.typography.bodySmall)
            }
            TextField(endpointValue, { endpointValue = it.take(512) }, label = { Text("Custom DNS endpoint") }, modifier = Modifier.fillMaxWidth(), singleLine = true, enabled = !busy)
            TextField(bootstrapValue, { bootstrapValue = it.take(64) }, label = { Text("DNS bootstrap IP (max 64 characters)") }, modifier = Modifier.fillMaxWidth(), singleLine = true, enabled = !busy)
            }
            }

            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Routing rules", style = MaterialTheme.typography.titleLarge)
            if (networkPreferences.routingRulesUnreadable) {
                Text(
                    "Saved routing rules could not be decrypted. Replace or clear this field before connecting; Native will fail closed until then.",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Text(
                "One rule per line: domain:example.com => direct; ip:192.0.2.10 => proxy; cidr:10.0.0.0/8 => block; geoip:private => block; geosite:category-ads => block. Actions: proxy, direct, block. Rules affect Native VPN traffic only and run before imported profile rules.",
                style = MaterialTheme.typography.bodySmall,
            )
            TextField(rulesValue, { rulesValue = it.takeUtf8Bytes(64 * 1024) }, label = { Text("Custom Xray routing rules (max 64 KiB UTF-8)") }, modifier = Modifier.fillMaxWidth(), minLines = 5, enabled = !busy)
            }
            }

            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Split tunnelling", style = MaterialTheme.typography.titleLarge)
            Text("Package names excluded from the VPN, one Android package per line. Native validates the package-name format and maximum count.", style = MaterialTheme.typography.bodySmall)
            TextField(blockedValue, { blockedValue = it.takeUtf8Bytes(64 * 1024) }, label = { Text("Excluded applications (max 64 KiB UTF-8)") }, modifier = Modifier.fillMaxWidth(), minLines = 4, enabled = !busy)
            Button(enabled = !busy, onClick = { appSearchQuery = ""; appPickerOpen = true }) { Text("Choose installed apps") }
            Text("${blockedValue.lineSequence().count { it.isNotBlank() }} selected package entries", style = MaterialTheme.typography.bodySmall)
            }
            }

            Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp)) {
            Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Subscription", style = MaterialTheme.typography.titleLarge)
            TextField(userAgentValue, { userAgentValue = it.take(512) }, label = { Text("Subscription User-Agent") }, modifier = Modifier.fillMaxWidth(), singleLine = true, enabled = !busy)
            }
            }

            status?.let { Text(it, color = if (it.startsWith("Saved")) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.error) }
            Button(enabled = !busy, onClick = {
                val dnsToSave = dnsValue
                val rulesToSave = rulesValue
                val endpointToSave = endpointValue.trim()
                val bootstrapToSave = bootstrapValue.trim()
                val packagesToSave = blockedValue.lineSequence().map(String::trim).filter(String::isNotEmpty).toList()
                val userAgentToSave = userAgentValue.trim()
                val policyFailure = runCatching {
                    NativeXrayDnsPolicy.fromPreferences(
                        mode = dnsToSave,
                        customEndpoint = endpointToSave,
                        customBootstrap = bootstrapToSave,
                    )
                    NativeXrayRoutingPolicy.parse(rulesToSave)
                }.exceptionOrNull()
                if (policyFailure != null) {
                    status = policyFailure.message ?: "Native network policy is invalid."
                    return@Button
                }
                busy = true
                status = null
                scope.launch {
                    try {
                        withContext(Dispatchers.Default) {
                            preferences.saveNativeNetworkPreferences(
                                dnsMode = dnsToSave.trim().takeIf(String::isNotEmpty),
                                routingRules = rulesToSave.takeIf(String::isNotBlank),
                                customDnsEndpoint = endpointToSave.takeIf(String::isNotEmpty),
                                customDnsBootstrap = bootstrapToSave.takeIf(String::isNotEmpty),
                                blockedApplications = packagesToSave,
                                subscriptionUserAgent = userAgentToSave.takeIf(String::isNotEmpty),
                            )
                        }
                        status = "Saved Native settings. DNS, app exclusions and custom routing rules apply on the next connection."
                    } catch (failure: CancellationException) {
                        throw failure
                    } catch (failure: Exception) {
                        status = failure.message ?: "Could not save Native settings."
                    } finally {
                        busy = false
                    }
                }
            }) { Text(if (busy) "Saving…" else "Save Native network settings") }
            Button(enabled = !busy, onClick = onBack) { Text("Back") }
        }
    }
}

/** Truncate by encoded byte size without cutting a UTF-16 surrogate pair. */
internal fun String.takeUtf8Bytes(maxBytes: Int): String {
    require(maxBytes >= 0)
    var index = 0
    var byteCount = 0
    while (index < length) {
        val codePoint = codePointAt(index)
        val charCount = Character.charCount(codePoint)
        val encodedBytes = when {
            codePoint <= 0x7F -> 1
            codePoint <= 0x7FF -> 2
            codePoint <= 0xFFFF -> 3
            else -> 4
        }
        if (byteCount + encodedBytes > maxBytes) break
        byteCount += encodedBytes
        index += charCount
    }
    return substring(0, index)
}


/** Add or remove one package from the editable split-tunnel selection. */
internal fun updateExcludedPackageNames(currentText: String, packageName: String, checked: Boolean, maxCount: Int = 256): String {
    require(maxCount >= 0)
    val packages = currentText.lineSequence().map(String::trim).filter(String::isNotEmpty).toMutableSet()
    if (checked) {
        if (packageName !in packages && packages.size >= maxCount) return packages.sorted().joinToString("\n")
        packages.add(packageName)
    } else {
        packages.remove(packageName)
    }
    return packages.sorted().joinToString("\n")
}
