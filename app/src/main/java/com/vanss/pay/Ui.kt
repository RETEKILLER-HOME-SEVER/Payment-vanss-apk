package com.vanss.pay

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

class Pal(val bg: Color, val card: Color, val text: Color, val sub: Color, val sep: Color)

val LightPal = Pal(Color(0xFFF2F2F7), Color.White, Color.Black, Color(0xFF8E8E93), Color(0x33000000))
val DarkPal = Pal(Color.Black, Color(0xFF1C1C1E), Color.White, Color(0xFF8E8E93), Color(0x40FFFFFF))
val LocalPal = compositionLocalOf { LightPal }

val IosBlue = Color(0xFF0A84FF)
val IosGreen = Color(0xFF34C759)
val IosRed = Color(0xFFFF3B30)
val IosOrange = Color(0xFFFF9500)

@Composable
fun Txt(
    t: String,
    size: Int = 17,
    weight: FontWeight = FontWeight.Normal,
    color: Color = LocalPal.current.text,
    modifier: Modifier = Modifier,
    maxLines: Int = Int.MAX_VALUE,
    align: TextAlign? = null,
) {
    Text(
        text = t, modifier = modifier, color = color, fontSize = size.sp, fontWeight = weight,
        maxLines = maxLines, overflow = TextOverflow.Ellipsis, textAlign = align,
    )
}

@Composable
fun LargeTitle(t: String) {
    Txt(t, 34, FontWeight.Bold, modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 2.dp))
}

@Composable
fun Group(title: String? = null, footer: String? = null, content: @Composable ColumnScope.() -> Unit) {
    val p = LocalPal.current
    Column(Modifier.padding(start = 16.dp, end = 16.dp, top = 20.dp)) {
        if (title != null) Txt(title.uppercase(), 13, color = p.sub, modifier = Modifier.padding(start = 16.dp, bottom = 6.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(p.card)) { content() }
        if (footer != null) Txt(footer, 13, color = p.sub, modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
    }
}

@Composable
fun Sep() {
    Box(Modifier.padding(start = 16.dp).fillMaxWidth().height(0.5.dp).background(LocalPal.current.sep))
}

@Composable
fun Cell(
    title: String,
    sub: String? = null,
    titleColor: Color = LocalPal.current.text,
    onClick: (() -> Unit)? = null,
    trailing: (@Composable () -> Unit)? = null,
) {
    val p = LocalPal.current
    val base = if (onClick != null) Modifier.clickable { onClick() } else Modifier
    Row(
        Modifier.fillMaxWidth().then(base).padding(horizontal = 16.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Txt(title, color = titleColor)
            if (sub != null) Txt(sub, 13, color = p.sub, modifier = Modifier.padding(top = 2.dp))
        }
        if (trailing != null) trailing()
    }
}

@Composable
fun Chevron() {
    Txt("›", 22, color = LocalPal.current.sub)
}

@Composable
fun IosSwitch(on: Boolean, onChange: (Boolean) -> Unit) {
    val bg by animateColorAsState(if (on) IosGreen else Color(0x52787880), label = "sw-bg")
    val x by animateDpAsState(if (on) 22.dp else 2.dp, spring(), label = "sw-x")
    val haptic = LocalHapticFeedback.current
    Box(
        Modifier.size(51.dp, 31.dp).clip(RoundedCornerShape(16.dp)).background(bg)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) {
                haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                onChange(!on)
            },
    ) {
        Box(Modifier.offset(x, 2.dp).size(27.dp).shadow(2.dp, CircleShape).background(Color.White, CircleShape))
    }
}

@Composable
fun PillButton(text: String, color: Color = IosBlue, modifier: Modifier = Modifier, onClick: () -> Unit) {
    var pressed by remember { mutableStateOf(false) }
    val scale by animateFloatAsState(if (pressed) 0.96f else 1f, spring(), label = "pill")
    val haptic = LocalHapticFeedback.current
    val cb by rememberUpdatedState(onClick)
    Box(
        modifier.graphicsLayer { scaleX = scale; scaleY = scale }
            .clip(RoundedCornerShape(14.dp)).background(color)
            .pointerInput(Unit) {
                detectTapGestures(
                    onPress = { pressed = true; tryAwaitRelease(); pressed = false },
                    onTap = { haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove); cb() },
                )
            }
            .padding(horizontal = 20.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) { Txt(text, 17, FontWeight.SemiBold, Color.White) }
}

@Composable
fun SmallButton(text: String, color: Color = IosBlue, onClick: () -> Unit) {
    Box(
        Modifier.clip(RoundedCornerShape(14.dp)).background(color.copy(alpha = 0.14f))
            .clickable { onClick() }.padding(horizontal = 14.dp, vertical = 7.dp),
    ) { Txt(text, 15, FontWeight.SemiBold, color) }
}

@Composable
fun Chip(text: String, color: Color) {
    Box(Modifier.clip(RoundedCornerShape(8.dp)).background(color.copy(alpha = 0.16f)).padding(horizontal = 8.dp, vertical = 3.dp)) {
        Txt(text, 12, FontWeight.SemiBold, color)
    }
}

@Composable
fun IosField(value: String, hint: String, password: Boolean = false, onChange: (String) -> Unit) {
    val p = LocalPal.current
    Box(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp)) {
        if (value.isEmpty()) Txt(hint, 17, color = p.sub)
        BasicTextField(
            value = value, onValueChange = onChange, singleLine = true,
            textStyle = TextStyle(color = p.text, fontSize = 17.sp),
            cursorBrush = SolidColor(IosBlue),
            visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
