package com.skullcreak.darby.ui.common

import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import com.mikepenz.markdown.m3.Markdown
import com.mikepenz.markdown.m3.markdownColor
import com.mikepenz.markdown.m3.markdownTypography

@Composable
fun DarbyMarkdown(
    content: String,
    modifier: Modifier = Modifier,
    textColor: Color = MaterialTheme.colorScheme.onSurface
) {
    Markdown(
        content = content,
        colors = markdownColor(
            text = textColor,
            codeText = MaterialTheme.colorScheme.onSurfaceVariant,
            inlineCodeText = MaterialTheme.colorScheme.primary,
            linkText = MaterialTheme.colorScheme.primary,
            codeBackground = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f),
            inlineCodeBackground = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
            dividerColor = MaterialTheme.colorScheme.outlineVariant
        ),
        typography = markdownTypography(
            text = MaterialTheme.typography.bodyLarge,
            paragraph = MaterialTheme.typography.bodyLarge,
            h1 = MaterialTheme.typography.titleLarge,
            h2 = MaterialTheme.typography.titleMedium,
            h3 = MaterialTheme.typography.titleSmall
        ),
        modifier = modifier
    )
}
