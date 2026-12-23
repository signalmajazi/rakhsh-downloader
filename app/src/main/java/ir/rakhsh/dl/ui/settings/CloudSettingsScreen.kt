package ir.rakhsh.dl.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import ir.rakhsh.dl.AppContainer
import ir.rakhsh.dl.R
import ir.rakhsh.dl.ui.components.SoftPrimaryButton
import ir.rakhsh.dl.ui.components.SoftSecondaryButton
import ir.rakhsh.dl.util.ltr
import kotlinx.coroutines.launch

/**
 * Where the user points Rakhsh at their own upload/link host (see server/rakhsh_host.py).
 * Both values stay on the phone; nothing is sent anywhere until a file is uploaded.
 */
@Composable
fun CloudSettingsScreen(container: AppContainer, onBack: () -> Unit) {
    val viewModel: SettingsViewModel = viewModel(
        factory = viewModelFactory { initializer { SettingsViewModel(container) } },
    )
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var url by remember(settings.cloudBaseUrl) { mutableStateOf(settings.cloudBaseUrl) }
    var token by remember(settings.cloudToken) { mutableStateOf(settings.cloudToken) }
    var status by remember { mutableStateOf<CloudTestStatus>(CloudTestStatus.Idle) }

    SettingsScaffold(title = stringResource(R.string.cloud_settings_title), onBack = onBack) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                SettingsCard(title = null) {
                    Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
                        Text(
                            text = stringResource(R.string.cloud_settings_hint),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(12.dp))
                        OutlinedTextField(
                            shape = RoundedCornerShape(16.dp),
                            value = url,
                            onValueChange = {
                                url = it
                                status = CloudTestStatus.Idle
                            },
                            singleLine = true,
                            label = { Text(stringResource(R.string.cloud_settings_url)) },
                            placeholder = { Text(stringResource(R.string.cloud_settings_url_ph)) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(10.dp))
                        OutlinedTextField(
                            shape = RoundedCornerShape(16.dp),
                            value = token,
                            onValueChange = {
                                token = it
                                status = CloudTestStatus.Idle
                            },
                            singleLine = true,
                            label = { Text(stringResource(R.string.cloud_settings_token)) },
                            visualTransformation = PasswordVisualTransformation(),
                            modifier = Modifier.fillMaxWidth(),
                        )
                        Spacer(Modifier.height(14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            SoftPrimaryButton(
                                text = stringResource(R.string.cloud_settings_save),
                                height = 46.dp,
                                enabled = !(status is CloudTestStatus.Testing),
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    viewModel.setCloud(url, token)
                                    status = CloudTestStatus.Saved
                                },
                            )
                            SoftSecondaryButton(
                                text = stringResource(
                                    if (status is CloudTestStatus.Testing) {
                                        R.string.cloud_settings_testing
                                    } else {
                                        R.string.cloud_settings_test
                                    },
                                ),
                                height = 46.dp,
                                enabled = url.isNotBlank() && status !is CloudTestStatus.Testing,
                                modifier = Modifier.weight(1f),
                                onClick = {
                                    viewModel.setCloud(url, token)
                                    status = CloudTestStatus.Testing
                                    scope.launch {
                                        val ok = container.cloud.checkConnection(url, token)
                                        status = if (ok) CloudTestStatus.Ok else CloudTestStatus.Failed
                                    }
                                },
                            )
                        }
                        Spacer(Modifier.height(10.dp))
                        when (val current = status) {
                            CloudTestStatus.Idle -> Unit
                            CloudTestStatus.Saved -> Text(
                                text = stringResource(R.string.cloud_settings_saved),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.secondary,
                                fontWeight = FontWeight.Medium,
                            )
                            CloudTestStatus.Testing -> Text(
                                text = stringResource(R.string.cloud_settings_testing),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            CloudTestStatus.Ok -> Text(
                                text = stringResource(R.string.cloud_settings_ok),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.secondary,
                                fontWeight = FontWeight.Medium,
                            )
                            CloudTestStatus.Failed -> Text(
                                text = stringResource(R.string.cloud_settings_failed),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        if (settings.cloudBaseUrl.isNotBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                text = ltr(settings.cloudBaseUrl),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

private sealed interface CloudTestStatus {
    data object Idle : CloudTestStatus
    data object Saved : CloudTestStatus
    data object Testing : CloudTestStatus
    data object Ok : CloudTestStatus
    data object Failed : CloudTestStatus
}
