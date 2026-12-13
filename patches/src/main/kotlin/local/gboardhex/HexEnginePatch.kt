package local.gboardhex

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstructionsWithLabels
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch
import app.morphe.patcher.patch.resourceXml
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.ClassDef
import com.android.tools.smali.dexlib2.iface.Method
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference
import com.android.tools.smali.dexlib2.iface.reference.TypeReference

private const val ENGINE = "LHexEngine;"
private val CONTEXT = "Landroid/content/Context;"

/** SpeechRecognitionFacilitator.getSpeechRecognizer: picks the engine for a voice session. */
private object GetSpeechRecognizerFingerprint : Fingerprint(
    strings = listOf("[RD] Prioritizing the new S3 recognizer over the on-device recognizer. [news3]"),
)

/** DictationHeader.x: stock Gboard shows the Assistant ring here, including both resource IDs we reuse. */
private object RingShowFingerprint : Fingerprint(
    returnType = "V",
    parameters = listOf(CONTEXT, "I", "Z"),
    strings = listOf("exit_dictation_mode"),
)

/** SodaRecognizerCallback.handleSodaEvent: stock Gboard builds the same final update we need. */
private object SodaResultFingerprint : Fingerprint(
    returnType = "V",
    strings = listOf("Ignored a recognition event with no results."),
)

/** Since Android 11 an app sees only the services it declares: Gboard must declare Hex's speech recognizer. */
private val queriesPatch = resourcePatch {
    execute {
        resourceXml("AndroidManifest.xml").use { manifest ->
            val queries = manifest.elements("queries").firstOrNull()
                ?: manifest.root.appendChild("queries") {}
            queries.appendChild("intent") {
                appendChild("action") { setAttribute("android:name", "android.speech.RecognitionService") }
            }
        }
    }
}

private fun Method.instructions(): List<Instruction> = implementation?.instructions?.toList() ?: emptyList()

private fun Method.references() = instructions().mapNotNull { (it as? ReferenceInstruction)?.reference }

private fun Method.hasString(event: String) = instructions().any {
    val string = (it as? ReferenceInstruction)?.reference as? StringReference
    string != null && (string.string == event || string.string.startsWith("$event("))
}

private fun <T> one(values: List<T>, description: String): T {
    if (values.size != 1) throw PatchException("Hex engine: expected one $description, found ${values.size}")
    return values.single()
}

private fun callbackMethod(callback: ClassDef, event: String, parameters: Int) = one(
    callback.methods.filter { it.parameterTypes.size == parameters && it.hasString(event) },
    "$event callback",
)

/**
 * Gboard's voice typing runs on Hex. All obfuscated types, callbacks and resources are discovered from stable method
 * shapes and log strings in the APK, then passed to the extension at runtime; no 18.6.3 stub names are merged.
 */
@Suppress("unused")
val hexEnginePatch = bytecodePatch(
    name = "Hex engine",
    description = "Gboard's voice typing runs on Hex, with Gboard's own mic and voice bar. Needs Hex › Labs › " +
        "Speech recognizer for apps; without it, Gboard's own engine runs. Don't combine with Hex voice typing.",
    default = false,
) {
    compatibleWith(Compatibility(name = "Gboard", packageName = "com.google.android.inputmethod.latin"))

    dependsOn(attachServicePatch, queriesPatch)

    execute {
        val method = GetSpeechRecognizerFingerprint.method
        val implementation = method.implementation ?: throw PatchException("Hex engine: $method has no code")
        val engineType = method.returnType
        val engineClass = classDefBy(engineType)
        val start = one(
            engineClass.methods.filter { it.parameterTypes.size == 3 && it.returnType == "V" },
            "three-argument engine start method",
        )
        val listenerType = start.parameterTypes[2].toString()
        classDefByOrNull(listenerType) ?: throw PatchException("Hex engine: $listenerType is not a listener interface")
        val engineKind = one(
            engineClass.methods.filter {
                it.parameterTypes.isEmpty() && it.returnType != "V" && it.returnType != "[B"
            },
            "engine-kind method",
        ).returnType

        val stopRecognition = one(
            GetSpeechRecognizerFingerprint.classDef.methods.flatMap { owner ->
                owner.references().mapNotNull { it as? MethodReference }.filter {
                    it.definingClass == engineType && it.parameterTypes.isEmpty() && it.returnType == "V" &&
                        owner.hasString("Stopping the replaced NEW_S3 recognizer.")
                }
            },
            "stopRecognition call",
        ).name
        val release = one(
            engineClass.methods.filter {
                it.parameterTypes.isEmpty() && it.returnType == "V" && it.name != stopRecognition
            },
            "audio-focus release method",
        ).name
        val stopListening = one(
            engineClass.methods.filter { it.parameterTypes.size == 1 && it.returnType == "V" },
            "stopListening method",
        ).name

        val callback = one(
            classDefByStrings("onListening").filter { listenerType in it.interfaces },
            "VoiceInputManager callback class",
        )
        val onListening = callbackMethod(callback, "onListening", 0).name
        val onErrorMethod = callbackMethod(callback, "onRecognitionError", 1)
        val onRecognizing = callbackMethod(callback, "onRecognizing", 0).name
        val onLevel = callbackMethod(callback, "onSpeechLevelUpdate", 1).name
        val onStartFailure = callbackMethod(callback, "onStartFailure", 0).name
        val onStartSuccess = callbackMethod(callback, "onStartSuccess", 0).name
        val onStopRecognition = callbackMethod(callback, "onStopRecognition", 0).name
        val onUpdateMethod = callbackMethod(callback, "onTranscriptionUpdate", 1)
        val updateType = onUpdateMethod.parameterTypes.single().toString()
        val updateClass = classDefBy(updateType)
        val segmentType = one(
            updateClass.methods.flatMap { it.references() }.mapNotNull { (it as? TypeReference)?.type }
                .distinct().filter { candidate ->
                    if (candidate == updateType) return@filter false
                    val fields = classDefByOrNull(candidate)?.takeIf { it.superclass == updateClass.superclass }?.fields
                    fields != null && fields.count { it.type == "I" } == 1 &&
                        fields.count { it.type == "Ljava/lang/String;" } >= 2 && fields.count { it.type == "Z" } >= 3
                },
            "transcription segment protobuf",
        )
        classDefBy(segmentType).fields.let { fields ->
            if (fields.count { it.type == "I" } != 1 || fields.count { it.type == "Ljava/lang/String;" } < 2 ||
                fields.count { it.type == "Z" } < 3) {
                throw PatchException("Hex engine: transcription segment fields changed shape")
            }
        }
        val sodaReferences = SodaResultFingerprint.method.references()
        val segmentWrites = sodaReferences.mapNotNull { it as? FieldReference }
            .filter { it.definingClass == segmentType }.distinct()

        // Gboard's protobuf builder is one class merged for every message, with dozens of look-alike methods, so the
        // builder calls are read from Gboard's own result code (default.n(), t(), .b, cf(list), o()), never guessed.
        val messageBase = updateClass.superclass ?: throw PatchException("Hex engine: $updateType has no superclass")
        val sodaMethods = sodaReferences.mapNotNull { it as? MethodReference }
        val sodaFields = sodaReferences.mapNotNull { it as? FieldReference }
        fun defaultInstance(type: String) = one(
            sodaFields.filter { it.definingClass == type && it.type == type }.map { it.name }.distinct(),
            "$type default instance",
        )
        val updateDefault = defaultInstance(updateType)
        val segmentDefault = defaultInstance(segmentType)
        val (newBuilder, builderType) = one(
            sodaMethods.filter {
                it.parameterTypes.isEmpty() && it.definingClass in setOf(updateType, segmentType, messageBase) &&
                    classDefByOrNull(it.returnType)?.fields?.any { field -> field.type == messageBase } == true
            }.map { it.name to it.returnType }.distinct(),
            "protobuf newBuilder call",
        )
        fun builderCall(description: String, test: (MethodReference) -> Boolean) = one(
            sodaMethods.filter { it.definingClass == builderType && test(it) }.map { it.name }.distinct(), description,
        )
        val ensureMutable = builderCall("protobuf copy-on-write call") { it.parameterTypes.isEmpty() && it.returnType == "V" }
        val build = builderCall("protobuf build call") { it.parameterTypes.isEmpty() && it.returnType == messageBase }
        val addAll = builderCall("transcription update add-all call") {
            it.parameterTypes.map(CharSequence::toString) == listOf("Ljava/lang/Iterable;") && it.returnType == "V"
        }
        val messageField = one(
            sodaFields.filter { it.definingClass == builderType && it.type == messageBase }.map { it.name }.distinct(),
            "protobuf builder message field",
        )
        val segmentBitField = one(segmentWrites.filter { it.type == "I" }, "segment presence write").name
        val segmentTextField = one(segmentWrites.filter { it.type == "Ljava/lang/String;" }, "segment text write").name
        val segmentFinalField = one(segmentWrites.filter { it.type == "Z" }, "segment final-flag write").name

        val ringOwner = RingShowFingerprint.classDef
        val ringMethod = RingShowFingerprint.method
        val ringInstructions = ringMethod.instructions()
        val show = one(
            ringMethod.references().mapNotNull { it as? MethodReference }.filter {
                it.parameterTypes.map(CharSequence::toString) == listOf(CONTEXT, "I", "I", "I") && it.returnType == "V"
            },
            "Assistant ring show call",
        )
        val ringType = show.definingClass
        val ringClass = classDefBy(ringType)
        val ringAnimateField = one(
            ringInstructions.filter { it is ReferenceInstruction && it.opcode == Opcode.IPUT_BOOLEAN }
                .mapNotNull { (it as ReferenceInstruction).reference as? FieldReference }
                .filter { it.definingClass == ringType && it.type == "Z" },
            "ring animation field",
        ).name
        val showIndex = ringInstructions.indexOfFirst {
            it is ReferenceInstruction && it.reference == show
        }
        val resources = ringInstructions.take(showIndex).filterIsInstance<NarrowLiteralInstruction>()
            .map { it.narrowLiteral }.filter { it >= 0x7f000000 }
        if (resources.size < 2) throw PatchException("Hex engine: ring anchor and label IDs were not found")
        val headerMic = resources[resources.size - 2]
        val stopVoiceTyping = resources.last()
        val ringHide = one(
            ringClass.methods.filter {
                it.parameterTypes.map(CharSequence::toString) == listOf("I", "Z") && it.returnType == "V"
            },
            "ring hide method",
        ).name
        val ringLevel = one(
            ringOwner.methods.flatMap { owner ->
                owner.references().mapNotNull { it as? MethodReference }.filter {
                    it.definingClass == ringType && it.parameterTypes.map(CharSequence::toString) == listOf("I") &&
                        it.returnType == "V" && owner.parameterTypes.map(CharSequence::toString) == listOf("I")
                }
            },
            "ring audio-level call",
        ).name

        val spec = listOf(
            engineType,
            listenerType,
            updateType,
            segmentType,
            engineKind,
            onErrorMethod.parameterTypes.single().toString(),
            ringType,
            release,
            stopRecognition,
            stopListening,
            ringAnimateField,
            show.name,
            ringHide,
            ringLevel,
            onListening,
            onErrorMethod.name,
            onRecognizing,
            onLevel,
            onStartFailure,
            onStartSuccess,
            onStopRecognition,
            onUpdateMethod.name,
            segmentBitField,
            segmentTextField,
            segmentFinalField,
            updateDefault,
            segmentDefault,
            newBuilder,
            ensureMutable,
            messageField,
            build,
            addAll,
        ).joinToString("|")
        if (implementation.registerCount - (method.parameterTypes.size + 1) < 3) {
            throw PatchException("Hex engine: $method needs three free registers at its start")
        }
        method.addInstructionsWithLabels(
            0,
            """
                const-string v0, "$spec"
                const v1, $headerMic
                const v2, $stopVoiceTyping
                invoke-static { v0, v1, v2 }, $ENGINE->configure(Ljava/lang/String;II)V
                invoke-static { }, $ENGINE->create()Ljava/lang/Object;
                move-result-object v0
                if-eqz v0, :gboard
                check-cast v0, $engineType
                return-object v0
                :gboard
                nop
            """,
        )
    }
}
