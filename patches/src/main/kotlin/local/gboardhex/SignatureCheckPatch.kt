package local.gboardhex

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference

private const val MESSAGE = "APK is signed by unrecognized certificates: "

/** The startup task that throws when Gboard isn't signed by Google. */
private object SelfCheckFingerprint : Fingerprint(strings = listOf(MESSAGE))

/**
 * At every start Gboard checks its own signature against Google's certificates and throws from a background task
 * when it doesn't match, which a re-signed Gboard never does. Only this call's result is forced to "signed by
 * Google"; the same helper also guards Gboard's web debug bridge, and that check stays.
 */
@Suppress("unused")
val signatureCheckPatch = bytecodePatch(
    name = "Skip signature self-check",
    description = "Stops the background crash a re-signed Gboard logs at every start (\"APK is signed by " +
        "unrecognized certificates\"). Other signature checks are unchanged.",
) {
    compatibleWith(Compatibility(name = "Gboard", packageName = "com.google.android.inputmethod.latin"))

    execute {
        val method = SelfCheckFingerprint.method
        val instructions = method.implementation?.instructions?.toList()
            ?: throw PatchException("Signature self-check: $method has no code")
        val message = instructions.indexOfFirst {
            ((it as? ReferenceInstruction)?.reference as? StringReference)?.string == MESSAGE
        }
        // The check is the nearest earlier static call (Context, package name) -> boolean.
        val check = (message - 1 downTo 0).firstOrNull { index ->
            val instruction = instructions[index]
            val reference = (instruction as? ReferenceInstruction)?.reference as? MethodReference
            instruction.opcode == Opcode.INVOKE_STATIC && reference != null && reference.returnType == "Z" &&
                reference.parameterTypes.map { it.toString() } == listOf("Landroid/content/Context;", "Ljava/lang/String;")
        } ?: throw PatchException("Signature self-check: no (Context, String) boolean check before the error in $method")
        val result = instructions.getOrNull(check + 1)
        if (result?.opcode != Opcode.MOVE_RESULT) {
            throw PatchException("Signature self-check: expected move-result after the check in $method")
        }
        val register = (result as OneRegisterInstruction).registerA
        method.addInstruction(check + 2, "const/16 v$register, 0x1")
    }
}
