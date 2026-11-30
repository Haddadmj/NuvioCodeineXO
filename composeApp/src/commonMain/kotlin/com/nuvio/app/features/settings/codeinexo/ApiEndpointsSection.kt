package com.nuvio.app.features.settings.codeinexo

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.app.core.network.ApiEndpoint
import com.nuvio.app.core.network.ApiEndpointGroup
import com.nuvio.app.core.network.ApiEndpointKind
import com.nuvio.app.core.network.ApiEndpoints
import com.nuvio.app.core.ui.DialogButton
import com.nuvio.app.core.ui.DialogButtonStyle
import com.nuvio.app.core.ui.DialogButtons
import com.nuvio.app.core.ui.DialogSurface
import com.nuvio.app.features.settings.SettingsGroup
import com.nuvio.app.features.settings.SettingsGroupDivider
import com.nuvio.app.features.settings.SettingsNavigationRow
import com.nuvio.app.features.settings.SettingsSecretTextField
import com.nuvio.app.features.settings.SettingsSection
import nuvio.composeapp.generated.resources.*
import org.jetbrains.compose.resources.stringResource

@Composable
internal fun ApiEndpointsSection(isTablet: Boolean) {
    // Recompose whenever an override changes; values are read through ApiEndpoint.value.
    val overrides by ApiEndpoints.overrides.collectAsStateWithLifecycle()
    var editingId by rememberSaveable { mutableStateOf<String?>(null) }

    SettingsSection(
        title = stringResource(CodeineXOSection.ApiEndpoints.titleRes),
        isTablet = isTablet,
    ) {
        Text(
            text = stringResource(Res.string.xo_api_endpoints_description),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
        )
        ApiEndpointGroup.entries.forEach { group ->
            val endpoints = ApiEndpoint.entries.filter { it.group == group }
            Text(
                text = group.title,
                style = MaterialTheme.typography.labelLarge,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(start = 4.dp, top = 12.dp, bottom = 4.dp),
            )
            SettingsGroup(isTablet = isTablet) {
                endpoints.forEachIndexed { index, endpoint ->
                    if (index > 0) SettingsGroupDivider(isTablet = isTablet)
                    SettingsNavigationRow(
                        title = endpoint.title,
                        description = rowSummary(endpoint, endpoint.id in overrides),
                        isTablet = isTablet,
                        onClick = { editingId = endpoint.id },
                    )
                }
            }
        }
        if (overrides.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            SettingsGroup(isTablet = isTablet) {
                SettingsNavigationRow(
                    title = "Reset all to defaults",
                    description = "${overrides.size} custom value(s)",
                    isTablet = isTablet,
                    onClick = ApiEndpoints::resetAll,
                )
            }
        }
    }

    ApiEndpoint.entries.firstOrNull { it.id == editingId }?.let { endpoint ->
        ApiEndpointDialog(endpoint = endpoint, onDismiss = { editingId = null })
    }
}

private fun rowSummary(endpoint: ApiEndpoint, isCustom: Boolean): String {
    val value = endpoint.value
    val shown = when {
        value.isBlank() -> "Not set"
        endpoint.kind == ApiEndpointKind.Secret -> "••••••••"
        else -> value
    }
    val tags = buildList {
        if (isCustom) add("custom")
        if (endpoint.requiresRestart) add("restart to apply")
    }
    val suffix = if (tags.isEmpty()) "" else "  ·  ${tags.joinToString(" · ")}"
    return "$shown$suffix\n${endpoint.description}"
}

@Composable
private fun ApiEndpointDialog(endpoint: ApiEndpoint, onDismiss: () -> Unit) {
    val initial = if (ApiEndpoints.isOverridden(endpoint)) endpoint.value else ""
    var value by remember(endpoint) { mutableStateOf(initial) }
    var error by remember(endpoint) { mutableStateOf<String?>(null) }
    val default = endpoint.defaultValue
    val defaultLabel = when {
        default.isBlank() -> "No default (empty)"
        endpoint.kind == ApiEndpointKind.Secret -> "Default: built-in secret"
        else -> "Default: $default"
    }

    DialogSurface(onDismissRequest = onDismiss, title = endpoint.title) {
        Text(
            text = "${endpoint.description}\n$defaultLabel\nLeave empty to use the default.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        if (endpoint.kind == ApiEndpointKind.Secret) {
            SettingsSecretTextField(
                value = value,
                onValueChange = { value = it; error = null },
                label = endpoint.title,
                modifier = Modifier.fillMaxWidth(),
                isError = error != null,
            )
        } else {
            OutlinedTextField(
                value = value,
                onValueChange = { value = it; error = null },
                label = { Text(endpoint.title) },
                placeholder = { Text(default) },
                singleLine = true,
                isError = error != null,
                modifier = Modifier.fillMaxWidth(),
            )
        }
        error?.let {
            Text(
                text = it,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(start = 4.dp),
            )
        }
        if (endpoint.requiresRestart) {
            Text(
                text = "Takes effect after restarting the app.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        DialogButtons {
            DialogButton(
                text = "Reset",
                onClick = { ApiEndpoints.reset(endpoint); onDismiss() },
                enabled = ApiEndpoints.isOverridden(endpoint),
            )
            DialogButton(text = stringResource(Res.string.action_cancel), onClick = onDismiss)
            DialogButton(
                text = stringResource(Res.string.action_save),
                style = DialogButtonStyle.Primary,
                onClick = {
                    val problem = ApiEndpoints.set(endpoint, value)
                    if (problem == null) onDismiss() else error = problem
                },
            )
        }
    }
}
