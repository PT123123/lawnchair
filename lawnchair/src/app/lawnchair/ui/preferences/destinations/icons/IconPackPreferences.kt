/*
 * Copyright 2021, Lawnchair
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package app.lawnchair.ui.preferences.destinations.icons

import android.content.Intent
import android.content.res.Configuration
import android.graphics.drawable.Drawable
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.lawnchair.preferences.PreferenceAdapter
import app.lawnchair.preferences.getAdapter
import app.lawnchair.preferences.preferenceManager
import app.lawnchair.ui.preferences.LocalPreferenceInteractor
import app.lawnchair.ui.preferences.components.DummyLauncherBox
import app.lawnchair.ui.preferences.components.DummyLauncherLayout
import app.lawnchair.ui.preferences.components.WallpaperPreview
import app.lawnchair.ui.preferences.components.WithWallpaper
import app.lawnchair.ui.preferences.components.invariantDeviceProfile
import app.lawnchair.ui.preferences.components.layout.NestedScrollStretch
import app.lawnchair.ui.preferences.components.layout.PreferenceLayout
import app.lawnchair.ui.theme.preferenceGroupColor
import com.android.launcher3.R
import com.android.launcher3.util.MSDLPlayerWrapper
import com.google.accompanist.drawablepainter.rememberDrawablePainter
import com.google.android.msdl.data.model.MSDLToken

data class IconPackInfo(
    val name: String,
    val packageName: String,
    val icon: Drawable,
)

private enum class IconPackCategory(val labelRes: Int) {
    ALL(R.string.icon_pack_filter_all),
    TRANSPARENT(R.string.icon_pack_filter_transparent),
    GRADIENT(R.string.icon_pack_filter_gradient),
    GLASS(R.string.icon_pack_filter_glass),
    GEOMETRIC(R.string.icon_pack_filter_geometric),
    SYSTEM(R.string.icon_pack_filter_system),
    EXTERNAL(R.string.icon_pack_filter_external),
}

@Composable
fun IconPackPreferences(
    modifier: Modifier = Modifier,
) {
    val prefs = preferenceManager()
    val iconPackAdapter = prefs.iconPackPackage.getAdapter()
    val isPortrait = LocalConfiguration.current.orientation == Configuration.ORIENTATION_PORTRAIT
    val scrollState = rememberScrollState()

    PreferenceLayout(
        label = stringResource(id = R.string.icon_pack),
        modifier = modifier,
        isExpandedScreen = true,
        scrollState = if (isPortrait) null else scrollState,
    ) {
        if (isPortrait) {
            Column(
                modifier = Modifier
                    .weight(weight = 1f)
                    .fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                WithWallpaper { wallpaper ->
                    DummyLauncherBox(
                        modifier = Modifier
                            .fillMaxHeight()
                            .padding(top = 8.dp)
                            .clip(MaterialTheme.shapes.large),
                    ) {
                        WallpaperPreview(
                            wallpaper = wallpaper,
                            modifier = Modifier.fillMaxSize(),
                        )
                        key(iconPackAdapter.state.value) {
                            DummyLauncherLayout(
                                idp = invariantDeviceProfile(),
                                modifier = Modifier.fillMaxSize(),
                            )
                        }
                    }
                }
            }
        }
        IconPackGrid(adapter = iconPackAdapter)
    }
}

@Composable
fun IconPackGrid(
    adapter: PreferenceAdapter<String>,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val mMSDLPlayerWrapper = MSDLPlayerWrapper.INSTANCE.get(context)
    val preferenceInteractor = LocalPreferenceInteractor.current

    val iconPacks by preferenceInteractor.iconPacks.collectAsStateWithLifecycle()

    val lazyListState = rememberLazyListState()
    val padding = 12.dp
    val englishPackNames = androidx.compose.runtime.remember(context) {
        context.resources.getStringArray(R.array.icon_pack_search_names)
    }
    var searchQuery by rememberSaveable { mutableStateOf("") }
    var selectedCategoryName by rememberSaveable { mutableStateOf(IconPackCategory.ALL.name) }
    val selectedCategory = IconPackCategory.entries.firstOrNull { it.name == selectedCategoryName }
        ?: IconPackCategory.ALL
    val visibleIconPacks = iconPacks.filter { item ->
        val matchesCategory = selectedCategory == IconPackCategory.ALL || item.category() == selectedCategory
        val query = searchQuery.trim()
        val packageIndex = builtinPackIndex(item.packageName)
        val englishName = packageIndex?.let { englishPackNames.getOrNull(it - 1) }.orEmpty()
        val matchesSearch = query.isBlank() ||
            item.name.contains(query, ignoreCase = true) ||
            englishName.contains(query, ignoreCase = true) ||
            item.packageName.contains(query, ignoreCase = true) ||
            context.getString(item.category().labelRes).contains(query, ignoreCase = true)
        matchesCategory && matchesSearch
    }

    val selectedPack = adapter.state.value
    LaunchedEffect(selectedPack) {
        val selectedIndex = visibleIconPacks.indexOfFirst { it.packageName == selectedPack }
        if (selectedIndex != -1) {
            lazyListState.animateScrollToItem(selectedIndex)
        }
    }
    LaunchedEffect(searchQuery, selectedCategory) {
        if (visibleIconPacks.isNotEmpty()) lazyListState.animateScrollToItem(0)
    }

    Column(modifier = modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            modifier = Modifier.fillMaxWidth().padding(horizontal = padding),
            singleLine = true,
            shape = MaterialTheme.shapes.large,
            placeholder = { Text(stringResource(R.string.icon_pack_search_placeholder)) },
            leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
            trailingIcon = {
                if (searchQuery.isNotEmpty()) {
                    IconButton(onClick = { searchQuery = "" }) {
                        Icon(Icons.Outlined.Close, contentDescription = stringResource(R.string.icon_pack_clear_search))
                    }
                }
            },
        )
        LazyRow(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            contentPadding = PaddingValues(horizontal = padding),
            modifier = Modifier.fillMaxWidth(),
        ) {
            items(IconPackCategory.entries, key = { it.name }) { category ->
                FilterChip(
                    selected = selectedCategory == category,
                    onClick = { selectedCategoryName = category.name },
                    label = { Text(stringResource(category.labelRes)) },
                )
            }
        }
        Text(
            text = stringResource(R.string.icon_pack_search_result_count, visibleIconPacks.size),
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = padding),
        )

        BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
            val iconPackItemWidth = getIconPackItemWidth(
                availableWidth = this.maxWidth.value - padding.value,
                minimumWidth = 104f,
                gutterWidth = padding.value,
            )
            if (visibleIconPacks.isEmpty()) {
                Text(
                    text = stringResource(R.string.icon_pack_search_no_results),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = padding, vertical = 28.dp),
                    textAlign = TextAlign.Center,
                )
            } else {
                NestedScrollStretch {
                    LazyRow(
                        state = lazyListState,
                        horizontalArrangement = Arrangement.spacedBy(space = padding),
                        contentPadding = PaddingValues(horizontal = padding),
                        modifier = Modifier
                            .padding(bottom = 6.dp)
                            .fillMaxWidth(),
                    ) {
                        items(visibleIconPacks, { it.packageName }) { item ->
                            IconPackItem(
                                item = item,
                                selected = item.packageName == adapter.state.value,
                                modifier = Modifier.width(iconPackItemWidth.dp),
                            ) {
                                mMSDLPlayerWrapper.playToken(MSDLToken.TAP_HIGH_EMPHASIS)
                                adapter.onChange(item.packageName)
                            }
                        }
                        if (searchQuery.isBlank() && (selectedCategory == IconPackCategory.ALL || selectedCategory == IconPackCategory.EXTERNAL)) {
                            item {
                                val toastMessage = stringResource(R.string.error_no_market_or_browser_installed)
                                IconPackItem(
                                    label = stringResource(R.string.get_more_icon_packs),
                                    icon = { iconModifier ->
                                        Box(iconModifier) {
                                            Icon(
                                                imageVector = Icons.Outlined.Storefront,
                                                contentDescription = null,
                                                tint = MaterialTheme.colorScheme.primary,
                                                modifier = Modifier.size(36.dp).align(Alignment.Center),
                                            )
                                        }
                                    },
                                    selected = false,
                                    onClick = {
                                        mMSDLPlayerWrapper.playToken(MSDLToken.TAP_MEDIUM_EMPHASIS)
                                        val intent = Intent(
                                            Intent.ACTION_VIEW,
                                            "market://search?q=icon+pack&c=apps".toUri(),
                                        )
                                        try {
                                            context.startActivity(intent)
                                        } catch (_: Exception) {
                                            try {
                                                context.startActivity(
                                                    Intent(
                                                        Intent.ACTION_VIEW,
                                                        "https://play.google.com/store/search?q=icon+pack&c=apps".toUri(),
                                                    ),
                                                )
                                            } catch (_: Exception) {
                                                Toast.makeText(context, toastMessage, Toast.LENGTH_SHORT).show()
                                            }
                                        }
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun IconPackInfo.category(): IconPackCategory {
    if (packageName.isEmpty()) return IconPackCategory.SYSTEM
    val index = builtinPackIndex(packageName)
    if (index == null) return IconPackCategory.EXTERNAL
    return when (index) {
        in 1..30 -> IconPackCategory.TRANSPARENT
        in 31..35 -> IconPackCategory.GRADIENT
        in 36..40 -> IconPackCategory.GLASS
        in 41..50 -> IconPackCategory.GEOMETRIC
        else -> IconPackCategory.EXTERNAL
    }
}

private fun builtinPackIndex(packageName: String): Int? = when (packageName) {
    "app.lawnchair.builtin.mono" -> 1
    "app.lawnchair.builtin.soft" -> 31
    "app.lawnchair.builtin.circle" -> 41
    else -> packageName.substringAfterLast('p').toIntOrNull()?.takeIf { it in 1..50 }
}

private fun getIconPackItemWidth(
    availableWidth: Float,
    minimumWidth: Float,
    gutterWidth: Float,
): Float {
    var gutterCount = 2f
    var visibleItemCount = gutterCount + 0.5f
    var iconPackItemWidth = minimumWidth
    while (true) {
        gutterCount += 1f
        visibleItemCount += 1f
        val possibleIconPackItemWidth = (availableWidth - gutterCount * gutterWidth) / visibleItemCount
        if (possibleIconPackItemWidth >= minimumWidth) {
            iconPackItemWidth = possibleIconPackItemWidth
        } else {
            break
        }
    }
    return iconPackItemWidth
}

@Composable
fun IconPackItem(
    item: IconPackInfo,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    IconPackItem(
        label = item.name,
        icon = { iconModifier ->
            Image(
                modifier = iconModifier,
                painter = rememberDrawablePainter(drawable = item.icon),
                contentDescription = null,
            )
        },
        selected = selected,
        modifier = modifier,
        onClick = onClick,
    )
}

@Composable
fun IconPackItem(
    label: String,
    icon: @Composable (iconModifier: Modifier) -> Unit,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        onClick = onClick,
        shape = MaterialTheme.shapes.large,
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else preferenceGroupColor(),
        modifier = modifier,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp, horizontal = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            icon(
                Modifier
                    .size(42.dp)
                    .padding(bottom = 8.dp),
            )
            Text(
                text = label,
                textAlign = TextAlign.Center,
                overflow = TextOverflow.Ellipsis,
                maxLines = 2,
                style = MaterialTheme.typography.labelMedium.copy(fontSize = 11.sp),
            )
        }
    }
}
