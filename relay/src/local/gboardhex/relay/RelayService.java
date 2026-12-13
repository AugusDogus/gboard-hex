package local.gboardhex.relay;

import android.content.ComponentName;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Binder;
import android.os.DeadObjectException;
import android.os.IBinder;
import android.os.Parcel;
import android.os.RemoteException;
import android.os.SystemClock;
import android.service.textservice.SpellCheckerService;
import android.util.Log;
import android.view.textservice.SentenceSuggestionsInfo;
import android.view.textservice.SuggestionsInfo;
import android.view.textservice.TextInfo;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * The system spell checker apps talk to. Every request is forwarded to the patched Gboard's spell checker, which runs
 * next to the keyboard and so can send corrections to Gboard's suggestion strip.
 *
 * <p>Apps keep their spell-check sessions with this service, which never updates. When Gboard updates, only the
 * relay's own binding to Gboard dies, and the relay makes a new one; apps don't notice. Android's private
 * spell-checker protocol (com.android.internal.textservice) is spoken directly as binder transactions.
 */
public final class RelayService extends SpellCheckerService {
    private static final String TAG = "HexSpellRelay";
    static final ComponentName TARGET =
        new ComponentName("com.google.android.inputmethod.latin.hexengine", "local.gboardhex.RelaySpellCheckerService");

    // com.android.internal.textservice interfaces and their transaction codes (Android 12 to 17).
    private static final String SERVICE = "com.android.internal.textservice.ISpellCheckerService";
    private static final String SESSION = "com.android.internal.textservice.ISpellCheckerSession";
    private static final String LISTENER = "com.android.internal.textservice.ISpellCheckerSessionListener";
    private static final String CALLBACK = "com.android.internal.textservice.ISpellCheckerServiceCallback";
    private static final int SERVICE_GET_SESSION = 1;
    private static final int SESSION_GET_SUGGESTIONS = 1;
    private static final int SESSION_GET_SENTENCE_SUGGESTIONS = 2;
    private static final int SESSION_CANCEL = 3;
    private static final int SESSION_CLOSE = 4;
    private static final int LISTENER_SUGGESTIONS = 1;
    private static final int LISTENER_SENTENCE_SUGGESTIONS = 2;
    private static final int CALLBACK_SESSION_CREATED = 1;

    private static final long CONNECT_MS = 3000;
    private static final long SESSION_MS = 3000;
    private static final long RESULT_MS = 5000;

    private final Object lock = new Object();
    private IBinder target; // Gboard's ISpellCheckerService, guarded by lock
    private boolean bound; // guarded by lock

    private final ServiceConnection connection = new ServiceConnection() {
        @Override
        public void onServiceConnected(ComponentName name, IBinder service) {
            synchronized (lock) {
                target = service;
                lock.notifyAll();
            }
        }

        @Override
        public void onServiceDisconnected(ComponentName name) {
            // Gboard's process died; Android reconnects this binding when it restarts.
            synchronized (lock) {
                target = null;
            }
        }

        @Override
        public void onBindingDied(ComponentName name) {
            // Gboard was updated or force-stopped: this binding never recovers, so make a new one.
            Log.i(TAG, "Gboard's spell checker went away (update or force stop); binding again");
            synchronized (lock) {
                target = null;
                bound = false;
            }
            unbindService(this);
            bind();
        }

        @Override
        public void onNullBinding(ComponentName name) {
            Log.e(TAG, "Gboard's relay spell checker returned no binder; is the patched Gboard current?");
        }
    };

    @Override
    public void onCreate() {
        super.onCreate();
        bind();
    }

    @Override
    public void onDestroy() {
        boolean wasBound;
        synchronized (lock) {
            wasBound = bound;
            bound = false;
            target = null;
        }
        if (wasBound) unbindService(connection);
        super.onDestroy();
    }

    private void bind() {
        synchronized (lock) {
            if (bound) return;
        }
        boolean ok;
        try {
            ok = bindService(new Intent().setComponent(TARGET), connection, BIND_AUTO_CREATE);
        } catch (SecurityException e) {
            Log.e(TAG, "Not allowed to bind " + TARGET.flattenToShortString()
                + "; install the patched Gboard before the relay so the shared permission is granted", e);
            ok = false;
        }
        if (!ok) Log.e(TAG, "Couldn't bind " + TARGET.flattenToShortString() + "; spell check is off until it installs");
        synchronized (lock) {
            bound = ok;
        }
    }

    /** Gboard's spell checker, waiting briefly for a (re)connection; null when it isn't available. */
    private IBinder awaitTarget() {
        boolean needsBind;
        synchronized (lock) {
            needsBind = !bound;
        }
        if (needsBind) bind();
        long deadline = SystemClock.uptimeMillis() + CONNECT_MS;
        synchronized (lock) {
            while (target == null || !target.isBinderAlive()) {
                long left = deadline - SystemClock.uptimeMillis();
                if (left <= 0) return null;
                try {
                    lock.wait(left);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return null;
                }
            }
            return target;
        }
    }

    @Override
    public Session createSession() {
        return new RelaySession();
    }

    /** One app session, forwarded to one session in Gboard (recreated after Gboard restarts or updates). */
    private final class RelaySession extends Session {
        private final ResultListener listener = new ResultListener();
        private IBinder remote; // Gboard's ISpellCheckerSession for this session

        @Override
        public void onCreate() {}

        @Override
        public SuggestionsInfo onGetSuggestions(TextInfo textInfo, int suggestionsLimit) {
            SuggestionsInfo[] results = onGetSuggestionsMultiple(new TextInfo[] {textInfo}, suggestionsLimit, false);
            return results.length > 0 ? results[0] : new SuggestionsInfo(0, null);
        }

        @Override
        public SuggestionsInfo[] onGetSuggestionsMultiple(TextInfo[] textInfos, int suggestionsLimit, boolean sequentialWords) {
            Object result = forward(SESSION_GET_SUGGESTIONS, textInfos, suggestionsLimit, sequentialWords);
            return result instanceof SuggestionsInfo[] ? (SuggestionsInfo[]) result : new SuggestionsInfo[0];
        }

        @Override
        public SentenceSuggestionsInfo[] onGetSentenceSuggestionsMultiple(TextInfo[] textInfos, int suggestionsLimit) {
            Object result = forward(SESSION_GET_SENTENCE_SUGGESTIONS, textInfos, suggestionsLimit, false);
            return result instanceof SentenceSuggestionsInfo[]
                ? (SentenceSuggestionsInfo[]) result
                : new SentenceSuggestionsInfo[0];
        }

        @Override
        public synchronized void onCancel() {
            if (remote != null) send(remote, SESSION_CANCEL, null);
        }

        @Override
        public synchronized void onClose() {
            drop();
        }

        /** Sends one request to Gboard and waits for its answer; null when Gboard can't answer (no spell check). */
        private synchronized Object forward(int code, TextInfo[] textInfos, int limit, boolean sequentialWords) {
            for (int attempt = 0; attempt < 2; attempt++) {
                IBinder session = remote();
                if (session == null) return null;
                listener.results.clear();
                boolean sent = send(session, code, data -> {
                    data.writeTypedArray(textInfos, 0);
                    data.writeInt(limit);
                    if (code == SESSION_GET_SUGGESTIONS) data.writeBoolean(sequentialWords);
                });
                if (!sent) {
                    // Gboard restarted or updated since the session was made: make a new one and try again.
                    remote = null;
                    continue;
                }
                Object[] result = poll(listener.results, RESULT_MS);
                if (result == null) {
                    // A late answer would be taken for the next request's, so start over with a new session.
                    Log.w(TAG, "Gboard didn't answer a spell-check request in " + RESULT_MS + " ms; starting a new session");
                    drop();
                    return null;
                }
                return result[0];
            }
            return null;
        }

        private IBinder remote() {
            if (remote != null && remote.isBinderAlive()) return remote;
            remote = null;
            IBinder service = awaitTarget();
            if (service == null) {
                Log.w(TAG, "Gboard's spell checker isn't reachable; this request goes unchecked");
                return null;
            }
            SessionCallback callback = new SessionCallback();
            Parcel data = Parcel.obtain();
            try {
                data.writeInterfaceToken(SERVICE);
                data.writeString(getLocale());
                data.writeStrongBinder(listener);
                data.writeTypedObject(getBundle(), 0);
                data.writeInt(getSupportedAttributes());
                data.writeStrongBinder(callback);
                service.transact(SERVICE_GET_SESSION, data, null, IBinder.FLAG_ONEWAY);
            } catch (RemoteException e) {
                Log.w(TAG, "Couldn't open a session in Gboard's spell checker", e);
                return null;
            } finally {
                data.recycle();
            }
            Object[] created = poll(callback.sessions, SESSION_MS);
            remote = created != null ? (IBinder) created[0] : null;
            if (remote == null) Log.w(TAG, "Gboard's spell checker didn't open a session in " + SESSION_MS + " ms");
            return remote;
        }

        private void drop() {
            if (remote != null) send(remote, SESSION_CLOSE, null);
            remote = null;
        }
    }

    private interface Writer {
        void write(Parcel data);
    }

    /** One-way call into a Gboard session; false when Gboard's process is gone. */
    private static boolean send(IBinder session, int code, Writer body) {
        Parcel data = Parcel.obtain();
        try {
            data.writeInterfaceToken(SESSION);
            if (body != null) body.write(data);
            session.transact(code, data, null, IBinder.FLAG_ONEWAY);
            return true;
        } catch (DeadObjectException e) {
            return false;
        } catch (RemoteException e) {
            Log.w(TAG, "Spell-check call " + code + " to Gboard failed", e);
            return false;
        } finally {
            data.recycle();
        }
    }

    /** Waits for one item; items are wrapped in a one-element array because the queue can't hold null. */
    private static Object[] poll(LinkedBlockingQueue<Object[]> queue, long timeoutMs) {
        try {
            return queue.poll(timeoutMs, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return null;
        }
    }

    /** ISpellCheckerSessionListener: Gboard's answers. */
    private static final class ResultListener extends Binder {
        final LinkedBlockingQueue<Object[]> results = new LinkedBlockingQueue<>();

        ResultListener() {
            attachInterface(null, LISTENER);
        }

        @Override
        protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
            if (code == LISTENER_SUGGESTIONS) {
                data.enforceInterface(LISTENER);
                results.offer(new Object[] {data.createTypedArray(SuggestionsInfo.CREATOR)});
                return true;
            }
            if (code == LISTENER_SENTENCE_SUGGESTIONS) {
                data.enforceInterface(LISTENER);
                results.offer(new Object[] {data.createTypedArray(SentenceSuggestionsInfo.CREATOR)});
                return true;
            }
            return super.onTransact(code, data, reply, flags);
        }
    }

    /** ISpellCheckerServiceCallback: hands back the session Gboard opened. */
    private static final class SessionCallback extends Binder {
        final LinkedBlockingQueue<Object[]> sessions = new LinkedBlockingQueue<>();

        SessionCallback() {
            attachInterface(null, CALLBACK);
        }

        @Override
        protected boolean onTransact(int code, Parcel data, Parcel reply, int flags) throws RemoteException {
            if (code == CALLBACK_SESSION_CREATED) {
                data.enforceInterface(CALLBACK);
                sessions.offer(new Object[] {data.readStrongBinder()});
                return true;
            }
            return super.onTransact(code, data, reply, flags);
        }
    }
}
