package ir.rakhsh.dl.ui.premium

import androidx.activity.compose.LocalActivityResultRegistryOwner
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.rakhsh.dl.AppContainer
import ir.rakhsh.dl.R
import ir.rakhsh.dl.billing.PremiumNotice
import ir.rakhsh.dl.billing.PremiumPlan
import ir.rakhsh.dl.data.prefs.AppSettings
import ir.rakhsh.dl.ui.components.SoftCard
import ir.rakhsh.dl.ui.components.SoftPrimaryButton
import ir.rakhsh.dl.ui.components.SoftSecondaryButton
import ir.rakhsh.dl.ui.settings.MenuRowFlat
import ir.rakhsh.dl.ui.settings.SettingsCard
import ir.rakhsh.dl.ui.settings.SettingsScaffold
import ir.rakhsh.dl.util.ltr

/**
 * Rakhsh Plus: Cafe Bazaar subscription checkout plus the list of what it unlocks.
 * Entitlement is re-checked from Bazaar every time this page opens.
 */
@Composable
fun PremiumScreen(
    container: AppContainer,
    onBack: () -> Unit,
    onOpenCloudSettings: () -> Unit,
) {
    val state by container.subscription.state.collectAsStateWithLifecycle()
    val registryOwner = LocalActivityResultRegistryOwner.current
    val settings by container.settings.settings.collectAsState(initial = AppSettings())
    var selected by remember { mutableStateOf(PremiumPlan.YEARLY) }

    LaunchedEffect(Unit) {
        container.subscription.refresh(announce = false)
    }

    SettingsScaffold(title = stringResource(R.string.premium_title), onBack = onBack) { padding ->
        LazyColumn(
            modifier = Modifier.padding(padding),
            contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 36.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Surface(
                    shape = RoundedCornerShape(24.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(Modifier.padding(18.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = Icons.Rounded.AutoAwesome,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    text = stringResource(R.string.premium_title),
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                                Text(
                                    text = stringResource(R.string.premium_subtitle),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.8f),
                                )
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(
                                imageVector = if (state.active) {
                                    Icons.Rounded.CheckCircle
                                } else {
                                    Icons.Rounded.AutoAwesome
                                },
                                contentDescription = null,
                                tint = if (state.active) {
                                    MaterialTheme.colorScheme.secondary
                                } else {
                                    MaterialTheme.colorScheme.onSecondaryContainer
                                },
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = when {
                                    state.checking -> stringResource(R.string.premium_checking)
                                    state.active -> stringResource(R.string.premium_active)
                                    else -> stringResource(R.string.premium_inactive)
                                },
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                        if (state.active) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = stringResource(R.string.premium_active_note),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer.copy(alpha = 0.75f),
                            )
                        }
                    }
                }
            }

            val notice = state.notice
            if (notice != null) {
                item {
                    val isGood = notice == PremiumNotice.ACTIVATED || notice == PremiumNotice.RESTORED
                    val text = when (notice) {
                        PremiumNotice.ACTIVATED -> stringResource(R.string.premium_notice_activated)
                        PremiumNotice.RESTORED -> stringResource(R.string.premium_notice_restored)
                        PremiumNotice.NOT_ACTIVE -> stringResource(R.string.premium_notice_not_active)
                        PremiumNotice.CANCELED -> stringResource(R.string.premium_notice_canceled)
                        PremiumNotice.FAILED -> stringResource(R.string.premium_notice_failed)
                        PremiumNotice.UNAVAILABLE -> stringResource(R.string.premium_notice_unavailable)
                    }
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = if (isGood) {
                            MaterialTheme.colorScheme.secondaryContainer
                        } else {
                            MaterialTheme.colorScheme.errorContainer
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = text,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (isGood) {
                                MaterialTheme.colorScheme.onSecondaryContainer
                            } else {
                                MaterialTheme.colorScheme.onErrorContainer
                            },
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        )
                    }
                }
            }

            item {
                SettingsCard(title = stringResource(R.string.premium_plans_title)) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        PremiumPlan.entries.forEach { plan ->
                            val title = when (plan) {
                                PremiumPlan.MONTHLY -> stringResource(R.string.premium_plan_monthly)
                                PremiumPlan.YEARLY -> stringResource(R.string.premium_plan_yearly)
                            }
                            val description = when (plan) {
                                PremiumPlan.MONTHLY -> stringResource(R.string.premium_plan_monthly_desc)
                                PremiumPlan.YEARLY -> stringResource(R.string.premium_plan_yearly_desc)
                            }
                            PlanOption(
                                title = title,
                                description = description,
                                price = state.prices[plan.sku].orEmpty(),
                                selected = selected == plan,
                                onClick = { selected = plan },
                            )
                        }
                        val planReady = selected.sku.isNotBlank()
                        if (!planReady) {
                            Text(
                                text = stringResource(R.string.premium_bazaar_missing),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.error,
                            )
                        }
                        Spacer(Modifier.height(2.dp))
                        SoftPrimaryButton(
                            text = when {
                                state.purchasing -> stringResource(R.string.premium_purchasing)
                                state.active -> stringResource(R.string.premium_subscribe)
                                else -> stringResource(R.string.premium_subscribe)
                            },
                            enabled = planReady && !state.purchasing && !state.checking && registryOwner != null,
                            height = 50.dp,
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                val registry = registryOwner?.activityResultRegistry ?: return@SoftPrimaryButton
                                container.subscription.clearNotice()
                                container.subscription.purchase(registry, selected)
                            },
                        )
                        Text(
                            text = stringResource(R.string.premium_price_hint),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (state.prices.isEmpty()) {
                            Text(
                                text = stringResource(R.string.premium_none_yet),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            item {
                SettingsCard(title = stringResource(R.string.premium_features_title)) {
                    FeatureRow(
                        icon = Icons.Rounded.Link,
                        title = stringResource(R.string.premium_feature_links_title),
                        description = stringResource(R.string.premium_feature_links_desc),
                    )
                    FeatureRow(
                        icon = Icons.Rounded.CloudUpload,
                        title = stringResource(R.string.premium_feature_host_title),
                        description = stringResource(R.string.premium_feature_host_desc),
                    )
                    FeatureRow(
                        icon = Icons.Rounded.Download,
                        title = stringResource(R.string.premium_feature_torrent_title),
                        description = stringResource(R.string.premium_feature_torrent_desc),
                    )
                    FeatureRow(
                        icon = Icons.Rounded.CloudUpload,
                        title = stringResource(R.string.premium_feature_backup_title),
                        description = stringResource(R.string.premium_feature_backup_desc),
                    )
                    FeatureRow(
                        icon = Icons.Rounded.Favorite,
                        title = stringResource(R.string.premium_feature_support_title),
                        description = stringResource(R.string.premium_feature_support_desc),
                    )
                    Text(
                        text = stringResource(R.string.premium_bazaar_hint),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                    )
                }
            }

            item {
                SoftCard {
                    Column(Modifier.padding(8.dp)) {
                        MenuRowFlat(
                            title = stringResource(R.string.premium_cloud_section),
                            summary = if (settings.cloudBaseUrl.isBlank()) {
                                stringResource(R.string.premium_cloud_not_configured)
                            } else {
                                stringResource(R.string.premium_cloud_configured)
                            },
                            icon = Icons.Rounded.CloudUpload,
                            tint = Color(0xFF0EA5E9),
                            onClick = onOpenCloudSettings,
                        )
                    }
                }
            }

            item {
                SoftSecondaryButton(
                    text = stringResource(R.string.premium_verify),
                    icon = Icons.Rounded.Refresh,
                    enabled = !state.checking,
                    height = 46.dp,
                    modifier = Modifier.fillMaxWidth(),
                    onClick = { container.subscription.refresh(announce = true) },
                )
            }
        }
    }
}

@Composable
private fun PlanOption(
    title: String,
    description: String,
    price: String,
    selected: Boolean,
    onClick: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme
    val shape = RoundedCornerShape(16.dp)
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(
                if (selected) scheme.primaryContainer.copy(alpha = 0.45f) else scheme.surface,
            )
            .border(
                width = if (selected) 1.5.dp else 1.dp,
                color = if (selected) scheme.primary else scheme.outlineVariant,
                shape = shape,
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
                color = if (selected) scheme.primary else scheme.onSurface,
            )
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(10.dp))
        Text(
            text = price.ifBlank { stringResource(R.string.premium_price_unknown) },
            style = MaterialTheme.typography.labelLarge,
            fontWeight = FontWeight.SemiBold,
            color = if (price.isNotBlank()) scheme.primary else scheme.onSurfaceVariant,
        )
    }
}

@Composable
private fun FeatureRow(icon: ImageVector, title: String, description: String) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(20.dp),
        )
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = description,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
