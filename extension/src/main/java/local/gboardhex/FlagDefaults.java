package local.gboardhex;

import android.util.Base64;
import android.util.Log;
import java.util.Map;

/**
 * Gboard registers every flag with a built-in default; stock Gboard then gets server values that a renamed Gboard
 * never receives. The patched registry asks here first, so the clone starts from stock Gboard's server values.
 */
public final class FlagDefaults {
    private static final String TAG = "HexFlags";

    private FlagDefaults() {}

    private static final class Holder {
        static final Map<String, String[]> FLAGS = StockFlags.load();
    }

    /** Stock's server value for {@code name} as {@code type}, or {@code fallback} when stock has none or it doesn't parse. */
    public static Object value(String name, Class<?> type, Object fallback) {
        String[] entry = Holder.FLAGS.get(name);
        if (entry == null) return fallback;
        String kind = entry[0];
        String text = entry[1];
        try {
            if (type == Boolean.class && kind.equals("Boolean")) return Boolean.valueOf(text);
            if (type == Long.class && kind.equals("Long")) return Long.valueOf(text);
            if (type == Double.class && kind.equals("Double")) return Double.valueOf(text);
            if (type == String.class && kind.equals("String")) return text;
            if (type == byte[].class && kind.equals("byte[]")) return Base64.decode(text, Base64.DEFAULT);
        } catch (RuntimeException e) {
            Log.w(TAG, "Stock value for flag " + name + " (" + kind + ") doesn't parse; keeping Gboard's default", e);
            return fallback;
        }
        // Stock (an older or newer Gboard) declares this flag with another type; Gboard's own default is safer.
        return fallback;
    }
}
