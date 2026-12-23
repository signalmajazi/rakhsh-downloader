package ir.rakhsh.dl.ui.browser

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Language
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextField
import androidx.compose.material3.TextFieldDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ir.rakhsh.dl.R
import ir.rakhsh.dl.ui.components.IconTile
import ir.rakhsh.dl.ui.components.SectionHeader
import ir.rakhsh.dl.ui.components.SoftCard
import ir.rakhsh.dl.ui.components.SoftChoicePill
import ir.rakhsh.dl.ui.components.SoftDivider
import ir.rakhsh.dl.ui.components.SoftIconButton
import ir.rakhsh.dl.ui.components.SoftSmallButton

/**
 * The start page. A browser tab that opens blank is dead weight in a download manager, so
 * this one offers search, saved sites and the last pages the user visited.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BrowserHome(
    store: BrowserStore,
    engine: SearchEngine,
    onEngineChange: (SearchEngine) -> Unit,
    onNavigate: (String) -> Unit,
    onPaste: () -> Unit,
    onClearHistory: () -> Unit,
    onRemove: (String) -> Unit,
) {
    var query by remember { mutableStateOf("") }
    val bookmarks = store.bookmarks()
    val history = store.history()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
    ) {
        SearchHero(
            query = query,
            onQueryChange = { query = it },
            onSearch = {
                val text = query.trim()
                if (text.isNotEmpty()) onNavigate(text)
            },
            onPaste = onPaste,
        )

        Spacer(Modifier.height(14.dp))

        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            SearchEngine.entries.forEach { candidate ->
                SoftChoicePill(
                    text = stringResource(candidate.labelRes),
                    selected = candidate == engine,
                    onClick = { onEngineChange(candidate) },
                )
            }
        }

        if (bookmarks.isNotEmpty()) {
            Spacer(Modifier.height(18.dp))
            SectionTitle(Icons.Filled.Bookmark, stringResource(R.string.browser_home_bookmarks))
            Spacer(Modifier.height(8.dp))
            SoftCard {
                Column {
                    bookmarks.take(8).forEachIndexed { index, entry ->
                        if (index > 0) SoftDivider()
                        SiteRow(
                            title = entry.title,
                            url = entry.url,
                            primary = true,
                            onClick = { onNavigate(entry.url) },
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(18.dp))
        SectionHeader(
            title = stringResource(R.string.browser_home_recent),
            icon = Icons.Filled.History,
            trailing = if (history.isNotEmpty()) {
                {
                    SoftSmallButton(
                        text = stringResource(R.string.browser_home_clear),
                        onClick = onClearHistory,
                        height = 34.dp,
                    )
                }
            } else {
                null
            },
        )
        Spacer(Modifier.height(8.dp))

        if (history.isEmpty()) {
            Text(
                text = stringResource(R.string.browser_home_empty),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(vertical = 10.dp),
            )
        } else {
            SoftCard {
                Column {
                    history.take(10).forEachIndexed { index, entry ->
                        if (index > 0) SoftDivider()
                        SiteRow(
                            title = entry.title,
                            url = entry.url,
                            primary = false,
                            onClick = { onNavigate(entry.url) },
                            onRemove = { onRemove(entry.url) },
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(18.dp))
        SoftCard(color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(16.dp),
            ) {
                IconTile(
                    icon = Icons.Filled.Bolt,
                    tint = MaterialTheme.colorScheme.primary,
                    size = 36.dp,
                )
                Spacer(Modifier.width(12.dp))
                Text(
                    text = stringResource(R.string.browser_home_tip),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun SearchHero(
    query: String,
    onQueryChange: (String) -> Unit,
    onSearch: () -> Unit,
    onPaste: () -> Unit,
) {
    val scheme = MaterialTheme.colorScheme

    SoftCard {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconTile(
                    icon = Icons.Filled.Language,
                    tint = scheme.primary,
                    size = 40.dp,
                )
                Spacer(Modifier.width(12.dp))
                Column {
                    Text(
                        text = stringResource(R.string.browser_home_title),
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                    )
                    Text(
                        text = stringResource(R.string.browser_home_subtitle),
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            Surface(
                shape = RoundedCornerShape(16.dp),
                color = scheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    TextField(
                        value = query,
                        onValueChange = onQueryChange,
                        placeholder = {
                            Text(
                                stringResource(R.string.browser_address_hint),
                                style = MaterialTheme.typography.bodyMedium,
                                color = scheme.onSurfaceVariant,
                            )
                        },
                        singleLine = true,
                        textStyle = MaterialTheme.typography.bodyMedium,
                        keyboardOptions = KeyboardOptions(
                            keyboardType = KeyboardType.Uri,
                            imeAction = ImeAction.Go,
                        ),
                        keyboardActions = KeyboardActions(onGo = { onSearch() }),
                        colors = TextFieldDefaults.colors(
                            focusedContainerColor = Color.Transparent,
                            unfocusedContainerColor = Color.Transparent,
                            focusedIndicatorColor = Color.Transparent,
                            unfocusedIndicatorColor = Color.Transparent,
                        ),
                        modifier = Modifier.weight(1f),
                    )
                    Spacer(Modifier.width(4.dp))
                    SoftIconButton(
                        onClick = onPaste,
                        icon = Icons.Filled.ContentPaste,
                        contentDescription = stringResource(R.string.browser_home_paste),
                        size = 36.dp,
                    )
                    Spacer(Modifier.width(4.dp))
                    SoftIconButton(
                        onClick = onSearch,
                        icon = Icons.Filled.Search,
                        contentDescription = stringResource(R.string.action_search),
                        tint = scheme.primary,
                        size = 36.dp,
                        highlighted = true,
                    )
                    Spacer(Modifier.width(6.dp))
                }
            }
        }
    }
}

@Composable
private fun SectionTitle(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String) {
    SectionHeader(title = title, icon = icon)
}

@Composable
private fun SiteRow(
    title: String,
    url: String,
    primary: Boolean,
    onClick: () -> Unit,
    onRemove: (() -> Unit)? = null,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(
                    if (primary) MaterialTheme.colorScheme.primaryContainer
                    else MaterialTheme.colorScheme.surfaceVariant,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Text(
                text = faviconLetter(title, url),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                color = if (primary) MaterialTheme.colorScheme.onPrimaryContainer
                else MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.bodyMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = hostOf(url),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        if (onRemove != null) {
            SoftIconButton(
                onClick = onRemove,
                icon = Icons.Filled.Close,
                contentDescription = stringResource(R.string.browser_home_forget),
                size = 32.dp,
            )
        }
    }
}

/** The first letter of the site, so each row has a quick visual anchor. */
internal fun faviconLetter(title: String, url: String): String {
    val source = title.trim().ifBlank { hostOf(url) }
    return source.firstOrNull { it.isLetterOrDigit() }?.uppercase() ?: "?"
}

/** The host without "www.", or the whole address when it is not a normal URL. */
internal fun hostOf(url: String): String = runCatching {
    val host = android.net.Uri.parse(url).host.orEmpty()
    host.removePrefix("www.").ifBlank { url.trim() }
}.getOrDefault(url.trim())
