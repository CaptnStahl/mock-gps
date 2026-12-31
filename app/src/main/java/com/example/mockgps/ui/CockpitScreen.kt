package com.example.mockgps.ui

import android.Manifest
import android.app.Activity
import android.app.AppOpsManager
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.view.HapticFeedbackConstants
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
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
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DirectionsBike
import androidx.compose.material.icons.filled.DirectionsCar
import androidx.compose.material.icons.filled.DirectionsWalk
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.LocationOn
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Map
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Repeat
import androidx.compose.material.icons.filled.Route
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.mockgps.AppMode
import com.example.mockgps.GpsPoint
import com.example.mockgps.HistoryEntry
import com.example.mockgps.LocaleManager
import com.example.mockgps.LocationHelper
import com.example.mockgps.MapStyle
import com.example.mockgps.MapTarget
import com.example.mockgps.MockGpsViewModel
import com.example.mockgps.MockLocationService
import com.example.mockgps.R
import com.example.mockgps.RepeatMode
import com.example.mockgps.RouteStatus
import com.example.mockgps.SearchStatus
import com.example.mockgps.ui.theme.AccentAmber
import com.example.mockgps.ui.theme.AccentGreen
import com.example.mockgps.ui.theme.AccentRed
import com.example.mockgps.ui.theme.OnSurfaceMuted
import kotlinx.coroutines.launch

private const val COLLAPSED_SHEET_DP = 148
private const val EXPANDED_SHEET_FRACTION = 0.64f
private const val MAX_EXPANDED_SHEET_DP = 620
private const val SHEET_DRAG_THRESHOLD_PX = 60f

@Composable
fun CockpitScreen(viewModel: MockGpsViewModel) {
    val appContext = LocalAppContext.current
    val activityContext = LocalContext.current
    val activity = activityContext as? Activity
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val keyboardController = LocalSoftwareKeyboardController.current

    var sheetExpanded by rememberSaveable { mutableStateOf(true) }
    var showSettings by rememberSaveable { mutableStateOf(false) }
    var searchOpen by rememberSaveable { mutableStateOf(false) }
    var searchText by rememberSaveable { mutableStateOf(TextFieldValue("")) }
    var infoDontShowAgain by rememberSaveable { mutableStateOf(false) }
    var favoriteNameDialogPoint by remember { mutableStateOf<GpsPoint?>(null) }
    var favoriteNameInput by rememberSaveable { mutableStateOf("") }
    var manualLat by rememberSaveable { mutableStateOf("") }
    var manualLon by rememberSaveable { mutableStateOf("") }
    var manualError by rememberSaveable { mutableStateOf<String?>(null) }
    var selectedListTab by rememberSaveable { mutableStateOf(0) }
    var pendingStart by rememberSaveable { mutableStateOf(false) }
    var isMapReady by remember { mutableStateOf(false) }
    var hasLocationPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(
                activityContext,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        )
    }
    var hasNotificationPermission by remember {
        mutableStateOf(
            Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(
                    activityContext,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
        )
    }
    var mockAppSelected by remember { mutableStateOf(isMockLocationAppSelected(activityContext)) }

    val permissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        hasLocationPermission = results[Manifest.permission.ACCESS_FINE_LOCATION] == true ||
            ContextCompat.checkSelfPermission(
                activityContext,
                Manifest.permission.ACCESS_FINE_LOCATION
            ) == PackageManager.PERMISSION_GRANTED
        hasNotificationPermission = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            results[Manifest.permission.POST_NOTIFICATIONS] == true ||
            ContextCompat.checkSelfPermission(
                activityContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED

        if (pendingStart) {
            pendingStart = false
            if (hasLocationPermission && isMockLocationAppSelected(activityContext)) {
                viewModel.startSimulation()
            }
        }
    }

    val language by LocaleManager.language.collectAsStateWithLifecycle()
    LaunchedEffect(language, activityContext) {
        hasLocationPermission = ContextCompat.checkSelfPermission(
            activityContext,
            Manifest.permission.ACCESS_FINE_LOCATION
        ) == PackageManager.PERMISSION_GRANTED
        hasNotificationPermission = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(
                activityContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        mockAppSelected = isMockLocationAppSelected(activityContext)
    }

    // Show the info popup on first open of the active mode.
    LaunchedEffect(Unit) {
        viewModel.selectMode(viewModel.mode)
    }

    // Service progress, arrival and mock-location failure broadcasts.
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
                        val eta = if (intent.hasExtra(MockLocationService.EXTRA_ETA_SECONDS)) {
                            intent.getLongExtra(MockLocationService.EXTRA_ETA_SECONDS, 0L)
                        } else {
                            null
                        }
                        viewModel.onProgressUpdate(
                            percent = intent.getFloatExtra(MockLocationService.EXTRA_PROGRESS_PERCENT, 0f),
                            arrived = intent.getBooleanExtra(MockLocationService.EXTRA_ARRIVED, false),
                            remaining = remaining,
                            etaSeconds = eta,
                            paused = intent.getBooleanExtra(MockLocationService.EXTRA_PAUSED, false)
                        )
                    }

                    MockLocationService.ACTION_MOCK_LOCATION_ERROR -> {
                        mockAppSelected = false
                        viewModel.onMockLocationError()
                    }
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

    fun showToast(message: String) {
        Toast.makeText(appContext, message, Toast.LENGTH_SHORT).show()
    }

    fun checkGuardsBeforeStart(): Boolean {
        mockAppSelected = isMockLocationAppSelected(activityContext)
        val missing = missingRuntimePermissions(activityContext)
        return when {
            !hasLocationPermission || missing.contains(Manifest.permission.ACCESS_FINE_LOCATION) -> {
                pendingStart = true
                permissionLauncher.launch(missing.toTypedArray())
                false
            }
            !mockAppSelected -> {
                showToast(appContext.getString(R.string.permission_mock_missing))
                false
            }
            missing.isNotEmpty() -> {
                pendingStart = true
                permissionLauncher.launch(missing.toTypedArray())
                false
            }
            else -> true
        }
    }

    fun copyPoint(point: GpsPoint) {
        val text = "%.6f, %.6f".format(point.latitude, point.longitude)
        val clipboard = activityContext.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(appContext.getString(R.string.copy_coordinates), text))
        view.performHapticFeedback(
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                HapticFeedbackConstants.CONFIRM
            } else {
                HapticFeedbackConstants.KEYBOARD_TAP
            }
        )
        showToast(appContext.getString(R.string.coordinates_copied))
    }

    fun requestMyLocation() {
        if (!hasLocationPermission) {
            permissionLauncher.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION))
            return
        }
        scope.launch {
            val location = LocationHelper.currentLocation(activityContext)
            if (location != null) {
                val point = GpsPoint(location.latitude, location.longitude)
                if (point.isValid()) {
                    viewModel.focusOn(point, zoom = 15.5)
                } else {
                    showToast(appContext.getString(R.string.my_location_unavailable))
                }
            } else {
                showToast(appContext.getString(R.string.my_location_unavailable))
            }
        }
    }

    fun openDeveloperOptions() {
        val intents = listOf(
            Settings.ACTION_APPLICATION_DEVELOPMENT_SETTINGS,
            Settings.ACTION_SETTINGS
)
        for (action in intents) {
            val started = runCatching {
                val intent = Intent(action)
                if (activity != null) {
                    activity.startActivity(intent)
                } else {
                    activityContext.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                }
                true
            }.getOrDefault(false)
            if (started) break
        }
    }

    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        val density = androidx.compose.ui.platform.LocalDensity.current
        val expandedSheetHeight = (maxHeight * EXPANDED_SHEET_FRACTION)
            .coerceAtMost(MAX_EXPANDED_SHEET_DP.dp)
        val sheetHeight by animateDpAsState(
            targetValue = if (sheetExpanded) expandedSheetHeight else COLLAPSED_SHEET_DP.dp,
            label = "sheetHeight"
        )
        val bottomInsetPx = with(density) { sheetHeight.toPx().toInt() }

        RouteMap(
            mode = viewModel.mode,
            mapStyle = viewModel.mapStyle,
            singlePoint = viewModel.singlePoint,
            pointA = viewModel.pointA,
            pointB = viewModel.pointB,
            route = viewModel.route,
            cameraFocus = viewModel.cameraFocus,
            fitRouteEvent = viewModel.fitRouteEvent,
            bottomInsetPx = bottomInsetPx,
            onMapClick = { point ->
                viewModel.setMapPoint(point)
                if (viewModel.infoPopupMode == null) {
                    view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                }
            },
            onMarkerClick = { point -> copyPoint(point) },
            onMapReadyChanged = { isMapReady = it },
            modifier = Modifier.fillMaxSize()
        )

        // Top bar: status, language, settings, compact search.
        Column(
            modifier = Modifier
                .align(Alignment.TopCenter)
                .statusBarsPadding()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            TopBar(
                isRunning = viewModel.isRunning,
                isPaused = viewModel.isPaused,
                showSettings = showSettings,
                onToggleSettings = { showSettings = !showSettings },
                searchText = searchText,
                searchOpen = searchOpen,
                onSearchTextChange = { value ->
                    searchText = value
                    searchOpen = true
                    viewModel.onSearchQueryChange(value.text)
                },
                onClearSearch = {
                    searchText = TextFieldValue("")
                    viewModel.closeSearch()
                    keyboardController?.hide()
                },
                onCloseSearch = {
                    searchText = TextFieldValue("")
                    searchOpen = false
                    viewModel.closeSearch()
                    keyboardController?.hide()
                }
            )

            if (searchText.text.isNotBlank()) {
                SearchResultsCard(
                    viewModel = viewModel,
                    onSelect = { place ->
                        viewModel.selectSearchPlace(place)
                        searchText = TextFieldValue("")
                        searchOpen = false
                        keyboardController?.hide()
                    },
                    onSaveFavorite = { place ->
                        favoriteNameDialogPoint = place.point
                        favoriteNameInput = place.name
                    }
                )
            }
        }

        // Floating map actions (right side, above the sheet).
        if (isMapReady) {
            Column(
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(top = 128.dp, end = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                MapActionButton(
                    icon = Icons.Default.MyLocation,
                    label = L(R.string.my_location),
                    onClick = { requestMyLocation() }
                )
                if (viewModel.mode == AppMode.ROUTE) {
                    MapActionButton(
                        icon = Icons.Default.Route,
                        label = L(R.string.map_route_distance, (viewModel.route?.distanceMeters ?: 0.0) / 1000.0),
                        onClick = { viewModel.fitRoute() }
                    )
                }
            }
        }

        // Draggable bottom sheet.
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .navigationBarsPadding()
        ) {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(sheetHeight),
                shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh,
                tonalElevation = 8.dp,
                shadowElevation = 16.dp
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    SheetHandle(
                        expanded = sheetExpanded,
                        onToggle = { sheetExpanded = !sheetExpanded }
                    )

                    if (sheetExpanded) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .weight(1f)
                                .verticalScroll(rememberScrollState())
                                .padding(horizontal = 16.dp, vertical = 4.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            ModeSwitch(
                                mode = viewModel.mode,
                                onSelectMode = { newMode ->
                                    viewModel.selectMode(newMode)
                                    showSettings = false
                                }
                            )

                            GuardBanner(
                                hasLocationPermission = hasLocationPermission,
                                hasNotificationPermission = hasNotificationPermission,
                                mockAppSelected = mockAppSelected,
                                onRequestPermissions = {
                                    permissionLauncher.launch(missingRuntimePermissions(activityContext).toTypedArray())
                                },
                                onOpenDeveloperOptions = { openDeveloperOptions() }
                            )

                            PointSection(
                                viewModel = viewModel,
                                onCopy = { point -> copyPoint(point) },
                                onSaveFavorite = { point ->
                                    favoriteNameDialogPoint = point
                                    favoriteNameInput = ""
                                }
                            )

                            if (showSettings) {
                                SettingsSection(
                                    viewModel = viewModel,
                                    activity = activity,
                                    manualLat = manualLat,
                                    manualLon = manualLon,
                                    manualError = manualError,
                                    onManualLatChange = { manualLat = it; manualError = null },
                                    onManualLonChange = { manualLon = it; manualError = null },
                                    onApplyManual = { target ->
                                        val applied = viewModel.setManualPoint(target, manualLat, manualLon)
                                        if (applied) {
                                            manualError = null
                                            keyboardController?.hide()
                                        } else {
                                            manualError = when {
                                                manualLat.trim().replace(',', '.').toDoubleOrNull()
                                                    ?.let { it in -90.0..90.0 } != true ->
                                                    appContext.getString(R.string.error_invalid_latitude)
                                                else -> appContext.getString(R.string.error_invalid_longitude)
                                            }
                                        }
                                    },
                                    onOpenDeveloperOptions = { openDeveloperOptions() }
                                )
                            } else {
                                PlacesSection(
                                    viewModel = viewModel,
                                    selectedTab = selectedListTab,
                                    onSelectTab = { selectedListTab = it },
                                    onRemoveFavorite = viewModel::removeFavorite,
                                    onClearHistory = viewModel::clearHistory
                                )

                                SpeedSection(viewModel = viewModel)

                                if (viewModel.mode == AppMode.ROUTE) {
                                    RepeatSection(viewModel = viewModel)
                                    RouteStatusText(viewModel = viewModel)
                                }

                                if (viewModel.isRunning && viewModel.mode == AppMode.ROUTE) {
                                    ProgressSection(viewModel = viewModel)
                                }
                            }

                            if (viewModel.mockLocationError) {
                                ErrorText(
                                    text = L(R.string.permission_mock_denied),
                                    isError = true
                                )
                            }
                            if (viewModel.arrived) {
                                ErrorText(text = L(R.string.progress_arrived), isError = false)
                            }
                            if (viewModel.infoResetDone) {
                                ErrorText(text = L(R.string.info_reset_done), isError = false)
                            }
                        }
                    } else {
                        CollapsedControls(
                            viewModel = viewModel,
                            onStart = {
                                if (checkGuardsBeforeStart()) viewModel.startSimulation()
                            },
                            onPause = viewModel::pauseSimulation,
                            onResume = viewModel::resumeSimulation,
                            onStop = viewModel::stopSimulation
                        )
                    }

                    if (sheetExpanded) {
                        PrimaryControls(
                            viewModel = viewModel,
                            onStart = {
                                if (checkGuardsBeforeStart()) viewModel.startSimulation()
                            },
                            onStop = viewModel::stopSimulation
                        )
                    }
                }
            }
        }
    }

    // Mode info popup (first open / mode switch, per-mode dismissal).
    viewModel.infoPopupMode?.let { popupMode ->
        InfoPopupDialog(
            mode = popupMode,
            dontShowAgain = infoDontShowAgain,
            onDontShowAgainChange = { infoDontShowAgain = it },
            onUnderstood = {
                viewModel.dismissInfoPopup(infoDontShowAgain)
                infoDontShowAgain = false
            }
        )
    }

    favoriteNameDialogPoint?.let { point ->
        FavoriteNameDialog(
            initialName = favoriteNameInput,
            onNameChange = { favoriteNameInput = it },
            onSave = {
                viewModel.addFavorite(favoriteNameInput, point)
                favoriteNameDialogPoint = null
                favoriteNameInput = ""
                showToast(appContext.getString(R.string.favorite_saved))
            },
            onDismiss = {
                favoriteNameDialogPoint = null
                favoriteNameInput = ""
            }
        )
    }

    viewModel.statusMessage?.let { message ->
        LaunchedEffect(message) {
            showToast(message)
            viewModel.clearStatusMessage()
        }
    }
}

@Composable
private fun TopBar(
    isRunning: Boolean,
    isPaused: Boolean,
    showSettings: Boolean,
    onToggleSettings: () -> Unit,
    searchText: TextFieldValue,
    searchOpen: Boolean,
    onSearchTextChange: (TextFieldValue) -> Unit,
    onClearSearch: () -> Unit,
    onCloseSearch: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 6.dp,
        shadowElevation = 10.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                StatusBadge(isRunning = isRunning, isPaused = isPaused)
                Spacer(Modifier.width(8.dp))
                LanguageToggle()
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onToggleSettings) {
                    Icon(
                        imageVector = Icons.Default.Settings,
                        contentDescription = L(R.string.header_toggle_options),
                        tint = if (showSettings) {
                            MaterialTheme.colorScheme.primary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        }
                    )
                }
            }

            OutlinedTextField(
                value = searchText,
                onValueChange = onSearchTextChange,
                placeholder = { Text(L(R.string.search_hint), maxLines = 1) },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Default.Search,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                },
                trailingIcon = {
                    Row {
                        if (searchText.text.isNotEmpty()) {
                            IconButton(
                                onClick = onClearSearch,
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Close,
                                    contentDescription = L(R.string.search_clear),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        if (searchOpen || searchText.text.isNotEmpty()) {
                            IconButton(
                                onClick = onCloseSearch,
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.KeyboardArrowUp,
                                    contentDescription = L(R.string.search_close),
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun StatusBadge(isRunning: Boolean, isPaused: Boolean) {
    val (label, color) = when {
        isPaused -> L(R.string.status_badge_paused) to AccentAmber
        isRunning -> L(R.string.status_badge_active) to AccentGreen
        else -> L(R.string.status_badge_ready) to OnSurfaceMuted
    }

    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = 0.15f))
            .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(8.dp)
                .clip(CircleShape)
                .background(color)
        )
        Spacer(Modifier.width(7.dp))
        Text(text = label, color = color, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

@Composable
private fun LanguageToggle() {
    val context = LocalAppContext.current
    val language by LocaleManager.language.collectAsStateWithLifecycle()
    val effective = LocaleManager.effectiveLanguage(context)

    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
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
private fun LanguagePill(label: String, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .background(
                if (selected) MaterialTheme.colorScheme.primary else Color.Transparent
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            color = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium
        )
    }
}

@Composable
private fun SearchResultsCard(
    viewModel: MockGpsViewModel,
    onSelect: (com.example.mockgps.SearchPlace) -> Unit,
    onSaveFavorite: (com.example.mockgps.SearchPlace) -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 6.dp,
        shadowElevation = 10.dp
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            when (viewModel.searchStatus) {
                SearchStatus.LOADING -> {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        modifier = Modifier.padding(8.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        Text(L(R.string.search_searching), style = MaterialTheme.typography.bodyMedium)
                    }
                }
                SearchStatus.EMPTY -> Text(
                    L(R.string.search_no_results),
                    style = MaterialTheme.typography.bodyMedium,
                    color = OnSurfaceMuted,
                    modifier = Modifier.padding(8.dp)
                )
                SearchStatus.ERROR -> Text(
                    L(R.string.search_error),
                    style = MaterialTheme.typography.bodyMedium,
                    color = AccentAmber,
                    modifier = Modifier.padding(8.dp)
                )
                SearchStatus.FOUND, SearchStatus.IDLE -> {
                    viewModel.searchResults.forEach { place ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(14.dp))
                                .clickable { onSelect(place) }
                                .padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Place,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = place.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1
                                )
                                Text(
                                    text = place.displayName,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = OnSurfaceMuted,
                                    maxLines = 2
                                )
                            }
                            IconButton(
                                onClick = { onSaveFavorite(place) },
                                modifier = Modifier.size(36.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Star,
                                    contentDescription = L(R.string.search_save_favorite),
                                    tint = AccentAmber,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MapActionButton(icon: ImageVector, label: String, onClick: () -> Unit) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 6.dp,
        shadowElevation = 8.dp,
        modifier = Modifier
            .size(48.dp)
            .clickable(onClick = onClick)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
        }
    }
}

@Composable
private fun SheetHandle(expanded: Boolean, onToggle: () -> Unit) {
    var dragAccumulated by remember { mutableStateOf(0f) }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(44.dp)
            .pointerInput(expanded) {
                detectVerticalDragGestures(
                    onDragStart = { dragAccumulated = 0f },
                    onVerticalDrag = { change, dragAmount ->
                        change.consume()
                        dragAccumulated += dragAmount
                    },
                    onDragEnd = {
                        if (dragAccumulated > SHEET_DRAG_THRESHOLD_PX) {
                            onToggle()
                        } else if (dragAccumulated < -SHEET_DRAG_THRESHOLD_PX) {
                            onToggle()
                        }
                    },
                    onDragCancel = { dragAccumulated = 0f }
                )
            }
            .clickable(onClick = onToggle),
        contentAlignment = Alignment.Center
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Box(
                modifier = Modifier
                    .size(width = 44.dp, height = 5.dp)
                    .clip(CircleShape)
                    .background(OnSurfaceMuted.copy(alpha = 0.45f))
            )
            Spacer(Modifier.height(3.dp))
            Icon(
                imageVector = if (expanded) Icons.Default.KeyboardArrowDown else Icons.Default.KeyboardArrowUp,
                contentDescription = L(if (expanded) R.string.sheet_collapse else R.string.sheet_expand),
                tint = OnSurfaceMuted,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun CollapsedControls(
    viewModel: MockGpsViewModel,
    onStart: () -> Unit,
    onPause: () -> Unit,
    onResume: () -> Unit,
    onStop: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = when {
                    viewModel.isRunning && viewModel.isPaused -> L(R.string.status_badge_paused)
                    viewModel.isRunning -> L(viewModel.mode.titleRes())
                    else -> L(R.string.status_idle_detail)
                },
                style = MaterialTheme.typography.titleSmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            if (viewModel.isRunning && viewModel.mode == AppMode.ROUTE) {
                Text(
                    text = L(R.string.progress_value, viewModel.progressPercent),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.Bold
                )
            }
        }

        if (viewModel.isRunning) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigActionButton(
                    text = L(if (viewModel.isPaused) R.string.action_resume else R.string.action_pause),
                    icon = if (viewModel.isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                    onClick = if (viewModel.isPaused) onResume else onPause,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.weight(1f)
                )
                BigActionButton(
                    text = L(R.string.action_stop),
                    icon = Icons.Default.Stop,
                    onClick = onStop,
                    containerColor = AccentRed,
                    contentColor = Color.Black,
                    modifier = Modifier.weight(1f)
                )
            }
        } else {
            BigActionButton(
                text = L(if (viewModel.mode == AppMode.ROUTE) R.string.action_start_route else R.string.action_start_fixed),
                icon = Icons.Default.PlayArrow,
                onClick = onStart,
                enabled = canStart(viewModel),
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun ModeSwitch(mode: AppMode, onSelectMode: (AppMode) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = L(R.string.mode_switch),
            style = MaterialTheme.typography.labelLarge,
            color = OnSurfaceMuted
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            ModeCard(
                title = L(R.string.mode_single),
                icon = Icons.Default.Place,
                selected = mode == AppMode.SINGLE,
                onClick = { onSelectMode(AppMode.SINGLE) },
                modifier = Modifier.weight(1f)
            )
            ModeCard(
                title = L(R.string.mode_route),
                icon = Icons.Default.Route,
                selected = mode == AppMode.ROUTE,
                onClick = { onSelectMode(AppMode.ROUTE) },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun ModeCard(
    title: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier
            .height(52.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(16.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primary.copy(alpha = 0.20f)
        } else {
            MaterialTheme.colorScheme.surfaceContainerHighest
        },
        border = if (selected) {
            androidx.compose.foundation.BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
        } else {
            null
        }
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) MaterialTheme.colorScheme.primary else OnSurfaceMuted,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                color = if (selected) MaterialTheme.colorScheme.onSurface else OnSurfaceMuted
            )
        }
    }
}

@Composable
private fun GuardBanner(
    hasLocationPermission: Boolean,
    hasNotificationPermission: Boolean,
    mockAppSelected: Boolean,
    onRequestPermissions: () -> Unit,
    onOpenDeveloperOptions: () -> Unit
) {
    if (hasLocationPermission && hasNotificationPermission && mockAppSelected) return

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = AccentAmber.copy(alpha = 0.12f)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (!hasLocationPermission) {
                GuardLine(
                    text = L(R.string.permission_denied),
                    buttonText = L(R.string.open_settings),
                    onClick = onRequestPermissions
                )
            }
            if (!hasNotificationPermission) {
                Text(
                    text = L(R.string.notification_permission_denied),
                    style = MaterialTheme.typography.bodySmall,
                    color = AccentAmber
                )
            }
            if (!mockAppSelected) {
                GuardLine(
                    text = L(R.string.permission_mock_missing),
                    buttonText = L(R.string.open_settings),
                    onClick = onOpenDeveloperOptions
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
private fun GuardLine(text: String, buttonText: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Default.Info,
            contentDescription = null,
            tint = AccentAmber,
            modifier = Modifier.size(18.dp)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
        TextButton(onClick = onClick) {
            Text(buttonText, fontSize = 12.sp)
        }
    }
}

@Composable
private fun PointSection(
    viewModel: MockGpsViewModel,
    onCopy: (GpsPoint) -> Unit,
    onSaveFavorite: (GpsPoint) -> Unit
) {
    val singlePoint = viewModel.singlePoint
    val pointA = viewModel.pointA
    val pointB = viewModel.pointB

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            when (viewModel.mode) {
                AppMode.SINGLE -> TargetPill(
                    label = L(R.string.point_single),
                    selected = viewModel.mapTarget == MapTarget.SINGLE,
                    onClick = { viewModel.selectMapTarget(MapTarget.SINGLE) },
                    modifier = Modifier.weight(1f)
                )
                AppMode.ROUTE -> {
                    TargetPill(
                        label = L(R.string.point_a),
                        selected = viewModel.mapTarget == MapTarget.A,
                        onClick = { viewModel.selectMapTarget(MapTarget.A) },
                        modifier = Modifier.weight(1f)
                    )
                    TargetPill(
                        label = L(R.string.point_b),
                        selected = viewModel.mapTarget == MapTarget.B,
                        onClick = { viewModel.selectMapTarget(MapTarget.B) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        val activePoint = when (viewModel.mode) {
            AppMode.SINGLE -> singlePoint
            AppMode.ROUTE -> if (viewModel.mapTarget == MapTarget.B) pointB else pointA
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Column(modifier = Modifier.weight(1f)) {
                if (viewModel.mode == AppMode.SINGLE) {
                    PointRow(
                        title = L(R.string.point_single),
                        coordinate = singlePoint?.let {
                            L(R.string.map_point_single_set, it.latitude, it.longitude)
                        } ?: L(R.string.map_point_unset),
                        tint = AccentAmber,
                        point = singlePoint,
                        onCopy = onCopy,
                        onSaveFavorite = onSaveFavorite,
                        onClear = { viewModel.clearPoint(MapTarget.SINGLE) }
                    )
                } else {
                    PointRow(
                        title = L(R.string.point_a),
                        coordinate = pointA?.let {
                            L(R.string.map_point_a_set, it.latitude, it.longitude)
                        } ?: L(R.string.map_point_unset),
                        tint = MaterialTheme.colorScheme.primary,
                        point = pointA,
                        onCopy = onCopy,
                        onSaveFavorite = onSaveFavorite,
                        onClear = { viewModel.clearPoint(MapTarget.A) }
                    )
                    Spacer(Modifier.height(6.dp))
                    PointRow(
                        title = L(R.string.point_b),
                        coordinate = pointB?.let {
                            L(R.string.map_point_b_set, it.latitude, it.longitude)
                        } ?: L(R.string.map_point_unset),
                        tint = AccentGreen,
                        point = pointB,
                        onCopy = onCopy,
                        onSaveFavorite = onSaveFavorite,
                        onClear = { viewModel.clearPoint(MapTarget.B) }
                    )
                }
            }
        }

        Text(
            text = L(
                when (viewModel.mapTarget) {
                    MapTarget.SINGLE -> R.string.map_hint_single
                    MapTarget.A -> R.string.map_hint_tap_a
                    MapTarget.B -> R.string.map_hint_tap_b
                }
            ),
            style = MaterialTheme.typography.bodySmall,
            color = OnSurfaceMuted
        )

        if (activePoint != null) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { onCopy(activePoint) },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.ContentCopy, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(L(R.string.copy_coordinates), fontSize = 12.sp)
                }
                OutlinedButton(
                    onClick = { onSaveFavorite(activePoint) },
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Star, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(L(R.string.search_save_favorite), fontSize = 12.sp)
                }
            }
        }
    }
}

@Composable
private fun TargetPill(label: String, selected: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    Box(
        modifier = modifier
            .height(42.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.20f)
                else MaterialTheme.colorScheme.surfaceContainerHighest
            )
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = label,
            fontSize = 13.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) MaterialTheme.colorScheme.primary else OnSurfaceMuted
        )
    }
}

@Composable
private fun PointRow(
    title: String,
    coordinate: String,
    tint: Color,
    point: GpsPoint?,
    onCopy: (GpsPoint) -> Unit,
    onSaveFavorite: (GpsPoint) -> Unit,
    onClear: () -> Unit
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
        tonalElevation = 2.dp
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Default.LocationOn,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = MaterialTheme.typography.labelMedium, color = OnSurfaceMuted)
                Text(text = coordinate, style = MaterialTheme.typography.bodySmall, maxLines = 1)
            }
            if (point != null) {
                IconButton(onClick = { onCopy(point) }, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.ContentCopy, contentDescription = L(R.string.copy_coordinates), modifier = Modifier.size(16.dp))
                }
                IconButton(onClick = { onSaveFavorite(point) }, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Default.Star, contentDescription = L(R.string.search_save_favorite), tint = AccentAmber, modifier = Modifier.size(16.dp))
                }
            }
            IconButton(onClick = onClear, modifier = Modifier.size(32.dp)) {
                Icon(Icons.Default.Close, contentDescription = L(R.string.clear_points), tint = OnSurfaceMuted, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun PlacesSection(
    viewModel: MockGpsViewModel,
    selectedTab: Int,
    onSelectTab: (Int) -> Unit,
    onRemoveFavorite: (String) -> Unit,
    onClearHistory: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            PillTab(
                icon = Icons.Default.Favorite,
                label = L(R.string.tab_favorites),
                selected = selectedTab == 0,
                onClick = { onSelectTab(0) },
                modifier = Modifier.weight(1f)
            )
            Spacer(Modifier.width(8.dp))
            PillTab(
                icon = Icons.Default.History,
                label = L(R.string.tab_history),
                selected = selectedTab == 1,
                onClick = { onSelectTab(1) },
                modifier = Modifier.weight(1f)
            )
            if (selectedTab == 1 && viewModel.history.isNotEmpty()) {
                IconButton(onClick = onClearHistory, modifier = Modifier.size(36.dp)) {
                    Icon(Icons.Default.Delete, contentDescription = L(R.string.history_clear), tint = OnSurfaceMuted, modifier = Modifier.size(18.dp))
                }
            }
        }

        if (selectedTab == 0) {
            if (viewModel.favorites.isEmpty()) {
                Text(L(R.string.favorites_empty), style = MaterialTheme.typography.bodySmall, color = OnSurfaceMuted)
            } else {
                viewModel.favorites.forEach { favorite ->
                    PlaceListItem(
                        icon = Icons.Default.Star,
                        title = favorite.name,
                        subtitle = L(R.string.history_point, favorite.point.latitude, favorite.point.longitude),
                        trailingIcon = Icons.Default.Delete,
                        trailingLabel = L(R.string.favorite_remove),
                        onClick = { viewModel.applyFavorite(favorite) },
                        onTrailingClick = { onRemoveFavorite(favorite.id) }
                    )
                }
            }
        } else {
            if (viewModel.history.isEmpty()) {
                Text(L(R.string.history_empty), style = MaterialTheme.typography.bodySmall, color = OnSurfaceMuted)
            } else {
                viewModel.history.forEach { entry ->
                    PlaceListItem(
                        icon = Icons.Default.History,
                        title = entry.label,
                        subtitle = historySubtitle(entry),
                        trailingIcon = null,
                        trailingLabel = null,
                        onClick = { viewModel.applyHistory(entry) },
                        onTrailingClick = null
                    )
                }
            }
        }
    }
}

@Composable
private fun historySubtitle(entry: HistoryEntry): String {
    val isRoute = entry.mode == AppMode.ROUTE && entry.pointB != null
    val args: Array<Any> = if (isRoute && entry.pointB != null) {
        arrayOf(entry.pointA.latitude, entry.pointA.longitude, entry.pointB.latitude, entry.pointB.longitude)
    } else {
        arrayOf(entry.pointA.latitude, entry.pointA.longitude)
    }
    return L(if (isRoute) R.string.history_route else R.string.history_point, *args)
}

@Composable
private fun PillTab(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .height(40.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
                else MaterialTheme.colorScheme.surfaceContainerHighest
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) MaterialTheme.colorScheme.primary else OnSurfaceMuted,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            color = if (selected) MaterialTheme.colorScheme.onSurface else OnSurfaceMuted
        )
    }
}

@Composable
private fun PlaceListItem(
    icon: ImageVector,
    title: String,
    subtitle: String,
    trailingIcon: ImageVector?,
    trailingLabel: String?,
    onClick: () -> Unit,
    onTrailingClick: (() -> Unit)?
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(imageVector = icon, contentDescription = null, tint = AccentAmber, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(text = title, style = MaterialTheme.typography.bodyMedium, maxLines = 1)
                Text(text = subtitle, style = MaterialTheme.typography.bodySmall, color = OnSurfaceMuted, maxLines = 1)
            }
            if (trailingIcon != null && onTrailingClick != null) {
                IconButton(onClick = onTrailingClick, modifier = Modifier.size(32.dp)) {
                    Icon(
                        imageVector = trailingIcon,
                        contentDescription = trailingLabel,
                        tint = OnSurfaceMuted,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SpeedSection(viewModel: MockGpsViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(L(R.string.speed_label), style = MaterialTheme.typography.labelLarge, color = OnSurfaceMuted)
            Spacer(Modifier.weight(1f))
            Text(
                text = L(R.string.speed_value, viewModel.speedKmh),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
        }

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            SpeedChip(
                label = L(R.string.speed_walk),
                icon = Icons.Default.DirectionsWalk,
                selected = viewModel.speedKmh == 5f,
                onClick = { viewModel.setSpeed(5f) },
                modifier = Modifier.weight(1f)
            )
            SpeedChip(
                label = L(R.string.speed_bike),
                icon = Icons.Default.DirectionsBike,
                selected = viewModel.speedKmh == 18f,
                onClick = { viewModel.setSpeed(18f) },
                modifier = Modifier.weight(1f)
            )
            SpeedChip(
                label = L(R.string.speed_car),
                icon = Icons.Default.DirectionsCar,
                selected = viewModel.speedKmh == 50f,
                onClick = { viewModel.setSpeed(50f) },
                modifier = Modifier.weight(1f)
            )
        }

        Slider(
            value = viewModel.speedKmh,
            onValueChange = viewModel::setSpeed,
            valueRange = MockGpsViewModel.MIN_SPEED_KMH..MockGpsViewModel.MAX_SPEED_KMH,
            steps = 114
        )

        Text(L(R.string.speed_live_hint), style = MaterialTheme.typography.bodySmall, color = OnSurfaceMuted)
    }
}

@Composable
private fun SpeedChip(
    label: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        label = { Text(label, fontSize = 12.sp) },
        leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp)) },
        colors = FilterChipDefaults.filterChipColors(
            selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.24f)
        ),
        modifier = modifier
    )
}

@Composable
private fun RepeatSection(viewModel: MockGpsViewModel) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(L(R.string.repeat_label), style = MaterialTheme.typography.labelLarge, color = OnSurfaceMuted)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val options = listOf(
                Triple(RepeatMode.NONE, R.string.repeat_none, Icons.Default.Close),
                Triple(RepeatMode.LOOP, R.string.repeat_loop, Icons.Default.Repeat),
                Triple(RepeatMode.ROUND_TRIP, R.string.repeat_round_trip, Icons.Default.SwapHoriz)
            )
            options.forEach { (mode, label, icon) ->
                FilterChip(
                    selected = viewModel.repeatMode == mode,
                    onClick = { viewModel.updateRepeatMode(mode) },
                    label = { Text(L(label), fontSize = 12.sp) },
                    leadingIcon = { Icon(icon, contentDescription = null, modifier = Modifier.size(16.dp)) },
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun RouteStatusText(viewModel: MockGpsViewModel) {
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
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
            } else {
                Icon(Icons.Default.Route, contentDescription = null, tint = OnSurfaceMuted, modifier = Modifier.size(16.dp))
            }
            Text(text, style = MaterialTheme.typography.bodySmall, color = OnSurfaceMuted)
        }
    }
}

@Composable
private fun ProgressSection(viewModel: MockGpsViewModel) {
    val remainingKm = viewModel.remainingMeters?.div(1000.0)
    val etaMinutes = viewModel.etaSeconds?.let { it / 60.0 }

    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Text(L(R.string.progress_label), style = MaterialTheme.typography.labelLarge, color = OnSurfaceMuted)
            Spacer(Modifier.weight(1f))
            Text(
                text = L(R.string.progress_value, viewModel.progressPercent),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.Bold
            )
        }
        LinearProgressIndicator(
            progress = { (viewModel.progressPercent / 100f).coerceIn(0f, 1f) },
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(50)),
            color = MaterialTheme.colorScheme.primary,
            trackColor = MaterialTheme.colorScheme.surfaceVariant
        )
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (remainingKm != null) {
                Text(L(R.string.progress_remaining, remainingKm), style = MaterialTheme.typography.bodySmall, color = OnSurfaceMuted)
            }
            if (etaMinutes != null && !viewModel.isPaused) {
                Text(L(R.string.progress_eta, etaMinutes), style = MaterialTheme.typography.bodySmall, color = OnSurfaceMuted)
            }
            viewModel.totalMeters?.let {
                Text(L(R.string.progress_distance_total, it / 1000.0), style = MaterialTheme.typography.bodySmall, color = OnSurfaceMuted)
            }
        }
    }
}

@Composable
private fun SettingsSection(
    viewModel: MockGpsViewModel,
    activity: Activity?,
    manualLat: String,
    manualLon: String,
    manualError: String?,
    onManualLatChange: (String) -> Unit,
    onManualLonChange: (String) -> Unit,
    onApplyManual: (MapTarget) -> Unit,
    onOpenDeveloperOptions: () -> Unit
) {
    val context = LocalAppContext.current
    val powerManager = remember(context) {
        context.getSystemService(Context.POWER_SERVICE) as PowerManager
    }
    var ignoringBattery by remember {
        mutableStateOf(runCatching { powerManager.isIgnoringBatteryOptimizations(context.packageName) }.getOrDefault(false))
    }

    LaunchedEffect(viewModel.mapStyle) {
        ignoringBattery = runCatching {
            powerManager.isIgnoringBatteryOptimizations(context.packageName)
        }.getOrDefault(false)
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(L(R.string.settings_title), style = MaterialTheme.typography.titleMedium)

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(L(R.string.map_style_title), style = MaterialTheme.typography.labelLarge, color = OnSurfaceMuted)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                MapStyle.entries.forEach { style ->
                    FilterChip(
                        selected = viewModel.mapStyle == style,
                        onClick = { viewModel.updateMapStyle(style) },
                        label = {
                            Text(
                                L(if (style == MapStyle.DARK) R.string.map_style_dark else R.string.map_style_liberty),
                                fontSize = 12.sp
                            )
                        },
                        leadingIcon = { Icon(Icons.Default.Map, contentDescription = null, modifier = Modifier.size(16.dp)) },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        OutlinedButton(
            onClick = viewModel::resetInfoHints,
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text(L(R.string.info_reset))
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(L(R.string.battery_title), style = MaterialTheme.typography.labelLarge, color = OnSurfaceMuted)
            Text(L(R.string.battery_description), style = MaterialTheme.typography.bodySmall, color = OnSurfaceMuted)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Icon(
                    imageVector = if (ignoringBattery) Icons.Default.LockOpen else Icons.Default.Lock,
                    contentDescription = null,
                    tint = if (ignoringBattery) AccentGreen else AccentAmber,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = L(if (ignoringBattery) R.string.battery_status_ignored else R.string.battery_status_active),
                    style = MaterialTheme.typography.bodySmall,
                    color = if (ignoringBattery) AccentGreen else AccentAmber
                )
            }
            if (!ignoringBattery) {
                OutlinedButton(
                    onClick = {
                        val batteryIntent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                            data = Uri.parse("package:${context.packageName}")
                        }
                        val started = runCatching {
                            if (activity != null) {
                                activity.startActivity(batteryIntent)
                            } else {
                                context.startActivity(batteryIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }
                            true
                        }.getOrDefault(false)
                        if (!started) {
                            runCatching {
                                val fallback = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
                                if (activity != null) activity.startActivity(fallback)
                                else context.startActivity(fallback.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                            }
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(L(R.string.battery_request))
                }
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(L(R.string.developer_options_title), style = MaterialTheme.typography.labelLarge, color = OnSurfaceMuted)
            Text(L(R.string.developer_options_body), style = MaterialTheme.typography.bodySmall, color = OnSurfaceMuted)
            OutlinedButton(onClick = onOpenDeveloperOptions, modifier = Modifier.fillMaxWidth()) {
                Text(L(R.string.open_settings))
            }
        }

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(L(R.string.manual_coordinates), style = MaterialTheme.typography.labelLarge, color = OnSurfaceMuted)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = manualLat,
                    onValueChange = onManualLatChange,
                    label = { Text(L(R.string.label_latitude)) },
                    singleLine = true,
                    isError = manualError != null,
                    modifier = Modifier.weight(1f)
                )
                OutlinedTextField(
                    value = manualLon,
                    onValueChange = onManualLonChange,
                    label = { Text(L(R.string.label_longitude)) },
                    singleLine = true,
                    isError = manualError != null,
                    modifier = Modifier.weight(1f)
                )
            }
            if (manualError != null) {
                Text(manualError.orEmpty(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                val targets = if (viewModel.mode == AppMode.SINGLE) {
                    listOf(MapTarget.SINGLE to R.string.apply_to_single)
                } else {
                    listOf(MapTarget.A to R.string.apply_to_a, MapTarget.B to R.string.apply_to_b)
                }
                targets.forEach { (target, label) ->
                    OutlinedButton(
                        onClick = { onApplyManual(target) },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(
                            imageVector = if (target == MapTarget.SINGLE) Icons.Default.Place else Icons.Default.LocationOn,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(L(label), fontSize = 12.sp)
                    }
                }
            }
        }
    }
}

@Composable
private fun PrimaryControls(
    viewModel: MockGpsViewModel,
    onStart: () -> Unit,
    onStop: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (viewModel.isRunning) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                BigActionButton(
                    text = L(if (viewModel.isPaused) R.string.action_resume else R.string.action_pause),
                    icon = if (viewModel.isPaused) Icons.Default.PlayArrow else Icons.Default.Pause,
                    onClick = if (viewModel.isPaused) viewModel::resumeSimulation else viewModel::pauseSimulation,
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.weight(1f)
                )
                BigActionButton(
                    text = L(R.string.action_stop),
                    icon = Icons.Default.Stop,
                    onClick = onStop,
                    containerColor = AccentRed,
                    contentColor = Color.Black,
                    modifier = Modifier.weight(1f)
                )
            }
        } else {
            BigActionButton(
                text = L(if (viewModel.mode == AppMode.ROUTE) R.string.action_start_route else R.string.action_start_fixed),
                icon = Icons.Default.PlayArrow,
                onClick = onStart,
                enabled = canStart(viewModel),
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun BigActionButton(
    text: String,
    icon: ImageVector,
    onClick: () -> Unit,
    containerColor: Color,
    contentColor: Color,
    enabled: Boolean = true,
    modifier: Modifier = Modifier
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        modifier = modifier.height(56.dp),
        shape = RoundedCornerShape(18.dp),
        colors = ButtonDefaults.buttonColors(containerColor = containerColor, contentColor = contentColor)
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text(text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun ErrorText(text: String, isError: Boolean) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = if (isError) AccentRed else AccentGreen
    )
}

@Composable
private fun InfoPopupDialog(
    mode: AppMode,
    dontShowAgain: Boolean,
    onDontShowAgainChange: (Boolean) -> Unit,
    onUnderstood: () -> Unit
) {
    Dialog(onDismissRequest = onUnderstood) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 8.dp
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Icon(
                    imageVector = if (mode == AppMode.SINGLE) Icons.Default.Place else Icons.Default.Route,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(30.dp)
                )
                Text(
                    text = L(if (mode == AppMode.SINGLE) R.string.info_single_title else R.string.info_route_title),
                    style = MaterialTheme.typography.titleLarge
                )
                Text(
                    text = L(if (mode == AppMode.SINGLE) R.string.info_single_body else R.string.info_route_body),
                    style = MaterialTheme.typography.bodyMedium,
                    color = OnSurfaceMuted
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onDontShowAgainChange(!dontShowAgain) }
                ) {
                    Checkbox(checked = dontShowAgain, onCheckedChange = onDontShowAgainChange)
                    Text(L(R.string.info_dont_show_again), style = MaterialTheme.typography.bodyMedium)
                }
                Button(
                    onClick = onUnderstood,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(Icons.Default.Check, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text(L(R.string.info_understood), fontSize = 16.sp, fontWeight = FontWeight.Bold)
                }
            }
        }
    }
}

@Composable
private fun FavoriteNameDialog(
    initialName: String,
    onNameChange: (String) -> Unit,
    onSave: () -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(24.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 8.dp
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(L(R.string.search_save_favorite), style = MaterialTheme.typography.titleLarge)
                OutlinedTextField(
                    value = initialName,
                    onValueChange = onNameChange,
                    label = { Text(L(R.string.favorite_name_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    TextButton(onClick = onDismiss) {
                        Text(L(R.string.action_cancel))
                    }
                    Spacer(Modifier.width(8.dp))
                    Button(onClick = onSave, enabled = initialName.isNotBlank()) {
                        Text(L(R.string.favorite_save))
                    }
                }
            }
        }
    }
}

private fun canStart(viewModel: MockGpsViewModel): Boolean = when (viewModel.mode) {
    AppMode.SINGLE -> viewModel.singlePoint != null
    AppMode.ROUTE -> viewModel.pointA != null && viewModel.pointB != null && viewModel.route != null
}

private fun AppMode.titleRes(): Int = if (this == AppMode.SINGLE) R.string.mode_single else R.string.mode_route

private fun missingRuntimePermissions(context: Context): List<String> {
    val permissions = mutableListOf(Manifest.permission.ACCESS_FINE_LOCATION)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        permissions.add(Manifest.permission.POST_NOTIFICATIONS)
    }
    return permissions.filter {
        ContextCompat.checkSelfPermission(context, it) != PackageManager.PERMISSION_GRANTED
    }
}

/** Checks whether this app is selected as mock location app in Developer options. */
private fun isMockLocationAppSelected(context: Context): Boolean {
    if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) {
        return runCatching {
            Settings.Secure.getInt(context.contentResolver, Settings.Secure.ALLOW_MOCK_LOCATION, 0) != 0
        }.getOrDefault(false)
    }
    val appOps = context.getSystemService(Context.APP_OPS_SERVICE) as? AppOpsManager ?: return false
    return runCatching {
        appOps.checkOpNoThrow(
            AppOpsManager.OPSTR_MOCK_LOCATION,
            android.os.Process.myUid(),
            context.packageName
        ) == AppOpsManager.MODE_ALLOWED
    }.getOrDefault(false)
}
