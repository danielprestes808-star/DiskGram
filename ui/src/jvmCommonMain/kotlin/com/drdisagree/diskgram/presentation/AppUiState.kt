package com.drdisagree.diskgram.presentation

import com.drdisagree.diskgram.domain.model.AppTheme
import com.drdisagree.diskgram.domain.model.AppLanguage
import com.drdisagree.diskgram.domain.model.ThemeColor
import com.drdisagree.diskgram.domain.model.ThemeStyle

data class AppUiState(
    val loading: Boolean = true,
    val onboardingComplete: Boolean = false,
    val theme: AppTheme = AppTheme.SYSTEM,
    val language: AppLanguage = AppLanguage.SYSTEM,
    val themeColor: ThemeColor? = null,
    val startTab: String = "HOME",
    val galleryFirst: Boolean = false,
    val themeStyle: ThemeStyle = ThemeStyle.VIBRANT,
    val liquidGlass: Boolean = false,
    val compactLayout: Boolean = false,
    val locked: Boolean = false
)
