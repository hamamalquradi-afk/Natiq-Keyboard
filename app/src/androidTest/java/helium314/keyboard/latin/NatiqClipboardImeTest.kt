// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.text.InputType
import android.view.ContentInfo
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.test.platform.app.InstrumentationRegistry
import helium314.keyboard.latin.database.ClipboardDao
import helium314.keyboard.latin.settings.Settings
import helium314.keyboard.latin.utils.ToolbarKey
import helium314.keyboard.latin.utils.addPinnedKey
import helium314.keyboard.latin.utils.prefs
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.security.MessageDigest

private const val EDITOR = "NATIQ disposable test editor"
private const val PREFIX = "Keep this prefix "
private const val CLIP = "NATIQ clipboard sample — مرحبًا"
private const val SUFFIX = " keep this suffix"
private const val RECEIPT = "NATIQ fixture image checksum"

private fun sha256(bytes: ByteArray) = MessageDigest.getInstance("SHA-256")
    .digest(bytes).joinToString("") { "%02x".format(it) }

class NatiqClipboardTestEditor : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val editor = EditText(this).apply {
            contentDescription = EDITOR
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            setText(PREFIX + SUFFIX)
            setSelection(PREFIX.length)
        }
        val receipt = TextView(this).apply {
            contentDescription = RECEIPT
            text = "Waiting for synthetic image"
        }
        editor.setOnReceiveContentListener(arrayOf("image/png")) { _, payload ->
            val clip = payload.clip
            val uri = if (clip.itemCount == 1) clip.getItemAt(0).uri else null
            if (payload.source != ContentInfo.SOURCE_INPUT_METHOD || uri == null) {
                payload
            } else {
                val bytes = contentResolver.openInputStream(uri)?.use { it.readBytes() }
                receipt.text = if (bytes != null) sha256(bytes) else "No provider data"
                null
            }
        }
        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(receipt)
            addView(editor, LinearLayout.LayoutParams(-1, 0, 1f))
        })
        editor.requestFocus()
    }
}

class NatiqClipboardImeTest {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val app = instrumentation.targetContext
    private val automation = instrumentation.uiAutomation

    @Test fun clipboardTileInsertsIntoAnotherPackageAndReturnsToAlphabet() {
        val dao = prepareClipboard()
        dao.addClip(System.currentTimeMillis(), false, CLIP)
        val seeded = dao.getAll().single { it.text == CLIP }

        try {
            val host = openHost()
            openClipboard()
            tap(waitFor("saved clipboard tile") { it.packageName == app.packageName && it.text?.toString() == CLIP })
            waitFor("exact inserted text in the separate app") {
                it.packageName == host && it.contentDescription == EDITOR &&
                    it.text?.toString() == PREFIX + CLIP + SUFFIX
            }
            assertMainKeyboard()
        } finally {
            dao.deleteUnpinnedEntry(seeded)
        }
    }

    @Test fun protectedImageTileGrantsTheNativeReceiverTheOriginalPng() {
        val dao = prepareClipboard()
        val pixels = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)
        val png = try {
            pixels.eraseColor(Color.MAGENTA)
            ByteArrayOutputStream().use {
                assertTrue(pixels.compress(Bitmap.CompressFormat.PNG, 100, it))
                it.toByteArray()
            }
        } finally {
            pixels.recycle()
        }
        val expectedDigest = sha256(png)
        val seeded = dao.saveProtectedMedia(System.currentTimeMillis(), null, listOf("image/png"),
            png.inputStream(), app.prefs()) { true }
        try {
            val host = openHost()
            openClipboard()
            val imageLabel = app.getString(R.string.natiq_saved_clipboard_image)
            tap(waitFor("accessible saved image tile") {
                it.packageName == app.packageName && it.contentDescription == imageLabel
            })
            waitFor("identical PNG received through native EditText") {
                it.packageName == host && it.contentDescription == RECEIPT && it.text?.toString() == expectedDigest
            }
            waitFor("host text unchanged after image receipt") {
                it.packageName == host && it.contentDescription == EDITOR &&
                    it.text?.toString() == PREFIX + SUFFIX
            }
            assertMainKeyboard()
        } finally {
            dao.deleteUnpinnedEntry(seeded)
        }
    }

    private fun prepareClipboard(): ClipboardDao {
        val prefs = app.prefs()
        // Only the disposable emulator is altered. Seed saved records without the system clipboard.
        assertTrue(prefs.edit().putBoolean(Settings.PREF_ENABLE_CLIPBOARD_HISTORY, true)
            .putBoolean(Settings.PREF_ABC_AFTER_CLIP, true).commit())
        addPinnedKey(prefs, ToolbarKey.CLIPBOARD)
        val service = automation.serviceInfo
        service.flags = service.flags or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS or
            AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS
        automation.serviceInfo = service
        return checkNotNull(ClipboardDao.getInstance(app))
    }

    private fun openHost(): String {
        val host = instrumentation.context.packageName
        check(host != app.packageName)
        val target = host + "/" + NatiqClipboardTestEditor::class.java.name
        val command = automation.executeShellCommand("am start -W -f 0x10008000 -n $target")
        val launch = ParcelFileDescriptor.AutoCloseInputStream(command).bufferedReader().use { it.readText() }
        assertTrue("Fixture launch failed: $launch", launch.lineSequence().any { it.trim() == "Status: ok" })
        waitFor("host editor") { it.packageName == host && it.contentDescription == EDITOR }
        return host
    }

    private fun openClipboard() {
        val clipboardLabel = app.getString(R.string.clipboard)
        tap(waitFor("keyboard clipboard toolbar button") {
            it.packageName == app.packageName && it.contentDescription == clipboardLabel
        })
    }

    private fun assertMainKeyboard() {
        // The history panel uses a separate bottom_row_keyboard view.
        waitFor("main keyboard view after paste") {
            it.packageName == app.packageName && it.viewIdResourceName?.endsWith(":id/keyboard_view") == true
        }
    }

    private fun waitFor(label: String, matches: (AccessibilityNodeInfo) -> Boolean): Rect {
        val end = SystemClock.uptimeMillis() + 12_000
        while (SystemClock.uptimeMillis() < end) {
            for (window in automation.windows) {
                val root = window.root ?: continue
                find(root, matches)?.let { return it }
            }
            SystemClock.sleep(100)
        }
        throw AssertionError("No visible $label")
    }

    private fun find(node: AccessibilityNodeInfo, matches: (AccessibilityNodeInfo) -> Boolean): Rect? {
        if (node.isVisibleToUser && matches(node)) {
            return Rect().also(node::getBoundsInScreen).takeUnless { it.isEmpty }
        }
        for (i in 0 until node.childCount) {
            val child = node.getChild(i) ?: continue
            find(child, matches)?.let { return it }
        }
        return null
    }

    private fun tap(rect: Rect) {
        val down = SystemClock.uptimeMillis()
        for (action in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action,
                rect.exactCenterX(), rect.exactCenterY(), 0)
            try {
                event.source = android.view.InputDevice.SOURCE_TOUCHSCREEN
                assertTrue(automation.injectInputEvent(event, true))
            } finally {
                event.recycle()
            }
        }
    }
}
