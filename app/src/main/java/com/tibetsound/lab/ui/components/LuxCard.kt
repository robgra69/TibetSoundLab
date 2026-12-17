package com.tibetsound.lab.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardColors
import androidx.compose.material3.CardDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import com.tibetsound.lab.ui.theme.TibetPalette

/**
 * Card dell'app: sfondo sfumato, bordo metallico sottile, nessuna ombra pesante.
 * Ha la stessa firma di ElevatedCard, quindi la sostituzione è diretta.
 * Se `colors` è passato esplicitamente (es. card evidenziata) si usa quel colore pieno.
 */
@Composable
fun LuxCard(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(18.dp),
    colors: CardColors? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = if (colors == null) modifier.background(TibetPalette.CardFill, shape) else modifier,
        shape = shape,
        colors = colors ?: CardDefaults.cardColors(containerColor = Color.Transparent),
        border = BorderStroke(1.dp, TibetPalette.CardBorder),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        content = content
    )
}

/** Variante cliccabile. */
@Composable
fun LuxCard(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(18.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        onClick = onClick,
        modifier = modifier.background(TibetPalette.CardFill, shape),
        shape = shape,
        colors = CardDefaults.cardColors(containerColor = Color.Transparent),
        border = BorderStroke(1.dp, TibetPalette.CardBorder),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        content = content
    )
}
