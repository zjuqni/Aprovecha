package com.aprovecha.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aprovecha.app.R

@Composable
internal fun MarketHeading(title: String, subtitle: String) {
    val ink = Color(0xFF26334A)
    val paper = if (isSystemInDarkTheme()) Color(0xFFE7B75C) else Color(0xFFFFD677)
    val shape = RoundedCornerShape(topStart = 10.dp, topEnd = 24.dp, bottomStart = 10.dp, bottomEnd = 10.dp)
    BoxWithConstraints(
        Modifier.fillMaxWidth().clip(shape).background(paper),
    ) {
        val expanded = maxWidth >= 304.dp && LocalDensity.current.fontScale <= 1.2f
        val artworkWidth = (maxWidth * 0.43f).coerceAtMost(194.dp)
        Row(
            Modifier.fillMaxWidth().padding(start = 18.dp, end = if (expanded) 6.dp else 18.dp,
                top = 12.dp, bottom = 15.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val headingStyle = if (expanded) MaterialTheme.typography.displaySmall else MaterialTheme.typography.headlineLarge
                BasicText(title, Modifier.semantics { heading() },
                    style = headingStyle.copy(color = ink),
                    maxLines = if (title.contains(' ')) 2 else 1,
                    autoSize = TextAutoSize.StepBased(minFontSize = 18.sp, maxFontSize = headingStyle.fontSize))
                Text(subtitle, style = MaterialTheme.typography.labelLarge, color = ink)
            }
            if (expanded) {
                Image(painterResource(R.drawable.art_market_tomatoes), contentDescription = null,
                    modifier = Modifier.size(width = artworkWidth, height = 136.dp))
            }
        }
    }
}
