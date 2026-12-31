package com.example.mockgps.ui

import android.Manifest
import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.mockgps.LocaleManager
import com.example.mockgps.MapTarget
import com.example.mockgps.MockGpsViewModel
import com.example.mockgps.MockLocationService
import com.example.mockgps.R
import com.example.mockgps.RouteStatus
import com.example.mockgps.ui.theme.AccentAmber
import com.example.mockgps.ui.theme.AccentGreen
import com.example.mockgps.ui.theme.AccentRed
import com.example.mockgps.ui.theme.OnSurfaceMuted

@Composable
fun CockpitScreen(viewModel: MockGpsViewModel) {
    val appContext = LocalAppContext.current
    val activityContext = LocalContext.current
    val activity = activityContext as? Activity

    var showOptions by rememberSaveable { mutableStateOf(false) }
    var latitudeInput by rememberSaveable { mutableStateOf("") }
    var longitudeInput by rememberSaveable { mutableStateOf("") }
    var inputError by rememberSaveable { mutableStateOf<String?>(null) }
    var pendingStart by rememberSaveable { mutableStateOf(false) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { _ ->
        if (pendingStart) {
            pendingStart = false
            if (viewModel.pointA != null) {
                viewModel.startSimulation()
            }
        }
    }

    // Progress + error updates coming from the foreground service.
    DisposableEffect(viewModel) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                when (intent?.action) {
                    MockLocationService.ACTION_PROGRESS_UPDATE -> {
                        val remaining = if (intent.hasExtra(MockLocationService.EXTRA_REMAINING_METERS)) {
                            intent.getDoubleExtra(MockLocationService.EXTRA_REMAINING_METERS, 0.0)
                        } else {
                            null
                        }
                        viewModel.onProgressUpdate(
                            percent = intent.getFloatExtra(MockLocationService.EXTRA_PROGRESS_PERCENT, 0f),
                            arrived = intent.getBooleanExtra(MockLocationService.EXTRA_ARRIVED, false),
                            remaining = remaining
                        )
                    }

                    MockLocationService.ACTION_MOCK_LOCATION_ERROR -> viewModel.onMockLocationError()
                }
            }
        }

        val filter = IntentFilter().apply {
            addAction(MockLocationService.ACTION_PROGRESS_UPDATE)
            addAction(MockLocationService.ACTION_MOCK_LOCATION_ERROR)
        }

        ContextCompat.registerReceiver(
            activityContext,
            receiver,
            filter,
            ContextCompat.RECEIVER_NOT_EXPORTED
        )

        onDispose {
            runCatching { activityContext.unregisterReceiver(receiver) }
        }
    }

    fun startSimulation() {
        val start = viewModel.pointA
        if (start == null) return

        val missing = missingRuntimePermissions(activityContext)
        if (missing.isEmpty()) {
            viewModel.startSimulation()
        } else {
            pendingStart = true
            permissionLauncher.launch(missing.toTypedArray())
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        OsmMap(
            pointA = viewModel.pointA,
            pointB = viewModel.pointB,
            route = viewModel.route,
            onMapTap = { point -> viewModel.setPoint(viewModel.mapTarget, point) },
            modifier = Modifier.fillMaxSize()
        )

        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            TopStatusBar(
                isRunning = viewModel.isRunning,
                showOptions = showOptions,
                onToggleOptions = { showOptions = !showOptions }
            )

            if (showOptions) {
                OptionsPanel(
                    viewModel = viewModel,
                    activity = activity,
                    latitudeInput = latitudeInput,
                    longitudeInput = longitudeInput,
                    inputError = inputError,
                    onLatitudeChange = {
                        latitudeInput = it
                        inputError = null
                    },
                    onLongitudeChange = {
                        longitudeInput = it
                        inputError = null
                    },
                    onApply = { target ->
                        val applied = viewModel.setManualPoint(
                            target = target,
                            latitudeText = latitudeInput,
                            longitudeText = longitudeInput
                        )
                        inputError = when {
                            applied -> null
                            latitudeInput.trim().replace(',', '.').toDoubleOrNull()
                                ?.let { it in -90.0..90.0 } != true ->
                                appContext.getString(R.string.error_invalid_latitude)
                            else -> appContext.getString(R.string.error_invalid_longitude)
                        }
                    }
                )
            }
        }

        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 16.dp)
        ) {
            BottomPanel(
                viewModel = viewModel,
                message = when {
                    viewModel.mockLocationError -> appContext.getString(R.string.permission_mock_denied)
                    viewModel.arrived -> appContext.getString(R.string.progress_arrived)
                    else -> null
                },
                onStart = { startSimulation() },
                onStop = { viewModel.stopSimulation() }
            )
        }
    }
}

@Composable
private fun TopStatusBar(
    isRunning: Boolean,
    showOptions: Boolean,
    onToggleOptions: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 6.dp,
        shadowElevation = 10.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            StatusBadge(active = isRunning)

            Spacer(modifier = Modifier.width(12.dp))

            LanguageToggle()

            Spacer(modifier = Modifier.weight(1f))

            IconButton(onClick = onToggleOptions) {
                Icon(
                    imageVector = Icons.Default.Settings,
                    contentDescription = L(R.string.header_toggle_options),
                    tint = if (showOptions) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
        }
    }
}

@Composable
private fun StatusBadge(active: Boolean) {
    val label = if (active) {
        L(R.string.status_badge_active)
    } else {
        L(R.string.status_badge_ready)
    }
    val color = if (active) AccentGreen else OnSurfaceMuted

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.15f))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(9.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
            text = label,
            color = color,
            fontSize = 13.sp,
            fontWeight = FontWeight.SemiBold
        )
    }
}

@Composable
private fun LanguageToggle() {
    val context = LocalAppContext.current
    val language by LocaleManager.language.collectAsStateWithLifecycle()
    val effective = LocaleManager.effectiveLanguage(context)

    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        LanguagePill(
            label = "DE",
            selected = effective == LocaleManager.LANGUAGE_GERMAN,
            onClick = { LocaleManager.setLanguage(context, LocaleManager.LANGUAGE_GERMAN) }
        )
        LanguagePill(
            label = "EN",
            selected = effective == LocaleManager.LANGUAGE_ENGLISH,
            onClick = { LocaleManager.setLanguage(context, LocaleManager.LANGUAGE_ENGLISH) }
        )
    }
}

@Composable
private fun LanguagePill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    val backgroundColor = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        Color.Transparent
    }
    val contentColor = if (selected) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(backgroundColor)
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Text(
            text = label,
            color = contentColor,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}

@Composable
private fun OptionsPanel(
    viewModel: MockGpsViewModel,
    activity: Activity?,
    latitudeInput: String,
    longitudeInput: String,
    inputError: String?,
    onLatitudeChange: (String) -> Unit,
    onLongitudeChange: (String) -> Unit,
    onApply: (MapTarget) -> Unit
) {
    val context = LocalAppContext.current

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 6.dp,
        shadowElevation = 10.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp)
                .verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text(
                text = L(R.string.manual_coordinates),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = latitudeInput,
                    onValueChange = onLatitudeChange,
                    label = { Text(L(R.string.label_latitude)) },
                    singleLine = true,
                    isError = inputError != null,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = longitudeInput,
                    onValueChange = onLongitudeChange,
                    label = { Text(L(R.string.label_longitude)) },
                    singleLine = true,
                    isError = inputError != null,
                    modifier = Modifier.weight(1f)
                )
            }

            if (inputError != null) {
                Text(
                    text = inputError,
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedButton(
                    onClick = { onApply(MapTarget.A) },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Place, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(L(R.string.apply_to_a))
                }
                OutlinedButton(
                    onClick = { onApply(MapTarget.B) },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.LocationOn, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(L(R.string.apply_to_b))
                }
            }

            BatteryOptimizationRow(context = context, activity = activity)

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.Info,
                    contentDescription = null,
                    tint = OnSurfaceMuted,
                    modifier = Modifier.size(18.dp)
                )
                Text(
                    text = L(R.string.developer_options_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = OnSurfaceMuted
                )
            }
        }
    }
}

@Composable
private fun BatteryOptimizationRow(context: Context, activity: Activity?) {
    val powerManager = remember(context) {
        context.getSystemService(Context.POWER_SERVICE) as PowerManager
    }
    var ignoring by remember {
        mutableStateOf(runCatching { powerManager.isIgnoringBatteryOptimizations(context.packageName) }.getOrDefault(false))
    }

    LaunchedEffect(Unit) {
        ignoring = runCatching {
            powerManager.isIgnoringBatteryOptimizations(context.packageName)
        }.getOrDefault(false)
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            text = L(R.string.battery_title),
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            text = L(R.string.battery_description),
            style = MaterialTheme.typography.bodySmall,
            color = OnSurfaceMuted
        )

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(9.dp)
                    .clip(CircleShape)
                    .background(if (ignoring) AccentGreen else AccentAmber)
            )
            Text(
                text = L(
                    if (ignoring) R.string.battery_status_ignored else R.string.battery_status_active
                ),
                style = MaterialTheme.typography.bodyMedium,
                color = if (ignoring) AccentGreen else AccentAmber
            )
        }

        OutlinedButton(
            onClick = {
                val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                    data = Uri.parse("package:${context.packageName}")
                }
                val started = runCatching {
                    if (activity != null) {
                        activity.startActivity(intent)
                    } else {
                        context.startActivity(
                            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                        )
                    }
                    true
                }.getOrDefault(false)

                if (!started) {
                    runCatching {
                        val fallback = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                        if (activity != null) {
                            activity.startActivity(fallback)
                        } else {
                            context.startActivity(fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                        }
                    }
                }
            },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(L(R.string.battery_request))
        }
    }
}

@Composable
private fun BottomPanel(
    viewModel: MockGpsViewModel,
    message: String?,
    onStart: () -> Unit,
    onStop: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 8.dp,
        shadowElevation = 14.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            PointSelector(viewModel = viewModel)

            SpeedSlider(
                speedKmh = viewModel.speedKmh,
                onSpeedChange = viewModel::setSpeed
            )

            RouteStatusRow(viewModel = viewModel)

            if (viewModel.isRunning) {
                ProgressSection(viewModel = viewModel)
            }

            if (message != null) {
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodySmall,
                    color = if (viewModel.mockLocationError) AccentRed else AccentGreen
                )
            }

            if (viewModel.isRunning) {
                Button(
                    onClick = onStop,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp),
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = AccentRed,
                        contentColor = Color.Black
                    )
                ) {
                    Icon(Icons.Default.Close, contentDescription = null)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = L(R.string.action_stop),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            } else {
                Button(
                    onClick = onStart,
                    enabled = viewModel.pointA != null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(56.dp),
                    shape = RoundedCornerShape(18.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    )
                ) {
                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = L(
                            if (viewModel.pointB != null) {
                                R.string.action_start_route
                            } else {
                                R.string.action_start_fixed
                            }
                        ),
                        fontSize = 18.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

@Composable
private fun PointSelector(viewModel: MockGpsViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MapTargetPill(
                label = L(R.string.map_mode_set_a),
                selected = viewModel.mapTarget == MapTarget.A,
                onClick = { viewModel.selectMapTarget(MapTarget.A) },
                modifier = Modifier.weight(1f)
            )
            MapTargetPill(
                label = L(R.string.map_mode_set_b),
                selected = viewModel.mapTarget == MapTarget.B,
                onClick = { viewModel.selectMapTarget(MapTarget.B) },
                modifier = Modifier.weight(1f)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            PointChip(
                title = L(R.string.point_a),
                coordinate = viewModel.pointA?.let {
                    L(R.string.map_point_a_set, it.latitude, it.longitude)
                } ?: L(R.string.map_point_unset),
                icon = Icons.Default.Place,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.weight(1f),
                onClear = { viewModel.clearPoint(MapTarget.A) }
            )
            PointChip(
                title = L(R.string.point_b),
                coordinate = viewModel.pointB?.let {
                    L(R.string.map_point_b_set, it.latitude, it.longitude)
                } ?: L(R.string.map_point_unset),
                icon = Icons.Default.LocationOn,
                tint = AccentGreen,
                modifier = Modifier.weight(1f),
                onClear = { viewModel.clearPoint(MapTarget.B) }
            )
        }

        Text(
            text = L(
                if (viewModel.mapTarget == MapTarget.A) {
                    R.string.map_hint_tap_a
                } else {
                    R.string.map_hint_tap_b
                }
            ),
            style = MaterialTheme.typography.bodySmall,
            color = OnSurfaceMuted
        )
    }
}

@Composable
private fun MapTargetPill(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val backgroundColor = if (selected) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
    } else {
        Color.Transparent
    }
    val contentColor = if (selected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .background(backgroundColor)
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = contentColor,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}

@Composable
private fun PointChip(
    title: String,
    coordinate: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: Color,
    modifier: Modifier = Modifier,
    onClear: () -> Unit
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        tonalElevation = 2.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(20.dp)
            )
            Spacer(modifier = Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.labelMedium,
                    color = OnSurfaceMuted
                )
                Text(
                    text = coordinate,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1
                )
            }
            IconButton(onClick = onClear, modifier = Modifier.size(28.dp)) {
                Icon(
                    imageVector = Icons.Default.Close,
                    contentDescription = L(R.string.clear_points),
                    tint = OnSurfaceMuted,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
    }
}

@Composable
private fun SpeedSlider(
    speedKmh: Float,
    onSpeedChange: (Float) -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = L(R.string.speed_label),
                style = MaterialTheme.typography.labelLarge,
                color = OnSurfaceMuted
            )
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = L(R.string.speed_value, speedKmh),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
        }

        Slider(
            value = speedKmh,
            onValueChange = onSpeedChange,
            valueRange = 5f..120f,
            steps = 114
        )

        Text(
            text = L(R.string.speed_range),
            style = MaterialTheme.typography.bodySmall,
            color = OnSurfaceMuted
        )
    }
}

@Composable
private fun RouteStatusRow(viewModel: MockGpsViewModel) {
    val text = when (viewModel.routeStatus) {
        RouteStatus.LOADING -> L(R.string.map_route_loading)
        RouteStatus.STREET_ROUTE -> viewModel.route?.distanceMeters?.let {
            L(R.string.map_route_distance, it / 1000.0)
        }
        RouteStatus.DIRECT_LINE -> L(R.string.map_route_fallback)
        RouteStatus.ERROR -> L(R.string.map_route_error)
        RouteStatus.IDLE -> null
    }

    if (text != null) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (viewModel.routeStatus == RouteStatus.LOADING) {
                CircularProgressIndicator(
                    modifier = Modifier.size(16.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.primary
                )
            } else {
                Icon(
                    imageVector = Icons.Default.Refresh,
                    contentDescription = null,
                    tint = OnSurfaceMuted,
                    modifier = Modifier.size(16.dp)
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceMuted
            )
        }
    }
}

@Composable
private fun ProgressSection(viewModel: MockGpsViewModel) {
    val progress = (viewModel.progressPercent / 100f).coerceIn(0f, 1f)
    val remainingKm = viewModel.remainingMeters?.let { it / 1000.0 }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = L(R.string.progress_label),
                style = MaterialTheme.typography.labelLarge,
                color = OnSurfaceMuted
            )
            Spacer(modifier = Modifier.weight(1f))
            Text(
                text = L(R.string.progress_value, viewModel.progressPercent),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
        }

        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(50)),
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.surfaceVariant
        )

        if (remainingKm != null) {
            Text(
                text = L(R.string.progress_remaining, remainingKm),
                style = MaterialTheme.typography.bodySmall,
                color = OnSurfaceMuted
            )
        }
    }
}

private fun missingRuntimePermissions(context: Context): List<String> {
    val permissions = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        permissions.add(Manifest.permission.POST_NOTIFICATIONS)
    }

    return permissions.filter {
        ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
    }
}
