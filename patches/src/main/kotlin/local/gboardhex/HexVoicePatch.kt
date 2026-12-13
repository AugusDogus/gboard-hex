package local.gboardhex

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.extensions.InstructionExtensions.getInstruction
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.booleanOption
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourceXml
import com.android.tools.smali.dexlib2.Opcode
import app.morphe.patcher.util.proxy.mutableTypes.MutableMethod
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction

private const val EXTENSION = HEX_VOICE
private const val PROXY = "local.gboardhex.HexVoice\$HexSpeechProxy"

/** Gboard's mic key and other voice triggers send this event code (LAUNCH_VOICE_IME). */
private const val LAUNCH_VOICE_IME = -10042

/** GoogleInputMethodService.onStartInputView: Gboard's view starting (it may be coming back from Hex's sheet). */
private object ImeServiceOnStartInputViewFingerprint : Fingerprint(
    returnType = "V",
    strings = listOf("onStartInputView(EditorInfo{%s}, %b)"),
)

/** VoiceImeExtension's consumer of LAUNCH_VOICE_IME. Its first call reads the event's code, which the hooks reuse. */
private object VoiceImeExtensionConsumeFingerprint : Fingerprint(
    returnType = "Z",
    strings = listOf("consuming LAUNCH_VOICE_IME [RD]"),
)

/** VoiceInputHandler.handle: starts Gboard's own voice typing. */
private object VoiceInputHandlerFingerprint : Fingerprint(
    returnType = "Z",
    strings = listOf("handling LAUNCH_VOICE_IME, data=%s [RD]"),
)

/** NgaVoiceInputHandler.handle: Assistant voice typing on Pixels, which runs before VoiceInputHandler. */
private object NgaVoiceInputHandlerFingerprint : Fingerprint(
    returnType = "Z",
    strings = listOf("Handling LAUNCH_VOICE_IME [SDG]"),
)

/** At the start of a voice handler: a LAUNCH_VOICE_IME event goes to Hex through [hexMethod] when Hex takes it, else
 * on to Gboard. */
private fun MutableMethod.handOffToHex(eventCode: String, hexMethod: String) {
    val implementation = implementation ?: throw PatchException("Gboard Hex voice: $this has no code")
    val parameters = parameterTypes.size + 1
    if (parameterTypes.size != 1) throw PatchException("Gboard Hex voice: expected one event parameter in $this")
    if (implementation.registerCount - parameters < 2) {
        throw PatchException("Gboard Hex voice: $this has fewer than two free registers at its start")
    }
    addInstructionsWithLabels(
        0,
        """
            invoke-virtual/range { p1 .. p1 }, $eventCode
            move-result v0
            const/16 v1, $LAUNCH_VOICE_IME
            if-ne v0, v1, :gboard
            invoke-static { }, $EXTENSION->$hexMethod()Z
            move-result v0
            if-eqz v0, :gboard
            const/4 v0, 0x1
            return v0
            :gboard
            nop
        """,
    )
}

@Suppress("unused")
val hexVoicePatch = bytecodePatch(
    name = "Hex voice typing",
    description = "Gboard's mic hands dictation to Hex. Two routes, chosen by the In-place option.",
) {
    compatibleWith(Compatibility(name = "Gboard", packageName = "com.google.android.inputmethod.latin"))

    val inPlaceOption = booleanOption(
        key = "inPlace",
        default = false,
        title = "In-place (keep Gboard)",
        description = "On: Gboard's mic opens Hex's dictation sheet over the app and types the text into Gboard's own " +
            "field, so Gboard stays the keyboard. Needs Hex › Labs › Answer apps' speech requests. " +
            "Off: Gboard's mic switches to Hex's keyboard and back. Needs Hex › Labs › Voice-only mode. " +
            "Either way, without the matching Hex lab, Gboard's own voice typing runs.",
    )

    dependsOn(attachServicePatch)

    execute {
        val inPlace = inPlaceOption.value == true
        val hexMethod = if (inPlace) "launchSpeechRequest" else "launchSwitch"

        val consume = VoiceImeExtensionConsumeFingerprint.method
        val first = consume.getInstruction(0)
        if (first.opcode != Opcode.INVOKE_VIRTUAL) {
            throw PatchException("Gboard Hex voice: expected the event code read first in $consume, found ${first.opcode}")
        }
        val eventCode = (first as ReferenceInstruction).reference.toString()
        if (!eventCode.endsWith("()I")) throw PatchException("Gboard Hex voice: $eventCode doesn't read an int code")

        VoiceInputHandlerFingerprint.method.handOffToHex(eventCode, hexMethod)
        NgaVoiceInputHandlerFingerprint.methodOrNull?.handOffToHex(eventCode, hexMethod)

        if (inPlace) {
            // The in-place route commits Hex's text once Gboard's view comes back from the sheet.
            ImeServiceOnStartInputViewFingerprint.method.addInstruction(
                0,
                "invoke-static { }, $EXTENSION->onStartInputView()V",
            )
            // The proxy that fires the speech request and hands the text back must be declared to be launchable.
            resourceXml("AndroidManifest.xml").use { manifest ->
                manifest.elements("application").first().appendChild("activity") {
                    setAttribute("android:name", PROXY)
                    setAttribute("android:exported", "false")
                    setAttribute("android:excludeFromRecents", "true")
                    // No android:noHistory: it would suppress the speech request's onActivityResult.
                    setAttribute("android:theme", "@android:style/Theme.Translucent.NoTitleBar")
                }
            }
        }
    }
}
