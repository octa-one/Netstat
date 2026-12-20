package aam.netstat.internal.ui.detail.renderers

import aam.netstat.api.BodyRenderer
import aam.netstat.api.RenderParams
import aam.netstat.internal.ui.common.StatCell
import aam.netstat.internal.ui.common.StatRow
import aam.netstat.internal.ui.common.formatSize
import aam.netstat.internal.ui.detail.BodyLoading
import aam.netstat.internal.ui.detail.UnreadableBodyState
import aam.netstat.internal.ui.detail.rememberBodyDocuments
import aam.netstat.internal.ui.theme.NetstatColors
import aam.netstat.internal.ui.theme.NetstatShapes
import aam.netstat.internal.ui.theme.NetstatTheme
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File

/** Longest edge we decode for the inline preview — a 12 MP response shouldn't cost 48 MB of heap. */
private const val PREVIEW_MAX_EDGE = 2048

/** Bytes one decoded pixel occupies in ARGB_8888 — the "Decoded" stat of design 2c. */
private const val BYTES_PER_PIXEL = 4

/** A decoded preview plus the image's true pixel dimensions (which survive downsampling). */
internal class DecodedImage(val bitmap: Bitmap?, val width: Int, val height: Int) {
    val decodedBytes: Long get() = width.toLong() * height.toLong() * BYTES_PER_PIXEL
}

/** Decodes bounds first, then a downsampled preview — works for in-memory and file-backed bodies. */
internal fun decodeImage(bytes: ByteArray?, file: File?): DecodedImage {
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    when {
        bytes != null -> BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        file != null -> BitmapFactory.decodeFile(file.absolutePath, bounds)
        else -> return DecodedImage(null, 0, 0)
    }
    val width = bounds.outWidth
    val height = bounds.outHeight
    if (width <= 0 || height <= 0) return DecodedImage(null, 0, 0)

    var sample = 1
    while (maxOf(width, height) / sample > PREVIEW_MAX_EDGE) sample *= 2
    val opts = BitmapFactory.Options().apply { inSampleSize = sample }
    val bitmap = runCatching {
        if (bytes != null) BitmapFactory.decodeByteArray(bytes, 0, bytes.size, opts)
        else BitmapFactory.decodeFile(file!!.absolutePath, opts)
    }.getOrNull()
    return DecodedImage(bitmap, width, height)
}

internal const val IMAGE_LABEL = "Image"

internal class ImageRenderer : BodyRenderer {
    override val supportsSearch: Boolean = false

    override fun canRender(contentType: String, body: ByteArray): Boolean {
        return contentType.startsWith("image/", ignoreCase = true)
    }

    @Composable
    override fun Render(body: ByteArray, params: RenderParams, modifier: Modifier) {
        val image = rememberBodyDocuments().image
        LaunchedEffect(body) { image.load(body) { decodeImage(body, null) } }
        image.value?.let { ImageBody(it, modifier) } ?: BodyLoading(modifier)
    }
}

/**
 * Design 2c: the preview in a rounded 8dp container inside the 14dp-padded code surface, then the
 * Dimensions / Decoded stat pair (uppercase 11 label over Mono Bold 14 value).
 */
@Composable
internal fun ImageBody(
    image: DecodedImage,
    modifier: Modifier = Modifier,
    bottomInset: Dp = 0.dp,
) {
    val bitmap = image.bitmap
    if (bitmap == null) {
        UnreadableBodyState(IMAGE_LABEL, modifier)
        return
    }
    // Owns its code surface (hairline + #FBFBFE) because the design pads this area by 14, not 10.
    Column(modifier = modifier.fillMaxSize().background(NetstatColors.CodeSurface)) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(NetstatColors.Divider))
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(start = 14.dp, end = 14.dp, top = 14.dp, bottom = 14.dp + bottomInset),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(190.dp)
                    .clip(NetstatShapes.Chip)
                    .background(NetstatColors.Card),
                contentAlignment = Alignment.Center,
            ) {
                Image(
                    bitmap = bitmap.asImageBitmap(),
                    contentDescription = "Body image",
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Fit,
                )
            }
            StatRow { cell ->
                StatCell(
                    label = "Dimensions",
                    value = "${image.width} × ${image.height}",
                    valueFontSize = 14.sp,
                    modifier = cell,
                )
                StatCell(
                    label = "Decoded",
                    value = formatSize(image.decodedBytes),
                    valueFontSize = 14.sp,
                    modifier = cell,
                )
            }
        }
    }
}

// --- Previews ---

@Preview(showBackground = true, backgroundColor = 0xFFFBFBFE, heightDp = 340)
@Composable
private fun ImageRendererPreview() {
    // 1x1 PNG; if layoutlib fails to decode, the renderer's fallback text is shown instead.
    val png = java.util.Base64.getDecoder().decode(
        "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg=="
    )
    NetstatTheme {
        ImageRenderer().Render(body = png, params = RenderParams(), modifier = Modifier)
    }
}
