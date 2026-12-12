package dev.aura.music.ui

import androidx.compose.foundation.MarqueeSpacing
import androidx.compose.foundation.basicMarquee
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp

@Composable
internal fun SingleLineLabel(
    text: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontWeight: FontWeight? = null,
    lineHeight: TextUnit = TextUnit.Unspecified,
    style: TextStyle = LocalTextStyle.current,
) {
    Text(text, modifier, color = color, fontSize = fontSize, fontWeight = fontWeight, lineHeight = lineHeight,
        overflow = TextOverflow.Ellipsis, softWrap = false, maxLines = 1, style = style)
}

@Composable
internal fun SongTitle(
    title: String,
    modifier: Modifier = Modifier,
    color: Color = Color.Unspecified,
    fontSize: TextUnit = TextUnit.Unspecified,
    fontFamily: FontFamily? = null,
    fontWeight: FontWeight? = null,
    letterSpacing: TextUnit = TextUnit.Unspecified,
    lineHeight: TextUnit = TextUnit.Unspecified,
    style: TextStyle = LocalTextStyle.current,
) {
    val scroll = LocalInterfaceMotion.current && LocalNavigationActive.current &&
        LocalAppMotion.current?.continuous != false
    val layout = if (scroll) modifier.basicMarquee(
        iterations = Int.MAX_VALUE, initialDelayMillis = 1400,
        spacing = MarqueeSpacing(36.dp), velocity = 38.dp,
    ) else modifier
    // Line breaks in imported metadata must use the same single-line layout as catalogue titles.
    val oneLine = title.replace('\n', ' ').replace('\r', ' ')
    Text(oneLine, layout, color = color, fontSize = fontSize, fontFamily = fontFamily, fontWeight = fontWeight,
        letterSpacing = letterSpacing, lineHeight = lineHeight, softWrap = false, maxLines = 1,
        overflow = if (scroll) TextOverflow.Clip else TextOverflow.Ellipsis, style = style)
}
