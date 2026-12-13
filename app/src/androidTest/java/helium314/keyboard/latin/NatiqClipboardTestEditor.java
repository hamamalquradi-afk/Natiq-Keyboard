// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin;

import android.app.Activity;
import android.content.ClipData;
import android.content.ClipDescription;
import android.content.ClipboardManager;
import android.content.Intent;
import android.net.Uri;
import android.os.Bundle;
import android.os.Build;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.view.inputmethod.InputConnectionWrapper;
import android.view.inputmethod.InputContentInfo;
import android.os.PersistableBundle;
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
import android.widget.FrameLayout;

import java.io.InputStream;
import java.security.MessageDigest;
import java.util.Arrays;

/** Installed in the instrumentation APK and launched outside the target APK's classloader. */
public final class NatiqClipboardTestEditor extends Activity {
    static final String EDITOR = "NATIQ disposable test editor";
    static final String PREFIX = "Keep this prefix ";
    static final String ARABIC_PREFIX = "Keep this prefix باب";
    static final String GESTURE_MODE = "natiq_fixture_graphemes";
    static final String MARKED_LETTER = "بَ";
    static final String FAMILY_EMOJI = "👨‍👩‍👧‍👦";
    static final String GESTURE_PREFIX = PREFIX + MARKED_LETTER + FAMILY_EMOJI;
    static final String MARKS_MODE = "natiq_fixture_marks";
    static final String SUFFIX = " keep this suffix";
    static final String NO_LEARNING_MODE = "natiq_fixture_no_learning";
    static final String COPY_CASE = "natiq_fixture_copy_case";
    static final String COPY_OK = "Synthetic clipboard delivered: ";
    static final String CAPTURE_CONTROL = "NATIQ-clip-ordinary";
    static final String CAPTURE_MARKED = "NATIQ-clip-marked-synthetic";
    static final String CAPTURE_PRIVATE = "000123";
    static final String CAPTURE_RESUMED = "NATIQ-clip-resumed";
    static final String IMAGE_MODE = "natiq_fixture_image";
    static final String WAITING = "Waiting for synthetic image";
    static final String PLAIN = "Ready for synthetic text";
    private static final String TRACE = "NatiqImeFixture";
    private static final char[] HEX = "0123456789abcdef".toCharArray();
    private EditText editor;
    private boolean waitingForActiveEditor;
    private int attemptsRemaining;
    private final Runnable requestImeIfStillHidden = () -> {
        if (editor == null || !editor.hasWindowFocus() || !editor.hasFocus()) return;
        final WindowInsets insets = editor.getRootWindowInsets();
        if (Build.VERSION.SDK_INT >= 30 && insets != null && insets.isVisible(WindowInsets.Type.ime())) return;
        final InputMethodManager imm = getSystemService(InputMethodManager.class);
        if (!imm.isActive(editor) || !imm.isAcceptingText()) {
            Log.i(TRACE, "fixture fallback skipped; editor connection no longer active");
            return;
        }
        final boolean requested = imm.showSoftInput(editor, 0);
        Log.i(TRACE, "served editor explicit show requested=" + requested);
    };
    private final Runnable showWhenEditorIsServed = new Runnable() {
        @Override
        public void run() {
            if (editor == null || !editor.hasWindowFocus() || !editor.hasFocus() || !waitingForActiveEditor) return;
            final WindowInsets insets = editor.getRootWindowInsets();
            if (Build.VERSION.SDK_INT >= 30 && insets != null && insets.isVisible(WindowInsets.Type.ime())) {
                waitingForActiveEditor = false;
                return;
            }
            // Window focus and an active InputConnection are separate Android events.
            final InputMethodManager imm = getSystemService(InputMethodManager.class);
            if (!imm.isActive(editor) || !imm.isAcceptingText()) {
                if (--attemptsRemaining > 0) {
                    editor.postDelayed(this, 100);
                } else {
                    waitingForActiveEditor = false;
                    Log.i(TRACE, "fixture timed out before the editor was served");
                }
                return;
            }
            waitingForActiveEditor = false;
            final WindowInsetsController controller = Build.VERSION.SDK_INT >= 30 ? editor.getWindowInsetsController() : null;
            if (controller != null) {
                controller.show(WindowInsets.Type.ime());
                // An insets show can be lost while control transfers on a cold start.
                // Make one standard explicit request only if this same editor is still served.
                editor.postDelayed(requestImeIfStillHidden, 700);
            } else {
                imm.showSoftInput(editor, 0);
            }
            Log.i(TRACE, "served editor requested software keyboard; controller=" + (controller != null));
        }
    };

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
        installEditor(getIntent());
    }

    @Override
    protected void onNewIntent(final Intent intent) {
        super.onNewIntent(intent);
        final String copyCase = intent.getStringExtra(COPY_CASE);
        if (copyCase != null && editor != null) {
            publishSyntheticClipboard(editor, copyCase, 20);
            return;
        }
        setIntent(intent);
        installEditor(intent);
    }

    private void publishSyntheticClipboard(final EditText source, final String copyCase, final int attempts) {
        if (editor != source) return;
        final InputMethodManager imm = getSystemService(InputMethodManager.class);
        if (!source.hasWindowFocus() || !imm.isActive(source) || !imm.isAcceptingText()) {
            if (attempts > 0) source.postDelayed(() -> publishSyntheticClipboard(source, copyCase, attempts - 1), 100);
            return;
        }
        final String text = switch (copyCase) {
            case "ordinary" -> CAPTURE_CONTROL;
            case "marked" -> CAPTURE_MARKED;
            case "private" -> CAPTURE_PRIVATE;
            case "resumed" -> CAPTURE_RESUMED;
            default -> null;
        };
        if (text == null) return;
        final boolean marked = copyCase.equals("marked");
        final ClipData clip = ClipData.newPlainText("NATIQ disposable test copy", text);
        if (marked) {
            final PersistableBundle extras = new PersistableBundle();
            extras.putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true);
            clip.getDescription().setExtras(extras);
        }
        final ClipboardManager manager = getSystemService(ClipboardManager.class);
        manager.setPrimaryClip(clip);
        final ClipData readBack = manager.getPrimaryClip();
        if (readBack != null && readBack.getItemCount() == 1 && text.contentEquals(readBack.getItemAt(0).getText())) {
            final PersistableBundle extras = readBack.getDescription().getExtras();
            if (marked == (extras != null && extras.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE))) {
                publishState(source, COPY_OK + copyCase);
                Log.i(TRACE, "synthetic clip acknowledged; sensitive=" + marked);
            }
        }
    }

    static final String STATE_KEY = "natiq.fixture.state";
    private String fixtureState;

    private void publishState(EditText source, String value) {
        if (Build.VERSION.SDK_INT >= 30) {
            source.setStateDescription(value);
        } else {
            fixtureState = value;
            source.sendAccessibilityEvent(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED);
        }
    }

    private boolean receiveImage(Uri uri) {
        try (InputStream stream = getContentResolver().openInputStream(uri)) {
            if (stream == null) {
                publishState(editor, "No provider data");
                return false;
            }
            final byte[] data = new byte[4097];
            int size = 0;
            while (size < data.length) {
                final int n = stream.read(data, size, data.length - size);
                if (n <= 0) break;
                size += n;
            }
            if (size > 4096) {
                publishState(editor, "Unexpected fixture image size");
                return false;
            }
            final MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(data, 0, size);
            publishState(editor, toHex(digest.digest()));
            Log.i(TRACE, "native receiver byte count=" + size);
            return true;
        } catch (Exception e) {
            publishState(editor, "No provider data");
            Log.w(TRACE, "native receiver read failed: " + e.getClass().getSimpleName());
            return false;
        }
    }

    private void installEditor(final Intent intent) {
        final boolean imageCase = intent.getBooleanExtra(IMAGE_MODE, false);
        final boolean noLearning = intent.getBooleanExtra(NO_LEARNING_MODE, false);
        final String prefix = intent.getBooleanExtra(GESTURE_MODE, false) ? GESTURE_PREFIX
                : intent.getBooleanExtra(MARKS_MODE, false) ? ARABIC_PREFIX : PREFIX;
        // Rebind a new native editor without tearing down the Android task/IME window.
        cancelImeRequests();
        editor = new EditText(this) {
            @Override
            public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(info);
                if (Build.VERSION.SDK_INT < 30) info.getExtras().putCharSequence(STATE_KEY, fixtureState);
            }

            @Override
            public InputConnection onCreateInputConnection(final EditorInfo info) {
                final InputConnection connection = super.onCreateInputConnection(info);
                Log.i(TRACE, "native editor connection=" + (connection != null) + ", image/png=" +
                        (info.contentMimeTypes != null && Arrays.asList(info.contentMimeTypes).contains("image/png")));
                if (imageCase && connection != null && Build.VERSION.SDK_INT < 31) {
                    info.contentMimeTypes = new String[] { "image/png" };
                    return new InputConnectionWrapper(connection, false) {
                        @Override
                        public boolean commitContent(InputContentInfo content, int flags, Bundle opts) {
                            if (!content.getDescription().hasMimeType("image/png")) return false;
                            boolean grant = (flags & INPUT_CONTENT_GRANT_READ_URI_PERMISSION) != 0;
                            if (grant) content.requestPermission();
                            try {
                                return receiveImage(content.getContentUri());
                            } finally {
                                if (grant) content.releasePermission();
                            }
                        }
                    };
                }
                return connection;
            }
        };
        editor.setContentDescription(EDITOR);
        editor.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        if (noLearning) editor.setImeOptions(editor.getImeOptions() | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        editor.setText(prefix + SUFFIX);
        editor.setSelection(prefix.length());
        editor.setOnTouchListener((view, event) -> {
            if (event.getActionMasked() == MotionEvent.ACTION_UP) {
                final EditText touchedEditor = (EditText) view;
                touchedEditor.post(() -> {
                    if (editor == touchedEditor && touchedEditor.getText().toString().equals(prefix + SUFFIX)) {
                        touchedEditor.setSelection(prefix.length());
                    }
                });
            }
            return false;
        });
        publishState(editor, imageCase ? WAITING : PLAIN);
        if (imageCase && Build.VERSION.SDK_INT >= 31) {
            editor.setOnReceiveContentListener(new String[] { "image/png" }, (view, payload) -> {
                final ClipData clip = payload.getClip();
                final Uri uri = clip.getItemCount() == 1 ? clip.getItemAt(0).getUri() : null;
                Log.i(TRACE, "native receiver source=" + payload.getSource() + ", hasUri=" + (uri != null));
                if (payload.getSource() != ContentInfo.SOURCE_INPUT_METHOD || uri == null) {
                    return payload;
                }
                return receiveImage(uri) ? null : payload;
            });
        }
        editor.setMinLines(2);
        final FrameLayout host = new FrameLayout(this);
        host.addView(editor, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        setContentView(host);
        Log.i(TRACE, "fixture editor attached; image=" + imageCase);
        editor.requestFocus();
        awaitServedEditor(hasWindowFocus());
    }

    @Override
    public void onWindowFocusChanged(final boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        awaitServedEditor(hasFocus);
    }

    private void awaitServedEditor(final boolean hasFocus) {
        if (editor == null) return;
        cancelImeRequests();
        waitingForActiveEditor = hasFocus;
        if (hasFocus) {
            attemptsRemaining = 25;
            editor.post(showWhenEditorIsServed);
        }
    }

    private void cancelImeRequests() {
        if (editor == null) return;
        editor.removeCallbacks(showWhenEditorIsServed);
        editor.removeCallbacks(requestImeIfStillHidden);
    }

    @Override
    protected void onDestroy() {
        waitingForActiveEditor = false;
        cancelImeRequests();
        super.onDestroy();
    }
}
