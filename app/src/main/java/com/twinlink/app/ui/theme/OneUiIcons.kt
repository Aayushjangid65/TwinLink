package com.twinlink.app.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

val OneUiSquircleShape = GenericShape { size, _ ->
    val w = size.width
    val h = size.height
    moveTo(w * 0.5f, 0f)
    cubicTo(w * 0.855f, 0f, w, h * 0.145f, w, h * 0.5f)
    cubicTo(w, h * 0.855f, w * 0.855f, h, w * 0.5f, h)
    cubicTo(w * 0.145f, h, 0f, h * 0.855f, 0f, h * 0.5f)
    cubicTo(0f, h * 0.145f, w * 0.145f, 0f, w * 0.5f, 0f)
    close()
}

object OneUiIconColors {
    val Blue = listOf(Color(0xFF36A9FF), Color(0xFF0373F3))
    val Emerald = listOf(Color(0xFF2CE09E), Color(0xFF0EA46D))
    val Coral = listOf(Color(0xFFFF6259), Color(0xFFD92D20))
    val Amber = listOf(Color(0xFFFFA538), Color(0xFFF76808))
    val Indigo = listOf(Color(0xFF7D6BFF), Color(0xFF5142E6))
    val Slate = listOf(Color(0xFF9AA3B2), Color(0xFF747D8C))
}

@Composable
fun OneUiSquircleIcon(
    icon: ImageVector,
    gradient: List<Color>,
    contentDescription: String? = null,
    size: Dp = 38.dp,
    iconSize: Dp = 20.dp
) {
    Box(
        modifier = Modifier
            .size(size)
            .clip(OneUiSquircleShape)
            .background(Brush.linearGradient(gradient)),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = Color.White,
            modifier = Modifier.size(iconSize)
        )
    }
}
