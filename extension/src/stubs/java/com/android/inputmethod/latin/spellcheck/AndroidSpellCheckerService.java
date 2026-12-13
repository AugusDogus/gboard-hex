package com.android.inputmethod.latin.spellcheck;

/** Compile-time stand-in for Gboard's spell checker service; the patched APK has the real class. */
public class AndroidSpellCheckerService extends android.service.textservice.SpellCheckerService {
    @Override
    public Session createSession() {
        throw new UnsupportedOperationException();
    }
}
