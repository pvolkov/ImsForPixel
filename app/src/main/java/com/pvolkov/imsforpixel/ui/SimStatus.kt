package com.pvolkov.imsforpixel.ui

import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.pvolkov.imsforpixel.CarrierInfo
import com.pvolkov.imsforpixel.R
import com.pvolkov.imsforpixel.SlotStatus
import com.pvolkov.imsforpixel.ui.components.StatusChip
import com.pvolkov.imsforpixel.ui.components.StatusTone

@Composable
fun SimStatusOverview(
    recheckSignal: MutableState<Long>,
    visibleSlots: List<Int>,
    selectedSlot: Int,
    onSlotSelected: (Int) -> Unit,
    isRefreshing: Boolean,
    onRefresh: () -> Unit,
) {
    val context = LocalContext.current
    var slot0 by remember { mutableStateOf(loadSlotCard(context, 0)) }
    var slot1 by remember { mutableStateOf(loadSlotCard(context, 1)) }

    val signalValue = recheckSignal.value
    LaunchedEffect(signalValue) {
        slot0 = loadSlotCard(context, 0)
        slot1 = loadSlotCard(context, 1)
    }

    fun cardOf(slot: Int) = if (slot == 0) slot0 else slot1

    fun openSimSettings(slot: Int) {
        val opened = CarrierInfo.openMobileNetworkSettings(context, slot)
        if (!opened) {
            Toast.makeText(
                context,
                context.getString(R.string.open_sim_settings_failed),
                Toast.LENGTH_SHORT,
            ).show()
        }
    }

    ElevatedCard(
        modifier = Modifier.fillMaxWidth(),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 1.dp),
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = stringResource(R.string.sim_status_overview),
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = onRefresh,
                    enabled = !isRefreshing,
                ) {
                    if (isRefreshing) {
                        CircularProgressIndicator(
                            modifier = Modifier.size(20.dp),
                            strokeWidth = 2.dp,
                        )
                    } else {
                        Icon(
                            Icons.Default.Refresh,
                            contentDescription = stringResource(R.string.refresh_ims_cd),
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.height(4.dp))
            if (visibleSlots.size <= 1) {
                val slot = visibleSlots.firstOrNull() ?: 0
                val card = cardOf(slot)
                SimStatusTile(
                    modifier = Modifier.fillMaxWidth(),
                    title = card.carrier,
                    imsLabel = card.imsLabel,
                    imsTone = card.imsTone,
                    features = card.features,
                    wfcUser = card.wfcUser,
                    applyError = card.error,
                    onOpenSettings = { openSimSettings(slot) },
                )
            } else {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    visibleSlots.forEach { slot ->
                        val card = cardOf(slot)
                        SimStatusTile(
                            modifier = Modifier.weight(1f),
                            title = card.carrier,
                            imsLabel = card.imsLabel,
                            imsTone = card.imsTone,
                            features = card.features,
                            wfcUser = card.wfcUser,
                            applyError = card.error,
                            selected = selectedSlot == slot,
                            onSelect = { onSlotSelected(slot) },
                            onOpenSettings = { openSimSettings(slot) },
                        )
                    }
                }
            }

            if (visibleSlots.any { cardOf(it).needsReapply }) {
                Text(
                    text = stringResource(R.string.reapply_needed),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
                Spacer(modifier = Modifier.height(8.dp))
            }

            val visibleIms = visibleSlots.map { cardOf(it).imsState }
            val anyUnknown = visibleIms.any { it == SlotStatus.ImsState.Unknown }
            val registeredCount = visibleIms.count { it == SlotStatus.ImsState.Registered }
            if (anyUnknown) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.ims_status_stale_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else if (visibleSlots.size > 1 && registeredCount == 1) {
                Spacer(modifier = Modifier.height(12.dp))
                Text(
                    text = stringResource(R.string.sim_status_dual_sim_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

private data class SlotCard(
    val carrier: String,
    val imsState: SlotStatus.ImsState,
    val imsLabel: String,
    val imsTone: StatusTone,
    val features: SlotStatus.CarrierFeatures,
    val wfcUser: SlotStatus.UserSetting,
    val error: String?,
    val needsReapply: Boolean,
)

private fun loadSlotCard(context: Context, slot: Int): SlotCard {
    val state = SlotStatus.imsState(context, slot)
    return SlotCard(
        carrier = CarrierInfo.getCarrierLabel(context, slot),
        imsState = state,
        imsLabel = SlotStatus.imsStatusLabel(context, slot),
        imsTone = imsStateTone(state),
        features = SlotStatus.features(context, slot),
        wfcUser = SlotStatus.wfcUserSetting(context, slot),
        error = SlotStatus.applyError(context, slot),
        needsReapply = SlotStatus.needsReapply(context, slot),
    )
}

private fun imsStateTone(state: SlotStatus.ImsState): StatusTone = when (state) {
    SlotStatus.ImsState.Registered -> StatusTone.Success
    SlotStatus.ImsState.NotRegistered -> StatusTone.Error
    SlotStatus.ImsState.Unknown -> StatusTone.Neutral
}

@Composable
private fun SimStatusTile(
    title: String,
    imsLabel: String,
    imsTone: StatusTone,
    features: SlotStatus.CarrierFeatures,
    wfcUser: SlotStatus.UserSetting,
    applyError: String?,
    onOpenSettings: () -> Unit,
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onSelect: (() -> Unit)? = null,
) {
    val selectable = onSelect != null
    val colors = MaterialTheme.colorScheme
    val containerColor = when {
        selectable && selected -> colors.primaryContainer.copy(alpha = 0.55f)
        else -> colors.surfaceVariant.copy(alpha = 0.5f)
    }
    val border = when {
        selectable && selected -> BorderStroke(2.dp, colors.primary)
        selectable -> BorderStroke(1.dp, colors.outlineVariant)
        else -> null
    }

    Surface(
        modifier = if (selectable) {
            modifier.selectable(
                selected = selected,
                onClick = onSelect,
                role = Role.RadioButton,
            )
        } else {
            modifier
        },
        shape = MaterialTheme.shapes.medium,
        color = containerColor,
        border = border,
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            modifier = Modifier
                .fillMaxWidth()
                .padding(12.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Spacer(modifier = Modifier.size(32.dp))
                Text(
                    title,
                    modifier = Modifier.weight(1f),
                    style = if (selectable) {
                        MaterialTheme.typography.labelLarge
                    } else {
                        MaterialTheme.typography.labelMedium
                    },
                    color = when {
                        selectable && selected -> colors.onPrimaryContainer
                        selectable -> colors.onSurface
                        else -> colors.onSurfaceVariant
                    },
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center,
                )
                IconButton(
                    onClick = onOpenSettings,
                    modifier = Modifier.size(32.dp),
                ) {
                    Icon(
                        Icons.Default.Settings,
                        contentDescription = stringResource(R.string.open_sim_settings, title),
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
            StatusChip(label = imsLabel, tone = imsTone)
            Spacer(modifier = Modifier.height(8.dp))
            FeatureLine(stringResource(R.string.feature_volte), features.readable, features.volte)
            FeatureLine(stringResource(R.string.feature_vowifi_short), features.readable, features.vowifi)
            UserSettingLine(stringResource(R.string.feature_wfc_user), wfcUser)
            FeatureLine(stringResource(R.string.feature_vonr), features.readable, features.vonr)
            if (!applyError.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    applyError,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error,
                    textAlign = TextAlign.Center,
                )
            }
        }
    }
}

@Composable
private fun UserSettingLine(name: String, setting: SlotStatus.UserSetting) {
    val value = when (setting) {
        SlotStatus.UserSetting.On -> stringResource(R.string.feature_user_on)
        SlotStatus.UserSetting.Off -> stringResource(R.string.feature_user_off)
        SlotStatus.UserSetting.Unknown -> stringResource(R.string.feature_unknown)
    }
    val valueColor = when (setting) {
        SlotStatus.UserSetting.On -> MaterialTheme.colorScheme.primary
        SlotStatus.UserSetting.Off -> MaterialTheme.colorScheme.onSurface
        SlotStatus.UserSetting.Unknown -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    LabeledValue(name, value, valueColor)
}

@Composable
private fun FeatureLine(name: String, readable: Boolean, enabled: Boolean) {
    val value = when {
        !readable -> stringResource(R.string.feature_unknown)
        enabled -> stringResource(R.string.feature_on)
        else -> stringResource(R.string.feature_off)
    }
    val valueColor = when {
        !readable -> MaterialTheme.colorScheme.onSurfaceVariant
        enabled -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.error
    }
    LabeledValue(name, value, valueColor)
}

@Composable
private fun LabeledValue(name: String, value: String, valueColor: Color) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            name,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            value,
            style = MaterialTheme.typography.labelSmall,
            color = valueColor,
        )
    }
}
