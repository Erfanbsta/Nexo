package com.nexo.nativeapp

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.nexo.nativeapp.data.ThemePreference
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val container by lazy { (application as NexoNativeApplication).container }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val theme by container.preferencesRepository.theme.collectAsState(initial = ThemePreference.SYSTEM)
            NexoNativeTheme(theme) {
                val navController = rememberNavController()
                Scaffold { padding ->
                    NavHost(navController, startDestination = "home", modifier = Modifier.padding(padding)) {
                        composable("home") {
                            HomeScreen(profiles = container.profileRepository.observeProfiles(), onOpenSettings = { navController.navigate("settings") })
                        }
                        composable("settings") {
                            NativeSettingsScreen(
                                preferences = container.preferencesRepository,
                                onBack = { navController.popBackStack() },
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HomeScreen(profiles: kotlinx.coroutines.flow.Flow<List<com.nexo.nativeapp.domain.ProfileReference>>, onOpenSettings: () -> Unit) {
    val profileList by profiles.collectAsState(initial = emptyList())
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.padding(horizontal = 24.dp, vertical = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text("Nexo", style = MaterialTheme.typography.headlineLarge)
            Text("Native Android migration", style = MaterialTheme.typography.titleMedium)
            Text("Saved native profiles: " + profileList.size, style = MaterialTheme.typography.titleMedium)
            if (profileList.isEmpty()) Text("No native profiles yet. Profile import and migration UI are still pending.")
            else profileList.forEach { profile -> Text(profile.displayName, style = MaterialTheme.typography.bodyLarge) }
            Text(
                "Native profile and VPN features are still under development. " +
                    "Your existing Flutter VPN remains the active connection owner.",
                style = MaterialTheme.typography.bodyLarge,
            )
            Button(onClick = onOpenSettings) { Text("Settings") }
        }
    }
}

@Composable
private fun NativeSettingsScreen(
    preferences: com.nexo.nativeapp.data.AppPreferencesRepository,
    onBack: () -> Unit,
) {
    val theme by preferences.theme.collectAsState(initial = ThemePreference.SYSTEM)
    val hapticsEnabled by preferences.hapticsEnabled.collectAsState(initial = true)
    val scope = rememberCoroutineScope()

    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(
            Modifier.padding(horizontal = 24.dp, vertical = 32.dp),
            verticalArrangement = Arrangement.spacedBy(20.dp),
        ) {
            Text("Settings", style = MaterialTheme.typography.headlineLarge)
            Text("Appearance", style = MaterialTheme.typography.titleMedium)
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                ThemePreference.entries.forEach { option ->
                    Row(
                        Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.Start,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(
                            selected = theme == option,
                            onClick = { scope.launch { preferences.setTheme(option) } },
                        )
                        Text(option.name.lowercase().replaceFirstChar { it.uppercase() })
                    }
                }
            }
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Haptic feedback", style = MaterialTheme.typography.titleMedium)
                    Text("Enable vibration feedback for supported actions.", style = MaterialTheme.typography.bodySmall)
                }
                Switch(
                    checked = hapticsEnabled,
                    onCheckedChange = { enabled -> scope.launch { preferences.setHapticsEnabled(enabled) } },
                )
            }
            Text(
                "VPN engine, DNS, routing, and profile controls are not yet migrated to Native.",
                style = MaterialTheme.typography.bodyMedium,
            )
            Button(onClick = onBack) { Text("Back") }
        }
    }
}

@Composable
private fun NexoNativeTheme(
    preference: ThemePreference,
    content: @Composable () -> Unit,
) {
    val dark = when (preference) {
        ThemePreference.DARK -> true
        ThemePreference.LIGHT -> false
        ThemePreference.SYSTEM -> androidx.compose.foundation.isSystemInDarkTheme()
    }
    MaterialTheme(
        colorScheme = if (dark) androidx.compose.material3.darkColorScheme()
        else androidx.compose.material3.lightColorScheme(),
        content = content,
    )
}
