// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin;

import android.app.Activity;
import android.content.ClipData;
import android.net.Uri;
import android.os.Bundle;
import android.text.InputType;
import android.util.Log;
import android.view.ContentInfo;
import android.view.MotionEvent;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;

import java.io.InputStream;
import java.security.MessageDigest;
import java.util.Arrays;

/** Installed in the instrumentation APK and launched outside the target APK's classloader. */
public final class NatiqClipboardTestEditor extends Activity {
    static final String EDITOR = "NATIQ disposable test editor";
    static final String PREFIX = "Keep this prefix ";
    static final String SUFFIX = " keep this suffix";
    static final String IMAGE_MODE = "natiq_fixture_image";
    static final String WAITING = "Waiting for synthetic image";
    private static final String TRACE = "NatiqImeFixture";
    private static final char[] HEX = "0123456789abcdef".toCharArray();
    private EditText editor;

    static String toHex(final byte[] bytes) {
        final char[] out = new char[bytes.length * 2];
        for (int i = 0; i < bytes.length; i++) {
            out[2 * i] = HEX[(bytes[i] & 0xff) >>> 4];
            out[2 * i + 1] = HEX[bytes[i] & 0x0f];
        }
        return new String(out);
    }

    @Override
    protected void onCreate(final Bundle state) {
        super.onCreate(state);
        final boolean imageCase = getIntent().getBooleanExtra(IMAGE_MODE, false);
        editor = imageCase ? new EditText(this) {
            @Override
            public InputConnection onCreateInputConnection(final EditorInfo info) {
                final InputConnection connection = super.onCreateInputConnection(info);
                Log.i(TRACE, "native editor advertises image/png=" +
                        (info.contentMimeTypes != null && Arrays.asList(info.contentMimeTypes).contains("image/png")));
                return connection;
            }
        } : new EditText(this);
        editor.setContentDescription(EDITOR);
        editor.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        editor.setText(PREFIX + SUFFIX);
        editor.setSelection(PREFIX.length());
        editor.setOnTouchListener((view, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_UP) {
                editor.post(() -> {
                    if (editor.getText().toString().equals(PREFIX + SUFFIX)) {
                        editor.setSelection(PREFIX.length());
                    }
                });
            }
            return false;
        });
        if (imageCase) {
            editor.setStateDescription(WAITING);
            editor.setOnReceiveContentListener(new String[] { "image/png" }, (view, payload) -> {
                final ClipData clip = payload.getClip();
                final Uri uri = clip.getItemCount() == 1 ? clip.getItemAt(0).getUri() : null;
                Log.i(TRACE, "native receiver source=" + payload.getSource() + ", hasUri=" + (uri != null));
                if (payload.getSource() != ContentInfo.SOURCE_INPUT_METHOD || uri == null) {
                    return payload;
                }
                try (InputStream stream = getContentResolver().openInputStream(uri)) {
                    if (stream == null) {
                        editor.setStateDescription("No provider data");
                        return payload;
                    }
                    final byte[] data = new byte[4097];
                    int size = 0;
                    while (size < data.length) {
                        final int n = stream.read(data, size, data.length - size);
                        if (n <= 0) break;
                        size += n;
                    }
                    if (size > 4096) {
                        editor.setStateDescription("Unexpected fixture image size");
                        return payload;
                    }
                    final MessageDigest digest = MessageDigest.getInstance("SHA-256");
                    digest.update(data, 0, size);
                    editor.setStateDescription(toHex(digest.digest()));
                    Log.i(TRACE, "native receiver byte count=" + size);
                    return null;
                } catch (Exception e) {
                    editor.setStateDescription("No provider data");
                    Log.w(TRACE, "native receiver read failed: " + e.getClass().getSimpleName());
                    return payload;
                }
            });
        }
        setContentView(editor);
        Log.i(TRACE, "fixture editor attached; image=" + imageCase);
        editor.requestFocus();
    }

    @Override
    public void onWindowFocusChanged(final boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus && editor != null) {
            // Start after window focus has settled; a window transition can hide an earlier request.
            editor.postDelayed(() -> {
                if (editor.hasWindowFocus() && editor.hasFocus()) {
                    final WindowInsetsController controller = editor.getWindowInsetsController();
                    if (controller != null) {
                        controller.show(WindowInsets.Type.ime());
                    }
                    Log.i(TRACE, "focused editor requested software keyboard; controller=" + (controller != null));
                }
            }, 250);
            editor.postDelayed(() -> {
                if (!editor.hasWindowFocus() || !editor.hasFocus()) return;
                final WindowInsets insets = editor.getRootWindowInsets();
                if (insets != null && insets.isVisible(WindowInsets.Type.ime())) return;
                final boolean requested = getSystemService(InputMethodManager.class)
                        .showSoftInput(editor, InputMethodManager.SHOW_IMPLICIT);
                Log.i(TRACE, "focused editor soft keyboard fallback requested=" + requested);
            }, 750);
        }
    }
}
