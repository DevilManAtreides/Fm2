package dev.cluvex.strata.ui

import android.content.Context
import android.os.Environment
import android.os.StatFs
import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.cluvex.strata.core.model.AppearancePrefs
import dev.cluvex.strata.core.model.CornerStyle
import dev.cluvex.strata.core.model.ThemeMode
import dev.cluvex.strata.core.model.ThemeStyle

private val CARDS = listOf("folders" to "Folders", "tools" to "Tools", "themes" to "Themes", "storage" to "Storage")

private class Preset(val name: String, val apply: (AppearancePrefs) -> AppearancePrefs)

private fun look(name: String, mode: ThemeMode, seed: Long, style: ThemeStyle, corners: CornerStyle, black: Boolean = false) =
    Preset(name) { it.copy(themeMode = mode, wallpaperColors = false, seed = seed.toInt(), style = style, corners = corners, pureBlack = black) }

private val PRESETS = listOf(
    Preset("Wallpaper") { it.copy(themeMode = ThemeMode.SYSTEM, wallpaperColors = true, style = ThemeStyle.TONAL_SPOT, corners = CornerStyle.ROUND, pureBlack = false) },
    look("Midnight", ThemeMode.DARK, 0xFF3D5AFE, ThemeStyle.TONAL_SPOT, CornerStyle.ROUND, black = true),
    look("Forest", ThemeMode.SYSTEM, 0xFF2E7D32, ThemeStyle.TONAL_SPOT, CornerStyle.SOFT),
    look("Sunset", ThemeMode.SYSTEM, 0xFFFF6D00, ThemeStyle.VIBRANT, CornerStyle.EXTRA),
    look("Candy", ThemeMode.LIGHT, 0xFFE91E63, ThemeStyle.FRUIT_SALAD, CornerStyle.EXTRA),
    look("Mono", ThemeMode.DARK, 0xFF808080, ThemeStyle.MONOCHROME, CornerStyle.SQUARE),
)

@Composable
fun Dashboard(
    onFolder: (String) -> Unit,
    onMenu: () -> Unit,
    onRecycleBin: () -> Unit,
    onSettings: () -> Unit,
    onTheme: ((AppearancePrefs) -> AppearancePrefs) -> Unit,
) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("dashboard", Context.MODE_PRIVATE) }
    var order by remember {
        val saved = prefs.getString("order", "").orEmpty().split(",").filter { id -> CARDS.any { it.first == id } }
        mutableStateOf(saved + CARDS.map { it.first }.filter { it !in saved })
    }
    var hidden by remember { mutableStateOf(prefs.getStringSet("hidden", setOf("storage")).orEmpty().toSet()) }
    var columns by remember { mutableStateOf(prefs.getInt("columns", 2)) }
    var editing by remember { mutableStateOf(false) }
    fun save() = prefs.edit().putString("order", order.joinToString(",")).putStringSet("hidden", hidden).putInt("columns", columns).apply()
    fun move(from: Int, to: Int) {
        if (to !in order.indices) return
        order = order.toMutableList().apply { add(to, removeAt(from)) }
        save()
    }
    val root = Environment.getExternalStorageDirectory()

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onMenu) { Text("Menu") }
            Text("Home", Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium)
            TextButton({ editing = !editing }) { Text(if (editing) "Done" else "Customise") }
        }
        Button({ onFolder(root.path) }, Modifier.fillMaxWidth()) { Text("Browse internal storage") }
        if (editing) FilledTonalButton({ columns = columns % 3 + 1; save() }) { Text("Tiles per row: $columns") }

        order.forEachIndexed { index, id ->
            val shown = id !in hidden
            if (shown || editing) Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(CARDS.first { it.first == id }.second, style = MaterialTheme.typography.titleMedium)
                    if (editing) Row {
                        TextButton({ move(index, index - 1) }) { Text("Up") }
                        TextButton({ move(index, index + 1) }) { Text("Down") }
                        TextButton({ hidden = if (shown) hidden + id else hidden - id; save() }) { Text(if (shown) "Hide" else "Show") }
                    } else when (id) {
                        "folders" -> Tiles(columns, listOf("Download", "DCIM", "Pictures", "Music", "Movies", "Documents").map { name ->
                            name to { onFolder(root.resolve(name).path) }
                        })
                        "tools" -> Tiles(columns, listOf("Recycle bin" to onRecycleBin, "Settings" to onSettings))
                        "themes" -> Tiles(columns, PRESETS.map { preset -> preset.name to { onTheme(preset.apply) } })
                        "storage" -> {
                            val stat = remember { StatFs(root.path) }
                            val used = stat.totalBytes - stat.availableBytes
                            LinearProgressIndicator({ used.toFloat() / stat.totalBytes }, Modifier.fillMaxWidth())
                            Text("${Formatter.formatFileSize(context, stat.availableBytes)} free of ${Formatter.formatFileSize(context, stat.totalBytes)}")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun Tiles(columns: Int, items: List<Pair<String, () -> Unit>>) {
    items.chunked(columns).forEach { line ->
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            line.forEach { (label, action) -> FilledTonalButton(action, Modifier.weight(1f)) { Text(label, maxLines = 1) } }
            repeat(columns - line.size) { Column(Modifier.weight(1f)) {} }
        }
    }
}
