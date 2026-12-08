package dev.cluvex.strata.ui

import android.content.Context
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.platform.LocalConfiguration
import android.provider.MediaStore
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Android
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Movie
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.produceState
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import kotlin.math.sin
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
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

private val CARDS = listOf("storage" to "Storage", "categories" to "Categories", "folders" to "Folders", "themes" to "Themes", "tools" to "Tools")

private enum class Kind(val label: String, val icon: ImageVector, val color: Color, val extensions: Set<String>) {
    IMAGES("Images", Icons.Rounded.Image, Color(0xFF42A5F5), setOf("jpg", "jpeg", "png", "gif", "webp", "heic", "bmp")),
    VIDEOS("Videos", Icons.Rounded.Movie, Color(0xFFEF5350), setOf("mp4", "mkv", "webm", "avi", "mov", "3gp")),
    AUDIO("Audio", Icons.Rounded.MusicNote, Color(0xFFAB47BC), setOf("mp3", "m4a", "ogg", "wav", "flac", "aac", "opus")),
    DOCUMENTS("Documents", Icons.Rounded.Description, Color(0xFFFFA726), setOf("pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "md", "epub")),
    APKS("APKs", Icons.Rounded.Android, Color(0xFF66BB6A), setOf("apk", "apks", "xapk", "apkm")),
    ARCHIVES("Archives", Icons.Rounded.FolderZip, Color(0xFF8D6E63), setOf("zip", "rar", "7z", "tar", "gz", "xz")),
}

private class Entry(val path: String, val size: Long)

// Kept in memory so returning to Home is instant while a fresh scan runs
private var lastScan: Map<Kind, List<Entry>> = emptyMap()

private fun scan(context: Context): Map<Kind, List<Entry>> {
    val found = Kind.entries.associateWith { mutableListOf<Entry>() }
    val columns = arrayOf(MediaStore.MediaColumns.DATA, MediaStore.MediaColumns.SIZE)
    context.contentResolver.query(MediaStore.Files.getContentUri("external"), columns, null, null, "date_modified DESC")?.use { c ->
        while (c.moveToNext()) {
            val path = c.getString(0) ?: continue
            val ext = path.substringAfterLast('.', "").lowercase()
            val kind = Kind.entries.firstOrNull { ext in it.extensions } ?: continue
            found.getValue(kind).add(Entry(path, c.getLong(1)))
        }
    }
    return found
}

@Composable
private fun StorageChart(style: String, target: List<Pair<Color, Float>>, used: Float, modifier: Modifier) {
    val parts = target.map { (color, share) -> color to animateFloatAsState(share, spring(stiffness = Spring.StiffnessVeryLow), label = "share").value }
    val grow = remember(style) { Animatable(0f) }
    LaunchedEffect(style) { grow.animateTo(1f, tween(1600, easing = FastOutSlowInEasing)) }
    val wave = if (style == "Cylinder") rememberInfiniteTransition(label = "wave").animateFloat(0f, 6.2832f, infiniteRepeatable(tween(2200, easing = LinearEasing)), label = "phase") else null
    val track = MaterialTheme.colorScheme.surfaceVariant
    val liquid = MaterialTheme.colorScheme.primary
    Box(modifier, contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val g = grow.value
            when (style) {
                "Pie" -> {
                    val d = minOf(size.width, size.height) - 22.dp.toPx()
                    val at = Offset((size.width - d) / 2, (size.height - d) / 2)
                    val ring = Stroke(22.dp.toPx())
                    drawArc(track, 0f, 360f, false, at, Size(d, d), style = ring)
                    var start = -90f
                    parts.forEach { (color, share) ->
                        val sweep = share * 360f * g
                        drawArc(color, start, sweep, false, at, Size(d, d), style = ring)
                        start += sweep
                    }
                }
                "Bar" -> {
                    // Segments rise one after another
                    val slot = size.width / parts.size
                    val top = parts.maxOf { it.second }.coerceAtLeast(0.01f)
                    parts.forEachIndexed { i, (color, share) ->
                        val t = (g * (parts.size + 2) - i).div(3f).coerceIn(0f, 1f)
                        val h = (size.height * share / top * t).coerceAtLeast(6.dp.toPx())
                        drawRoundRect(color, Offset(i * slot + slot * 0.15f, size.height - h), Size(slot * 0.7f, h), CornerRadius(8.dp.toPx()))
                    }
                }
                else -> {
                    val w = minOf(110.dp.toPx(), size.width * 0.8f)
                    val lid = 28.dp.toPx()
                    val left = (size.width - w) / 2
                    val bottom = size.height - lid / 2
                    val level = bottom - (bottom - lid / 2) * used * g
                    drawRect(track, Offset(left, lid / 2), Size(w, bottom - lid / 2))
                    drawOval(track, Offset(left, bottom - lid / 2), Size(w, lid))
                    val water = Path().apply {
                        moveTo(left, level)
                        for (step in 0..24) lineTo(left + w * step / 24, level + sin((wave?.value ?: 0f) + step / 4f) * 5.dp.toPx())
                        lineTo(left + w, bottom)
                        lineTo(left, bottom)
                        close()
                    }
                    drawPath(water, liquid)
                    drawOval(liquid, Offset(left, bottom - lid / 2), Size(w, lid))
                    drawOval(liquid.copy(alpha = 0.5f), Offset(left, level - lid / 2), Size(w, lid))
                    drawOval(track, Offset(left, 0f), Size(w, lid), style = Stroke(2.dp.toPx()))
                }
            }
        }
        if (style == "Pie") Text("${(used * 100).toInt()}% used", style = MaterialTheme.typography.titleMedium)
    }
}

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
        val saved = prefs.getString("order2", "").orEmpty().split(",").filter { id -> CARDS.any { it.first == id } }
        mutableStateOf(saved + CARDS.map { it.first }.filter { it !in saved })
    }
    var hidden by remember { mutableStateOf(prefs.getStringSet("hidden2", emptySet()).orEmpty().toSet()) }
    var chart by remember { mutableStateOf(prefs.getString("chart", "Pie") ?: "Pie") }
    var editing by remember { mutableStateOf(false) }
    var styling by remember { mutableStateOf(false) }
    var open by remember { mutableStateOf<Kind?>(null) }
    val files by produceState(lastScan) {
        value = withContext(Dispatchers.IO) { runCatching { scan(context) }.getOrDefault(lastScan) }
        lastScan = value
    }
    fun save() = prefs.edit().putString("order2", order.joinToString(",")).putStringSet("hidden2", hidden).putString("chart", chart).apply()
    fun move(from: Int, to: Int) {
        if (to !in order.indices) return
        order = order.toMutableList().apply { add(to, removeAt(from)) }
        save()
    }
    fun bytes(n: Long) = Formatter.formatFileSize(context, n)
    val root = Environment.getExternalStorageDirectory()

    if (styling) {
        BackHandler { styling = false }
        Column(
            Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            TextButton({ styling = false }) { Text("Back  •  Home settings") }
            LookEditor("App background (every screen)", Looks.app)
            HorizontalDivider()
            Text("Storage card chart", style = MaterialTheme.typography.titleMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                listOf("Pie", "Bar", "Cylinder").forEach { name ->
                    FilterChip(selected = chart == name, onClick = { chart = name; save() }, label = { Text(name) })
                }
            }
            LookEditor("Storage card background", Looks.card)
        }
        return
    }

    val kind = open
    if (kind != null) {
        BackHandler { open = null }
        LazyColumn(Modifier.fillMaxSize().safeDrawingPadding()) {
            item { TextButton({ open = null }) { Text("Back  •  ${kind.label}") } }
            items(files[kind].orEmpty()) { entry ->
                val file = java.io.File(entry.path)
                ListItem(
                    headlineContent = { Text(file.name) },
                    supportingContent = { Text("${bytes(entry.size)}  •  ${file.parentFile?.name}") },
                    leadingContent = { Icon(kind.icon, null, tint = kind.color) },
                    modifier = Modifier.clickable { file.parent?.let(onFolder) },
                )
            }
        }
        return
    }

    Column(
        Modifier.fillMaxSize().safeDrawingPadding().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onMenu) { Text("Menu") }
            Text("Home", Modifier.weight(1f), style = MaterialTheme.typography.headlineMedium)
            TextButton({ styling = true }) { Text("Style") }
            TextButton({ editing = !editing }) { Text(if (editing) "Done" else "Customise") }
        }
        order.forEachIndexed { index, id ->
            val shown = id !in hidden
            if (id == "storage" && shown && !editing) {
                val stat = remember { StatFs(root.path) }
                val total = stat.totalBytes
                val used = total - stat.availableBytes
                val sizes = Kind.entries.map { kind -> Triple(kind.label, kind.color, files[kind].orEmpty().sumOf { it.size }) }
                val rows = sizes + Triple("Apps and other", Color(0xFF78909C), (used - sizes.sumOf { it.third }).coerceAtLeast(0))
                val height = (LocalConfiguration.current.screenHeightDp * 0.32f).dp
                Card(
                    onClick = { onFolder(root.path) },
                    modifier = Modifier.fillMaxWidth().height(height),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = if (Looks.card.active) 0.4f else 1f)),
                ) {
                    Box(Modifier.fillMaxSize()) {
                        if (Looks.card.active || Looks.card.blur > 0f) LookLayer(Looks.card, Modifier.matchParentSize(), Looks.app.image)
                        Row(Modifier.fillMaxSize().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            StorageChart(chart, rows.map { it.second to it.third.toFloat() / total }, used.toFloat() / total, Modifier.weight(1f).fillMaxHeight())
                            Column(Modifier.weight(1f).padding(start = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf("Free" to total - used, "Used" to used, "Total" to total).forEach { (label, size) ->
                                    Column {
                                        Text(label, style = MaterialTheme.typography.labelMedium)
                                        Text(bytes(size), style = MaterialTheme.typography.titleLarge)
                                    }
                                }
                            }
                        }
                    }
                }
                Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    rows.forEach { (label, color, size) ->
                        Card {
                            Column(Modifier.padding(10.dp)) {
                                Box(Modifier.size(10.dp).background(color, CircleShape))
                                Text(label, style = MaterialTheme.typography.labelMedium)
                                Text(bytes(size), style = MaterialTheme.typography.titleSmall)
                            }
                        }
                    }
                }
            } else if (shown || editing) Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(CARDS.first { it.first == id }.second, style = MaterialTheme.typography.titleMedium)
                    if (editing) Row {
                        TextButton({ move(index, index - 1) }) { Text("Up") }
                        TextButton({ move(index, index + 1) }) { Text("Down") }
                        TextButton({ hidden = if (shown) hidden + id else hidden - id; save() }) { Text(if (shown) "Hide" else "Show") }
                    } else when (id) {
                        "categories" -> Kind.entries.chunked(3).forEach { line ->
                            Row {
                                line.forEach { kind ->
                                    Column(Modifier.weight(1f).clickable { open = kind }.padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                        Box(Modifier.size(52.dp).background(kind.color.copy(alpha = 0.18f), CircleShape), contentAlignment = Alignment.Center) {
                                            Icon(kind.icon, null, tint = kind.color)
                                        }
                                        Text(kind.label, style = MaterialTheme.typography.labelLarge)
                                        Text("${files[kind]?.size ?: 0} files", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                            }
                        }
                        "folders" -> Tiles(2, listOf("Download", "DCIM", "Pictures", "Music", "Movies", "Documents").map { name ->
                            name to { onFolder(root.resolve(name).path) }
                        })
                        "themes" -> Tiles(3, PRESETS.map { preset -> preset.name to { onTheme(preset.apply) } })
                        "tools" -> Tiles(2, listOf("Recycle bin" to onRecycleBin, "Settings" to onSettings))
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
