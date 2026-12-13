package local.gboardhex

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.patch.bytecodePatch

internal const val HEX_VOICE = "Llocal/gboardhex/HexVoice;"

/** GoogleInputMethodService.onCreate: Gboard's own InputMethodService, which LatinIME extends. */
private object ImeServiceOnCreateFingerprint : Fingerprint(
    name = "onCreate",
    returnType = "V",
    parameters = listOf(),
    custom = { _, classDef -> classDef.superclass == "Landroid/inputmethodservice/InputMethodService;" },
)

/** Hands Gboard's input method service to the extension as it is created, for both Hex patches. */
internal val attachServicePatch = bytecodePatch {
    extendWith("extensions/gboard-hex-voice.dex")

    execute {
        ImeServiceOnCreateFingerprint.method.addInstruction(
            0,
            "invoke-static { p0 }, $HEX_VOICE->attach(Landroid/inputmethodservice/InputMethodService;)V",
        )
    }
}
