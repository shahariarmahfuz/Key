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
import com.akshaykadam.pixelboard.patches.gboard.shared.indexOfFirstMoveResultAfter
import com.akshaykadam.pixelboard.patches.gboard.shared.invokeRegisters
import com.akshaykadam.pixelboard.patches.gboard.shared.isFieldReference
import com.akshaykadam.pixelboard.patches.gboard.shared.isMethodReference
import com.akshaykadam.pixelboard.patches.gboard.shared.isOpcode
import com.akshaykadam.pixelboard.patches.gboard.shared.runtimeabi.RuntimeAbiCatalog
import com.akshaykadam.pixelboard.patches.gboard.shared.runtimeabi.RuntimeCallEmitter
import com.akshaykadam.pixelboard.patches.gboard.shared.runtimeabi.RuntimeCallId
import com.akshaykadam.pixelboard.patches.shared.BytecodePatchContext
import com.akshaykadam.pixelboard.patches.shared.Constants.COMPATIBILITY_GBOARD
import com.akshaykadam.pixelboard.patches.shared.MutableMethod
import com.akshaykadam.pixelboard.patches.shared.addInstructions
import com.akshaykadam.pixelboard.patches.shared.addInstructionsWithLabels
import com.akshaykadam.pixelboard.patches.shared.bytecodePatch
import com.akshaykadam.pixelboard.patches.shared.replaceInstruction
import com.android.tools.smali.dexlib2.AccessFlags
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.Instruction
import com.android.tools.smali.dexlib2.iface.instruction.OneRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.ReferenceInstruction
import com.android.tools.smali.dexlib2.iface.instruction.TwoRegisterInstruction
import com.android.tools.smali.dexlib2.iface.reference.FieldReference
import com.android.tools.smali.dexlib2.iface.reference.MethodReference

private val s3RequestMutatorTarget = GboardMethodTarget(
    classType = "Lknv;",
    name = "a",
    parameterTypes = listOf("Laaeg;"),
    returnType = "V",
)

private val s3RequestMutatorTarget18610 = GboardMethodTarget("Loaw;", "a", listOf("Ladrd;"), "V")

internal val gboardRamblerLocaleScriptFixPatch = bytecodePatch(
    description = "Ensure Indic transliteration keyboards (e.g. Marathi mr-Latn-IN) output native script instead of Romanized text during Rambler voice dictation.",
) {
    compatibleWith(COMPATIBILITY_GBOARD)
    dependsOn(gboardPatchesExtensionCarrierPatch)

    execute {
        findVoiceImeSessionParamsMethod()?.patchVoiceImeSessionParams(this)
        findJetsonLiteHinglishRuleMethods().forEach { it.patchHinglishOverrideRule() }
        findJetsonLiteCleanupPromptMethods().forEach { it.patchCleanupPromptRule() }
        findS3HeaderProducerMethod()?.patchS3HeaderProducer()
        findMutableMethodOrNull(s3RequestMutatorTarget)?.patchS3PrimaryLanguage(
            "Lkmy;", "Lrzf;", "Lzxh;->h(Lrzf;)Laalx;",
        )
        findMutableMethodOrNull(s3RequestMutatorTarget18610)?.patchS3PrimaryLanguage(
            "Loaa;", "Lvma;", "Ladfo;->h(Lvma;)Ladyu;",
        )
        findMutableMethodOrNull(GboardMethodTarget("Lkup;", "a", listOf("Laaxb;"), "V"))?.patchS3PrimaryLanguage(
            "Lktt;", "Lskw;", "Laakf;->h(Lskw;)Labjc;",
        )
    }
}

private fun MutableMethod.patchS3PrimaryLanguage(
    sessionType: String,
    languageType: String,
    serializeLocale: String,
) {
    val instructions = implementation?.instructions ?: return
    val call = RuntimeCallId.RAMBLER_VOICE_SCRIPT_QUALIFY_S3_PRIMARY
    if (instructions.any { it.isMethodReference(RuntimeAbiCatalog.abi(call).reference) }) return

    val encodeIndex = instructions.indexOfFirst { it.isMethodReference(serializeLocale) }
    val encoder = instructions.getOrNull(encodeIndex) ?: return
    val tagRegister = encoder.invokeRegisters(serializeLocale)?.singleOrNull() ?: return
    val primary = instructions.subList(0, encodeIndex).lastOrNull {
        it.isFieldReference("$sessionType->b:$languageType") &&
            (it as? TwoRegisterInstruction)?.registerA == tagRegister
    } as? TwoRegisterInstruction ?: return
    val result = instructions.getOrNull(encodeIndex + 1) as? OneRegisterInstruction ?: return
    if (!result.isOpcode("MOVE_RESULT_OBJECT") || result.registerA > 15 ||
        primary.registerB > 15 || tagRegister != primary.registerA || result.registerA == tagRegister
    ) return

    // Replace the existing branch target so every primary-locale path reaches the hook.
    val tag = "v$tagRegister"
    val temporary = "v${result.registerA}"
    replaceInstruction(encodeIndex, "iget-boolean $temporary, v${primary.registerB}, $sessionType->n:Z")
    addInstructions(
        encodeIndex + 1,
        """
            ${RuntimeCallEmitter.invoke(call, "$tag, $temporary")}
            move-result-object $tag
            check-cast $tag, $languageType
            invoke-static {$tag}, $serializeLocale
        """.trimIndent(),
    )
}

private fun BytecodePatchContext.findVoiceImeSessionParamsMethod(): MutableMethod? {
    val owner = classDefByOrNull { classDef ->
        classDef.methods.any { method ->
            method.parameterTypes == listOf("Landroid/view/inputmethod/EditorInfo;", "Ljava/lang/Object;") &&
                method.containsString("VoiceImeUtils.java") &&
                method.containsString("getSessionParams") &&
                method.containsString("user_preferences")
        }
    } ?: return null
    return mutableClassDefBy(owner).methods.firstOrNull { method ->
        method.parameterTypes == listOf("Landroid/view/inputmethod/EditorInfo;", "Ljava/lang/Object;") &&
            method.containsString("getSessionParams") &&
            method.containsString("user_preferences")
    }
}

private fun BytecodePatchContext.findJetsonLiteHinglishRuleMethods(): List<MutableMethod> {
    val owner = classDefByOrNull { classDef ->
        classDef.methods.any { method ->
            method.containsString("{HINGLISH_OVERRIDE_RULE}") &&
                method.containsStringContaining("Hinglish Override:")
        }
    } ?: return emptyList()
    return mutableClassDefBy(owner).methods.filter { method ->
        method.containsString("{HINGLISH_OVERRIDE_RULE}") &&
            method.containsStringContaining("Hinglish Override:")
    }
}

private fun BytecodePatchContext.findJetsonLiteCleanupPromptMethods(): List<MutableMethod> {
    val owner = classDefByOrNull { classDef ->
        classDef.methods.any { method ->
            method.containsStringContaining("Mandatory Indic Romanization") &&
                method.containsStringContaining("Anti-Gravity Gate")
        }
    } ?: return emptyList()
    return mutableClassDefBy(owner).methods.filter { method ->
        method.containsStringContaining("Mandatory Indic Romanization") &&
            method.containsStringContaining("Anti-Gravity Gate")
    }
}

private fun BytecodePatchContext.findS3HeaderProducerMethod(): MutableMethod? {
    val owner = classDefByOrNull { classDef ->
        classDef.methods.any { method ->
            method.containsString("S3HeaderProducer.java") &&
                method.containsString("beyond-a2a-recognizer")
        }
    } ?: return null
    return mutableClassDefBy(owner).methods.firstOrNull { method ->
        method.containsString("S3HeaderProducer.java") &&
            method.containsString("beyond-a2a-recognizer")
    }
}

private fun MutableMethod.patchS3HeaderProducer() {
    val allowBiasingCall = RuntimeCallId.RAMBLER_VOICE_SCRIPT_ALLOW_S3_LABJT_BIASING
    val attachPrefsCall = RuntimeCallId.RAMBLER_VOICE_SCRIPT_ATTACH_S3_USER_PREFERENCES
    val allowBiasingRef = RuntimeAbiCatalog.abi(allowBiasingCall).reference
    val attachPrefsRef = RuntimeAbiCatalog.abi(attachPrefsCall).reference
    val instructions = implementation?.instructions ?: return
    if (instructions.any {
            it.isMethodReference(allowBiasingRef) || it.isMethodReference(attachPrefsRef)
        }
    ) {
        return
    }
    val iomType = parameterTypes.getOrNull(1)?.toString() ?: return

    // Locate `Labjt->e:Laaxu;` (field #5 user_preferences, the last Laaxu read in S3HeaderProducer).
    val labjtEGetIndex = instructions.indexOfLast { inst ->
        inst.isOpcode("IGET_OBJECT") &&
            ((inst as? ReferenceInstruction)?.reference as? FieldReference)?.type == "Laaxu;"
    }
    val builderGetIndex = if (labjtEGetIndex > 0) {
        (labjtEGetIndex - 1 downTo 0).firstOrNull { idx ->
            val inst = instructions[idx]
            inst.isOpcode("IGET_OBJECT") &&
                ((inst as? ReferenceInstruction)?.reference as? FieldReference)?.let {
                    it.definingClass == "Laawz;" && it.type == "Laaxe;"
                } == true
        }
    } else {
        null
    }
    val iomGGetIndex = if (builderGetIndex != null) {
        (builderGetIndex - 1 downTo 0).firstOrNull { idx ->
            val inst = instructions[idx]
            inst.isOpcode("IGET_OBJECT") &&
                ((inst as? ReferenceInstruction)?.reference as? FieldReference)?.let {
                    it.definingClass == iomType && it.type == "Lwyx;"
                } == true
        }
    } else {
        null
    }
    val moveHasContentIndex = if (labjtEGetIndex > 0) {
        (labjtEGetIndex + 1 until instructions.size).firstOrNull { idx ->
            instructions[idx].isOpcode("MOVE")
        }
    } else {
        null
    }
    val mergeIndex = moveHasContentIndex?.let { it + 1 }

    // Locate the Linh.c gate right before `iget-object v?, vIom, Liom;->e:Lwyx;` (003d..0041).
    val iomEGetIndex = instructions.indexOfFirst { inst ->
        inst.isOpcode("IGET_OBJECT") &&
            ((inst as? ReferenceInstruction)?.reference as? FieldReference)?.let {
                it.definingClass == iomType && it.type == "Lwyx;"
            } == true
    }
    val gateIndex = if (iomEGetIndex >= 2 && instructions[iomEGetIndex - 2].isOpcode("IF_EQZ")) {
        iomEGetIndex - 2
    } else {
        -1
    }

    // Insert in descending instruction order: merge point (0153) first, then Linh.c gate (003d).
    if (builderGetIndex != null && iomGGetIndex != null && moveHasContentIndex != null &&
        mergeIndex != null && mergeIndex < instructions.size
    ) {
        val builderReg = (instructions[builderGetIndex] as? TwoRegisterInstruction)?.registerB
        val iomReg = (instructions[iomGGetIndex] as? TwoRegisterInstruction)?.registerB
        val hasContentReg = (instructions[moveHasContentIndex] as? TwoRegisterInstruction)?.registerA
        val mergeInst = instructions[mergeIndex] as? TwoRegisterInstruction
        val mergeRef = (mergeInst as? ReferenceInstruction)?.reference
        if (builderReg != null && iomReg != null && hasContentReg != null &&
            mergeInst != null && mergeRef != null &&
            builderReg <= 15 && iomReg <= 15 && hasContentReg <= 15 &&
            mergeInst.isOpcode("IGET_OBJECT") && mergeInst.registerB == iomReg
        ) {
            // Replace merge target in place so `if-nez v4, 0153` (empty Liom.g) also lands on hook.
            replaceInstruction(
                mergeIndex,
                RuntimeCallEmitter.invoke(attachPrefsCall, "v$builderReg, v$iomReg, v$hasContentReg"),
            )
            addInstructions(
                mergeIndex + 1,
                """
                    move-result v$hasContentReg
                    iget-object v${mergeInst.registerA}, v${mergeInst.registerB}, $mergeRef
                """.trimIndent(),
            )
        }
    }

    if (gateIndex >= 0) {
        val flagReg = (implementation!!.instructions[gateIndex] as? OneRegisterInstruction)?.registerA
        val iomReg = (implementation!!.instructions[iomEGetIndex] as? TwoRegisterInstruction)?.registerB
        if (flagReg != null && iomReg != null && flagReg <= 15 && iomReg <= 15) {
            addInstructions(
                gateIndex,
                """
                    ${RuntimeCallEmitter.invoke(allowBiasingCall, "v$flagReg, v$iomReg")}
                    move-result v$flagReg
                """.trimIndent(),
            )
        }
    }
}

private fun MutableMethod.patchVoiceImeSessionParams(patchContext: BytecodePatchContext) {
    val normalizeCall = RuntimeCallId.RAMBLER_VOICE_SCRIPT_NORMALIZE_PRIMARY
    val filterSecondaryCall = RuntimeCallId.RAMBLER_VOICE_SCRIPT_FILTER_SECONDARY
    val buildUserPrefsCall = RuntimeCallId.RAMBLER_VOICE_SCRIPT_BUILD_USER_PREFERENCES
    val normalizeRef = RuntimeAbiCatalog.abi(normalizeCall).reference
    val filterRef = RuntimeAbiCatalog.abi(filterSecondaryCall).reference
    val buildUserPrefsRef = RuntimeAbiCatalog.abi(buildUserPrefsCall).reference

    val instructions = implementation?.instructions ?: return
    if (instructions.any {
            it.isMethodReference(normalizeRef) ||
                it.isMethodReference(filterRef) ||
                it.isMethodReference(buildUserPrefsRef)
        }
    ) {
        return
    }

    // 1. Locate `iput-object vSec, vBuilder, Lkmw;->b:Ljava/util/Collection;`
    val secondaryPutIndex = instructions.indexOfFirst { inst ->
        inst.isOpcode("IPUT_OBJECT") &&
            ((inst as? ReferenceInstruction)?.reference as? FieldReference)?.type == "Ljava/util/Collection;"
    }
    if (secondaryPutIndex <= 0) return
    val secondaryPutField = (instructions[secondaryPutIndex] as? ReferenceInstruction)?.reference as? FieldReference
        ?: return
    val sessionBuilderType = secondaryPutField.definingClass
    val secondaryPut = instructions[secondaryPutIndex] as? TwoRegisterInstruction ?: return
    val secReg = secondaryPut.registerA
    if (secReg > 15) return

    // 2. Locate primary LanguageTag lookup: `invoke-static {vCtx, vFilter}, Luya;->aV(Context, Lszw;)Lrzf;`
    //    which precedes `secondaryPutIndex`, returns a non-List class, and takes (Context, <filter>).
    val primaryPut = instructions.subList(0, secondaryPutIndex).lastOrNull { inst ->
        inst.isOpcode("IPUT_OBJECT") &&
            ((inst as? ReferenceInstruction)?.reference as? FieldReference)?.type?.startsWith("L") == true &&
            ((inst as? ReferenceInstruction)?.reference as? FieldReference)?.type != "Ljava/util/Collection;"
    }
    val primaryTagType = ((primaryPut as? ReferenceInstruction)?.reference as? FieldReference)?.type
        ?: return

    val primaryLookupIndex = (0 until secondaryPutIndex).firstOrNull { idx ->
        val inst = instructions[idx]
        if (!inst.isOpcode("INVOKE_STATIC")) return@firstOrNull false
        val methodRef = (inst as? ReferenceInstruction)?.reference as? MethodReference
            ?: return@firstOrNull false
        methodRef.returnType == primaryTagType &&
            methodRef.parameterTypes.size == 2 &&
            methodRef.parameterTypes[0] == "Landroid/content/Context;"
    } ?: return
    val contextReg = (instructions[primaryLookupIndex] as? FiveRegisterInstruction)?.registerC ?: return
    if (contextReg > 15) return

    val moveResultIndex = indexOfFirstMoveResultAfter(primaryLookupIndex)
    if (moveResultIndex <= primaryLookupIndex || moveResultIndex >= secondaryPutIndex) return
    val primaryReg = (instructions[moveResultIndex] as? OneRegisterInstruction)?.registerA ?: return
    if (primaryReg > 15) return

    // 3. Locate `Lkmw;.j:(Lwhe;)V` after secondaryPutIndex and `Lwhe;.o:(Ljava/util/Collection;)Lwhe;`
    var copyOfMethodRef: MethodReference? = null
    val userPrefsSetterIndex = (secondaryPutIndex + 1 until instructions.size).firstOrNull { idx ->
        val inst = instructions[idx]
        if (!inst.isOpcode("INVOKE_VIRTUAL")) return@firstOrNull false
        val methodRef = (inst as? ReferenceInstruction)?.reference as? MethodReference
            ?: return@firstOrNull false
        if (methodRef.definingClass != sessionBuilderType ||
            methodRef.returnType != "V" ||
            methodRef.parameterTypes.size != 1
        ) {
            return@firstOrNull false
        }
        val paramType = methodRef.parameterTypes[0].toString()
        if (!paramType.startsWith("L")) return@firstOrNull false
        val listClass = patchContext.classDefByOrNull(paramType) ?: return@firstOrNull false
        val copyOf = listClass.methods.firstOrNull { m ->
            AccessFlags.STATIC.isSet(m.accessFlags) &&
                m.parameterTypes == listOf("Ljava/util/Collection;") &&
                m.returnType == paramType
        }
        if (copyOf != null) {
            copyOfMethodRef = copyOf
            true
        } else {
            false
        }
    }
    val userPrefsReg = (userPrefsSetterIndex?.let { instructions[it] } as? FiveRegisterInstruction)?.registerD
    val resolvedCopyOf = copyOfMethodRef

    // Insert in descending instruction order: userPreferences enrichment -> secondary filter -> primary normalize.
    if (userPrefsSetterIndex != null && userPrefsReg != null && userPrefsReg <= 15 && resolvedCopyOf != null) {
        addInstructionsWithLabels(
            userPrefsSetterIndex,
            """
                ${RuntimeCallEmitter.invoke(buildUserPrefsCall, "v$contextReg, v$primaryReg, v$userPrefsReg")}
                move-result-object v$secReg
                if-eqz v$secReg, :skip_indic_user_prefs
                invoke-static {v$secReg}, $resolvedCopyOf
                move-result-object v$userPrefsReg
                :skip_indic_user_prefs
                nop
            """.trimIndent(),
        )
    }

    addInstructions(
        secondaryPutIndex,
        """
            ${RuntimeCallEmitter.invoke(filterSecondaryCall, "v$primaryReg, v$secReg")}
            move-result-object v$secReg
        """.trimIndent(),
    )

    // Normalize primary LanguageTag right after Luya.aV move-result-object.
    addInstructions(
        moveResultIndex + 1,
        """
            ${RuntimeCallEmitter.invoke(normalizeCall, "v$primaryReg")}
            move-result-object v$primaryReg
            check-cast v$primaryReg, $primaryTagType
        """.trimIndent(),
    )
}

private fun MutableMethod.patchHinglishOverrideRule() {
    val resolveCall = RuntimeCallId.RAMBLER_VOICE_SCRIPT_RESOLVE_HINGLISH_RULE
    val resolveRef = RuntimeAbiCatalog.abi(resolveCall).reference
    val instructions = implementation?.instructions ?: return
    if (instructions.any { it.isMethodReference(resolveRef) }) return

    val targetIndex = instructions.indexOfFirst { inst ->
        inst.isOpcode("CONST_STRING") &&
            ((inst as? ReferenceInstruction)?.reference?.toString()?.contains("Hinglish Override:") == true)
    }
    if (targetIndex < 0) return

    val reg = (instructions[targetIndex] as? OneRegisterInstruction)?.registerA ?: return
    if (reg > 15) return

    addInstructions(
        targetIndex + 1,
        """
            ${RuntimeCallEmitter.invoke(resolveCall, "v$reg")}
            move-result-object v$reg
        """.trimIndent(),
    )
}

private fun MutableMethod.patchCleanupPromptRule() {
    val resolveCall = RuntimeCallId.RAMBLER_VOICE_SCRIPT_RESOLVE_HINGLISH_RULE
    val resolveRef = RuntimeAbiCatalog.abi(resolveCall).reference
    val instructions = implementation?.instructions ?: return
    if (instructions.any { it.isMethodReference(resolveRef) }) return

    val targetIndex = instructions.indexOfFirst { inst ->
        inst.isOpcode("CONST_STRING") &&
            ((inst as? ReferenceInstruction)?.reference?.toString()
                ?.contains("Mandatory Indic Romanization") == true)
    }
    if (targetIndex < 0) return

    val reg = (instructions[targetIndex] as? OneRegisterInstruction)?.registerA ?: return
    if (reg > 15) return

    addInstructions(
        targetIndex + 1,
        """
            ${RuntimeCallEmitter.invoke(resolveCall, "v$reg")}
            move-result-object v$reg
        """.trimIndent(),
    )
}

private fun com.android.tools.smali.dexlib2.iface.Method.containsString(value: String): Boolean =
    implementation?.instructions?.any { inst ->
        inst.isOpcode("CONST_STRING") &&
            (inst as? ReferenceInstruction)?.reference?.toString() == value
    } == true

private fun com.android.tools.smali.dexlib2.iface.Method.containsStringContaining(substring: String): Boolean =
    implementation?.instructions?.any { inst ->
        inst.isOpcode("CONST_STRING") &&
            ((inst as? ReferenceInstruction)?.reference?.toString()?.contains(substring) == true)
    } == true
