package local.gboardhex

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch

private const val FLAG_DEFAULTS = "Llocal/gboardhex/FlagDefaults;"

/** Gboard's flag registry: its dump method prints this header, and every flag is registered through it. */
private object FlagRegistryFingerprint : Fingerprint(
    strings = listOf("FlagManager (V5):"),
    custom = { _, classDef -> !classDef.type.startsWith("Llocal/gboardhex/") },
)

/**
 * Google's flag server never answers a renamed Gboard, so every server flag keeps its built-in default (stock Gboard
 * on the same phone differed in about 420 flags). Every flag type is registered through one registry method
 * (type, name, default, ...); this asks FlagDefaults for stock's server value first. Values come from
 * scripts/stock_flags.py; voice flags are left out so they can't route dictation away from the Hex engine.
 */
@Suppress("unused")
val stockFlagsPatch = bytecodePatch(
    name = "Stock Gboard flags",
    description = "Applies selected stock Gboard defaults to a cloned keyboard, leaving voice routing alone.",
) {
    compatibleWith(Compatibility(name = "Gboard", packageName = "com.google.android.inputmethod.latin"))

    dependsOn(attachServicePatch)

    execute {
        val registry = FlagRegistryFingerprint.classDef
        val parameters = listOf("Ljava/lang/Class;", "Ljava/lang/String;", "Ljava/lang/Object;", "Z")
        val register = registry.methods.filter { method ->
            method.parameterTypes.map { it.toString() } == parameters && method.implementation != null
        }.let {
            it.singleOrNull() ?: throw PatchException(
                "Stock flags: expected one (Class, String, Object, boolean) flag registration method in " +
                    "${registry.type}, found ${it.size}",
            )
        }
        // p1 = value type, p2 = flag name, p3 = Gboard's default; replace the default before it is registered.
        register.addInstructions(
            0,
            """
                invoke-static { p2, p1, p3 }, $FLAG_DEFAULTS->value(Ljava/lang/String;Ljava/lang/Class;Ljava/lang/Object;)Ljava/lang/Object;
                move-result-object p3
            """,
        )
    }
}
