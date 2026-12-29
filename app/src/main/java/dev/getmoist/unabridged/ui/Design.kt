package dev.getmoist.unabridged.ui

import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.Matrix
import android.graphics.Shader
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.*
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.*
import androidx.compose.ui.res.*
import androidx.compose.ui.semantics.*
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.*
import androidx.compose.ui.text.style.*
import androidx.compose.ui.unit.*
import dev.getmoist.unabridged.R
import java.util.Locale
import kotlinx.coroutines.*

internal enum class Mode(val label: Int) {
    System(R.string.system),
    Day(R.string.day),
    Night(R.string.night),
}

internal val gutter = 19.dp
internal val Ink
    @Composable get() = MaterialTheme.colorScheme.onBackground
internal val Paper
    @Composable get() = MaterialTheme.colorScheme.background
internal val Accent
    @Composable get() = MaterialTheme.colorScheme.primary
internal val Signal
    @Composable get() = MaterialTheme.colorScheme.secondary
internal val Line
    @Composable get() = MaterialTheme.colorScheme.outline
private val day =
    lightColorScheme(
        primary = Color(0xff852307),
        secondary = Color(0xffed4a18),
        background = Color(0xffffedd1),
        surface = Color(0xffffedd1),
        onBackground = Color(0xff282828),
        onSurface = Color(0xff282828),
        outline = Color(0xff544b38),
        onPrimary = Color.White,
    )
private val night =
    darkColorScheme(
        primary = Color(0xfffe8019),
        secondary = Color(0xfffe8019),
        background = Color(0xff282828),
        surface = Color(0xff282828),
        onBackground = Color(0xffebdbb2),
        onSurface = Color(0xffebdbb2),
        outline = Color(0xffa89984),
        onPrimary = Color(0xff282828),
    )

private val readerTypography =
    Typography().run {
        copy(
            displayLarge = displayLarge.copy(fontFamily = displayFace),
            displayMedium = displayMedium.copy(fontFamily = displayFace),
            displaySmall = displaySmall.copy(fontFamily = displayFace),
            headlineLarge = headlineLarge.copy(fontFamily = displayFace),
            headlineMedium = headlineMedium.copy(fontFamily = displayFace),
            headlineSmall = headlineSmall.copy(fontFamily = displayFace),
            titleLarge = titleLarge.copy(fontFamily = readingFace),
            titleMedium = titleMedium.copy(fontFamily = readingFace),
            titleSmall = titleSmall.copy(fontFamily = readingFace),
            bodyLarge = bodyLarge.copy(fontFamily = readingFace),
            bodyMedium = bodyMedium.copy(fontFamily = readingFace),
            bodySmall = bodySmall.copy(fontFamily = readingFace),
            labelLarge = labelLarge.copy(fontFamily = readingFace),
            labelMedium = labelMedium.copy(fontFamily = readingFace),
            labelSmall = labelSmall.copy(fontFamily = readingFace),
        )
    }

@Composable
internal fun StockTheme(dark: Boolean, content: @Composable () -> Unit) {
    val base = if (dark) night else day
    val colors =
        base.copy(
            onSurfaceVariant = base.onSurface,
            surfaceContainerHigh = base.surface,
            surfaceTint = Color.Transparent,
        )
    MaterialTheme(
        colorScheme = colors,
        typography = readerTypography,
        shapes =
            Shapes(
                extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(0.dp),
                small = androidx.compose.foundation.shape.RoundedCornerShape(0.dp),
                medium = androidx.compose.foundation.shape.RoundedCornerShape(0.dp),
                large = androidx.compose.foundation.shape.RoundedCornerShape(0.dp),
                extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(0.dp),
            ),
    ) {
        CompositionLocalProvider(LocalContentColor provides Ink) {
            ProvideTextStyle(
                TextStyle(
                    fontFamily = readingFace,
                    letterSpacing = 0.sp,
                    fontSize = 16.sp,
                    lineHeight = 20.sp,
                    color = Color.Unspecified,
                ),
                content,
            )
        }
    }
}

@Composable
internal fun Modifier.stock(): Modifier {
    val paper = Paper
    if (paper == night.background) return background(paper)
    val res = LocalContext.current.resources
    val tile = remember(res) { BitmapFactory.decodeResource(res, R.drawable.ua_paper_tile) }
    return drawWithCache {
        val shader = BitmapShader(tile, Shader.TileMode.REPEAT, Shader.TileMode.REPEAT)
        shader.setLocalMatrix(
            Matrix().apply { setScale(110.dp.toPx() / tile.width, 48.dp.toPx() / tile.height) }
        )
        val brush = ShaderBrush(shader)
        onDrawBehind {
            drawRect(paper)
            drawRect(brush)
        }
    }
}

internal fun Modifier.control(label: String? = null, action: () -> Unit): Modifier = composed {
    var focused by remember { mutableStateOf(false) }
    this.then(if (focused) Modifier.border(2.dp, Accent) else Modifier)
        .onFocusChanged { focused = it.isFocused }
        .clickable(role = Role.Button, onClickLabel = label, onClick = action)
        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
}

@Composable
internal fun Display(
    text: String,
    modifier: Modifier = Modifier,
    size: Int = 25,
    heading: Boolean = false,
    color: Color = LocalContentColor.current,
) {
    Text(
        text.uppercase(Locale.getDefault()),
        modifier.semantics { if (heading) heading() },
        style =
            TextStyle(
                fontFamily = displayFace,
                fontSize = size.sp,
                lineHeight = (size * 1.12f).sp,
                lineHeightStyle =
                    LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
                fontWeight = FontWeight.Normal,
                letterSpacing = 0.sp,
            ),
        color = color,
    )
}

@Composable
internal fun Mono(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = LocalContentColor.current,
) {
    Text(text, modifier, fontFamily = monoFace, fontSize = 12.sp, lineHeight = 16.sp, color = color)
}

@Composable
internal fun Kicker(text: String) = Mono(text.uppercase(Locale.getDefault()), color = Accent)

@Composable
internal fun Rule(soft: Boolean = false) =
    HorizontalDivider(color = if (soft) Line.copy(alpha = .48f) else Line)

@Composable
internal fun Glyph(
    res: Int,
    label: String? = null,
    size: Int = 24,
    color: Color = LocalContentColor.current,
) = Icon(painterResource(res), label, Modifier.size(size.dp), tint = color)

@Composable
internal fun Tool(
    res: Int,
    label: String,
    modifier: Modifier = Modifier,
    size: Int = 24,
    align: Alignment = Alignment.Center,
    action: () -> Unit,
) {
    Box(modifier.control(action = action), contentAlignment = align) { Glyph(res, label, size) }
}

@Composable
internal fun Solid(label: String, icon: Int? = null, action: () -> Unit) {
    Row(
        Modifier.background(Ink)
            .control(action = action)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        if (icon != null) Glyph(icon, size = 18, color = Paper)
        Text(label, fontWeight = FontWeight.Bold, color = Paper)
    }
}

@Composable
internal fun Link(label: String, action: () -> Unit) {
    Box(Modifier.control(action = action), contentAlignment = Alignment.CenterStart) {
        Text(label, textDecoration = TextDecoration.Underline)
    }
}

@Composable
internal fun Art(book: Volume, edge: Dp) {
    val px = with(LocalDensity.current) { edge.roundToPx() }
    val bitmap by
        produceState<ImageBitmap?>(null, book.id, book.path, px, book.ready) {
            value =
                withContext(Dispatchers.IO) {
                    val file = book.path
                    if (!file.isFile) return@withContext null
                    val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    BitmapFactory.decodeFile(file.path, opts)
                    if (opts.outWidth <= 0 || opts.outHeight <= 0) return@withContext null
                    while (
                        maxOf(opts.outWidth, opts.outHeight) / opts.inSampleSize.coerceAtLeast(1) >
                            px * 2
                    ) opts.inSampleSize = opts.inSampleSize.coerceAtLeast(1) * 2
                    opts.inJustDecodeBounds = false
                    BitmapFactory.decodeFile(file.path, opts)?.asImageBitmap()
                }
        }
    Box(
        Modifier.size(edge).background(Ink).clearAndSetSemantics {},
        contentAlignment = Alignment.Center,
    ) {
        bitmap?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop) }
            ?: Column(Modifier.padding(5.dp)) {
                Text(
                    book.title,
                    color = Paper,
                    fontWeight = FontWeight.Black,
                    fontSize =
                        when {
                            edge < 100.dp -> 10.sp
                            edge < 160.dp -> 14.sp
                            else -> 20.sp
                        },
                    maxLines = 3,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    book.author,
                    color = Paper,
                    fontSize = if (edge < 100.dp) 9.sp else 13.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                )
            }
    }
}

internal fun clock(ms: Long): String {
    val seconds = ms.coerceAtLeast(0) / 1000
    return if (seconds >= 3600)
        "%d:%02d:%02d".format(seconds / 3600, seconds / 60 % 60, seconds % 60)
    else "%02d:%02d".format(seconds / 60, seconds % 60)
}
