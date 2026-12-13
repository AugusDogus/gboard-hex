package local.gboardhex

import app.morphe.patcher.Fingerprint
import app.morphe.patcher.extensions.InstructionExtensions.addInstruction
import app.morphe.patcher.patch.Compatibility
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch
import app.morphe.patcher.patch.resourceXml
import com.android.tools.smali.dexlib2.Opcode
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.NarrowLiteralInstruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.reference.MethodReference
import com.android.tools.smali.dexlib2.iface.reference.StringReference

private const val FLAG = "enable_spellchecker_chips_ui"
private const val RELAY_PERMISSION = "local.gboardhex.permission.SPELL_RELAY"

private const val SPELL_SERVICE = "com.android.inputmethod.latin.spellcheck.AndroidSpellCheckerService"
private const val SPELL_LABEL = "@string/gboard_hex_spell_checker"

private val spellCheckerPatch = resourcePatch {
    // Morphe finalizes in reverse patch name order. Keep "Android spell checking" before
    // "Clone app" so cloning finishes before we declare the fixed legacy permission name.
    finalize {
        // Android's picker reads the label from the spell-checker metadata. Keep Gboard's
        // original service, settings activity and language list, including new Play subtypes.
        resourceXml("res/values/strings.xml").use { xml ->
            xml.root.appendChild("string") {
                setAttribute("name", "gboard_hex_spell_checker")
                text = "Gboard Hex"
            }
        }
        resourceXml("res/xml/spell_checker.xml").use { xml ->
            require(xml.root.tag == "spell-checker" && xml.root.children("subtype").isNotEmpty())
            xml.root.setAttribute("android:label", SPELL_LABEL)
        }
        resourceXml("AndroidManifest.xml").use { manifest ->
            val service = manifest.elementByAttribute("android:name", SPELL_SERVICE)
            require(service.attribute("android:permission") == "android.permission.BIND_TEXT_SERVICE")
            service.setAttribute("android:label", SPELL_LABEL)

            // Keep existing relay users working until they select the built-in service.
            // The old app also declares this permission, but may never have been installed.
            manifest.root.appendChild("permission") {
                setAttribute("android:name", RELAY_PERMISSION)
                setAttribute("android:protectionLevel", "signature")
            }
            manifest.elements("application").first().appendChild("service") {
                setAttribute("android:name", "local.gboardhex.RelaySpellCheckerService")
                setAttribute("android:exported", "true")
                setAttribute("android:permission", RELAY_PERMISSION)
            }
        }
    }
}

/** The static initializer that declares Gboard's spell-checker server flags with their built-in defaults. */
private object SpellcheckerFlagsFingerprint : Fingerprint(
    strings = listOf(FLAG),
    // Not StockFlags, which lists the same flag name with stock's value.
    custom = { method, _ -> method.name == "<clinit>" },
)

/**
 * Google's flag server never answers a renamed Gboard, so every server flag keeps its built-in default. With
 * enable_spellchecker_chips_ui off, Gboard's spell checker lets apps show Android's old suggestion popup (unreadable in
 * dark apps on light themes, such as Discord) instead of showing corrections in Gboard's suggestion strip.
 */
@Suppress("unused")
val spellcheckChipsPatch = bytecodePatch(
    name = "Android spell checking",
    description = "Tapping a misspelled word shows corrections in Gboard's suggestion strip, as in stock Gboard, " +
        "instead of the app's popup. Select Gboard Hex as the system spell checker.",
) {
    compatibleWith(Compatibility(name = "Gboard", packageName = "com.google.android.inputmethod.latin"))

    dependsOn(attachServicePatch, spellCheckerPatch)

    execute {
        val method = SpellcheckerFlagsFingerprint.method
        val instructions = method.implementation?.instructions?.toList()
            ?: throw PatchException("Spell-check chips: $method has no code")
        val name = instructions.indexOfFirst {
            ((it as? ReferenceInstruction)?.reference as? StringReference)?.string == FLAG
        }
        // The flag factory takes (name, default). Gboard loads false into one register and reuses it for many flags,
        // so set it to true only around this call, then restore false for the flags after it.
        val call = (name + 1 until instructions.size).firstOrNull {
            instructions[it].opcode == Opcode.INVOKE_STATIC
        } ?: throw PatchException("Spell-check chips: no flag factory call after \"$FLAG\" in $method")
        val factory = instructions[call] as FiveRegisterInstruction
        val reference = (factory as ReferenceInstruction).reference as MethodReference
        if (factory.registerCount != 2 || reference.parameterTypes.map { it.toString() } != listOf("Ljava/lang/String;", "Z")) {
            throw PatchException("Spell-check chips: expected a (String, boolean) flag factory for \"$FLAG\", found $reference")
        }
        val register = factory.registerD
        val loadsFalse = (call - 1 downTo 0).firstNotNullOfOrNull { index ->
            val instruction = instructions[index]
            if (instruction is OneRegisterInstruction && instruction.registerA == register) instruction else null
        }.let { it?.opcode == Opcode.CONST_4 && (it as NarrowLiteralInstruction).narrowLiteral == 0 }
        if (!loadsFalse) throw PatchException("Spell-check chips: \"$FLAG\" default is not a plain false in $method")
        val moveResult = call + 1
        if (instructions[moveResult].opcode != Opcode.MOVE_RESULT_OBJECT) {
            throw PatchException("Spell-check chips: expected move-result-object after the \"$FLAG\" factory call")
        }
        method.addInstruction(moveResult + 1, "const/16 v$register, 0x0")
        method.addInstruction(call, "const/16 v$register, 0x1")
    }
}
