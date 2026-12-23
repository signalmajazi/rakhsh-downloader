package ir.rakhsh.dl.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteForever
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Chat
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Policy
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Update
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ir.rakhsh.dl.R
import ir.rakhsh.dl.ui.components.IconTile
import ir.rakhsh.dl.ui.components.SectionHeader
import ir.rakhsh.dl.ui.components.SoftCard
import ir.rakhsh.dl.ui.components.SoftIconButton
import ir.rakhsh.dl.ui.components.SoftSecondaryButton
import ir.rakhsh.dl.ui.components.SoftTopBar

/**
 * The privacy policy, readable inside the app.
 *
 * Myket and Bazaar both ask for a privacy policy before an app is listed. Putting it in the
 * app means the reader sees it without leaving, and it says exactly what happens to data:
 * nothing leaves the phone unless the user asks for it.
 */
@Composable
fun PrivacyPolicyScreen(onBack: () -> Unit) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val sections = listOf(
        Triple(Icons.Rounded.Shield, R.string.privacy_s1_title, R.string.privacy_s1_body),
        Triple(Icons.Rounded.Lock, R.string.privacy_s2_title, R.string.privacy_s2_body),
        Triple(Icons.Rounded.Dns, R.string.privacy_s3_title, R.string.privacy_s3_body),
        Triple(Icons.Rounded.CheckCircle, R.string.privacy_s4_title, R.string.privacy_s4_body),
        Triple(Icons.Rounded.Policy, R.string.privacy_s5_title, R.string.privacy_s5_body),
        Triple(Icons.Rounded.DeleteForever, R.string.privacy_s6_title, R.string.privacy_s6_body),
        Triple(Icons.Rounded.Update, R.string.privacy_s7_title, R.string.privacy_s7_body),
    )

    Scaffold(
                containerColor = Color.Transparent,
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        topBar = {
            SoftTopBar {
                SoftIconButton(
                    onClick = onBack,
                    icon = Icons.AutoMirrored.Rounded.ArrowBack,
                    contentDescription = stringResource(R.string.action_back),
                    tint = MaterialTheme.colorScheme.onSurface,
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = stringResource(R.string.section_privacy_policy),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f),
                )
            }
        },
    ) { padding ->
        LazyColumn(
            modifier = Modifier
                .padding(padding)
                .navigationBarsPadding(),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                SoftCard {
                    Column(Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            IconTile(
                                icon = Icons.Rounded.Shield,
                                tint = MaterialTheme.colorScheme.primary,
                                size = 44.dp,
                            )
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(
                                    text = stringResource(R.string.privacy_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                )
                                Text(
                                    text = stringResource(R.string.privacy_updated),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        Text(
                            text = stringResource(R.string.privacy_intro),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
            }

            item { SectionHeader(stringResource(R.string.privacy_details)) }

            items(sections) { (icon, title, body) ->
                SoftCard {
                    Column(Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = icon,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(10.dp))
                            Text(
                                text = stringResource(title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            text = stringResource(body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            item {
                SoftCard {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            text = stringResource(R.string.privacy_contact_title),
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = stringResource(R.string.privacy_contact_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Spacer(Modifier.height(8.dp))
                        SoftSecondaryButton(
                            text = stringResource(R.string.support_bale_title),
                            icon = Icons.Rounded.Chat,
                            onClick = { openUrl(context, "https://ble.ir/majaziwc") },
                            modifier = Modifier.fillMaxWidth(),
                            height = 46.dp,
                        )
                    }
                }
            }
        }
    }
}
