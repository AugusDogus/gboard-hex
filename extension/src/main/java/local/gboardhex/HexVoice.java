package local.gboardhex;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ResolveInfo;
import android.inputmethodservice.InputMethodService;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.speech.RecognizerIntent;
import android.util.Log;
import android.view.inputmethod.InputConnection;
import android.view.inputmethod.InputMethodInfo;
import android.view.inputmethod.InputMethodManager;
import android.view.inputmethod.InputMethodSubtype;
import java.lang.ref.WeakReference;
import java.util.List;

/**
 * Gboard's mic, handed to Hex. Two routes, chosen at patch time:
 *
 * <ul>
 *   <li><b>Switch</b> ({@link #launchSwitch}): switch to Hex's "voice" subtype (Hex › Labs › Voice-only mode), which
 *       dictates and switches back. Hex is briefly the keyboard.
 *   <li><b>In place</b> ({@link #launchSpeechRequest}): fire Android's standard speech request, which Hex answers
 *       (Hex › Labs › Answer apps' speech requests), and commit the returned text into Gboard's own field. Gboard stays
 *       the keyboard; Hex only shows a dictation sheet over the app.
 * </ul>
 *
 * Without the matching Hex lab on, both return false and Gboard's own voice typing runs as before.
 */
@SuppressWarnings("unused")
public final class HexVoice {
    private static final String TAG = "GboardHexVoice";
    /** Hex from Google Play (ly.anoma.hex) and Hex Preview (ly.anoma.hex.preview). */
    private static final String HEX_PACKAGE_PREFIX = "ly.anoma.hex";
    /** The subtype mode Hex's Voice-only mode registers. */
    private static final String VOICE_MODE = "voice";

    private static WeakReference<InputMethodService> service = new WeakReference<>(null);
    /** Text Hex returned while Gboard was in the background, committed when Gboard's view starts again. */
    private static volatile CharSequence pending = null;

    private HexVoice() {}

    /** Called as Gboard's input method service is created. */
    public static void attach(InputMethodService ims) {
        service = new WeakReference<>(ims);
    }

    /** Gboard's input method service, once created; null before. */
    public static InputMethodService service() {
        return service.get();
    }

    /** Switch route: True when Hex's voice subtype took over. */
    public static boolean launchSwitch() {
        InputMethodService ims = service.get();
        if (ims == null) { Log.w(TAG, "No Gboard service yet; using Gboard voice typing"); return false; }
        try {
            InputMethodManager imm = ims.getSystemService(InputMethodManager.class);
            if (imm == null) return false;
            for (InputMethodInfo info : imm.getEnabledInputMethodList()) {
                if (!info.getPackageName().startsWith(HEX_PACKAGE_PREFIX)) continue;
                for (InputMethodSubtype subtype : imm.getEnabledInputMethodSubtypeList(info, true)) {
                    if (VOICE_MODE.equals(subtype.getMode())) {
                        ims.switchInputMethod(info.getId(), subtype);
                        Log.i(TAG, "Switched to " + info.getId() + " for dictation");
                        return true;
                    }
                }
            }
            Log.i(TAG, "Hex's voice subtype isn't enabled (Hex › Labs › Voice-only mode); using Gboard voice typing");
        } catch (RuntimeException e) {
            Log.w(TAG, "Switching to Hex failed; using Gboard voice typing", e);
        }
        return false;
    }

    /** In-place route: open Hex's speech-request sheet over the app. True when a Hex handler was launched. */
    public static boolean launchSpeechRequest() {
        InputMethodService ims = service.get();
        if (ims == null) { Log.w(TAG, "No Gboard service yet; using Gboard voice typing"); return false; }
        try {
            Intent recognize = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
            String hex = hexSpeechPackage(ims, recognize);
            if (hex == null) {
                Log.i(TAG, "No Hex speech handler (Hex › Labs › Answer apps' speech requests off); using Gboard voice typing");
                return false;
            }
            // Route to Hex explicitly so Android never offers Google's recognizer in its place.
            Intent proxy = new Intent(ims, HexSpeechProxy.class)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_NO_ANIMATION)
                .putExtra(HexSpeechProxy.EXTRA_HEX_PACKAGE, hex);
            ims.startActivity(proxy);
            Log.i(TAG, "Opened Hex speech request via " + hex);
            return true;
        } catch (RuntimeException e) {
            Log.w(TAG, "Opening Hex speech request failed; using Gboard voice typing", e);
            return false;
        }
    }

    /** The installed Hex package that answers [recognize], or null when none does. */
    private static String hexSpeechPackage(Context context, Intent recognize) {
        List<ResolveInfo> handlers = context.getPackageManager().queryIntentActivities(recognize, 0);
        for (ResolveInfo info : handlers) {
            if (info.activityInfo != null && info.activityInfo.packageName.startsWith(HEX_PACKAGE_PREFIX)) {
                return info.activityInfo.packageName;
            }
        }
        return null;
    }

    /** The proxy got Hex's text: hold it for the field, which Gboard rebinds to as it comes back. */
    static void deliver(CharSequence text) {
        pending = text;
        // Commit now when Gboard is already bound (its view never left), else onStartInputView does it.
        commitPending();
    }

    /** Gboard's input view started (it may have come back from the proxy): commit Hex's text once it is bound. */
    public static void onStartInputView() {
        if (pending != null) commitPending();
    }

    private static void commitPending() {
        CharSequence text = pending;
        if (text == null) return;
        InputMethodService ims = service.get();
        if (ims == null) return;
        // Commit on the IME's own thread; the proxy's result lands on the main thread already, but a late
        // onStartInputView call does too, so this is a no-op post in both cases.
        new Handler(Looper.getMainLooper()).post(() -> {
            InputConnection ic = ims.getCurrentInputConnection();
            if (ic == null) return; // Not bound yet; the next onStartInputView retries.
            if (pending == null) return;
            ic.commitText(pending, 1);
            pending = null;
        });
    }

    /** Transparent activity: fires the speech request, hands the text back to Gboard, finishes. */
    public static final class HexSpeechProxy extends Activity {
        static final String EXTRA_HEX_PACKAGE = "local.gboardhex.HEX_PACKAGE";

        @Override
        protected void onCreate(Bundle savedInstanceState) {
            super.onCreate(savedInstanceState);
            if (savedInstanceState != null) return; // Already waiting on a result across a config change.
            try {
                Intent recognize = new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                    .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM);
                String hex = getIntent().getStringExtra(EXTRA_HEX_PACKAGE);
                if (hex != null) recognize.setPackage(hex);
                startActivityForResult(recognize, 1);
            } catch (RuntimeException e) {
                Log.w(TAG, "Hex speech request could not start", e);
                finish();
            }
        }

        @Override
        protected void onActivityResult(int requestCode, int resultCode, Intent data) {
            super.onActivityResult(requestCode, resultCode, data);
            if (resultCode == RESULT_OK && data != null) {
                List<String> results = data.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS);
                if (results != null && !results.isEmpty()) deliver(results.get(0));
            }
            finish();
            overridePendingTransition(0, 0);
        }
    }
}
