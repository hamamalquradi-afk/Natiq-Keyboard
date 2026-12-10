// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.settings

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.ToolbarKey
import helium314.keyboard.latin.utils.addPinnedKey
import helium314.keyboard.latin.utils.getEnabledClipboardToolbarKeys
import helium314.keyboard.latin.utils.getEnabledToolbarKeys
import helium314.keyboard.latin.utils.getPinnedToolbarKeys
import helium314.keyboard.latin.utils.removePinnedKey
import helium314.keyboard.latin.utils.upgradeToolbarPrefs
import helium314.keyboard.settings.preferences.resetReorderedPreference
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@RunWith(RobolectricTestRunner::class)
class NatiqToolbarPreferencesTest {
    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private fun preferences() = context.getSharedPreferences("natiq-toolbar-fixture", Context.MODE_PRIVATE)

    @Test fun toolbarOrderVisibilityAndPinChoicesSurvivePreferenceRead() {
        val prefs = preferences()
        prefs.edit().clear().putString(Settings.PREF_TOOLBAR_KEYS, "PASTE:true|COPY:false|VOICE:true").commit()
        addPinnedKey(prefs, ToolbarKey.VOICE)
        addPinnedKey(prefs, ToolbarKey.PASTE)
        addPinnedKey(prefs, ToolbarKey.VOICE)
        removePinnedKey(prefs, ToolbarKey.PASTE)
        val reloaded = preferences()
        assertEquals(listOf(ToolbarKey.PASTE, ToolbarKey.VOICE), getEnabledToolbarKeys(reloaded))
        assertEquals(listOf(ToolbarKey.VOICE), getPinnedToolbarKeys(reloaded))
    }

    @Test fun resetRecoversDefaultsAndRequestsExactlyOneLiveRefresh() {
        val prefs = preferences()
        prefs.edit().clear().commit()
        val defaultKeys = getEnabledToolbarKeys(prefs)
        prefs.edit().putString(Settings.PREF_TOOLBAR_KEYS, "COPY:false").commit()
        var reloads = 0
        resetReorderedPreference(prefs, Settings.PREF_TOOLBAR_KEYS) {
            reloads++
            assertFalse(prefs.contains(Settings.PREF_TOOLBAR_KEYS))
            assertEquals(defaultKeys, getEnabledToolbarKeys(prefs))
        }
        assertEquals(1, reloads)
    }

    @Test fun clipboardMigrationAddsItsOwnCloseControlWithoutOverwritingUserChoices() {
        val prefs = preferences()
        prefs.edit().clear()
            .putString(Settings.PREF_CLIPBOARD_TOOLBAR_KEYS, "UNDO:true|COPY:false")
            .putString(Settings.PREF_TOOLBAR_KEYS, "PASTE:true|COPY:false").commit()
        upgradeToolbarPrefs(prefs)
        assertEquals(listOf(ToolbarKey.UNDO, ToolbarKey.CLOSE_HISTORY), getEnabledClipboardToolbarKeys(prefs))
        assertEquals(listOf(ToolbarKey.PASTE), getEnabledToolbarKeys(prefs))
        assertFalse(prefs.getString(Settings.PREF_TOOLBAR_KEYS, "")!!.contains("CLOSE_HISTORY:"))
        prefs.edit().putString(Settings.PREF_CLIPBOARD_TOOLBAR_KEYS, "UNDO:true|CLOSE_HISTORY:false").commit()
        upgradeToolbarPrefs(prefs)
        assertTrue(prefs.getString(Settings.PREF_CLIPBOARD_TOOLBAR_KEYS, "")!!.contains("CLOSE_HISTORY:false"))
        assertEquals(listOf(ToolbarKey.UNDO), getEnabledClipboardToolbarKeys(prefs))
    }
}
