package net.prototux.aare.ui.car

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.LruCache
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import net.prototux.aare.ui.decodeWallpaper
import java.io.File
import java.util.UUID

/**
 * Pictures behind dashboard cards ([DashNode.Leaf.imageId], [NamedDashLayout.cardImageId]): photos the
 * user picked, copied into AARE's own files (no storage permission), scaled down, under an id the
 * layouts keep. Not in the settings backup: they belong to this phone (a restored layout without
 * its picture just has none).
 */
internal object CardImages {
    private const val DIR = "card-images"
    /** A card is at most about half a wide car screen: this is plenty, and keeps each file small. */
    private const val MAX_PX = 1280
    private val cache = LruCache<String, ImageBitmap>(8)

    private fun file(context: Context, id: String) = File(File(context.filesDir, DIR), "$id.jpg")

    /** Copies [uri] in (call off the main thread); its new id, or null if it can't be read or written. */
    fun import(context: Context, uri: Uri): String? {
        val id = UUID.randomUUID().toString()
        val out = file(context, id)
        val tmp = File(out.path + ".tmp")
        return runCatching {
            out.parentFile?.mkdirs()
            val bmp = decodeWallpaper(context, uri, MAX_PX)
            try { tmp.outputStream().use { check(bmp.compress(Bitmap.CompressFormat.JPEG, 88, it)) } } finally { bmp.recycle() }
            check(tmp.renameTo(out))
            id
        }.onFailure { tmp.delete() }.getOrNull()
    }

    /** Deletes the pictures no saved layout uses any more (call off the main thread). */
    fun prune(context: Context, used: Set<String>) {
        File(context.filesDir, DIR).listFiles()?.forEach { f ->
            if (f.nameWithoutExtension !in used || f.name.endsWith(".tmp")) { f.delete(); cache.remove(f.nameWithoutExtension) }
        }
    }

    /** The picture, or null while it loads or if it's gone. */
    fun load(context: Context, id: String): ImageBitmap? = cache.get(id) ?: runCatching {
        BitmapFactory.decodeFile(file(context, id).path)?.asImageBitmap()
    }.getOrNull()?.also { cache.put(id, it) }
}

/** The picture [id] for a card, loaded off the main thread; null without one or until it's ready. */
@Composable
internal fun rememberCardImage(id: String?): ImageBitmap? {
    val context = LocalContext.current
    val image by produceState<ImageBitmap?>(null, id) {
        value = id?.let { withContext(Dispatchers.IO) { CardImages.load(context.applicationContext, it) } }
    }
    return image
}

/** The picture behind the card being drawn (see [Card]); null: none. */
internal val LocalCardImage = staticCompositionLocalOf<ImageBitmap?> { null }

/** Over a picture with no colour of its own: dark enough for the card's light text to read. */
internal val CARD_IMAGE_SHADE = Color.Black.copy(alpha = 0.55f)

/** Picture ids are made by [CardImages]: a UUID, so nothing from a backup or a layout file can point outside its folder. */
internal fun validCardImageId(id: String): Boolean = runCatching { UUID.fromString(id).toString() == id }.getOrDefault(false)

/** The picture behind a card: its own, else its layout's. */
internal fun resolveCardImage(leafId: String?, layoutId: String?): String? = leafId ?: layoutId
