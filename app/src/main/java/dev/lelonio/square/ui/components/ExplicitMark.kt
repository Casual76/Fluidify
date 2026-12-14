package dev.lelonio.square.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.sizeIn
import dev.antigravity.fluidengine.ui.fluid.ContinuousCornerShape
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import dev.lelonio.square.R

/**
 * The explicit-content rating, as the small square "E" every music app draws
 * for it (L7, from Square 8a2cb31b by Lelonio).
 *
 * In the colour of the line it sits on rather than a colour of its own: it is
 * a fact about the song, not a warning this app is giving. Fluidify's changes:
 * the letter follows the font scale (a mark of fixed pixels stayed tiny beside
 * a name drawn at twice the size), and TalkBack reads it as a word instead of
 * the letter "E".
 */
@Composable
fun ExplicitMark(
    modifier: Modifier = Modifier,
    color: Color = LocalContentColor.current,
) {
    // Black on a light mark and white on a dark one, worked out from the mark
    // itself: the colour it is drawn in is the colour of whatever line it sits
    // on, which on a page taken from a record can be anything.
    val ink = if (color.luminance() > 0.5f) Color.Black else Color.White
    val spoken = stringResource(R.string.explicit_content)
    Box(
        modifier = modifier
            .clearAndSetSemantics { contentDescription = spoken }
            .sizeIn(minWidth = 15.dp, minHeight = 15.dp)
            .background(color, ContinuousCornerShape(3.dp))
            .padding(horizontal = 3.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = "E",
            style = MaterialTheme.typography.labelSmall.copy(
                fontSize = MaterialTheme.typography.labelSmall.fontSize * 0.9f,
                lineHeight = 1.em,
            ),
            fontWeight = FontWeight.Bold,
            color = ink,
        )
    }
}
