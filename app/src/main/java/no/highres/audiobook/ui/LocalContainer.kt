package no.highres.audiobook.ui

import androidx.compose.runtime.staticCompositionLocalOf
import no.highres.audiobook.AppContainer

/** Gives composables the app's services without passing them through every screen. */
val LocalContainer = staticCompositionLocalOf<AppContainer> { error("No AppContainer provided") }
