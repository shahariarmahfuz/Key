package com.akshaykadam.pixelboard.extension.keyboard;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.content.SharedPreferences;
import android.text.InputType;

import com.akshaykadam.pixelboard.extension.clipboard.GboardClipboardHistorySettings;
import com.akshaykadam.pixelboard.extension.rambler.GboardRambler1803OfficialSelectionRuntime;

import java.util.Calendar;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import org.junit.Before;
import org.junit.Test;

public class VixaFeaturesTest {

    @Before
    public void setUp() {
        VixaQuickPasteRuntime.resetForTests();
        VixaSmartShortcutsRuntime.resetCacheForTests();
        VixaImeDelegateBridge.resetForTests();
        VixaTypingDefaults.resetForTests();
    }

    // --- Quick Paste (Long-Press V) ---

    @Test
    public void longPressVTriggerMatchesLatinVOnly() {
        assertTrue(VixaQuickPasteRuntime.isLongPressVPasteTrigger(true, true, 'v', "v"));
        assertTrue(VixaQuickPasteRuntime.isLongPressVPasteTrigger(true, true, 'V', "V"));
        assertTrue(VixaQuickPasteRuntime.isLongPressVPasteTrigger(true, true, 50, null));
        assertTrue(VixaQuickPasteRuntime.isLongPressVPasteTrigger(true, true, 50, ""));

        // Toggle OFF
        assertFalse(VixaQuickPasteRuntime.isLongPressVPasteTrigger(false, true, 'v', "v"));
        // Non-long-press action
        assertFalse(VixaQuickPasteRuntime.isLongPressVPasteTrigger(true, false, 'v', "v"));
        // Other Latin keys
        assertFalse(VixaQuickPasteRuntime.isLongPressVPasteTrigger(true, true, 'c', "c"));
        assertFalse(VixaQuickPasteRuntime.isLongPressVPasteTrigger(true, true, 50, "c"));
        // Bengali keys must NEVER be intercepted
        assertFalse(VixaQuickPasteRuntime.isLongPressVPasteTrigger(true, true, 0, "\u09AD"));
        assertFalse(VixaQuickPasteRuntime.isLongPressVPasteTrigger(true, true, 'v', "\u09B0"));
        assertFalse(VixaQuickPasteRuntime.isLongPressVPasteTrigger(true, true, 0, "\u09AC\u09BE"));
    }

    @Test
    public void longPressTimeoutHandlesLatinVAndIgnoresOtherKeysAndEmptyClipboard() {
        assertFalse(VixaQuickPasteRuntime.handleLongPressTimeout(null, null));
        FakeSoftKeyDef latinV = FakeSoftKeyDef.withPrimaryKey('v', "v");
        FakeSoftKeyDef latinUpperV = FakeSoftKeyDef.withPrimaryKey('V', "V");
        FakeSoftKeyDef latinC = FakeSoftKeyDef.withPrimaryKey('c', "c");
        FakeSoftKeyDef banglaKey = FakeSoftKeyDef.withPrimaryKey(0, "\u09AD");

        assertTrue(VixaQuickPasteRuntime.isLatinVSoftKey(latinV));
        assertTrue(VixaQuickPasteRuntime.isLatinVSoftKey(latinUpperV));
        assertFalse(VixaQuickPasteRuntime.isLatinVSoftKey(latinC));
        assertFalse(VixaQuickPasteRuntime.isLatinVSoftKey(banglaKey));

        // Even with empty/null clipboard context, Latin V long-press is consumed cleanly
        assertTrue(VixaQuickPasteRuntime.handleLongPressTimeout(latinV, null));
        assertFalse(VixaQuickPasteRuntime.handleLongPressTimeout(latinC, null));
        assertFalse(VixaQuickPasteRuntime.handleLongPressTimeout(banglaKey, null));
    }

    @Test
    public void emptyClipboardPasteFailsSilentlyWithoutCrash() {
        assertFalse(VixaQuickPasteRuntime.pasteWithFeedback(null, null, null));
        assertNull(VixaQuickPasteRuntime.readClipboardText(null));
    }

    // --- Smart Bangla / Banglish Voice Auto-Router ---

    @Test
    public void banglaVoiceRouterRoutesNativeToStandardAndAvroToRambler() {
        String[] bnTags = {"bn", "bn-BD", "bn-IN", "bn-Latn-BD", "bn-xa", "bn-xt", "bn_BD"};
        for (String tag : bnTags) {
            assertTrue("Expected Bengali tag: " + tag,
                    GboardRambler1803OfficialSelectionRuntime.isBengaliTag(tag));
            // Toggle ON -> Standard Google Voice Typing (false)
            assertFalse("Expected Standard for " + tag,
                    GboardRambler1803OfficialSelectionRuntime.resolveVoiceRoute(true, true, tag));
            // Toggle OFF -> Gemini Rambler Avro/Banglish (true)
            assertTrue("Expected Rambler for " + tag,
                    GboardRambler1803OfficialSelectionRuntime.resolveVoiceRoute(true, false, tag));
            // Official Rambler disabled -> always Standard (false)
            assertFalse(
                    GboardRambler1803OfficialSelectionRuntime.resolveVoiceRoute(false, false, tag));
        }

        // English and other languages always use Gemini Rambler when enabled
        String[] otherTags = {"en", "en-US", "en-GB", "hi-IN", "mr-IN", "ru-RU"};
        for (String tag : otherTags) {
            assertFalse(GboardRambler1803OfficialSelectionRuntime.isBengaliTag(tag));
            assertTrue(GboardRambler1803OfficialSelectionRuntime.resolveVoiceRoute(true, true, tag));
            assertTrue(GboardRambler1803OfficialSelectionRuntime.resolveVoiceRoute(true, false, tag));
            assertFalse(GboardRambler1803OfficialSelectionRuntime.resolveVoiceRoute(false, true, tag));
        }
    }

    // --- Inline Math Calculator ---

    @Test
    public void inlineCalculatorEvaluatesValidExpressionsAndRejectsInvalid() {
        assertEquals("5400", VixaSmartShortcutsRuntime.calculate("450*12"));
        assertEquals("1720", VixaSmartShortcutsRuntime.calculate("1500+320-100"));
        assertEquals("50", VixaSmartShortcutsRuntime.calculate("(120+80)/4"));
        assertEquals("5", VixaSmartShortcutsRuntime.calculate("(10+5)/3"));
        assertEquals("2.5", VixaSmartShortcutsRuntime.calculate("10/4"));
        assertEquals("0", VixaSmartShortcutsRuntime.calculate("0*9"));
        assertNull(VixaSmartShortcutsRuntime.calculate("5/0"));
        assertNull(VixaSmartShortcutsRuntime.calculate("123"));
        assertNull(VixaSmartShortcutsRuntime.calculate("hello"));
        assertNull(VixaSmartShortcutsRuntime.calculate("(10+5"));
    }

    @Test
    public void triggerKeyAcceptsAndroidSpaceEnterEqualsAndSemicolon() {
        assertTrue(VixaSmartShortcutsRuntime.isTriggerKey(62, null));
        assertTrue(VixaSmartShortcutsRuntime.isTriggerKey(62, " "));
        assertTrue(VixaSmartShortcutsRuntime.isTriggerKey(32, null));
        assertTrue(VixaSmartShortcutsRuntime.isTriggerKey(66, null));
        assertTrue(VixaSmartShortcutsRuntime.isTriggerKey('=', null));
        assertTrue(VixaSmartShortcutsRuntime.isTriggerKey(-10002, "="));
        assertTrue(VixaSmartShortcutsRuntime.isTriggerKey(';', null));
        assertTrue(VixaSmartShortcutsRuntime.isTriggerKey(-10002, ";"));
        assertFalse(VixaSmartShortcutsRuntime.isTriggerKey('a', "a"));

        assertTrue(VixaSmartShortcutsRuntime.isEqualsTrigger('=', null));
        assertTrue(VixaSmartShortcutsRuntime.isEqualsTrigger(-10002, "="));
        assertFalse(VixaSmartShortcutsRuntime.isEqualsTrigger(62, " "));
        assertTrue(VixaSmartShortcutsRuntime.isSemicolonTrigger(';', null));
        assertTrue(VixaSmartShortcutsRuntime.isSemicolonTrigger(-10002, ";"));
        assertFalse(VixaSmartShortcutsRuntime.isSemicolonTrigger(62, " "));
    }

    @Test
    public void smartShortcutsEvaluateEqualsDateBdateTimeAndSnippets() {
        Calendar cal = Calendar.getInstance();
        cal.set(2026, Calendar.DECEMBER, 23, 8, 15, 0);
        Date fixed = cal.getTime();

        VixaSmartShortcutsRuntime.ShortcutMatch calcMatch =
                VixaSmartShortcutsRuntime.evaluate("total =450*12", true, InputType.TYPE_CLASS_TEXT, null, fixed);
        assertNotNull(calcMatch);
        assertEquals("5400", calcMatch.replacement);
        assertEquals(7, calcMatch.deleteBeforeCount);
        assertTrue(calcMatch.consumeTriggerKey);

        VixaSmartShortcutsRuntime.ShortcutMatch divZero =
                VixaSmartShortcutsRuntime.evaluate("=5/0", true, InputType.TYPE_CLASS_TEXT, null, fixed);
        assertNull(divZero);

        VixaSmartShortcutsRuntime.ShortcutMatch dateMatch =
                VixaSmartShortcutsRuntime.evaluate("Today ;date", false, InputType.TYPE_CLASS_TEXT, null, fixed);
        assertNotNull(dateMatch);
        assertEquals("23/12/2026", dateMatch.replacement);
        assertEquals(5, dateMatch.deleteBeforeCount);
        assertFalse(dateMatch.consumeTriggerKey);

        // Instant semicolon closing trigger consumes the trailing ';'
        VixaSmartShortcutsRuntime.ShortcutMatch instantDate =
                VixaSmartShortcutsRuntime.evaluate("Today ;date", false, true, InputType.TYPE_CLASS_TEXT, null, fixed);
        assertNotNull(instantDate);
        assertEquals("23/12/2026", instantDate.replacement);
        assertEquals(5, instantDate.deleteBeforeCount);
        assertTrue(instantDate.consumeTriggerKey);

        VixaSmartShortcutsRuntime.ShortcutMatch bdateMatch =
                VixaSmartShortcutsRuntime.evaluate(";bdate", false, InputType.TYPE_CLASS_TEXT, null, fixed);
        assertNotNull(bdateMatch);
        assertEquals("\u09E8\u09E9 \u09A1\u09BF\u09B8\u09C7\u09AE\u09CD\u09AC\u09B0 \u09E8\u09E6\u09E8\u09EC",
                bdateMatch.replacement);

        VixaSmartShortcutsRuntime.ShortcutMatch instantBdate =
                VixaSmartShortcutsRuntime.evaluate(";bdate", false, true, InputType.TYPE_CLASS_TEXT, null, fixed);
        assertNotNull(instantBdate);
        assertEquals("\u09E8\u09E9 \u09A1\u09BF\u09B8\u09C7\u09AE\u09CD\u09AC\u09B0 \u09E8\u09E6\u09E8\u09EC",
                instantBdate.replacement);
        assertTrue(instantBdate.consumeTriggerKey);

        VixaSmartShortcutsRuntime.ShortcutMatch timeMatch =
                VixaSmartShortcutsRuntime.evaluate(";time", false, InputType.TYPE_CLASS_TEXT, null, fixed);
        assertNotNull(timeMatch);
        assertEquals("8:15 AM", timeMatch.replacement);

        Map<String, String> snippets = VixaSmartShortcutsRuntime.parseSnippets(
                "# comment\n;mail=user@example.com\n;sig=Best regards\nbadline=ignored\n");
        assertEquals(2, snippets.size());
        VixaSmartShortcutsRuntime.ShortcutMatch snippetMatch =
                VixaSmartShortcutsRuntime.evaluate("Email ;mail", false, InputType.TYPE_CLASS_TEXT, snippets, fixed);
        assertNotNull(snippetMatch);
        assertEquals("user@example.com", snippetMatch.replacement);

        VixaSmartShortcutsRuntime.ShortcutMatch instantSnippet =
                VixaSmartShortcutsRuntime.evaluate("Email ;mail", false, true, InputType.TYPE_CLASS_TEXT, snippets, fixed);
        assertNotNull(instantSnippet);
        assertEquals("user@example.com", instantSnippet.replacement);
        assertTrue(instantSnippet.consumeTriggerKey);

        // Normal text untouched
        assertNull(VixaSmartShortcutsRuntime.evaluate("hello world", false, InputType.TYPE_CLASS_TEXT, snippets, fixed));
        assertNull(VixaSmartShortcutsRuntime.evaluate("hello world", true, InputType.TYPE_CLASS_TEXT, snippets, fixed));
    }

    @Test
    public void smartShortcutsBypassAllPasswordAndOtpInputTypes() {
        int[] passwordTypes = {
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD,
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD,
                InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD,
        };
        Date now = new Date();
        Map<String, String> snippets = Collections.singletonMap(";mail", "user@example.com");
        for (int type : passwordTypes) {
            assertTrue(VixaSmartShortcutsRuntime.isPasswordInputType(type));
            assertNull(VixaSmartShortcutsRuntime.evaluate("=450*12", true, type, snippets, now));
            assertNull(VixaSmartShortcutsRuntime.evaluate(";date", false, type, snippets, now));
            assertNull(VixaSmartShortcutsRuntime.evaluate(";date", false, true, type, snippets, now));
            assertNull(VixaSmartShortcutsRuntime.evaluate(";mail", false, type, snippets, now));
        }
        assertFalse(VixaSmartShortcutsRuntime.isPasswordInputType(InputType.TYPE_CLASS_TEXT));
    }

    // --- First-Run Typing & Clipboard Defaults ---

    @Test
    public void typingDefaultsApplyOnlyWhenUnset() {
        InMemoryPrefs fresh = new InMemoryPrefs();
        VixaTypingDefaults.applyIfUnset(fresh);
        assertEquals(Boolean.TRUE, fresh.values.get("enable_number_row"));
        assertEquals("200", fresh.values.get("key_long_press_delay"));
        assertEquals(GboardClipboardHistorySettings.DURATION_NEVER,
                fresh.values.get("clipboard_history_retention"));

        // Existing user choices must NEVER be overwritten
        InMemoryPrefs customized = new InMemoryPrefs();
        customized.values.put("enable_number_row", Boolean.FALSE);
        customized.values.put("key_long_press_delay", "350");
        customized.values.put("clipboard_history_retention", "24");
        VixaTypingDefaults.applyIfUnset(customized);
        assertEquals(Boolean.FALSE, customized.values.get("enable_number_row"));
        assertEquals("350", customized.values.get("key_long_press_delay"));
        assertEquals("24", customized.values.get("clipboard_history_retention"));
    }

    private static final class InMemoryPrefs implements SharedPreferences {
        final Map<String, Object> values = new HashMap<String, Object>();

        @Override public Map<String, ?> getAll() { return new HashMap<String, Object>(values); }
        @Override public String getString(String k, String d) { Object v = values.get(k); return v instanceof String ? (String) v : d; }
        @SuppressWarnings("unchecked")
        @Override public Set<String> getStringSet(String k, Set<String> d) { Object v = values.get(k); return v instanceof Set ? (Set<String>) v : d; }
        @Override public int getInt(String k, int d) { Object v = values.get(k); return v instanceof Integer ? (Integer) v : d; }
        @Override public long getLong(String k, long d) { Object v = values.get(k); return v instanceof Long ? (Long) v : d; }
        @Override public float getFloat(String k, float d) { Object v = values.get(k); return v instanceof Float ? (Float) v : d; }
        @Override public boolean getBoolean(String k, boolean d) { Object v = values.get(k); return v instanceof Boolean ? (Boolean) v : d; }
        @Override public boolean contains(String k) { return values.containsKey(k); }
        @Override public void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {}
        @Override public void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener l) {}
        @Override public Editor edit() {
            return new Editor() {
                final Map<String, Object> pending = new HashMap<String, Object>();
                final Set<String> removed = new HashSet<String>();
                boolean cleared;
                @Override public Editor putString(String k, String v) { pending.put(k, v); return this; }
                @Override public Editor putStringSet(String k, Set<String> v) { pending.put(k, v); return this; }
                @Override public Editor putInt(String k, int v) { pending.put(k, v); return this; }
                @Override public Editor putLong(String k, long v) { pending.put(k, v); return this; }
                @Override public Editor putFloat(String k, float v) { pending.put(k, v); return this; }
                @Override public Editor putBoolean(String k, boolean v) { pending.put(k, v); return this; }
                @Override public Editor remove(String k) { removed.add(k); return this; }
                @Override public Editor clear() { cleared = true; return this; }
                @Override public boolean commit() { apply(); return true; }
                @Override public void apply() {
                    if (cleared) values.clear();
                    for (String r : removed) values.remove(r);
                    values.putAll(pending);
                }
            };
        }
    }

    private enum FakeAction {
        PRESS,
        LONG_PRESS
    }

    private static final class FakeKeyData {
        @SuppressWarnings("unused") final int c;
        @SuppressWarnings("unused") final Object e;

        FakeKeyData(int c, Object e) {
            this.c = c;
            this.e = e;
        }
    }

    private static final class FakeSoftKeyDef {
        private final com.google.android.libraries.inputmethod.metadata.ActionDef press;

        private FakeSoftKeyDef(int code, String label) {
            this.press = new com.google.android.libraries.inputmethod.metadata.ActionDef(
                    Collections.<Object>singletonList(new FakeKeyData(code, label)));
        }

        static FakeSoftKeyDef withPrimaryKey(int code, String label) {
            return new FakeSoftKeyDef(code, label);
        }

        /** Deliberately wrong fallback method to confirm resolvePressActionDef prefers exact "a". */
        @SuppressWarnings("unused")
        public com.google.android.libraries.inputmethod.metadata.ActionDef b(FakeAction action) {
            return new com.google.android.libraries.inputmethod.metadata.ActionDef(
                    Collections.<Object>singletonList(new FakeKeyData('x', "x")));
        }

        @SuppressWarnings("unused")
        public com.google.android.libraries.inputmethod.metadata.ActionDef a(FakeAction action) {
            return action == FakeAction.PRESS ? press : null;
        }
    }
}
