package com.bazaku.wallchanger.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.bazaku.wallchanger.wallpaper.WallpaperChangeInterval
import com.bazaku.wallchanger.wallpaper.WallpaperLightDetectionArea
import com.bazaku.wallchanger.wallpaper.WallpaperSettingsStore
import com.bazaku.wallchanger.wallpaper.jpegExportQualityLevels
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    settings: WallpaperSettingsStore? = null,
    modifier: Modifier = Modifier,
    onOpenDebug: () -> Unit = {},
) {
    val context = LocalContext.current
    val resolvedSettings = settings ?: remember(context) { WallpaperSettingsStore(context) }
    var changeOnUnlockEnabled by remember(resolvedSettings) {
        mutableStateOf(resolvedSettings.changeOnUnlockEnabled)
    }
    var wallpaperChangeInterval by remember(resolvedSettings) {
        mutableStateOf(resolvedSettings.wallpaperChangeInterval)
    }
    var wallpaperDimOpacity by remember(resolvedSettings) {
        mutableStateOf(resolvedSettings.wallpaperDimOpacity)
    }
    var dimOnlyOnLightWallpaper by remember(resolvedSettings) {
        mutableStateOf(resolvedSettings.dimOnlyOnLightWallpaper)
    }

    var lightDetectionArea by remember(resolvedSettings) {
        mutableStateOf(resolvedSettings.wallpaperLightDetectionArea)
    }

    var jpegExportQuality by remember(resolvedSettings) {
        mutableStateOf(resolvedSettings.jpegExportQuality)
    }

    Scaffold(
        modifier = modifier,
        containerColor = Color.Transparent,
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = "Settings",
                    )
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = Color.Transparent,
                ),
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState()),
        ) {
            WallpaperSettingRow(
                label = "Change wallpaper on unlock",
                checked = changeOnUnlockEnabled,
                onCheckedChange = { enabled ->
                    changeOnUnlockEnabled = enabled
                    resolvedSettings.changeOnUnlockEnabled = enabled
                },
            )
            WallpaperIntervalSetting(
                selectedInterval = wallpaperChangeInterval,
                onIntervalSelected = { interval ->
                    wallpaperChangeInterval = interval
                    resolvedSettings.wallpaperChangeInterval = interval
                },
            )
            WallpaperDimSetting(
                opacity = wallpaperDimOpacity,
                onOpacityChanged = { opacity ->
                    wallpaperDimOpacity = opacity
                    resolvedSettings.wallpaperDimOpacity = opacity
                },
            )
            WallpaperSettingRow(
                label = "Dim only on light wallpaper",
                checked = dimOnlyOnLightWallpaper,
                onCheckedChange = { enabled ->
                    dimOnlyOnLightWallpaper = enabled
                    resolvedSettings.dimOnlyOnLightWallpaper = enabled
                },
            )
            if (dimOnlyOnLightWallpaper) {
                Column(Modifier.selectableGroup().padding(horizontal = 16.dp, vertical = 8.dp)) {
                    Text("Light detection area")
                    WallpaperLightDetectionArea.entries.forEach { area ->
                        Row(
                            modifier = Modifier.fillMaxWidth().selectable(
                                selected = lightDetectionArea == area,
                                role = Role.RadioButton,
                                onClick = {
                                    lightDetectionArea = area
                                    resolvedSettings.wallpaperLightDetectionArea = area
                                },
                            ).padding(vertical = 12.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            RadioButton(selected = lightDetectionArea == area, onClick = null)
                            Text(area.label)
                        }
                    }
                }
            }
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text("JPEG export quality", modifier = Modifier.weight(1f))
                    Text(jpegExportQuality.toString(), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Slider(
                    value = jpegExportQuality.toFloat(),
                    onValueChange = { value ->
                        val quality = value.roundToInt()
                        jpegExportQuality = quality
                        resolvedSettings.jpegExportQuality = quality
                    },
                    valueRange = jpegExportQualityLevels.first.toFloat()..jpegExportQualityLevels.last.toFloat(),
                    steps = jpegExportQualityLevels.count() - 2,
                    modifier = Modifier.semantics { contentDescription = "JPEG export quality" },
                )
            }
            WallpaperDebugSettingRow(onClick = onOpenDebug)
        }
    }
}

@Composable
private fun WallpaperDebugSettingRow(onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp)
            .clickable(onClick = onClick),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = "Wallpaper debug",
            modifier = Modifier.weight(1f),
        )
        Text(
            text = "›",
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.headlineSmall,
        )
    }
}

@Composable
private fun WallpaperIntervalSetting(
    selectedInterval: WallpaperChangeInterval,
    onIntervalSelected: (WallpaperChangeInterval) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Auto change wallpaper",
                modifier = Modifier.weight(1f),
            )
            Text(
                text = selectedInterval.label,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Slider(
            value = selectedInterval.ordinal.toFloat(),
            onValueChange = { value ->
                onIntervalSelected(WallpaperChangeInterval.entries[value.roundToInt()])
            },
            valueRange = 0f..WallpaperChangeInterval.entries.lastIndex.toFloat(),
            steps = WallpaperChangeInterval.entries.size - 2,
        )
    }
}

@Composable
private fun WallpaperDimSetting(
    opacity: Float,
    onOpacityChanged: (Float) -> Unit,
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = "Dim wallpaper",
                modifier = Modifier.weight(1f),
            )
            Text(
                text = "${(opacity * 100).roundToInt()}%",
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        Slider(
            value = opacity,
            onValueChange = onOpacityChanged,
            valueRange = 0f..1f,
            steps = 19,
        )
    }
}

@Composable
private fun WallpaperSettingRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(
            text = label,
            modifier = Modifier.weight(1f),
        )
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
        )
    }
}
