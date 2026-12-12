// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.widget.TextView;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;

/** Installed only in the disposable test APK, not registered in the production APK. */
public final class NatiqClipboardTestShareReceiver extends Activity {
    static final String LABEL = "NATIQ disposable share receiver";
    static final String PREFIX = "NATIQ-SHARE-FIXTURE:";
    static final String RECEIPT = "NATIQ synthetic share receipt: ";

    @Override
    protected void onCreate(final Bundle state) {
        super.onCreate(state);
        final Intent intent = getIntent();
        final CharSequence payload = intent.getCharSequenceExtra(Intent.EXTRA_TEXT);
        final TextView result = new TextView(this);
        if (!Intent.ACTION_SEND.equals(intent.getAction()) || !"text/plain".equals(intent.getType())
                || payload == null || payload.length() > 256 || !payload.toString().startsWith(PREFIX)
                || intent.getData() != null) {
            // Never show or record unrelated text sent to a test-only component.
            result.setText("Rejected non-fixture share");
        } else {
            final byte[] bytes = payload.toString().getBytes(StandardCharsets.UTF_8);
            result.setText(RECEIPT + bytes.length + ":" + digest(bytes));
        }
        setContentView(result);
    }

    /** Second harmless choice so Android cannot auto-launch the only matching receiver. */
    public static final class Decoy extends Activity {
        @Override
        protected void onCreate(final Bundle state) {
            super.onCreate(state);
            final TextView result = new TextView(this);
            result.setText("Unexpected disposable chooser target");
            setContentView(result);
        }
    }

    static String digest(final byte[] value) {
        try {
            return NatiqClipboardTestEditor.toHex(MessageDigest.getInstance("SHA-256").digest(value));
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }
}
