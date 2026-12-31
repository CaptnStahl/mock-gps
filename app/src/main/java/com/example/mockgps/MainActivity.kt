package com.example.mockgps

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.mockgps.ui.theme.MockGPSTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MockGPSTheme {
                MockLocationScreen()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MockLocationScreen() {
    val context = LocalContext.current

    var latitudeInput by rememberSaveable { mutableStateOf("52.5200") }
    var longitudeInput by rememberSaveable { mutableStateOf("13.4050") }
    var latitudeError by rememberSaveable { mutableStateOf<String?>(null) }
    var longitudeError by rememberSaveable { mutableStateOf<String?>(null) }
    var statusMessage by rememberSaveable { mutableStateOf("") }
    var isRunning by rememberSaveable { mutableStateOf(false) }
    var pendingStart by rememberSaveable { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        if (pendingStart) {
            pendingStart = false
            if (hasRequiredRuntimePermissions(context)) {
                val lat = latitudeInput.toDoubleOrNull()
                val lon = longitudeInput.toDoubleOrNull()
                if (lat != null && lon != null && isValidLatitude(lat) && isValidLongitude(lon)) {
                    MockLocationService.start(context, lat, lon)
                    isRunning = true
                    statusMessage = context.getString(R.string.status_running, lat, lon)
                }
            } else {
                Toast.makeText(
                    context,
                    context.getString(R.string.permission_denied),
                    Toast.LENGTH_LONG
                ).show()
                statusMessage = context.getString(R.string.permission_denied)
            }
        }
    }

    fun requestPermissionsAndStart(lat: Double, lon: Double) {
        val missing = missingRuntimePermissions(context)
        if (missing.isEmpty()) {
            MockLocationService.start(context, lat, lon)
            isRunning = true
            statusMessage = context.getString(R.string.status_running, lat, lon)
        } else {
            pendingStart = true
            permissionLauncher.launch(missing.toTypedArray())
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(text = stringResource(R.string.app_name)) },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(20.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.Top,
            horizontalAlignment = Alignment.Start
        ) {
            Text(
                text = stringResource(R.string.screen_description),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )

            Spacer(modifier = Modifier.height(20.dp))

            OutlinedTextField(
                value = latitudeInput,
                onValueChange = {
                    latitudeInput = it
                    latitudeError = null
                },
                label = { Text(stringResource(R.string.label_latitude)) },
                placeholder = { Text(stringResource(R.string.placeholder_latitude)) },
                singleLine = true,
                isError = latitudeError != null,
                supportingText = {
                    if (latitudeError != null) {
                        Text(latitudeError!!)
                    }
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(12.dp))

            OutlinedTextField(
                value = longitudeInput,
                onValueChange = {
                    longitudeInput = it
                    longitudeError = null
                },
                label = { Text(stringResource(R.string.label_longitude)) },
                placeholder = { Text(stringResource(R.string.placeholder_longitude)) },
                singleLine = true,
                isError = longitudeError != null,
                supportingText = {
                    if (longitudeError != null) {
                        Text(longitudeError!!)
                    }
                },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                modifier = Modifier.fillMaxWidth()
            )

            Spacer(modifier = Modifier.height(20.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Button(
                    onClick = {
                        val lat = latitudeInput.toDoubleOrNull()
                        val lon = longitudeInput.toDoubleOrNull()
                        var hasError = false

                        if (lat == null || !isValidLatitude(lat)) {
                            latitudeError = context.getString(R.string.error_invalid_latitude)
                            hasError = true
                        }
                        if (lon == null || !isValidLongitude(lon)) {
                            longitudeError = context.getString(R.string.error_invalid_longitude)
                            hasError = true
                        }
                        if (hasError) return@Button

                        requestPermissionsAndStart(lat!!, lon!!)
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.action_start))
                }

                OutlinedButton(
                    onClick = {
                        MockLocationService.stop(context)
                        isRunning = false
                        statusMessage = context.getString(R.string.status_stopped)
                    },
                    modifier = Modifier.weight(1f)
                ) {
                    Text(stringResource(R.string.action_stop))
                }
            }

            Spacer(modifier = Modifier.height(24.dp))

            Card(
                modifier = Modifier.fillMaxWidth(),
                colors = CardDefaults.cardColors(
                    containerColor = MaterialTheme.colorScheme.surfaceVariant
                )
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        text = stringResource(R.string.status_title),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = if (statusMessage.isNotBlank()) {
                            statusMessage
                        } else {
                            stringResource(R.string.status_idle)
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = if (isRunning) {
                            stringResource(R.string.status_indicator_running)
                        } else {
                            stringResource(R.string.status_indicator_stopped)
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = if (isRunning) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.outline
                        }
                    )
                }
            }

            Spacer(modifier = Modifier.height(16.dp))

            Text(
                text = stringResource(R.string.developer_options_hint),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

private fun isValidLatitude(value: Double): Boolean = value in -90.0..90.0

private fun isValidLongitude(value: Double): Boolean = value in -180.0..180.0

private fun requiredRuntimePermissions(): List<String> {
    val permissions = mutableListOf(
        Manifest.permission.ACCESS_FINE_LOCATION,
        Manifest.permission.ACCESS_COARSE_LOCATION
    )
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        permissions.add(Manifest.permission.POST_NOTIFICATIONS)
    }
    return permissions
}

private fun missingRuntimePermissions(context: Context): List<String> {
    return requiredRuntimePermissions().filter { permission ->
        ContextCompat.checkSelfPermission(context, permission) != PackageManager.PERMISSION_GRANTED
    }
}

private fun hasRequiredRuntimePermissions(context: Context): Boolean {
    return missingRuntimePermissions(context).isEmpty()
}
