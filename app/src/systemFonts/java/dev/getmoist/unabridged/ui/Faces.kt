package dev.getmoist.unabridged.ui

import android.graphics.Typeface
import androidx.compose.ui.text.font.FontFamily

// Allow a clean public checkout to build without the local font collection.
internal val displayFace = FontFamily(Typeface.create("sans-serif-condensed", Typeface.BOLD))
internal val readingFace = FontFamily.SansSerif
internal val monoFace = FontFamily.Monospace
