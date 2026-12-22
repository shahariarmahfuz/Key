/**
 * PixelBoard - Gboard Enhancement Mod
 *
 * Maintained and customized by Akshay Kadam (@Akshayykadam)
 * Repository: https://github.com/Akshayykadam/PixelBoard
 * Licensed under the GNU General Public License v3.0 (GPLv3)
 */
package com.akshaykadam.pixelboard.patches.gboard.features.rambler

import com.akshaykadam.pixelboard.patches.gboard.shared.GboardMethodTarget
import com.akshaykadam.pixelboard.patches.gboard.shared.findMutableMethodOrNull
import com.akshaykadam.pixelboard.patches.gboard.shared.gboardPatchesExtensionCarrierPatch
import com.akshaykadam.pixelboard.patches.gboard.shared.isMethodReference
import com.akshaykadam.pixelboard.patches.gboard.shared.isOpcode
import com.akshaykadam.pixelboard.patches.gboard.shared.returnInstructionIndices
import com.akshaykadam.pixelboard.patches.gboard.shared.runtimeabi.RuntimeAbiCatalog
import com.akshaykadam.pixelboard.patches.gboard.shared.runtimeabi.RuntimeCallEmitter
import com.akshaykadam.pixelboard.patches.gboard.shared.runtimeabi.RuntimeCallId
import com.akshaykadam.pixelboard.patches.shared.Constants.COMPATIBILITY_GBOARD
import com.akshaykadam.pixelboard.patches.shared.MutableMethod
import com.akshaykadam.pixelboard.patches.shared.addInstruction
import com.akshaykadam.pixelboard.patches.shared.addInstructions
import com.akshaykadam.pixelboard.patches.shared.bytecodePatch
import com.akshaykadam.pixelboard.patches.shared.replaceInstruction
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ThreeRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference

private val ramblerOnVoiceTextTargets = listOf(
    GboardMethodTarget("Lfiu;", "j", listOf("Labhx;", "Lsmg;", "Ljava/lang/String;"), "V"),
    GboardMethodTarget("Lisi;", "j", listOf("Ladxp;", "Lvni;", "Ljava/lang/String;"), "V"),
    GboardMethodTarget(
        classType = "Lfhv;",
        name = "j",
        parameterTypes = listOf(
            "Laaru;",
            "Lsgm;",
            "Ljava/lang/String;",
        ),
        returnType = "V",
    ),
    GboardMethodTarget(
        classType = "Lfde;",
        name = "j",
        parameterTypes = listOf(
            "Laajc;",
            "Lrzc;",
            "Ljava/lang/String;",
        ),
        returnType = "V",
    ),
    GboardMethodTarget(
        classType = "Lffh;",
        name = "j",
        parameterTypes = listOf(
            "Laaks;",
            "Lsao;",
            "Ljava/lang/String;",
        ),
        returnType = "V",
    ),
)

internal val gboardRamblerDictationPromptFixPatch = bytecodePatch(
    description = "Ensure Rambler dictation honors verbatim mode, custom user_preferences, and commits verbatim spoken transcript instead of AI summaries or errant diffs.",
) {
    compatibleWith(COMPATIBILITY_GBOARD)
    dependsOn(gboardPatchesExtensionCarrierPatch)

    execute {
        ramblerOnVoiceTextTargets.firstNotNullOfOrNull { findMutableMethodOrNull(it) }?.let { method ->
            val implementation = method.implementation
            val instructions = implementation?.instructions
            val call = RuntimeCallId.RAMBLER_DICTATION_RUNTIME_FILTER_VOICE_TEXT
            if (instructions != null &&
                instructions.none { it.isMethodReference(RuntimeAbiCatalog.abi(call).reference) }
            ) {
                // p0 is this (AgenticDictationExtension), p1 is the voice text proto parameter.
                // Method j has 30 locals (registers 30-33), so range invocation is required for p0 .. p1.
                method.addInstructions(
                    0,
                    RuntimeCallEmitter.invoke(call, "p0 .. p1"),
                )
            }
        }

        findSessionBundleBuilderMethod()?.applySessionBundlePreferencesHook()
    }
}

private fun com.akshaykadam.pixelboard.patches.shared.BytecodePatchContext.findSessionBundleBuilderMethod(): MutableMethod? {
    val candidates = ramblerOnVoiceTextTargets.map { target -> target.ownerDescriptor }
    for (classType in candidates) {
        val classDef = mutableClassDefByOrNull(classType) ?: continue
        val method = classDef.methods.firstOrNull { method ->
            method.returnType == "Landroid/os/Bundle;" &&
                method.hasStringConstant("user_preferences") &&
                method.hasStringConstant("session_type")
        }
        if (method != null) return method
    }
    val matchedClass = classDefByOrNull { classDef ->
        classDef.methods.any { method ->
            method.returnType == "Landroid/os/Bundle;" &&
                method.implementation?.instructions?.any { inst ->
                    inst.isOpcode("CONST_STRING") &&
                        (inst as? ReferenceInstruction)?.reference?.toString() == "user_preferences"
                } == true &&
                method.implementation?.instructions?.any { inst ->
                    inst.isOpcode("CONST_STRING") &&
                        (inst as? ReferenceInstruction)?.reference?.toString() == "session_type"
                } == true
        }
    } ?: return null
    return mutableClassDefBy(matchedClass).methods.firstOrNull { method ->
        method.returnType == "Landroid/os/Bundle;" &&
            method.hasStringConstant("user_preferences") &&
            method.hasStringConstant("session_type")
    }
}

private fun MutableMethod.hasStringConstant(value: String): Boolean =
    implementation?.instructions?.any { inst ->
        inst.isOpcode("CONST_STRING") &&
            (inst as? ReferenceInstruction)?.reference?.toString() == value
    } == true

private fun MutableMethod.applySessionBundlePreferencesHook() {
    val call = RuntimeCallId.RAMBLER_DICTATION_RUNTIME_APPLY_PREFERENCES
    val callRef = RuntimeAbiCatalog.abi(call).reference
    val impl = implementation ?: return
    val instructions = impl.instructions
    if (instructions.any { it.isMethodReference(callRef) }) return

    val returns = returnInstructionIndices().filter { index ->
        implementation!!.instructions[index].isOpcode("RETURN_OBJECT")
    }
    if (returns.isEmpty()) return

    val isStatic = AccessFlags.STATIC.isSet(accessFlags)
    val paramRegs = parameterTypes.sumOf {
        val type = it.toString()
        if (type == "J" || type == "D") 2 else 1
    } + if (isStatic) 0 else 1
    val p0Reg = impl.registerCount - paramRegs

    // In 18.8.3 fiu.u, v9 (p0 = Lfiu;) is overwritten at `iget-object v9, v9, Lfiu;.b:Context;`
    // (0100) and ends up as "user_preferences" before return. Save p0 into a dead local register
    // right at that convergence point so applyDictationPreferences receives the real Lfiu instance.
    val ctxLoadIndex = if (!isStatic && p0Reg in 0..15) {
        instructions.indexOfLast { inst ->
            if (!inst.isOpcode("IGET_OBJECT")) return@indexOfLast false
            val twoReg = inst as? TwoRegisterInstruction ?: return@indexOfLast false
            val fieldRef = (inst as? ReferenceInstruction)?.reference as? FieldReference
                ?: return@indexOfLast false
            twoReg.registerA == p0Reg &&
                twoReg.registerB == p0Reg &&
                fieldRef.definingClass == definingClass &&
                fieldRef.type == "Landroid/content/Context;"
        }
    } else {
        -1
    }
    val savedReg = if (ctxLoadIndex >= 0) {
        (0 until p0Reg).reversed().firstOrNull { reg ->
            reg <= 15 && instructions.subList(ctxLoadIndex + 1, instructions.size).none { it.usesRegister(reg) }
        }
    } else {
        null
    }
    val useSavedReg = ctxLoadIndex >= 0 && savedReg != null
    val extArg = if (useSavedReg) "v$savedReg" else "p0"

    // Replace return-object in place (instead of inserting before it) so conditional skips like
    // `if-nez v9, 017c` (when v0 is empty) still land on applyDictationPreferences.
    returns.asReversed().forEach { returnIndex ->
        val retReg = (implementation!!.instructions[returnIndex] as? OneRegisterInstruction)?.registerA
            ?: return@forEach
        if (retReg > 15) return@forEach
        replaceInstruction(
            returnIndex,
            RuntimeCallEmitter.invoke(call, "$extArg, v$retReg"),
        )
        addInstructions(
            returnIndex + 1,
            """
                move-result-object v$retReg
                return-object v$retReg
            """.trimIndent(),
        )
    }

    if (useSavedReg) {
        val ctxLoad = implementation!!.instructions[ctxLoadIndex] as TwoRegisterInstruction
        val ctxFieldRef = (ctxLoad as ReferenceInstruction).reference
        replaceInstruction(ctxLoadIndex, "move-object v$savedReg, v$p0Reg")
        addInstruction(
            ctxLoadIndex + 1,
            "iget-object v${ctxLoad.registerA}, v${ctxLoad.registerB}, $ctxFieldRef",
        )
    }
}

private fun Instruction.usesRegister(reg: Int): Boolean = when (this) {
    is RegisterRangeInstruction -> reg in startRegister until (startRegister + registerCount)
    is FiveRegisterInstruction ->
        (registerCount >= 1 && registerC == reg) ||
            (registerCount >= 2 && registerD == reg) ||
            (registerCount >= 3 && registerE == reg) ||
            (registerCount >= 4 && registerF == reg) ||
            (registerCount >= 5 && registerG == reg)
    is ThreeRegisterInstruction -> registerA == reg || registerB == reg || registerC == reg
    is TwoRegisterInstruction -> registerA == reg || registerB == reg
    is OneRegisterInstruction -> registerA == reg
    else -> false
}
