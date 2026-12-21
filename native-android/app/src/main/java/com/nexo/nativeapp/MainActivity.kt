package com.nexo.nativeapp
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            NexoNativeTheme {
                val navController = rememberNavController()
                Scaffold { padding ->
                    NavHost(navController, startDestination = "home", modifier = Modifier.padding(padding)) {
                        composable("home") {
                            FoundationScreen("Nexo", "Native Android foundation",
                                "Kotlin + Compose shell is isolated from the current Flutter app. VPN runtime and profile migration arrive in later phases.",
                                { navController.navigate("settings") })
                        }
                        composable("settings") {
                            FoundationScreen("Settings", "Native preferences foundation",
                                "Theme and app preferences will be wired to DataStore as native features migrate.",
                                { navController.popBackStack() })
                        }
                    }
                }
            }
        }
    }
}
@Composable
private fun FoundationScreen(title: String, subtitle: String, detail: String, onNavigate: () -> Unit) {
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
        Column(Modifier.padding(horizontal = 24.dp, vertical = 32.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(title, style = MaterialTheme.typography.headlineLarge)
            Text(subtitle, style = MaterialTheme.typography.titleMedium)
            Text(detail, style = MaterialTheme.typography.bodyLarge)
            Button(onClick = onNavigate) {
                Text(if (title == "Nexo") "Open Settings" else "Back to Home")
            }
        }
    }
}
@Composable
private fun NexoNativeTheme(content: @Composable () -> Unit) {
    MaterialTheme(content = content)
}
