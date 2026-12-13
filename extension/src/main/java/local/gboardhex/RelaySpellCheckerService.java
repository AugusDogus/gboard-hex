package local.gboardhex;

/**
 * Gboard's spell checker for the spell-check relay app only (local.gboardhex.permission.SPELL_RELAY). Apps keep their
 * sessions with the relay, which survives Gboard updates and reconnects here afterwards.
 */
public final class RelaySpellCheckerService extends com.android.inputmethod.latin.spellcheck.AndroidSpellCheckerService {}
