package dev.cluvex.strata.ui

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.delay
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Look of one surface: the app background ("app") or the storage card ("card"). */
class Look(private val key: String) {
    var color by mutableStateOf(0)
    var image by mutableStateOf("")
    var blur by mutableStateOf(0f)
    var opacity by mutableStateOf(1f)
    val active get() = color != 0 || image.isNotEmpty()

    fun load(c: Context) {
        val p = c.getSharedPreferences("look", Context.MODE_PRIVATE)
        color = p.getInt("$key.color", 0)
        image = p.getString("$key.image", "").orEmpty()
        blur = p.getFloat("$key.blur", 0f)
        opacity = p.getFloat("$key.opacity", 1f)
    }

    fun save(c: Context) = c.getSharedPreferences("look", Context.MODE_PRIVATE).edit()
        .putInt("$key.color", color).putString("$key.image", image)
        .putFloat("$key.blur", blur).putFloat("$key.opacity", opacity).apply()
}

object Looks {
    val app = Look("app")
    val card = Look("card")
    private val others = mutableMapOf<String, Look>()
    private var loaded = false
    fun of(c: Context, id: String): Look = if (id == "storage") card else others.getOrPut(id) { Look("card_$id").also { it.load(c) } }
    fun load(c: Context) {
        if (loaded) return
        app.load(c)
        card.load(c)
        loaded = true
    }
}

@Composable
fun LookLayer(look: Look, modifier: Modifier, fallbackImage: String = "") {
    val image = look.image.ifEmpty { fallbackImage }
    Box(modifier) {
        if (look.color != 0) Box(Modifier.matchParentSize().background(Color(look.color).copy(alpha = look.opacity)))
        if (image.isNotEmpty()) {
            val alpha = if (look.color != 0) 0.65f else look.opacity
            val radius = look.blur.toInt()
            if (radius == 0) {
                AsyncImage(File(image), null, Modifier.matchParentSize(), contentScale = ContentScale.Crop, alpha = alpha)
            } else {
                // Blurred once in the background and reused, so drawing a frame costs the same as a plain image
                val blurred by produceState(BlurCache.get("$image:$radius"), image, radius) {
                    delay(150)
                    value = withContext(Dispatchers.Default) { BlurCache.load(image, radius) }
                }
                blurred?.let { Image(it, null, Modifier.matchParentSize(), contentScale = ContentScale.Crop, alpha = alpha) }
            }
        }
    }
}

private object BlurCache {
    private val cache = android.util.LruCache<String, ImageBitmap>(6)
    fun get(key: String): ImageBitmap? = cache.get(key)

    fun load(path: String, radius: Int): ImageBitmap? = get("$path:$radius") ?: runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(path, bounds)
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / sample > 640) sample *= 2
        val source = BitmapFactory.decodeFile(path, BitmapFactory.Options().apply { inSampleSize = sample })!!
        val w = source.width
        val h = source.height
        var from = IntArray(w * h)
        var to = IntArray(w * h)
        source.getPixels(from, 0, w, 0, 0, w, h)
        val r = (radius / 3).coerceAtLeast(1)
        // Three box passes in each direction look like a Gaussian blur
        repeat(3) {
            pass(from, to, h, w, w, 1, r)
            pass(to, from, w, h, 1, w, r)
        }
        Bitmap.createBitmap(from, w, h, Bitmap.Config.ARGB_8888).asImageBitmap().also { cache.put("$path:$radius", it) }
    }.getOrNull()

    private fun pass(src: IntArray, dst: IntArray, lines: Int, length: Int, lineStep: Int, step: Int, r: Int) {
        val span = r * 2 + 1
        for (line in 0 until lines) {
            val start = line * lineStep
            var red = 0
            var green = 0
            var blue = 0
            fun at(i: Int) = src[start + i.coerceIn(0, length - 1) * step]
            for (i in -r..r) {
                val p = at(i)
                red += p shr 16 and 255
                green += p shr 8 and 255
                blue += p and 255
            }
            for (i in 0 until length) {
                dst[start + i * step] = (255 shl 24) or (red / span shl 16) or (green / span shl 8) or (blue / span)
                val add = at(i + r + 1)
                val drop = at(i - r)
                red += (add shr 16 and 255) - (drop shr 16 and 255)
                green += (add shr 8 and 255) - (drop shr 8 and 255)
                blue += (add and 255) - (drop and 255)
            }
        }
    }
}

/** Draws the chosen background behind a whole screen and lets the screen show it. */
@Composable
fun Backdrop(content: @Composable () -> Unit) {
    val context = LocalContext.current
    remember { Looks.load(context) }
    val scheme = MaterialTheme.colorScheme
    val on = Looks.app.active
    Box(Modifier.fillMaxSize().background(scheme.background).clip(androidx.compose.ui.graphics.RectangleShape), propagateMinConstraints = true) {
        if (on) LookLayer(Looks.app, Modifier.matchParentSize())
        MaterialTheme(colorScheme = if (on) scheme.copy(background = Color.Transparent, surface = Color.Transparent) else scheme) {
            CompositionLocalProvider(LocalContentColor provides scheme.onBackground) { content() }
        }
    }
}

private val SWATCHES = listOf(0, 0xFF101418, 0xFF1A237E, 0xFF004D40, 0xFF4A148C, 0xFF880E4F, 0xFF3E2723, 0xFFECEFF1).map { it.toInt() }

@Composable
fun LookEditor(title: String, look: Look) {
    val context = LocalContext.current
    val pick = rememberImagePick { path ->
        look.image = path
        look.save(context)
    }
    Text(title, style = MaterialTheme.typography.titleMedium)
    Swatches(look.color) { value -> look.color = value; look.save(context) }
    Row {
        TextButton(pick) { Text("Choose image") }
        TextButton({ look.image = ""; look.color = 0; look.blur = 0f; look.opacity = 1f; look.save(context) }) { Text("Reset") }
    }
    Text("Blur")
    Slider(look.blur, { look.blur = it }, valueRange = 0f..40f, onValueChangeFinished = { look.save(context) })
    Text("Opacity")
    Slider(look.opacity, { look.opacity = it }, valueRange = 0.1f..1f, onValueChangeFinished = { look.save(context) })
}

@Composable
private fun rememberImagePick(onPath: (String) -> Unit): () -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) scope.launch {
            val path = withContext(Dispatchers.IO) {
                runCatching {
                    val file = File(context.filesDir, "look-${System.currentTimeMillis()}")
                    context.contentResolver.openInputStream(uri)!!.use { input -> file.outputStream().use { input.copyTo(it) } }
                    file.path
                }.getOrNull()
            }
            if (path != null) onPath(path)
        }
    }
    return { picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) }
}

@Composable
private fun Swatches(selected: Int, onPick: (Int) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        SWATCHES.forEach { value ->
            Surface(
                onClick = { onPick(value) },
                shape = CircleShape,
                color = if (value == 0) MaterialTheme.colorScheme.surfaceVariant else Color(value),
                modifier = Modifier.size(32.dp),
            ) {
                Box(contentAlignment = Alignment.Center) { if (selected == value) Text("✓", color = Color.Gray) }
            }
        }
    }
}

val HOME_CARDS = listOf("storage" to "Storage card", "categories" to "Categories card", "folders" to "Folders card", "themes" to "Themes card", "tools" to "Tools card")

object HomeConfig {
    var order by mutableStateOf(HOME_CARDS.map { it.first })
    var hidden by mutableStateOf(emptySet<String>())
    var chart by mutableStateOf("Pie")
    var dots by mutableStateOf(0)
    var icon by mutableStateOf("")
    private var loaded = false

    private fun prefs(c: Context) = c.getSharedPreferences("dashboard", Context.MODE_PRIVATE)

    fun load(c: Context) {
        if (loaded) return
        val p = prefs(c)
        val saved = p.getString("order2", "").orEmpty().split(",").filter { id -> HOME_CARDS.any { it.first == id } }
        order = saved + HOME_CARDS.map { it.first }.filter { it !in saved }
        hidden = p.getStringSet("hidden2", emptySet()).orEmpty().toSet()
        chart = p.getString("chart", "Pie") ?: "Pie"
        dots = p.getInt("dots", 0)
        icon = p.getString("icon", "").orEmpty()
        loaded = true
    }

    fun save(c: Context) = prefs(c).edit().putString("order2", order.joinToString(",")).putStringSet("hidden2", hidden)
        .putString("chart", chart).putInt("dots", dots).putString("icon", icon).apply()

    fun move(c: Context, id: String, by: Int) {
        val from = order.indexOf(id)
        val to = from + by
        if (from < 0 || to !in order.indices) return
        order = order.toMutableList().apply { add(to, removeAt(from)) }
        save(c)
    }
}

@Composable
fun CardSettings(id: String) {
    val context = LocalContext.current
    remember { HomeConfig.load(context); Looks.load(context) }
    val shown = id !in HomeConfig.hidden
    Text(HOME_CARDS.first { it.first == id }.second, style = MaterialTheme.typography.titleLarge)
    Row {
        TextButton({ HomeConfig.move(context, id, -1) }) { Text("Move up") }
        TextButton({ HomeConfig.move(context, id, 1) }) { Text("Move down") }
        if (id != "tools") TextButton({
            HomeConfig.hidden = if (shown) HomeConfig.hidden + id else HomeConfig.hidden - id
            HomeConfig.save(context)
        }) { Text(if (shown) "Hide" else "Show") }
    }
    if (id == "storage") Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf("Pie", "Bar", "Cylinder").forEach { name ->
            FilterChip(selected = HomeConfig.chart == name, onClick = { HomeConfig.chart = name; HomeConfig.save(context) }, label = { Text(name) })
        }
    }
    LookEditor("Background", Looks.of(context, id))
}

/** Everything under Settings, Look and feel, Home screen. */
@Composable
fun HomeSettings() {
    val context = LocalContext.current
    remember { HomeConfig.load(context); Looks.load(context) }
    val pickIcon = rememberImagePick { path ->
        HomeConfig.icon = path
        HomeConfig.save(context)
    }
    Column(Modifier.padding(horizontal = 16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Home icon", style = MaterialTheme.typography.titleLarge)
        Row {
            TextButton(pickIcon) { Text("Load icon") }
            TextButton({ HomeConfig.icon = ""; HomeConfig.save(context) }) { Text("Default") }
        }
        Text("Three-dot color", style = MaterialTheme.typography.titleLarge)
        Swatches(HomeConfig.dots) { HomeConfig.dots = it; HomeConfig.save(context) }
        HorizontalDivider()
        LookEditor("App background (every screen)", Looks.app)
        HOME_CARDS.forEach { (id, _) ->
            HorizontalDivider()
            CardSettings(id)
        }
    }
}
