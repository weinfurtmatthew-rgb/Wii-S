package app.wiis.launcher.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.graphics.Color
import app.wiis.designsystem.LocalWiis

/**
 * The colour of the card Settings is in (My Thor, Wii-S, Accounts & help each own one, from the
 * theme's system colours): it tints the backdrop glow, the card's drawing, the open-row marker
 * and the "on" side of switches and sliders. Null where no card is in play (the quick panel).
 */
val LocalCardColour = compositionLocalOf<Color?> { null }

/** [card]'s colour in the current theme. */
@Composable
@ReadOnlyComposable
fun cardColour(card: SettingsCard): Color = LocalWiis.current.systemColor(card.colour)

/** The card colour in play, else the theme's accent: what switches, sliders and markers are filled with. */
@Composable
@ReadOnlyComposable
fun cardAccent(): Color = LocalCardColour.current ?: LocalWiis.current.accent
