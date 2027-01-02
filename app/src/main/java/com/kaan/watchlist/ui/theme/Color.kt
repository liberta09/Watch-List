package com.kaan.watchlist.ui.theme

import androidx.compose.ui.graphics.Color

// Uygulamanın bütün renkleri burada tanımlanır; ekranlarda elle renk yazılmaz.
val AppBackground = Color(0xFF0B0D12)
val SurfaceColor = Color(0xFF1C212C)
val FieldColor = Color(0xFF161A23)
val SelectedSurface = Color(0xFF232936)
val Hairline = Color(0xFF1D212B)
val OutlineColor = Color(0xFF2D3442)

/** Ayarlar kartı ve yan panel, içindeki ayraçlar, ikincil düğme ve ince çerçeve. */
val PanelColor = Color(0xFF171B24)
val PanelDivider = Color(0xFF262C39)
val ButtonDark = Color(0xFF2D3442)
val ChipBorder = Color(0xFF3A4252)
val BarColor = Color(0xFF2D3A50)
/** Detaydaki yarı saydam panel. */
val DetailPanel = Color(0xF012151D)
/** Yıl özetinin paneli ve görsel üstündeki ayraç. */
val SummaryPanel = Color(0xE612151D)
val ImageDivider = Color(0x21FFFFFF)
val EpisodeTrack = Color(0xFF252A35)

val TextPrimary = Color(0xFFF4F5F7)
/** Geniş görsel üstündeki açıklama ve görsel üstündeki ikincil yazı. */
val TextOnImage = Color(0xFFE3E6EB)
val TextSoft = Color(0xFFC5CAD4)
val TextSecondary = Color(0xFFA3AAB8)
val TextMuted = Color(0xFF8F97A6)

val AccentLine = Color(0xFF4C9DFF)
val AccentText = Color(0xFF7DB8FF)
val CheckBlue = Color(0xFF1F6FD6)
val WarmAccent = Color(0xFFF6D08A)
/** Altın renkli düğmenin yazısı ve seçim kutusunun yatağı. */
val OnWarmAccent = Color(0xFF1B1404)
val SegmentTrack = Color(0xFF0F131B)
val ErrorText = Color(0xFFFF8A8A)
val DangerText = Color(0xFFFF9AA2)
val SuccessText = Color(0xFF7FD6A4)
val AvatarTop = Color(0xFFFFE3AE)
val AvatarBottom = Color(0xFFE08A4A)

/** Açık renkli ana düğme ve üstündeki yazı. */
val ButtonLight = TextPrimary
val OnButtonLight = AppBackground

/** Görsellerin üstündeki yarı saydam düğme zemini, ilerleme çizgisi yatağı ve üst kararma. */
val OverlayButton = Color(0x99414651)
val OverlayRound = Color(0xB3161A23)
val ProgressTrack = Color(0x990B0D12)
val OnCheck = Color.White
val VideoBackground = Color.Black

/** Arkadaşların daire renkleri; üstündeki harf koyu zemindir. */
val FriendColors = listOf(Color(0xFF8EC5FF), Color(0xFF86D7B0), Color(0xFFF2A9BE), Color(0xFFC7B5F5), Color(0xFFD5E08C), Color(0xFF9ADBE0))
val LikeActive = Color(0xFFFF8A93)
val LineTrack = Color(0xFF39414F)
val PositiveText = Color(0xFF86D7B0)
val RoundOnImage = Color(0x990B0D12)

/** Rozet daireleri, [com.kaan.watchlist.domain.model.BadgeKind] sırasıyla; kazanılmayanın kesik çizgisi. */
val BadgeColors = listOf(WarmAccent, Color(0xFFF2A9BE), Color(0xFFC7B5F5), Color(0xFF8EC5FF), Color(0xFF86D7B0), Color(0xFFD5E08C), Color(0xFF9ADBE0), Color(0xFFF7B58A))
val BadgeDash = Color(0xFF4A5263)
/** Takvimde boş gün. */
val CalendarCell = Color(0xFF12151D)
