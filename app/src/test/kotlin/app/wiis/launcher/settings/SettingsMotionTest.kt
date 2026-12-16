package app.wiis.launcher.settings

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.wiis.designsystem.ThemeSpec
import app.wiis.launcher.theme.DeviceLook
import app.wiis.launcher.theme.MotionLevel
import app.wiis.launcher.theme.ThemeRepository
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

class SettingsMotionPureTest {
    private val cards = listOf("thor", "wiis", "help")

    @Test fun deeperIsForwardAndBackIsBack() {
        val landing = PageKey(null, null)
        val card = PageKey("thor", null)
        val page = PageKey("thor", "networks")
        assertTrue(isForward(landing, card, cards))
        assertTrue(isForward(card, page, cards))
        assertFalse(isForward(page, card, cards))
        assertFalse(isForward(card, landing, cards))
    }

    @Test fun nextCardIsForwardAndItWraps() {
        assertTrue(isForward(PageKey("thor", null), PageKey("wiis", null), cards))
        assertTrue(isForward(PageKey("help", null), PageKey("thor", null), cards))
        assertFalse(isForward(PageKey("wiis", null), PageKey("thor", null), cards))
        assertFalse(isForward(PageKey("thor", null), PageKey("help", null), cards))
    }

    @Test fun offIsInstantAndTheOthersAreOrdered() {
        assertEquals(0, SettingsMotion.revealMs(MotionLevel.Off))
        assertEquals(220, SettingsMotion.revealMs(MotionLevel.Calm))
        assertEquals(380, SettingsMotion.revealMs(MotionLevel.Normal))
        assertEquals(0, SettingsMotion.slideMs(MotionLevel.Off))
        assertEquals(0, SettingsMotion.deflateMs(MotionLevel.Off))
        assertEquals(0, SettingsMotion.fadeMs(MotionLevel.Off))
        assertTrue(SettingsMotion.revealMs(MotionLevel.Calm) < SettingsMotion.revealMs(MotionLevel.Normal))
        assertTrue(SettingsMotion.slideMs(MotionLevel.Calm) < SettingsMotion.slideMs(MotionLevel.Normal))
        // Deflating is quicker than the reveal.
        assertTrue(SettingsMotion.deflateMs(MotionLevel.Normal) < SettingsMotion.slideMs(MotionLevel.Normal))
    }

    @Test fun theChoiceWinsThenAndroidThenTheTheme() {
        val calmTheme = ThemeSpec().let { it.copy(motion = it.motion.copy(reduceMotion = true)) }
        val plainTheme = ThemeSpec()
        assertEquals(MotionLevel.Normal, DeviceLook(motion = MotionLevel.Normal).level(calmTheme, systemAnimationsOff = true))
        assertEquals(MotionLevel.Off, DeviceLook().level(plainTheme, systemAnimationsOff = true))
        assertEquals(MotionLevel.Calm, DeviceLook().level(calmTheme, systemAnimationsOff = false))
        assertEquals(MotionLevel.Normal, DeviceLook().level(plainTheme, systemAnimationsOff = false))
        // Off and Calm both count as "reduce motion" for everything else in Wii-S.
        assertTrue(DeviceLook(motion = MotionLevel.Calm).applyTo(plainTheme, false).motion.reduceMotion)
        assertTrue(DeviceLook(motion = MotionLevel.Off).applyTo(plainTheme, false).motion.reduceMotion)
        assertFalse(DeviceLook(motion = MotionLevel.Normal).applyTo(calmTheme, false).motion.reduceMotion)
    }

    @Test fun theBottomLineSaysWhatTheControllerDoes() {
        assertTrue(controllerLine(SettingsRoute()).contains("pick a card"))
        assertTrue(controllerLine(SettingsRoute("thor", "wifi")).contains("L1 and R1"))
        assertTrue(controllerLine(SettingsRoute("thor", "wifi", popup = SettingsPopup.Text("wifi.password"))).contains("keyboard"))
    }
}

/** The old "Reduce motion" switch keeps working: on is Calm, off is Normal; a new choice is stored beside it. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [33])
class MotionMigrationTest {
    private val context: Context get() = ApplicationProvider.getApplicationContext()
    private val prefs get() = context.getSharedPreferences("wiis", Context.MODE_PRIVATE)

    @Test fun oldSwitchOnBecomesCalm() {
        prefs.edit().clear().putBoolean("look_reduce_motion", true).commit()
        assertEquals(MotionLevel.Calm, ThemeRepository(context).motion.value)
    }

    @Test fun oldSwitchOffBecomesNormal() {
        prefs.edit().clear().putBoolean("look_reduce_motion", false).commit()
        assertEquals(MotionLevel.Normal, ThemeRepository(context).motion.value)
    }

    @Test fun nothingStoredFollowsTheTheme() {
        prefs.edit().clear().commit()
        assertEquals(MotionLevel.Normal, ThemeRepository(context).motion.value)
    }

    @Test fun aChoiceIsKeptAndKeepsTheOldKeyHonest() {
        prefs.edit().clear().commit()
        val themes = ThemeRepository(context)
        themes.setLook { it.copy(motion = MotionLevel.Off) }
        assertEquals(MotionLevel.Off, themes.motion.value)
        assertTrue(themes.spec.value.motion.reduceMotion)
        assertEquals("off", prefs.getString("look_motion_level", null))
        assertTrue(prefs.getBoolean("look_reduce_motion", false))
        assertEquals(MotionLevel.Off, ThemeRepository(context).motion.value)
    }
}
