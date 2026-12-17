package com.skullcreak.darby.ui.common

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.abs

private val FallbackAvatarPalette = listOf(
    Color(0xFF0284C7),
    Color(0xFF7C3AED),
    Color(0xFF059669),
    Color(0xFFD97706),
    Color(0xFFDB2777),
    Color(0xFF4F46E5),
    Color(0xFF0D9488)
)

fun parseHexColorOrFallback(hex: String?, seed: String): Color {
    if (!hex.isNullOrBlank()) {
        val cleaned = hex.trim().removePrefix("#")
        runCatching {
            val parsed = when (cleaned.length) {
                6 -> 0xFF000000L or cleaned.toLong(16)
                8 -> cleaned.toLong(16)
                else -> null
            }
            if (parsed != null) return Color(parsed)
        }
    }
    val idx = abs(seed.hashCode()) % FallbackAvatarPalette.size
    return FallbackAvatarPalette[idx]
}

fun initialsForName(name: String): String {
    val parts = name.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
    return when {
        parts.isEmpty() -> "?"
        parts.size == 1 -> parts[0].take(2).uppercase()
        else -> "${parts[0].first()}${parts[1].first()}".uppercase()
    }
}

@Composable
fun AgentAvatar(
    name: String,
    colorHex: String?,
    modifier: Modifier = Modifier,
    size: Dp = 32.dp
) {
    val bgColor = parseHexColorOrFallback(colorHex, name)
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(bgColor),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = initialsForName(name),
            style = MaterialTheme.typography.labelMedium.copy(
                fontWeight = FontWeight.Bold,
                fontSize = (size.value * 0.38f).sp
            ),
            color = Color.White
        )
    }
}
