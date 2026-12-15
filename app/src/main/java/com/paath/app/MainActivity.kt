package com.paath.app

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.paath.app.ui.PaathApp

private val REQUIRED_PERMISSIONS = arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)

private val PaathColors = lightColorScheme(
    primary = Color(0xFF1F4E9C),
    secondary = Color(0xFFE07A1F),
)

class MainActivity : ComponentActivity() {

    private val viewModel: ReadingViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // The UI is always light, so keep dark system-bar icons even when the phone is in dark mode.
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
        )
        setContent {
            MaterialTheme(colorScheme = PaathColors) {
                Surface(Modifier.fillMaxSize()) {
                    var granted by remember { mutableStateOf(hasPermissions()) }
                    val launcher = rememberLauncherForActivityResult(
                        ActivityResultContracts.RequestMultiplePermissions(),
                    ) { results -> granted = results.values.all { it } }
                    LaunchedEffect(Unit) { if (!granted) launcher.launch(REQUIRED_PERMISSIONS) }

                    if (granted) {
                        val state by viewModel.state.collectAsStateWithLifecycle()
                        PaathApp(state, viewModel::onEvent)
                    } else {
                        PermissionRequest { launcher.launch(REQUIRED_PERMISSIONS) }
                    }
                }
            }
        }
    }

    /** Stop listening when the app leaves the screen; Android silences background microphones anyway. */
    override fun onStop() {
        viewModel.onEvent(ReadingEvent.StopReading)
        super.onStop()
    }

    private fun hasPermissions(): Boolean = REQUIRED_PERMISSIONS.all {
        ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
    }
}

@Composable
private fun PermissionRequest(onRequest: () -> Unit) {
    Column(
        Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(
            "Paath needs the camera to read the page and the microphone to listen to the reader. " +
                "Everything stays on this phone.",
            style = MaterialTheme.typography.bodyLarge,
        )
        Button(onClick = onRequest) { Text("Allow camera and microphone") }
    }
}
