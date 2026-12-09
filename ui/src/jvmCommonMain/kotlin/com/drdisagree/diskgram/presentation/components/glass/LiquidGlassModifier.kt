package com.drdisagree.diskgram.presentation.components.glass

import androidx.compose.ui.Modifier

fun Modifier.liquidGlass(backdrop: GlassBackdrop, style: GlassStyle): Modifier =
    this then LiquidGlassElement(backdrop, style)
