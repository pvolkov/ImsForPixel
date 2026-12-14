package com.pvolkov.imsforpixel

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.widget.Toast
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.pvolkov.imsforpixel.ui.theme.StatusPalette
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class DiagnosticItem(
    val label: String,
    val passed: Boolean,
    val detail: String? = null,
    val warning: Boolean = false,
)

object DiagnosticsCollector {

    fun collect(
        context: Context,
        isWifiConnected: Boolean,
        isAdbAuthorized: Boolean,
        adbPort: String,
    ): List<DiagnosticItem> {
        val items = mutableListOf<DiagnosticItem>()

        items += DiagnosticItem(
            label = context.getString(R.string.diag_wifi),
            passed = isWifiConnected,
            detail = if (isWifiConnected) null else context.getString(R.string.diag_wifi_fail),
        )

        val portValid = adbPort.toIntOrNull()?.let { it in 1..65535 } == true
        items += DiagnosticItem(
            label = context.getString(R.string.diag_adb_port),
            passed = portValid,
            detail = if (portValid) adbPort else context.getString(R.string.diag_adb_port_fail),
        )

        items += DiagnosticItem(
            label = context.getString(R.string.diag_adb_auth),
            passed = isAdbAuthorized,
            detail = if (isAdbAuthorized) null else context.getString(R.string.diag_adb_auth_fail),
        )

        if (VolteSettings.autoApplyOnBoot(context)) {
            val granted = BootAutoApplyJobService.hasWriteSecureSettings(context)
            items += DiagnosticItem(
                label = context.getString(R.string.diag_boot_auto_apply),
                passed = granted,
                detail = context.getString(
                    if (granted) R.string.diag_boot_auto_apply_ok else R.string.diag_boot_auto_apply_missing,
                ),
                warning = !granted,
            )
        }

        for (slot in SlotStatus.presentSlots(context)) {
            val carrier = CarrierInfo.getCarrierLabel(context, slot)
            val features = SlotStatus.features(context, slot)
            val configApplied = SlotStatus.isConfigApplied(context, slot)
            val ims = SlotStatus.imsState(context, slot)
            if (!features.readable) {
                items += DiagnosticItem(
                    label = context.getString(R.string.diag_config_slot, carrier),
                    passed = false,
                    detail = context.getString(R.string.feature_unknown),
                    warning = true,
                )
            } else {
                items += featureItem(context, carrier, R.string.feature_volte, features.volte)
                items += featureItem(context, carrier, R.string.feature_vowifi, features.vowifi)
                items += wfcUserItem(context, carrier, slot)
                items += featureItem(context, carrier, R.string.feature_vonr, features.vonr)
            }
            SlotStatus.isConfigPersistent(context, slot)?.let { persistent ->
                items += DiagnosticItem(
                    label = context.getString(R.string.diag_config_persistence_slot, carrier),
                    passed = persistent,
                    detail = context.getString(
                        if (persistent) R.string.diag_config_persistent else R.string.diag_config_non_persistent,
                    ),
                    warning = !persistent,
                )
            }
            SlotStatus.applyError(context, slot)?.let { error ->
                items += DiagnosticItem(
                    label = context.getString(R.string.diag_apply_error, carrier),
                    passed = false,
                    detail = error,
                )
            }
            items += DiagnosticItem(
                label = context.getString(R.string.diag_ims_slot, carrier),
                passed = ims == SlotStatus.ImsState.Registered,
                detail = when (ims) {
                    SlotStatus.ImsState.Registered -> SlotStatus.imsStatusLabel(context, slot)
                    SlotStatus.ImsState.Unknown -> context.getString(R.string.diag_ims_stale)
                    SlotStatus.ImsState.NotRegistered -> context.getString(R.string.diag_ims_fail)
                },
                warning = ims == SlotStatus.ImsState.Unknown ||
                    (configApplied && ims == SlotStatus.ImsState.NotRegistered),
            )
        }

        return items
    }

    private fun wfcUserItem(context: Context, carrier: String, slot: Int): DiagnosticItem {
        val setting = SlotStatus.wfcUserSetting(context, slot)
        val detail = when (setting) {
            SlotStatus.UserSetting.On -> context.getString(R.string.feature_user_on)
            SlotStatus.UserSetting.Off -> context.getString(R.string.feature_user_off)
            SlotStatus.UserSetting.Unknown -> context.getString(R.string.feature_unknown)
        }
        return DiagnosticItem(
            label = context.getString(
                R.string.diag_feature_slot,
                context.getString(R.string.feature_wfc_user_diag),
                carrier,
            ),
            passed = setting == SlotStatus.UserSetting.On,
            detail = detail,
            warning = setting != SlotStatus.UserSetting.On,
        )
    }

    private fun featureItem(
        context: Context,
        carrier: String,
        featureName: Int,
        enabled: Boolean,
    ): DiagnosticItem {
        return DiagnosticItem(
            label = context.getString(R.string.diag_feature_slot, context.getString(featureName), carrier),
            passed = enabled,
            detail = context.getString(if (enabled) R.string.feature_on else R.string.feature_off),
        )
    }

    fun buildReport(
        context: Context,
        isWifiConnected: Boolean,
        isAdbAuthorized: Boolean,
        adbPort: String,
    ): String {
        val items = collect(context, isWifiConnected, isAdbAuthorized, adbPort)
        return formatReport(items)
    }

    fun formatReport(items: List<DiagnosticItem>): String {
        return buildString {
            appendLine("IMS for Pixel — diagnostic report")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
            appendLine("Android: ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT})")
            appendLine("App: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            appendLine()
            for (item in items) {
                val mark = when {
                    item.passed -> "OK"
                    item.warning -> "WARN"
                    else -> "FAIL"
                }
                append("$mark — ${item.label}")
                item.detail?.let { append(": $it") }
                appendLine()
            }
        }
    }
}

@Composable
fun DiagnosticsPanel(
    isWifiConnected: Boolean,
    isAdbAuthorized: Boolean,
    adbPort: String,
    refreshKey: Long,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val items by produceState<List<DiagnosticItem>>(
        initialValue = emptyList(),
        isWifiConnected,
        isAdbAuthorized,
        adbPort,
        refreshKey,
    ) {
        value = withContext(Dispatchers.IO) {
            DiagnosticsCollector.collect(context, isWifiConnected, isAdbAuthorized, adbPort)
        }
    }
    val scrollState = rememberScrollState()

    Column(
        modifier = modifier
            .verticalScroll(scrollState)
            .padding(bottom = 32.dp),
    ) {
        Text(
            stringResource(R.string.diagnostics_title),
            style = MaterialTheme.typography.titleLarge,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            stringResource(R.string.diagnostics_subtitle),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(16.dp))

        items.forEach { item ->
            DiagnosticRow(item)
            Spacer(modifier = Modifier.height(8.dp))
        }

        Spacer(modifier = Modifier.height(16.dp))
        OutlinedButton(
            onClick = {
                val report = DiagnosticsCollector.formatReport(items)
                val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                clipboard.setPrimaryClip(ClipData.newPlainText("IMS diagnostic report", report))
                Toast.makeText(context, context.getString(R.string.diag_copied), Toast.LENGTH_SHORT).show()
            },
            enabled = items.isNotEmpty(),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(stringResource(R.string.diag_copy_report))
        }
    }
}

@Composable
private fun DiagnosticRow(item: DiagnosticItem) {
    val icon = when {
        item.passed -> Icons.Default.CheckCircle
        item.warning -> Icons.Default.Warning
        else -> Icons.Default.Close
    }
    val dark = isSystemInDarkTheme()
    val tint = when {
        item.passed -> if (dark) StatusPalette.onSuccessDark else StatusPalette.onSuccessLight
        item.warning -> if (dark) StatusPalette.onWarningDark else StatusPalette.onWarningLight
        else -> if (dark) StatusPalette.onErrorDark else StatusPalette.onErrorLight
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            icon,
            contentDescription = null,
            modifier = Modifier.size(20.dp),
            tint = tint,
        )
        Column(modifier = Modifier.weight(1f)) {
            Text(item.label, style = MaterialTheme.typography.bodyMedium)
            item.detail?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}
