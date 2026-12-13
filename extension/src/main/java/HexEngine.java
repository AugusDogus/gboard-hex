import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.pm.ResolveInfo;
import android.inputmethodservice.InputMethodService;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.speech.RecognitionListener;
import android.speech.RecognitionService;
import android.speech.RecognizerIntent;
import android.speech.SpeechRecognizer;
import android.util.Log;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputConnection;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import local.gboardhex.HexVoice;

/** Hex behind Gboard's speech-engine interface, discovered structurally by the patch for each Gboard build. */
@SuppressWarnings("unused")
public final class HexEngine implements InvocationHandler {
    private static final String TAG = "GboardHexEngine";
    private static final String HEX_PACKAGE_PREFIX = "ly.anoma.hex";
    private static final long STOP_AFTER_FINAL_MS = 300;
    private static final long QUIET_MS = 10_000;
    private static final long KEEP_ALIVE_MS = 2000;
    private static final int RING = 1;
    private static final long BIND_WAIT_MS = 1500;

    private static Configuration configuration;

    private final Context context;
    private final ComponentName hex;
    private final Handler main = new Handler(Looper.getMainLooper());
    private SpeechRecognizer recognizer;
    private Lend lend;
    private Object listener;
    private Object ring;
    private int peak;
    private boolean spoke;
    private boolean done = true;
    /**
     * Gboard ended the session after speech began (a key pressed, the voice bar closed) while Hex still had the
     * recording: Hex finishes it and the text goes straight into the field, as stock Gboard keeps what it already typed.
     */
    private boolean finishing;
    /** Hex was already asked to stop recording this session (asking twice can make Android report a client error). */
    private boolean stopRequested;
    /** The field the session started in (package and field id), so text that arrives late never lands elsewhere. */
    private String field;

    private HexEngine(Context context, ComponentName hex) {
        this.context = context;
        this.hex = hex;
    }

    /** Called by the patched factory with names and resource IDs found in this exact Gboard APK. */
    public static void configure(String spec, int headerMic, int stopVoiceTyping) {
        configuration = new Configuration(spec, headerMic, stopVoiceTyping);
    }

    /** Null leaves Gboard's own engine in place when Hex is unavailable or this build is incompatible. */
    public static Object create() {
        Context context = HexVoice.service();
        if (context == null) {
            Log.w(TAG, "No Gboard service yet; using Gboard's engine");
            return null;
        }
        ComponentName hex = hexRecognizer(context);
        if (hex == null) {
            Log.i(TAG, "Hex's speech recognizer is off; using Gboard's engine");
            return null;
        }
        try {
            Configuration config = configuration();
            ClassLoader loader = config.engine.getClassLoader();
            Log.i(TAG, "Hex engine for this voice session: " + hex.flattenToShortString());
            return Proxy.newProxyInstance(loader, new Class<?>[] {config.engine}, new HexEngine(context, hex));
        } catch (RuntimeException e) {
            Log.w(TAG, "Gboard's discovered speech interface could not be used", e);
            return null;
        }
    }

    private static ComponentName hexRecognizer(Context context) {
        List<ResolveInfo> services = context.getPackageManager()
            .queryIntentServices(new Intent(RecognitionService.SERVICE_INTERFACE), 0);
        for (ResolveInfo info : services) {
            if (info.serviceInfo != null && info.serviceInfo.packageName.startsWith(HEX_PACKAGE_PREFIX)) {
                return new ComponentName(info.serviceInfo.packageName, info.serviceInfo.name);
            }
        }
        return null;
    }

    /** Implements the obfuscated engine interface without compiling against its names. */
    @Override
    public Object invoke(Object proxy, Method method, Object[] args) {
        String name = method.getName();
        if (method.getDeclaringClass() == Object.class) {
            switch (name) {
                case "toString": return "HexEngine";
                case "hashCode": return System.identityHashCode(proxy);
                case "equals": return proxy == args[0];
                default: return null;
            }
        }
        try {
            Configuration config = configuration();
            if (method.getReturnType() == config.engineType) return enumValue(config.engineType, "AIAI");
            if (name.equals(config.release)) {
                main.post(() -> { if (!finishing) release(); });
                return null;
            }
            if (name.equals(config.stopRecognition)) {
                main.post(this::stopRecognition);
                return null;
            }
            if (name.equals(config.stopListening)) {
                main.post(() -> {
                    Log.i(TAG, "stopListening");
                    if (!done) requestStop();
                });
                return null;
            }
            if (method.getReturnType() == byte[].class) return null;
            if (args != null && (args.length == 3 || args.length == 4)) {
                Object callback = args[args.length - 1];
                main.post(() -> start(callback));
                return null;
            }
            throw new UnsupportedOperationException("Unknown Gboard engine call: " + method);
        } catch (RuntimeException e) {
            throw new IllegalStateException(e);
        }
    }

    private void start(Object callback) {
        release();
        listener = callback;
        finishing = false;
        stopRequested = false;
        field = fieldOf(context);
        spoke = false;
        peak = 0;
        done = false;
        Lend session = new Lend(this::ask);
        lend = session;
        boolean bound;
        try {
            bound = context.bindService(new Intent(RecognitionService.SERVICE_INTERFACE).setComponent(hex), session,
                Context.BIND_AUTO_CREATE | Context.BIND_INCLUDE_CAPABILITIES);
        } catch (RuntimeException e) {
            Log.w(TAG, "Binding Hex failed", e);
            bound = false;
        }
        if (!bound) Log.w(TAG, "Gboard couldn't bind Hex; Hex may not be allowed to record");
        main.postDelayed(session::fire, bound ? BIND_WAIT_MS : 0);
    }

    private void ask() {
        if (done) return;
        try {
            recognizer = SpeechRecognizer.createSpeechRecognizer(context, hex);
            recognizer.setRecognitionListener(new Session());
            recognizer.startListening(new Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH)
                .putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                .putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, QUIET_MS)
                .putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.getPackageName()));
            Log.i(TAG, "startListening");
        } catch (RuntimeException e) {
            Log.w(TAG, "Hex's recognizer could not start", e);
            done = true;
            try { callListener(configuration().onStartFailure); } catch (ReflectiveOperationException nested) {
                Log.w(TAG, "Gboard start-failure callback failed", nested);
            }
            release();
        }
    }

    private void stopRecognition() {
        Log.i(TAG, "stopRecognition");
        if (!done) {
            done = true;
            if (spoke && recognizer != null) {
                // Speech began: keep it. Hex stops recording and transcribes; the text then goes in directly.
                Log.i(TAG, "Gboard ended the session mid-dictation; Hex finishes it");
                finishing = true;
                requestStop();
                main.removeCallbacks(keepAlive);
                hideRing(true);
                try { callListener(configuration().onStopRecognition); } catch (ReflectiveOperationException e) {
                    Log.w(TAG, "Gboard stop callback failed", e);
                }
                return;
            }
            if (recognizer != null) recognizer.cancel();
            try { callListener(configuration().onStopRecognition); } catch (ReflectiveOperationException e) {
                Log.w(TAG, "Gboard stop callback failed", e);
            }
        }
        if (!finishing) release();
    }

    /** Hex stops recording and transcribes what it heard; once per session. */
    private void requestStop() {
        if (stopRequested || recognizer == null) return;
        stopRequested = true;
        recognizer.stopListening();
    }

    /** Hex's text for a session Gboard already ended: typed into the field directly, if it is still the same one. */
    private void commitDirectly(String text) {
        finishing = false;
        InputMethodService ims = HexVoice.service();
        InputConnection connection = ims == null ? null : ims.getCurrentInputConnection();
        String now = fieldOf(context);
        if (connection == null || field == null || !field.equals(now)) {
            Log.i(TAG, "Dictation finished after the field changed; text dropped");
            release();
            return;
        }
        CharSequence before = connection.getTextBeforeCursor(1, 0);
        boolean space = before != null && before.length() > 0 && !Character.isWhitespace(before.charAt(0))
            && !Character.isWhitespace(text.charAt(0));
        connection.commitText(space ? " " + text : text, 1);
        Log.i(TAG, "final text typed directly (" + text.length() + " chars)");
        release();
    }

    /** The focused field's package and id, or null without one. */
    private static String fieldOf(Context context) {
        if (!(context instanceof InputMethodService)) return null;
        EditorInfo info = ((InputMethodService) context).getCurrentInputEditorInfo();
        return info == null ? null : info.packageName + "#" + info.fieldId;
    }

    private final Runnable keepAlive = new Runnable() {
        @Override
        public void run() {
            if (done || listener == null) return;
            try {
                Configuration config = configuration();
                Object update = Messages.build(config, config.update, config.updateDefault, null);
                callListener(configuration().onUpdate, update);
                main.postDelayed(this, KEEP_ALIVE_MS);
            } catch (ReflectiveOperationException e) {
                Log.w(TAG, "Gboard keep-alive failed", e);
                done = true;
                release();
            }
        }
    };

    private void showRing() {
        if (ring != null) return;
        try {
            Configuration config = configuration();
            Object shown = config.ring.getDeclaredConstructor().newInstance();
            Field animate = config.ring.getDeclaredField(config.ringAnimateField);
            animate.setAccessible(true);
            animate.setBoolean(shown, true);
            Method show = config.ring.getDeclaredMethod(config.ringShow, Context.class, int.class, int.class, int.class);
            show.setAccessible(true);
            show.invoke(shown, context, RING, config.headerMic, config.stopVoiceTyping);
            ring = shown;
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w(TAG, "Gboard's mic ring could not show", e);
        }
    }

    private void hideRing(boolean animate) {
        Object shown = ring;
        ring = null;
        if (shown == null) return;
        try {
            Configuration config = configuration();
            Method hide = config.ring.getDeclaredMethod(config.ringHide, int.class, boolean.class);
            hide.setAccessible(true);
            hide.invoke(shown, config.headerMic, animate);
        } catch (ReflectiveOperationException | RuntimeException e) {
            Log.w(TAG, "Gboard's mic ring could not hide", e);
        }
    }

    private void release() {
        main.removeCallbacks(keepAlive);
        hideRing(true);
        if (recognizer != null) {
            try { recognizer.destroy(); } catch (RuntimeException ignored) {}
            recognizer = null;
        }
        if (lend != null) {
            lend.cancel();
            try { context.unbindService(lend); } catch (RuntimeException ignored) {}
            lend = null;
        }
    }

    private void callListener(String name, Object... args) throws ReflectiveOperationException {
        Object callback = listener;
        if (callback == null) return;
        Method method = findMethod(configuration().listener, name);
        method.setAccessible(true);
        try {
            method.invoke(callback, args);
        } catch (InvocationTargetException e) {
            Throwable cause = e.getCause();
            if (cause instanceof RuntimeException) throw (RuntimeException) cause;
            throw e;
        }
    }

    private void fail(String errorName, String why) {
        try {
            Log.i(TAG, "Hex returned no text: " + why);
            done = true;
            callListener(configuration().onError, enumValue(configuration().errorType, errorName));
            release();
        } catch (ReflectiveOperationException e) {
            Log.w(TAG, "Gboard error callback failed: " + errorName, e);
            release();
        }
    }

    private void send(String text) {
        try {
            Configuration config = configuration();
            Object segment = Messages.build(config, config.segment, config.segmentDefault, text);
            Object update = Messages.build(config, config.update, config.updateDefault, Collections.singletonList(segment));
            callListener(config.onUpdate, update);
            Log.i(TAG, "final text sent (" + text.length() + " chars)");
        } catch (ReflectiveOperationException e) {
            fail("OTHER", "could not build Gboard's result");
        }
    }

    private final class Lend implements ServiceConnection {
        private Runnable onReady;

        Lend(Runnable onReady) { this.onReady = onReady; }

        void fire() {
            Runnable run = onReady;
            onReady = null;
            if (run != null) run.run();
        }

        void cancel() { onReady = null; }

        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            Log.i(TAG, "Hex bound by Gboard");
            main.post(this::fire);
        }

        @Override
        public void onServiceDisconnected(ComponentName name) { Log.i(TAG, "Hex unbound"); }
    }

    private final class Session implements RecognitionListener {
        @Override
        public void onReadyForSpeech(Bundle params) {
            if (done) return;
            try {
                callListener(configuration().onStartSuccess);
                callListener(configuration().onListening);
                main.postDelayed(keepAlive, KEEP_ALIVE_MS);
                showRing();
            } catch (ReflectiveOperationException e) {
                fail("OTHER", "Gboard start callback failed");
            }
        }

        @Override
        public void onBeginningOfSpeech() {
            if (done || spoke) return;
            spoke = true;
            Log.i(TAG, "beginningOfSpeech");
            try { callListener(configuration().onRecognizing); } catch (ReflectiveOperationException e) {
                fail("OTHER", "Gboard speech callback failed");
            }
        }

        @Override
        public void onRmsChanged(float db) {
            if (done) return;
            int level = gboardLevel(db);
            peak = Math.max(peak, level);
            try {
                callListener(configuration().onLevel, level);
                if (ring != null) {
                    Configuration config = configuration();
                    Method setLevel = config.ring.getDeclaredMethod(config.ringLevel, int.class);
                    setLevel.setAccessible(true);
                    setLevel.invoke(ring, level);
                }
            } catch (ReflectiveOperationException | RuntimeException e) {
                Log.w(TAG, "Gboard level update failed", e);
                hideRing(false);
            }
        }

        @Override
        public void onEndOfSpeech() {
            Log.i(TAG, "endOfSpeech: Hex is transcribing (peak level " + peak + ")");
        }

        @Override
        public void onResults(Bundle results) {
            ArrayList<String> texts = results.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION);
            String text = texts == null || texts.isEmpty() ? "" : texts.get(0);
            if (finishing) {
                if (text.isEmpty()) { finishing = false; release(); } else commitDirectly(text);
                return;
            }
            if (done) return;
            if (text.isEmpty()) {
                fail("NO_SPEECH_DETECTED", "no text");
                return;
            }
            try {
                if (!spoke) {
                    spoke = true;
                    callListener(configuration().onRecognizing);
                }
                send(text);
                if (done) return; // Building the result failed.
                done = true;
                main.postDelayed(() -> {
                    try { callListener(configuration().onStopRecognition); } catch (ReflectiveOperationException e) {
                        Log.w(TAG, "Gboard stop callback failed", e);
                    }
                    release();
                }, STOP_AFTER_FINAL_MS);
            } catch (ReflectiveOperationException e) {
                fail("OTHER", "Gboard result callback failed");
            }
        }

        @Override
        public void onError(int error) {
            if (finishing) {
                Log.i(TAG, "Hex returned no text after the session ended: code " + error);
                finishing = false;
                release();
                return;
            }
            if (done) return;
            switch (error) {
                case SpeechRecognizer.ERROR_SPEECH_TIMEOUT:
                case SpeechRecognizer.ERROR_NO_MATCH:
                    fail("NO_SPEECH_DETECTED", "no speech");
                    break;
                case SpeechRecognizer.ERROR_AUDIO:
                case SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS:
                    fail("AUDIO", "audio, code " + error);
                    break;
                default:
                    fail("OTHER", "code " + error);
            }
        }

        @Override public void onPartialResults(Bundle partialResults) {}
        @Override public void onBufferReceived(byte[] buffer) {}
        @Override public void onEvent(int eventType, Bundle params) {}
    }

    static int gboardLevel(float db) {
        final float voiced = 0.4f;
        if (db < voiced) return Math.round(Math.max(0f, (db + 2f) / (voiced + 2f)) * 45f);
        return Math.round(50f + Math.min(1f, (db - voiced) / 6f) * 50f);
    }

    private static Configuration configuration() {
        Configuration config = configuration;
        if (config == null) throw new IllegalStateException("HexEngine was not configured by the Gboard patch");
        return config;
    }

    private static Class<?> type(String descriptor) throws ClassNotFoundException {
        String name = descriptor;
        if (descriptor.startsWith("L") && descriptor.endsWith(";")) {
            name = descriptor.substring(1, descriptor.length() - 1).replace('/', '.');
        }
        return Class.forName(name, true, HexEngine.class.getClassLoader());
    }

    private static Object enumValue(Class<?> type, String name) {
        Object[] values = type.getEnumConstants();
        if (values == null) throw new IllegalArgumentException(type.getName() + " is not an enum");
        for (Object value : values) {
            if (((Enum<?>) value).name().equals(name)) return value;
        }
        throw new IllegalArgumentException("Missing " + type.getName() + "." + name);
    }

    private static Method findMethod(Class<?> type, String name) throws NoSuchMethodException {
        for (Method method : type.getMethods()) {
            if (method.getName().equals(name)) return method;
        }
        for (Method method : type.getDeclaredMethods()) {
            if (method.getName().equals(name)) return method;
        }
        throw new NoSuchMethodException(type.getName() + "." + name);
    }

    /** Names found by HexEnginePatch. Indices mirror the pipe-separated specification built there. */
    private static final class Configuration {
        final Class<?> engine;
        final Class<?> listener;
        final Class<?> update;
        final Class<?> segment;
        final Class<?> engineType;
        final Class<?> errorType;
        final Class<?> ring;
        final String release;
        final String stopRecognition;
        final String stopListening;
        final String ringAnimateField;
        final String ringShow;
        final String ringHide;
        final String ringLevel;
        final String onListening;
        final String onError;
        final String onRecognizing;
        final String onLevel;
        final String onStartFailure;
        final String onStartSuccess;
        final String onStopRecognition;
        final String onUpdate;
        final String segmentBitField;
        final String segmentTextField;
        final String segmentFinalField;
        final String updateDefault;
        final String segmentDefault;
        final String newBuilder;
        final String ensureMutable;
        final String messageField;
        final String build;
        final String addAll;
        final int headerMic;
        final int stopVoiceTyping;

        Configuration(String spec, int headerMic, int stopVoiceTyping) {
            try {
                String[] parts = spec.split("\\|", -1);
                if (parts.length != 32) throw new IllegalArgumentException("Expected 32 bindings, got " + parts.length);
                engine = type(parts[0]);
                listener = type(parts[1]);
                update = type(parts[2]);
                segment = type(parts[3]);
                engineType = type(parts[4]);
                errorType = type(parts[5]);
                ring = type(parts[6]);
                release = parts[7];
                stopRecognition = parts[8];
                stopListening = parts[9];
                ringAnimateField = parts[10];
                ringShow = parts[11];
                ringHide = parts[12];
                ringLevel = parts[13];
                onListening = parts[14];
                onError = parts[15];
                onRecognizing = parts[16];
                onLevel = parts[17];
                onStartFailure = parts[18];
                onStartSuccess = parts[19];
                onStopRecognition = parts[20];
                onUpdate = parts[21];
                segmentBitField = parts[22];
                segmentTextField = parts[23];
                segmentFinalField = parts[24];
                updateDefault = parts[25];
                segmentDefault = parts[26];
                newBuilder = parts[27];
                ensureMutable = parts[28];
                messageField = parts[29];
                build = parts[30];
                addAll = parts[31];
                this.headerMic = headerMic;
                this.stopVoiceTyping = stopVoiceTyping;
            } catch (ClassNotFoundException e) {
                throw new IllegalArgumentException("Gboard class disappeared after patching", e);
            }
        }
    }

    /**
     * Builds Gboard's generated protobuf messages with the exact calls Gboard's own on-device result code makes, named by
     * the patch: default instance, newBuilder, copy-on-write, the builder's message, add-all and build.
     */
    private static final class Messages {
        static Object build(Configuration config, Class<?> type, String defaultField, Object content)
            throws ReflectiveOperationException {
            Object defaultInstance = field(type, defaultField).get(null);
            Object builder = method(defaultInstance.getClass(), config.newBuilder, 0).invoke(defaultInstance);
            method(builder.getClass(), config.ensureMutable, 0).invoke(builder);
            if (content instanceof String) {
                Object message = field(builder.getClass(), config.messageField).get(builder);
                Field bits = field(type, config.segmentBitField);
                bits.setInt(message, bits.getInt(message) | 3); // text and final flag present
                field(type, config.segmentTextField).set(message, content);
                field(type, config.segmentFinalField).setBoolean(message, true);
            } else if (content instanceof Iterable<?>) {
                method(builder.getClass(), config.addAll, 1).invoke(builder, content);
            }
            return method(builder.getClass(), config.build, 0).invoke(builder);
        }

        /** [name] declared on [type] or a superclass, made accessible. */
        private static Field field(Class<?> type, String name) throws NoSuchFieldException {
            for (Class<?> c = type; c != null; c = c.getSuperclass()) {
                try {
                    Field field = c.getDeclaredField(name);
                    field.setAccessible(true);
                    return field;
                } catch (NoSuchFieldException ignored) {
                    // Keep looking up the hierarchy.
                }
            }
            throw new NoSuchFieldException(type.getName() + "." + name);
        }

        /** The non-bridge method [name] with [parameters] arguments on [type] or a superclass, made accessible. */
        private static Method method(Class<?> type, String name, int parameters) throws NoSuchMethodException {
            for (Class<?> c = type; c != null; c = c.getSuperclass()) {
                for (Method method : c.getDeclaredMethods()) {
                    if (method.getName().equals(name) && method.getParameterCount() == parameters && !method.isBridge()) {
                        method.setAccessible(true);
                        return method;
                    }
                }
            }
            throw new NoSuchMethodException(type.getName() + "." + name + "/" + parameters);
        }
    }

}
