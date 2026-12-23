package app.wiis.launcher

import app.wiis.launcher.sound.SoundEngine

/** The events a theme file from before the launch sequence lacks; the engine fills them from the defaults, so tests about a theme's own sounds leave them out. */
internal val LAUNCH_FILLED = app.wiis.designsystem.LAUNCH_SOUND_EVENTS

/** The loaded events without the three the engine fills in from the defaults. */
internal val SoundEngine.themeEvents: Set<String> get() = loadedEvents - LAUNCH_FILLED
