/**
 * PixelBoard - Gboard Enhancement Mod
 *
 * Maintained and customized by Akshay Kadam (@Akshayykadam)
 * Repository: https://github.com/Akshayykadam/PixelBoard
 * Licensed under the GNU General Public License v3.0 (GPLv3)
 */
package com.akshaykadam.pixelboard.extension.rambler;

import android.content.Context;
import android.util.Log;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Ensures Indic transliteration keyboard layouts (e.g. Marathi Transliteration mr-Latn-IN)
 * produce native script (Devanagari, etc.) during voice dictation instead of Romanized text
 * (Issue #192).
 */
public final class GboardRamblerVoiceScriptRuntime {

    private static final String TAG = "PixelBoardVoiceScript";
    private static final String BN_DIAG_TAG = "PixelBoardBnScript";

    private static final Map<String, String> TRANSLITERATION_TO_NATIVE = createTransliterationMap();
    private static final Set<String> INDIC_LANG_CODES = new HashSet<String>(Arrays.asList(
            "bn", "gu", "hi", "kn", "kok", "ks", "mai", "ml", "mni", "mr",
            "ne", "or", "pa", "sa", "sat", "sd", "si", "ta", "te", "ur"));
    private static final Map<String, String> INDIC_SCRIPT_DESCRIPTIONS = createScriptDescriptionMap();
    private static final String STRICT_BENGALI_NATIVE_INSTRUCTION =
            "Write strictly in Bengali script (বাংলা). "
                    + "Never use English/Latin letters or Banglish. "
                    + "Example: আসসালামু আলাইকুম, গতকাল কেমন গেল?";
    private static final String BANGLISH_ROMANIZATION_INSTRUCTION =
            "Write Bengali speech in Romanized Banglish using English letters (Avro style). "
                    + "Example: Assalamu alaikum, gotkal kemon gelo?";

    private static final String CLEANUP_ROLE_ROMANIZE_CLAUSE =
            "(transliterate Indic scripts to ASCII Latin; preserve valid foreign scripts without translation; recover/delete hallucinations)";
    private static final String CLEANUP_ROLE_NATIVE_CLAUSE =
            "(preserve native Indic Unicode scripts such as Bengali বাংলা অক্ষরে and NEVER romanize them into ASCII Latin/Banglish; preserve valid foreign scripts without translation; recover/delete hallucinations)";
    private static final String CLEANUP_ANTIGRAVITY_BULLET =
            "* Mandatory Indic Romanization (Anti-Gravity Gate): If ASR outputs ANY Indian/Indic script—specifically Devanagari, Bengali, Gujarati, Gurmukhi, Tamil, Telugu, Kannada, Malayalam, or Odia—while on a Latin keyboard, you MUST phonetically transliterate (Romanize) ENTIRE text into ASCII Latin characters (e.g., convert to Hinglish, Banglish, Tanglish). Do this even if 100% of input is physically written in native Indic script!\n"
                    + "     - If input text already contains all latin characters, then NEVER revert Romanized Indic words back into native scripts!";
    private static final String CLEANUP_NATIVE_INDIC_BULLET =
            "* Native Indic Script Mandate (overrides Latin keyboard defaults): Write strictly in Bengali script (বাংলা) and other native Indic Unicode scripts. Never use English/Latin letters, Banglish, or Hinglish! If ASR mistakenly outputs Romanized Bengali words, convert them back into native Bengali script (e.g., \"Assalamu alaikum, gotkal kemon gelo?\" -> \"আসসালামু আলাইকুম, গতকাল কেমন গেল?\").";
    private static final String CLEANUP_CASE1_ROMANIZE =
            "* Case 1 (Indic to ASCII): \"आज आपण marketmadhye gelato hoto, malaach milind bhetalaa\" -> \"aaj aapan marketmadhye gelato hoto, malaach milind bhetalaa\" (Transliterated Indic to 100% ASCII Latin; zero relapse!).";
    private static final String CLEANUP_CASE1_NATIVE =
            "* Case 1 (Native Bengali Script): \"Assalamu alaikum, gotkal kemon gelo?\" -> \"আসসালামু আলাইকুম, গতকাল কেমন গেল?\" (Kept strictly in native Bengali Unicode script বাংলা অক্ষরে; zero Banglish/Latin romanization!).";

    private GboardRamblerVoiceScriptRuntime() {
    }

    private static Map<String, String> createTransliterationMap() {
        Map<String, String> map = new HashMap<String, String>();
        map.put("bn-latn", "bn-IN");
        map.put("bn-latn-in", "bn-IN");
        map.put("bn-latn-bd", "bn-BD");
        map.put("bn-xa", "bn-BD");
        map.put("bn-xa-bd", "bn-BD");
        map.put("bn-xa-in", "bn-IN");
        map.put("bn-xt", "bn-BD");
        map.put("bn-xt-bd", "bn-BD");
        map.put("bn-xt-in", "bn-IN");
        map.put("gu-latn", "gu-IN");
        map.put("gu-latn-in", "gu-IN");
        map.put("hi-latn", "hi-IN");
        map.put("hi-latn-in", "hi-IN");
        map.put("hi-xt", "hi-IN");
        map.put("kn-latn", "kn-IN");
        map.put("kn-latn-in", "kn-IN");
        map.put("ml-latn", "ml-IN");
        map.put("ml-latn-in", "ml-IN");
        map.put("mr-latn", "mr-IN");
        map.put("mr-latn-in", "mr-IN");
        map.put("mr-xa", "mr-IN");
        map.put("mr-xt", "mr-IN");
        map.put("ne-latn", "ne-IN");
        map.put("ne-latn-in", "ne-IN");
        map.put("ne-latn-np", "ne-NP");
        map.put("or-latn", "or-IN");
        map.put("or-latn-in", "or-IN");
        map.put("pa-latn", "pa-Guru");
        map.put("pa-latn-in", "pa-Guru");
        map.put("sa-latn", "sa-IN");
        map.put("sa-latn-in", "sa-IN");
        map.put("ta-latn", "ta-IN");
        map.put("ta-latn-in", "ta-IN");
        map.put("te-latn", "te-IN");
        map.put("te-latn-in", "te-IN");
        map.put("ur-latn", "ur-IN");
        map.put("ur-latn-in", "ur-IN");
        map.put("ur-latn-pk", "ur-PK");
        return Collections.unmodifiableMap(map);
    }

    private static Map<String, String> createScriptDescriptionMap() {
        Map<String, String> map = new HashMap<String, String>();
        map.put("mr", "Marathi in native Devanagari script (मराठी)");
        map.put("hi", "Hindi in native Devanagari script (हिन्दी)");
        map.put("ne", "Nepali in native Devanagari script (नेपाली)");
        map.put("sa", "Sanskrit in native Devanagari script");
        map.put("bn", "Bengali in native Bengali script (বাংলা)");
        map.put("gu", "Gujarati in native Gujarati script");
        map.put("kn", "Kannada in native Kannada script");
        map.put("ml", "Malayalam in native Malayalam script");
        map.put("or", "Odia in native Odia script");
        map.put("pa", "Punjabi in native Gurmukhi script");
        map.put("ta", "Tamil in native Tamil script");
        map.put("te", "Telugu in native Telugu script");
        map.put("ur", "Urdu in native Perso-Arabic script");
        return Collections.unmodifiableMap(map);
    }

    /**
     * Hook called on primary Lrzf returned from VoiceImeUtils (e.g. Luya.aV).
     * Maps Indic -Latn transliteration tags such as mr-Latn-IN -> mr-IN so S3/Gemini
     * transcribes in the native script instead of triggering Romanization.
     */
    public static Object normalizePrimaryLanguageTag(Object languageTag) {
        if (languageTag == null) {
            return null;
        }
        Context context = GboardRambler1803OfficialSelectionRuntime.applicationContext();
        boolean nativeScript = GboardRamblerSettings.isIndicNativeScriptEnabled(context);
        String rawTag = readTagString(languageTag);
        boolean isBn = "bn".equals(baseLanguageCode(rawTag));
        if (!nativeScript) {
            if (isBn) {
                logBn("normalizePrimaryLanguageTag nativeScript=false inTag=" + rawTag
                        + " outTag=" + rawTag + " changed=false");
            }
            return languageTag;
        }
        String mapped = mapIndicTransliterationTag(rawTag);
        if (mapped == null) {
            if (isBn) {
                logBn("normalizePrimaryLanguageTag nativeScript=true inTag=" + rawTag
                        + " outTag=" + rawTag + " changed=false");
            }
            return languageTag;
        }
        Object converted = createLanguageTag(languageTag.getClass(), mapped);
        Object out = converted != null ? converted : languageTag;
        if (isBn) {
            logBn("normalizePrimaryLanguageTag nativeScript=true inTag=" + rawTag
                    + " outTag=" + readTagString(out) + " changed=" + (converted != null));
        }
        return out;
    }

    /** Qualifies the language sent to Rambler's recognizer after Gboard selects the voice route. */
    public static Object qualifyS3PrimaryLanguageTag(Object languageTag, boolean rambler) {
        if (!rambler || languageTag == null) {
            if (languageTag != null && "bn".equals(baseLanguageCode(readTagString(languageTag)))) {
                String raw = readTagString(languageTag);
                logBn("qualifyS3PrimaryLanguageTag rambler=" + rambler
                        + " inTag=" + raw + " outTag=" + raw + " changed=false");
            }
            return languageTag;
        }
        String rawTag = readTagString(languageTag);
        String language = baseLanguageCode(rawTag);
        if ("ru".equals(language)) {
            Locale locale = Locale.forLanguageTag(rawTag.replace('_', '-'));
            Locale.Builder builder = new Locale.Builder().setLocale(locale).setScript("Cyrl");
            if (locale.getCountry().isEmpty()) {
                builder.setRegion("RU");
            }
            String scriptTag = builder.build().toLanguageTag();
            if (scriptTag.equalsIgnoreCase(rawTag)) {
                return languageTag;
            }
            Object qualified = createLanguageTag(languageTag.getClass(), scriptTag);
            return qualified != null ? qualified : languageTag;
        }
        if ("bn".equals(language)) {
            Context context = GboardRambler1803OfficialSelectionRuntime.applicationContext();
            boolean nativeScript = GboardRamblerSettings.isIndicNativeScriptEnabled(context);
            if (!nativeScript) {
                logBn("qualifyS3PrimaryLanguageTag rambler=true nativeScript=false inTag=" + rawTag
                        + " outTag=" + rawTag + " changed=false");
                return languageTag;
            }
            // Gboard 18.8.3's DEX locale tables ship canonical bn-BD / bn-IN (not bn-Beng-BD /
            // bn-Beng-IN), and Laakf.h copies Lskw.n verbatim into S3's primary locale proto.
            String mapped = mapIndicTransliterationTag(rawTag);
            String effectiveTag = mapped != null ? mapped : rawTag;
            Locale locale = Locale.forLanguageTag(effectiveTag.replace('_', '-'));
            Locale.Builder builder = new Locale.Builder().setLocale(locale).setScript("");
            if (locale.getCountry().isEmpty()) {
                builder.setRegion("BD");
            }
            String canonicalTag = builder.build().toLanguageTag();
            if (canonicalTag.equalsIgnoreCase(rawTag)) {
                logBn("qualifyS3PrimaryLanguageTag rambler=true nativeScript=true inTag=" + rawTag
                        + " outTag=" + rawTag + " changed=false");
                return languageTag;
            }
            Object qualified = createLanguageTag(languageTag.getClass(), canonicalTag);
            Object out = qualified != null ? qualified : languageTag;
            logBn("qualifyS3PrimaryLanguageTag rambler=true nativeScript=true inTag=" + rawTag
                    + " outTag=" + readTagString(out) + " changed=" + (qualified != null));
            return out;
        }
        if (!"mr".equals(language) && !"hi".equals(language)) {
            return languageTag;
        }
        Context context = GboardRambler1803OfficialSelectionRuntime.applicationContext();
        if (!GboardRamblerSettings.isIndicNativeScriptEnabled(context)) {
            return languageTag;
        }
        String scriptTag = language + "-Deva-IN";
        if (scriptTag.equalsIgnoreCase(rawTag)) {
            return languageTag;
        }
        Object qualified = createLanguageTag(languageTag.getClass(), scriptTag);
        return qualified != null ? qualified : languageTag;
    }

    /**
     * Hook called on secondary LanguageTag collection in VoiceImeUtils (e.g. Lkla.s) before
     * attaching to S3RequestMutator. When an Indic native-script language is primary, removes
     * English and Latin-script entries that would otherwise trigger Hinglish/Roman override rules.
     */
    public static Collection<?> filterSecondaryLanguageTags(
            Object primaryLanguageTag,
            Object secondaryLanguageTags) {
        if (!(secondaryLanguageTags instanceof Collection<?>)) {
            return Collections.emptyList();
        }
        Collection<?> original = (Collection<?>) secondaryLanguageTags;
        Context context = GboardRambler1803OfficialSelectionRuntime.applicationContext();
        boolean nativeScript = GboardRamblerSettings.isIndicNativeScriptEnabled(context);
        String primaryTag = readTagString(primaryLanguageTag);
        boolean isBn = "bn".equals(baseLanguageCode(primaryTag));
        if (!nativeScript) {
            if (isBn) {
                logBn("filterSecondaryLanguageTags nativeScript=false primary=" + primaryTag
                        + " in=" + formatTagList(original) + " out=" + formatTagList(original));
            }
            return original;
        }
        if (!isIndicLanguageTag(primaryTag)) {
            return original;
        }

        List<Object> filtered = new ArrayList<Object>(original.size());
        Set<String> seenTags = new LinkedHashSet<String>();
        if (primaryTag != null) {
            seenTags.add(primaryTag.toLowerCase(Locale.ROOT));
        }

        for (Object item : original) {
            if (item == null) {
                continue;
            }
            String tag = readTagString(item);
            if (tag == null || tag.isEmpty()) {
                continue;
            }
            String mapped = mapIndicTransliterationTag(tag);
            Object candidate = item;
            String candidateTag = tag;
            if (mapped != null) {
                Object converted = createLanguageTag(item.getClass(), mapped);
                if (converted != null) {
                    candidate = converted;
                    candidateTag = mapped;
                }
            }
            if (shouldExcludeSecondaryInIndicNativeMode(candidateTag)) {
                continue;
            }
            String key = candidateTag.toLowerCase(Locale.ROOT);
            if (seenTags.add(key)) {
                filtered.add(candidate);
            }
        }
        if (isBn) {
            logBn("filterSecondaryLanguageTags nativeScript=true primary=" + primaryTag
                    + " in=" + formatTagList(original) + " out=" + formatTagList(filtered));
        }
        return filtered;
    }

    /**
     * Hooked into JetsonLiteHandler prompt assembly (Lfkd.e) to strip the hardcoded
     * Hinglish/Romanization override rule, and into the cleanup prompt builder (Lezi.b in
     * Gboard 18.8.3) to neutralize the hardcoded Anti-Gravity Gate when native-script Indic
     * dictation is enabled.
     */
    public static String resolveHinglishOverrideRule(String stockRule) {
        if (stockRule == null) {
            return "";
        }
        Context context = GboardRambler1803OfficialSelectionRuntime.applicationContext();
        boolean nativeScript = GboardRamblerSettings.isIndicNativeScriptEnabled(context);
        if (stockRule.contains("Mandatory Indic Romanization")
                || stockRule.contains("Anti-Gravity Gate")) {
            if (!nativeScript) {
                logBn("resolveHinglishOverrideRule kind=cleanup_prompt nativeScript=false"
                        + " rewritten=false len=" + stockRule.length());
                return stockRule;
            }
            String updated = stockRule
                    .replace(CLEANUP_ROLE_ROMANIZE_CLAUSE, CLEANUP_ROLE_NATIVE_CLAUSE)
                    .replace(CLEANUP_ANTIGRAVITY_BULLET, CLEANUP_NATIVE_INDIC_BULLET)
                    .replace(CLEANUP_CASE1_ROMANIZE, CLEANUP_CASE1_NATIVE);
            boolean rewritten = !updated.equals(stockRule);
            logBn("resolveHinglishOverrideRule kind=cleanup_prompt nativeScript=true"
                    + " rewritten=" + rewritten
                    + " lenIn=" + stockRule.length() + " lenOut=" + updated.length());
            return updated;
        }
        String result = nativeScript ? "" : stockRule;
        logBn("resolveHinglishOverrideRule kind=hinglish_rule nativeScript=" + nativeScript
                + " stripped=" + nativeScript);
        return result;
    }

    /**
     * Enriches session user_preferences inside VoiceImeUtils.getSessionParams using the resolved
     * primary LanguageTag so the Indic Devanagari/native script instruction is always sent on the
     * very first Rambler session without relying on custom-instruction UI.
     */
    public static List<String> buildIndicUserPreferences(
            Context context,
            Object primaryLanguageTag,
            List<?> existingPreferences) {
        String rawTag = readTagString(primaryLanguageTag);
        String baseLang = baseLanguageCode(rawTag);
        boolean isBn = "bn".equals(baseLang);
        boolean nativeScript = GboardRamblerSettings.isIndicNativeScriptEnabled(context);
        String instruction;
        if (!nativeScript) {
            if (!isBn) {
                return null;
            }
            instruction = BANGLISH_ROMANIZATION_INSTRUCTION;
        } else {
            String mapped = mapIndicTransliterationTag(rawTag);
            String effectiveTag = mapped != null ? mapped : rawTag;
            instruction = buildIndicScriptInstructionForTag(effectiveTag);
            if (instruction == null) {
                if (rawTag == null || rawTag.isEmpty()) {
                    logBn("buildIndicUserPreferences inTag=" + rawTag
                            + " nativeScript=true attached=false reason=empty_tag");
                }
                return null;
            }
        }
        List<String> updated = new ArrayList<String>(
                (existingPreferences != null ? existingPreferences.size() : 0) + 1);
        boolean mergedIntoWrapper = false;
        if (existingPreferences != null) {
            for (Object item : existingPreferences) {
                if (item instanceof String) {
                    String s = (String) item;
                    if (s.contains(instruction) && (!isBn || s.contains("</user_instruction>"))) {
                        if (isBn) {
                            logBn("buildIndicUserPreferences inTag=" + rawTag
                                    + " nativeScript=" + nativeScript
                                    + " attached=false reason=already_present");
                        }
                        return null;
                    }
                    if (isBn && !mergedIntoWrapper && s.contains("</user_instruction>")) {
                        updated.add(s.replace(
                                "</user_instruction>",
                                "\n" + instruction + "\n</user_instruction>"));
                        mergedIntoWrapper = true;
                    } else {
                        updated.add(s);
                    }
                }
            }
        }
        if (!mergedIntoWrapper) {
            updated.add(isBn ? wrapCustomInstruction(instruction) : instruction);
        }
        if (isBn) {
            logBn("buildIndicUserPreferences inTag=" + rawTag
                    + " nativeScript=" + nativeScript
                    + " attached=true merged=" + mergedIntoWrapper
                    + " totalPrefs=" + updated.size()
                    + " instruction=" + instruction);
        }
        return updated;
    }

    /**
     * Bypasses only Liof.a's Linh.c (enable_user_contact_biasing) gate when user_preferences
     * (Liom.g) is populated, without enabling Android contact reading (Lkun/Lsjz remain untouched).
     */
    public static boolean allowS3LabjtBiasingSection(boolean stockFlag, Object iom) {
        if (stockFlag) {
            return true;
        }
        List<?> userPrefs = readListField(iom, "g");
        boolean allowed = userPrefs != null && !userPrefs.isEmpty();
        if (allowed) {
            logBn("allowS3LabjtBiasingSection stockFlag=false iomGSize=" + userPrefs.size()
                    + " allowed=true");
        }
        return allowed;
    }

    /**
     * Ensures Labjt.e (proto field #5, user_preferences) carries the wrapped Bengali directive
     * before Liof.a attaches Labjt.f onto Labjf (S3Request), and logs Labjt.d / Labjt.e sizes.
     */
    public static boolean attachS3UserPreferences(
            Object labjtBuilder,
            Object iom,
            boolean stockHasContent) {
        boolean hasContent = stockHasContent;
        if (labjtBuilder == null || iom == null) {
            return hasContent;
        }
        try {
            Object primaryObj = readObjectField(iom, "f");
            String primaryTag = readTagString(primaryObj);
            boolean isBn = "bn".equals(baseLanguageCode(primaryTag));
            List<?> iomG = readListField(iom, "g");
            int iomGSize = iomG != null ? iomG.size() : 0;

            boolean injected = false;
            String preview = "";
            if (isBn) {
                Context context = GboardRambler1803OfficialSelectionRuntime.applicationContext();
                boolean nativeScript = GboardRamblerSettings.isIndicNativeScriptEnabled(context);
                String directive = nativeScript
                        ? STRICT_BENGALI_NATIVE_INSTRUCTION
                        : BANGLISH_ROMANIZATION_INSTRUCTION;
                preview = directive;
                Object labjtMsg = readObjectField(labjtBuilder, "b");
                List<?> existingE = readListField(labjtMsg, "e");
                boolean alreadyWrapped = false;
                if (existingE != null) {
                    for (Object item : existingE) {
                        if (item instanceof String) {
                            String s = (String) item;
                            if (s.contains(directive) && s.contains("</user_instruction>")) {
                                alreadyWrapped = true;
                                break;
                            }
                        }
                    }
                }
                if (!alreadyWrapped) {
                    String wrapped = wrapCustomInstruction(directive);
                    injected = appendLabjtUserPreference(labjtBuilder, labjtMsg, wrapped);
                    if (injected) {
                        hasContent = true;
                    }
                } else {
                    hasContent = true;
                }
                Object latestMsg = readObjectField(labjtBuilder, "b");
                List<?> labjtD = readListField(latestMsg, "d");
                List<?> labjtE = readListField(latestMsg, "e");
                logBn("attachS3UserPreferences primary=" + primaryTag
                        + " nativeScript=" + nativeScript
                        + " iomGSize=" + iomGSize
                        + " labjtDSize=" + (labjtD != null ? labjtD.size() : -1)
                        + " labjtESize=" + (labjtE != null ? labjtE.size() : -1)
                        + " injected=" + injected
                        + " alreadyWrapped=" + alreadyWrapped
                        + " hasContent=" + hasContent
                        + " preview=" + preview);
            } else if (iomGSize > 0) {
                Object latestMsg = readObjectField(labjtBuilder, "b");
                List<?> labjtD = readListField(latestMsg, "d");
                List<?> labjtE = readListField(latestMsg, "e");
                logBn("attachS3UserPreferences primary=" + primaryTag
                        + " iomGSize=" + iomGSize
                        + " labjtDSize=" + (labjtD != null ? labjtD.size() : -1)
                        + " labjtESize=" + (labjtE != null ? labjtE.size() : -1)
                        + " hasContent=" + hasContent);
            }
        } catch (Throwable t) {
            logBn("attachS3UserPreferences error=" + t.getClass().getSimpleName()
                    + ":" + t.getMessage());
        }
        return hasContent;
    }

    private static String wrapCustomInstruction(String instruction) {
        return String.format(
                Locale.ROOT,
                GboardRamblerDictationRuntime.CUSTOM_INSTRUCTION_WRAPPER,
                instruction);
    }

    private static boolean appendLabjtUserPreference(
            Object labjtBuilder,
            Object labjtMsg,
            String wrapped) {
        try {
            Method cP = findMethod(labjtBuilder.getClass(), "cP", String.class);
            if (cP != null) {
                cP.setAccessible(true);
                cP.invoke(labjtBuilder, wrapped);
                return true;
            }
        } catch (Throwable ignored) {
        }
        try {
            if (labjtMsg != null) {
                Method ensureMutable = findMethod(labjtMsg.getClass(), "b");
                if (ensureMutable != null) {
                    ensureMutable.setAccessible(true);
                    ensureMutable.invoke(labjtMsg);
                }
                Field eField = findField(labjtMsg.getClass(), "e");
                if (eField != null) {
                    Object listObj = eField.get(labjtMsg);
                    if (listObj instanceof List<?>) {
                        @SuppressWarnings("unchecked")
                        List<Object> list = (List<Object>) listObj;
                        list.add(wrapped);
                        return true;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private static Object readObjectField(Object target, String fieldName) {
        if (target == null) {
            return null;
        }
        try {
            Field f = findField(target.getClass(), fieldName);
            return f != null ? f.get(target) : null;
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static List<?> readListField(Object target, String fieldName) {
        Object value = readObjectField(target, fieldName);
        return value instanceof List<?> ? (List<?>) value : null;
    }

    private static Method findMethod(Class<?> clazz, String name, Class<?>... params) {
        Class<?> current = clazz;
        while (current != null && current != Object.class) {
            try {
                Method m = current.getDeclaredMethod(name, params);
                m.setAccessible(true);
                return m;
            } catch (NoSuchMethodException ignored) {
                current = current.getSuperclass();
            }
        }
        return null;
    }

    private static String buildIndicScriptInstructionForTag(String tag) {
        if (tag == null || tag.isEmpty()) {
            return null;
        }
        String baseLang = baseLanguageCode(tag);
        if ("bn".equals(baseLang)) {
            return STRICT_BENGALI_NATIVE_INSTRUCTION;
        }
        String desc = INDIC_SCRIPT_DESCRIPTIONS.get(baseLang);
        if (desc == null) {
            return null;
        }
        String example = "mr".equals(baseLang) ? " Example: आता मी मराठीत बोलतोय."
                : "hi".equals(baseLang) ? " Example: आप कैसे हैं?" : "";
        return "Dictation spelling preference: transcribe speech as " + desc
                + ", even when the keyboard uses a Latin transliteration layout. "
                + "Keep words from other spoken languages in their own script." + example;
    }

    static String mapIndicTransliterationTag(String tag) {
        if (tag == null || tag.isEmpty()) {
            return null;
        }
        String normalized = tag.trim().replace('_', '-').toLowerCase(Locale.ROOT);
        String direct = TRANSLITERATION_TO_NATIVE.get(normalized);
        if (direct != null) {
            return direct;
        }
        if (normalized.contains("-latn")) {
            String base = baseLanguageCode(normalized);
            if (INDIC_LANG_CODES.contains(base)) {
                String fallback = TRANSLITERATION_TO_NATIVE.get(base + "-latn");
                if (fallback != null) {
                    return fallback;
                }
            }
        }
        return null;
    }

    static boolean isIndicLanguageTag(String tag) {
        String base = baseLanguageCode(tag);
        return INDIC_LANG_CODES.contains(base);
    }

    private static boolean shouldExcludeSecondaryInIndicNativeMode(String tag) {
        if (tag == null || tag.isEmpty()) {
            return true;
        }
        String lower = tag.trim().replace('_', '-').toLowerCase(Locale.ROOT);
        if (lower.equals("en") || lower.startsWith("en-")) {
            return true;
        }
        return lower.contains("-latn");
    }

    private static String baseLanguageCode(String tag) {
        if (tag == null) {
            return "";
        }
        String lower = tag.trim().replace('_', '-').toLowerCase(Locale.ROOT);
        int dash = lower.indexOf('-');
        return dash >= 0 ? lower.substring(0, dash) : lower;
    }

    static String readTagString(Object languageTag) {
        if (languageTag == null) {
            return null;
        }
        try {
            Field nField = findField(languageTag.getClass(), "n");
            if (nField != null) {
                Object val = nField.get(languageTag);
                if (val instanceof String) {
                    return (String) val;
                }
            }
        } catch (Throwable t) {
            Log.w(TAG, "Failed reading LanguageTag.n", t);
        }
        String fallback = languageTag.toString();
        return (fallback == null || fallback.contains("@")) ? null : fallback;
    }

    static Object createLanguageTag(Class<?> tagClass, String tagString) {
        if (tagClass == null || tagString == null || tagString.isEmpty()) {
            return null;
        }
        String[] preferredNames = new String[]{"f", "g", "fromString"};
        for (String name : preferredNames) {
            try {
                Method m = tagClass.getDeclaredMethod(name, String.class);
                if (Modifier.isStatic(m.getModifiers())
                        && tagClass.isAssignableFrom(m.getReturnType())) {
                    m.setAccessible(true);
                    Object created = m.invoke(null, tagString);
                    if (created != null && tagString.equalsIgnoreCase(readTagString(created))) {
                        return created;
                    }
                }
            } catch (Throwable ignored) {
            }
        }
        for (Method m : tagClass.getDeclaredMethods()) {
            if (!Modifier.isStatic(m.getModifiers())) {
                continue;
            }
            Class<?>[] params = m.getParameterTypes();
            if (params.length == 1
                    && params[0] == String.class
                    && tagClass.isAssignableFrom(m.getReturnType())) {
                try {
                    m.setAccessible(true);
                    Object created = m.invoke(null, tagString);
                    if (created != null && tagString.equalsIgnoreCase(readTagString(created))) {
                        return created;
                    }
                } catch (Throwable ignored) {
                }
            }
        }
        return null;
    }

    private static Field findField(Class<?> clazz, String name) {
        Class<?> current = clazz;
        while (current != null && current != Object.class) {
            try {
                Field f = current.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException ignored) {
                current = current.getSuperclass();
            }
        }
        return null;
    }

    private static String formatTagList(Collection<?> tags) {
        StringBuilder sb = new StringBuilder("[");
        boolean first = true;
        for (Object item : tags) {
            if (!first) {
                sb.append(", ");
            }
            first = false;
            sb.append(item != null ? readTagString(item) : "null");
        }
        sb.append(']');
        return sb.toString();
    }

    private static void logBn(String message) {
        try {
            Log.d(BN_DIAG_TAG, message);
        } catch (Throwable ignored) {
        }
    }

}
