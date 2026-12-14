package com.pvolkov.imsforpixel.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.pvolkov.imsforpixel.DiagnosticsPanel
import com.pvolkov.imsforpixel.MainViewModel
import com.pvolkov.imsforpixel.PairingSession
import com.pvolkov.imsforpixel.R

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(viewModel: MainViewModel) {
    val isWifiConnected = remember { mutableStateOf(false) }

    val lifecycleOwner = LocalLifecycleOwner.current
    var isForeground by remember { mutableStateOf(false) }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> isForeground = true
                Lifecycle.Event.ON_PAUSE -> isForeground = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        isForeground = lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(isForeground) {
        if (isForeground) {
            viewModel.triggerRecheck()
        }
    }

    DisposableEffect(viewModel) {
        PairingSession.onAuthStatusChanged = {
            viewModel.refreshAuthStatus()
        }
        PairingSession.onPermissionsChanged = {
            viewModel.triggerRecheck()
        }
        onDispose {
            PairingSession.onAuthStatusChanged = null
            PairingSession.onPermissionsChanged = null
        }
    }

    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    val diagnosticsSheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    WirelessDebugEffects(
        onPortDiscovered = viewModel::onPortDiscovered,
        onPortLost = viewModel::onPortLost,
        isWifiConnected = isWifiConnected,
        isForeground = isForeground,
        keepDiscovering = !viewModel.isAuthorized,
    )

    val visibleSlots = viewModel.visibleSlots
    val hasSim = !viewModel.slotsLoaded || visibleSlots.isNotEmpty()
    val dualSim = visibleSlots.size > 1
    val hasAdbReady = isWifiConnected.value &&
        viewModel.isAuthorized &&
        viewModel.portInput.isNotEmpty() &&
        viewModel.portLiveThisSession

    if (viewModel.showWirelessDebugSheet) {
        ModalBottomSheet(
            onDismissRequest = { viewModel.showWirelessDebugSheet = false },
            sheetState = sheetState,
        ) {
            WirelessDebugSetupPanel(
                portInput = viewModel.portInput,
                onPortInputChange = viewModel::onManualPortInput,
                isWifiConnected = isWifiConnected.value,
                isAuthorized = viewModel.isAuthorized,
                adbReady = hasAdbReady,
                isApplying = viewModel.isBusy,
                hasSim = hasSim,
                dualSim = dualSim,
                onRestoreSlot = { viewModel.startInstrument(clear = true, slot = viewModel.selectedSimSlot) },
                onRestoreBoth = { viewModel.startInstrument(clear = true, slot = null) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 32.dp)
                    .navigationBarsPadding()
                    .imePadding(),
            )
        }
    }

    if (viewModel.showDiagnosticsSheet) {
        ModalBottomSheet(
            onDismissRequest = { viewModel.showDiagnosticsSheet = false },
            sheetState = diagnosticsSheetState,
        ) {
            DiagnosticsPanel(
                isWifiConnected = isWifiConnected.value,
                isAdbAuthorized = hasAdbReady,
                adbPort = if (viewModel.portLiveThisSession) viewModel.portInput else "",
                refreshKey = viewModel.recheckSignal.value,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
                    .navigationBarsPadding(),
            )
        }
    }

    val selectedLabel = viewModel.slotCards[viewModel.selectedSimSlot]?.carrier
        ?: stringResource(R.string.sim_slot_fallback, viewModel.selectedSimSlot + 1)
    val setupReady = hasAdbReady

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        stringResource(R.string.app_name),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                },
                actions = {
                    IconButton(onClick = { viewModel.showDiagnosticsSheet = true }) {
                        Icon(
                            Icons.Default.Info,
                            contentDescription = stringResource(R.string.diagnostics_cd),
                        )
                    }
                    Box {
                        if (setupReady) {
                            IconButton(onClick = { viewModel.showWirelessDebugSheet = true }) {
                                Icon(
                                    Icons.Default.Settings,
                                    contentDescription = stringResource(R.string.wireless_debug_settings_cd),
                                )
                            }
                        } else {
                            FilledTonalIconButton(onClick = { viewModel.showWirelessDebugSheet = true }) {
                                Icon(
                                    Icons.Default.Settings,
                                    contentDescription = stringResource(R.string.wireless_debug_settings_cd),
                                )
                            }
                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .offset(x = (-6).dp, y = 6.dp)
                                    .size(10.dp)
                                    .background(MaterialTheme.colorScheme.error, CircleShape),
                            )
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                ),
            )
        },
        bottomBar = {
            ApplyBottomBar(
                hasAdbReady = hasAdbReady,
                isApplying = viewModel.isApplying,
                applyingAll = viewModel.applyingAll,
                isBusy = viewModel.isBusy,
                hasSim = hasSim,
                dualSim = dualSim,
                selectedLabel = selectedLabel,
                onSetup = { viewModel.showWirelessDebugSheet = true },
                onApplySlot = { viewModel.startInstrument(clear = false, slot = viewModel.selectedSimSlot) },
                onApplyAll = { viewModel.startInstrument(clear = false, slot = null) },
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .imePadding()
                .padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            contentPadding = PaddingValues(vertical = 16.dp),
        ) {
            item {
                SimStatusOverview(
                    visibleSlots = visibleSlots,
                    slotCards = viewModel.slotCards,
                    slotsLoaded = viewModel.slotsLoaded,
                    selectedSlot = viewModel.selectedSimSlot,
                    onSlotSelected = { viewModel.selectedSimSlot = it },
                    isRefreshing = viewModel.isRefreshingIms,
                    isBusy = viewModel.isBusy,
                    onRefresh = viewModel::refreshImsStatus,
                )
            }

            item {
                Text(
                    text = stringResource(R.string.override_persists_note),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            item {
                DisplaySettingsPanel(
                    visibleSlots = visibleSlots,
                    slotCards = viewModel.slotCards,
                    onAutoApplyOnBootChanged = viewModel::onAutoApplyOnBootChanged,
                )
            }
        }
    }
}
