package com.duospace.filemanager.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.duospace.filemanager.R

/**
 * Plus Jakarta Sans by Tokotype (SIL OFL, see licenses/PlusJakartaSans-OFL.txt).
 * Open, rounded letterforms that stay legible at small sizes on a dark background.
 */
val Jakarta = FontFamily(
    Font(R.font.jakarta_regular, FontWeight.Normal),
    Font(R.font.jakarta_medium, FontWeight.Medium),
    Font(R.font.jakarta_semibold, FontWeight.SemiBold),
    Font(R.font.jakarta_bold, FontWeight.Bold),
)

private fun style(size: Int, line: Int, weight: FontWeight, tracking: Double = 0.0) = TextStyle(
    fontFamily = Jakarta,
    fontWeight = weight,
    fontSize = size.sp,
    lineHeight = line.sp,
    letterSpacing = tracking.sp,
)

// Jakarta is wide with a tall x-height, so sizes sit one step below Material's defaults.
val DuoSpaceTypography = Typography(
    displaySmall = style(32, 40, FontWeight.Bold, -0.5),
    headlineMedium = style(24, 30, FontWeight.Bold, -0.3),
    headlineSmall = style(20, 26, FontWeight.Bold, -0.2),
    titleLarge = style(20, 26, FontWeight.Bold, -0.3),
    titleMedium = style(16, 22, FontWeight.Bold),
    titleSmall = style(15, 20, FontWeight.SemiBold),
    bodyLarge = style(15, 21, FontWeight.Normal),
    bodyMedium = style(14, 20, FontWeight.Normal),
    bodySmall = style(12, 17, FontWeight.Normal),
    labelLarge = style(14, 19, FontWeight.SemiBold),
    labelMedium = style(12, 16, FontWeight.SemiBold),
    labelSmall = style(11, 15, FontWeight.Medium, 0.2),
)
