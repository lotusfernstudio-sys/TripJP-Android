package com.lotusfern.tripjp.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import com.lotusfern.tripjp.R

val DisplayFont = FontFamily(Font(R.font.big_shoulders_display_bold, FontWeight.Bold))
val BodyFont = FontFamily(
    Font(R.font.archivo_regular, FontWeight.Normal),
    Font(R.font.archivo_semibold, FontWeight.SemiBold),
    Font(R.font.archivo_bold, FontWeight.Bold),
)

/** BIZ UDPGothic — a Universal-Design gothic built for signage legibility (the same design
 *  brief as real station signage), used for Japanese station/line names in the ledger. */
val JapaneseFont = FontFamily(
    Font(R.font.biz_udp_gothic_regular, FontWeight.Normal),
    Font(R.font.biz_udp_gothic_bold, FontWeight.Bold),
)

val TripTypography = Typography(
    headlineSmall = TextStyle(fontFamily = DisplayFont, fontWeight = FontWeight.Bold, fontSize = 22.sp),
    titleMedium = TextStyle(fontFamily = DisplayFont, fontWeight = FontWeight.Bold, fontSize = 16.sp),
    bodyLarge = TextStyle(fontFamily = BodyFont, fontWeight = FontWeight.Normal, fontSize = 15.sp),
    bodyMedium = TextStyle(fontFamily = BodyFont, fontWeight = FontWeight.Normal, fontSize = 13.sp),
    labelSmall = TextStyle(fontFamily = BodyFont, fontWeight = FontWeight.SemiBold, fontSize = 11.sp),
)
