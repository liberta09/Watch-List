package com.kaan.watchlist.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.kaan.watchlist.R

/** Figtree (SIL OFL, lisans: assets/figtree_OFL.txt). minSdk 24 olduğu için statik dosyalar. */
val Figtree = FontFamily(
    Font(R.font.figtree_regular, FontWeight.Normal),
    Font(R.font.figtree_medium, FontWeight.Medium),
    Font(R.font.figtree_semibold, FontWeight.SemiBold),
    Font(R.font.figtree_bold, FontWeight.Bold),
    Font(R.font.figtree_extrabold, FontWeight.ExtraBold)
)

private fun style(size: Int, line: Int, weight: FontWeight, tight: Boolean = false) = TextStyle(
    fontFamily = Figtree,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
    letterSpacing = if (tight) (-0.02).em else 0.em
)

val Typography = Typography(
    displayLarge = style(42, 48, FontWeight.ExtraBold, tight = true),  // giriş başlığı
    displayMedium = style(40, 44, FontWeight.ExtraBold, tight = true), // öne çıkan başlık
    displaySmall = style(38, 42, FontWeight.ExtraBold, tight = true),  // detay başlığı
    headlineLarge = style(32, 38, FontWeight.ExtraBold, tight = true), // ekran başlığı
    headlineMedium = style(24, 30, FontWeight.ExtraBold, tight = true),
    headlineSmall = style(20, 26, FontWeight.Bold),                    // pencere başlığı
    titleLarge = style(19, 24, FontWeight.Bold),                       // bölüm başlığı
    titleMedium = style(15, 20, FontWeight.SemiBold),                  // geniş kart ve satır adı
    titleSmall = style(14, 18, FontWeight.SemiBold),                   // afiş kartı adı
    bodyLarge = style(16, 24, FontWeight.Normal),
    bodyMedium = style(15, 23, FontWeight.Normal),
    bodySmall = style(13, 18, FontWeight.Normal),                      // açıklama
    labelLarge = style(16, 20, FontWeight.Bold),                       // düğme
    labelMedium = style(14, 18, FontWeight.SemiBold),
    labelSmall = style(12, 16, FontWeight.SemiBold)
)
