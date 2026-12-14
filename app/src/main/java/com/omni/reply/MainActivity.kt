package com.omni.reply

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= 33) requestPermissions(arrayOf("android.permission.POST_NOTIFICATIONS"), 1)
        val s = Store(this)
        setContent {
            MaterialTheme(darkColorScheme(primary = Color(0xFF4DE1FF), background = Color(0xFF07111F))) {
                Surface(Modifier.fillMaxSize()) { Home(s) }
            }
        }
    }

    @Composable
    private fun Home(s: Store) {
        var on by remember { mutableStateOf(s.enabled) }
        var log by remember { mutableStateOf(s["log"]) }
        LaunchedEffect(Unit) { while (true) { on = s.enabled; log = s["log"]; delay(1500) } }
        Column(
            Modifier.safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("Omni-Reply", style = MaterialTheme.typography.headlineMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Switch(on, { on = it; s.enabled = it })
                Text(if (on) "Auto-reply is on" else "Auto-reply is off")
            }
            Button({ startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS)) }) { Text("Allow notification access") }
            OutlinedButton({ startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)) }) { Text("Stop battery optimization") }
            Field(s, "key", "OpenRouter API key")
            Field(s, "style", "Paste 10–20 of your own messages")
            Field(s, "facts", "Facts (free after 6 PM…)")
            Field(s, "away", "Offline reply")
            Text("Activity", style = MaterialTheme.typography.titleMedium)
            Text(log.ifBlank { "Replies will show here." })
        }
    }

    @Composable
    private fun Field(s: Store, key: String, label: String) {
        var value by remember { mutableStateOf(s[key]) }
        OutlinedTextField(value, { value = it; s[key] = it }, Modifier.fillMaxWidth(), label = { Text(label) })
    }
}
