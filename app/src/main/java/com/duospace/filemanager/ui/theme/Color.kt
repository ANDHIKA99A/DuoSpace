package com.duospace.filemanager.ui.theme

import androidx.compose.ui.graphics.Color

// "Loading dock" palette. Petrol is the floor everything sits on; amber marks where
// items leave from (SOURCE), cyan marks where they land (DESTINATION).

// Dark (primary theme)
val DarkBackground = Color(0xFF10222A)        // petrol
val DarkSurface = Color(0xFF132730)
val DarkSurfaceLowest = Color(0xFF0C1B21)
val DarkSurfaceLow = Color(0xFF162C35)        // panel floor
val DarkSurfaceContainer = Color(0xFF1B333D)  // action bar
val DarkSurfaceHigh = Color(0xFF223C47)
val DarkSurfaceHighest = Color(0xFF2B4753)
val DarkOnSurface = Color(0xFFE6EFEC)         // paper
val DarkOnSurfaceVariant = Color(0xFF97B1B3)  // lichen
val DarkOutline = Color(0xFF628089)        // >= 3:1 on panel and action bar (checkbox borders)
val DarkOutlineVariant = Color(0xFF25414B)
val DarkPrimary = Color(0xFFFFB547)           // signal amber: source
val DarkOnPrimary = Color(0xFF2B1700)
val DarkPrimaryContainer = Color(0xFF4A3413)
val DarkOnPrimaryContainer = Color(0xFFFFDDB0)
val DarkSecondary = Color(0xFF6FD3E8)         // glacier cyan: destination
val DarkOnSecondary = Color(0xFF00313B)
val DarkSecondaryContainer = Color(0xFF0F4652)
val DarkOnSecondaryContainer = Color(0xFFC6F1FA)
val DarkTertiary = Color(0xFF8FD6A0)
val DarkError = Color(0xFFFF8A7A)
val DarkErrorContainer = Color(0xFF5A1E1A)

// Light (alternative)
val LightBackground = Color(0xFFE9F1F0)
val LightSurface = Color(0xFFF7FBFA)
val LightSurfaceLowest = Color(0xFFFFFFFF)
val LightSurfaceLow = Color(0xFFF4F9F8)
val LightSurfaceContainer = Color(0xFFE1ECEB)
val LightSurfaceHigh = Color(0xFFD8E5E4)
val LightSurfaceHighest = Color(0xFFCCDCDB)
val LightOnSurface = Color(0xFF0E2329)
val LightOnSurfaceVariant = Color(0xFF475F65)
val LightOutline = Color(0xFF62777D)
val LightOutlineVariant = Color(0xFFC6D6D7)
val LightPrimary = Color(0xFF935500)
val LightOnPrimary = Color(0xFFFFFFFF)
val LightPrimaryContainer = Color(0xFFFFDDB0)
val LightOnPrimaryContainer = Color(0xFF2E1A00)
val LightSecondary = Color(0xFF00708A)
val LightOnSecondary = Color(0xFFFFFFFF)
val LightSecondaryContainer = Color(0xFFC6EEF6)
val LightOnSecondaryContainer = Color(0xFF002A33)
val LightTertiary = Color(0xFF1E7A48)
val LightError = Color(0xFFBA2D22)
val LightErrorContainer = Color(0xFFFFDAD5)

// File type tints (shared; mid-luminance so they read on both themes). Folders are
// deliberately left out: they use onSurfaceVariant so the panel accents stay the loudest.
val TintImage = Color(0xFFD27FB6)
val TintVideo = Color(0xFFE06A8C)
val TintAudio = Color(0xFF9F86E6)
val TintDocument = Color(0xFF5E92E3)
val TintPdf = Color(0xFFE05A4E)
val TintArchive = Color(0xFFB8935E)
val TintApk = Color(0xFF55B86A)
val TintCode = Color(0xFF3FB39C)
val TintText = Color(0xFF85A0A5)
