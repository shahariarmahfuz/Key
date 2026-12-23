package com.akshaykadam.pixelboard.extension.keyboard;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.os.SystemClock;
import android.os.VibrationEffect;
import android.os.Vibrator;
import android.preference.PreferenceManager;
import android.view.HapticFeedbackConstants;
import android.view.View;

import com.akshaykadam.pixelboard.extension.settings.GboardPatchesSettings;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;

/**
 * Quick Paste helper for Vixa Keyboard:
 * <ul>
 *   <li>Long-press Latin {@code v} / {@code V} to paste immediately (never affects Bangla keys).</li>
 *   <li>1-tap Quick Paste button inside the keyboard toolbar / features menu.</li>
 * </ul>
 * Attempts {@code InputConnection.performContextMenuAction(android.R.id.paste)} first,
 * falling back cleanly to reading {@link ClipboardManager} and committing text.
 */
public final class VixaQuickPasteRuntime {

    public static final String PREF_KEY_LONG_PRESS_V_PASTE = "pref_vixa_long_press_v_paste";
    public static final boolean DEFAULT_LONG_PRESS_V_PASTE = true;

    private static final long PASTE_DEBOUNCE_MS = 350L;
    private static final int KEYCODE_V_LOWER = 'v';
    private static final int KEYCODE_V_UPPER = 'V';
    private static final int ANDROID_KEYCODE_V = 50;

    private static volatile long lastLongPressPasteAtMs;
    private static volatile Object cachedLongPressEnum;
    private static volatile Object cachedPressEnum;
    private static volatile Method cachedActionGetter;
    private static volatile Field cachedActionField;
    private static volatile Field cachedKeyDatasField;
    private static volatile Field cachedKeyCodeField;
    private static volatile Field cachedKeyDataValueField;

    private VixaQuickPasteRuntime() {
    }

    public static boolean isLongPressVPasteEnabled(Context context) {
        if (context == null) {
            return DEFAULT_LONG_PRESS_V_PASTE;
        }
        try {
            SharedPreferences prefs = GboardPatchesSettings.preferences(context);
            return prefs == null
                    || prefs.getBoolean(PREF_KEY_LONG_PRESS_V_PASTE, DEFAULT_LONG_PRESS_V_PASTE);
        } catch (Throwable ignored) {
            return DEFAULT_LONG_PRESS_V_PASTE;
        }
    }

    public static boolean writeLongPressVPasteEnabled(Context context, boolean enabled) {
        if (context == null) {
            return false;
        }
        try {
            SharedPreferences prefs = GboardPatchesSettings.preferences(context);
            return prefs != null
                    && prefs.edit().putBoolean(PREF_KEY_LONG_PRESS_V_PASTE, enabled).commit();
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Pure trigger predicate used by unit tests and runtime hooks.
     * Matches strictly Latin {@code v} / {@code V} primary key (never Bangla or other keys).
     */
    public static boolean isLongPressVPasteTrigger(
            boolean featureEnabled,
            boolean isLongPressAction,
            int primaryKeyCode,
            Object primaryKeyData) {
        if (!featureEnabled || !isLongPressAction) {
            return false;
        }
        if (primaryKeyData instanceof CharSequence) {
            CharSequence seq = (CharSequence) primaryKeyData;
            if (seq.length() == 1) {
                char c = seq.charAt(0);
                return c == 'v' || c == 'V';
            }
            if (seq.length() > 0) {
                return false;
            }
        }
        return primaryKeyCode == KEYCODE_V_LOWER
                || primaryKeyCode == KEYCODE_V_UPPER
                || primaryKeyCode == ANDROID_KEYCODE_V;
    }

    /**
     * Checks whether the given Gboard {@code SoftKeyDef}'s primary {@code PRESS} action
     * is Latin {@code v} or {@code V}. Safely returns {@code false} for Bangla/symbol keys.
     */
    public static boolean isLatinVSoftKey(Object softKeyDef) {
        if (softKeyDef == null) {
            return false;
        }
        try {
            Object pressAction = resolvePressActionDef(softKeyDef);
            if (pressAction == null) {
                return false;
            }
            Field datasField = cachedKeyDatasField;
            if (datasField == null || datasField.getDeclaringClass() != pressAction.getClass()) {
                datasField = findField(pressAction.getClass(), "d");
                cachedKeyDatasField = datasField;
            }
            if (datasField == null) {
                return false;
            }
            Object listObj = datasField.get(pressAction);
            if (!(listObj instanceof List)) {
                return false;
            }
            List<?> keyDatas = (List<?>) listObj;
            if (keyDatas.isEmpty()) {
                return false;
            }
            Object first = keyDatas.get(0);
            if (first == null) {
                return false;
            }
            Field codeField = cachedKeyCodeField;
            Field valField = cachedKeyDataValueField;
            if (codeField == null || codeField.getDeclaringClass() != first.getClass()) {
                codeField = findField(first.getClass(), "c");
                valField = findField(first.getClass(), "e");
                cachedKeyCodeField = codeField;
                cachedKeyDataValueField = valField;
            }
            int code = codeField != null ? codeField.getInt(first) : 0;
            Object data = valField != null ? valField.get(first) : null;
            return isLongPressVPasteTrigger(true, true, code, data);
        } catch (Throwable ignored) {
            return false;
        }
    }

    /**
     * Hook called from {@code Lqmf;->F(J)V} (showPopup) right after {@code ActionDef.d()Z}.
     * Suppresses the popup on long-press Latin {@code v}/{@code V} and triggers immediate paste.
     */
    public static boolean handleShowPopup(
            Object softKeyDef,
            Object actionDef,
            View hapticView) {
        if (actionDef == null || softKeyDef == null) {
            return false;
        }
        if (!isLongPressActionDef(actionDef)) {
            return false;
        }
        Context context = hapticView != null ? hapticView.getContext() : VixaImeDelegateBridge.activeContext();
        if (!isLongPressVPasteEnabled(context)) {
            return false;
        }
        if (!isLatinVSoftKey(softKeyDef)) {
            return false;
        }
        long now = SystemClock.uptimeMillis();
        if (now - lastLongPressPasteAtMs >= PASTE_DEBOUNCE_MS) {
            lastLongPressPasteAtMs = now;
            pasteWithFeedback(context, VixaImeDelegateBridge.activeDelegate(), hapticView);
        }
        return true;
    }

    /**
     * Hook called from Gboard 18.8.3's long-press timer runnable ({@code Lpyg;.run()})
     * right before {@code Lqmf;.l(Lqdz.LONG_PRESS)}. Fires immediately on long-press of
     * Latin {@code v}/{@code V} whether "Long-press for symbols" is ON or OFF and even when
     * {@code Lqmf;.F} is skipped.
     */
    public static boolean handleLongPressTimeout(Object softKeyDef, View softKeyView) {
        if (softKeyDef == null) {
            return false;
        }
        Context context = softKeyView != null
                ? softKeyView.getContext()
                : VixaImeDelegateBridge.activeContext();
        if (context == null) {
            context = VixaImeDelegateBridge.activeContext();
        }
        if (!isLongPressVPasteEnabled(context)) {
            return false;
        }
        if (!isLatinVSoftKey(softKeyDef)) {
            return false;
        }
        if (softKeyView != null) {
            try {
                softKeyView.setPressed(false);
            } catch (Throwable ignored) {
            }
        }
        Object delegate = VixaImeDelegateBridge.activeDelegate();
        if (context != null && delegate != null) {
            long now = SystemClock.uptimeMillis();
            if (now - lastLongPressPasteAtMs >= PASTE_DEBOUNCE_MS) {
                lastLongPressPasteAtMs = now;
                pasteWithFeedback(context, delegate, softKeyView);
            }
        }
        return true;
    }

    /**
     * Hook called from {@code LatinIme->p(Lojj;)Z} on {@code LONG_PRESS} events.
     * Consumes Latin {@code v}/{@code V} long-press and pastes if not already pasted by popup hook.
     */
    public static boolean handleLongPressEvent(
            Context context,
            Object imeDelegate,
            Object keyAction,
            Object softKeyDef,
            int keyCode,
            Object keyData) {
        if (imeDelegate != null) {
            VixaImeDelegateBridge.remember(context, imeDelegate);
        }
        if (!isLongPressEnum(keyAction)) {
            return false;
        }
        if (!isLongPressVPasteEnabled(context)) {
            return false;
        }
        boolean match = softKeyDef != null
                ? isLatinVSoftKey(softKeyDef)
                : isLongPressVPasteTrigger(true, true, keyCode, keyData);
        if (!match) {
            return false;
        }
        long now = SystemClock.uptimeMillis();
        if (now - lastLongPressPasteAtMs >= PASTE_DEBOUNCE_MS) {
            lastLongPressPasteAtMs = now;
            pasteWithFeedback(context, imeDelegate, null);
        }
        return true;
    }

    /** Invoked by the 1-tap Quick Paste toolbar/features-menu button. */
    public static boolean pasteFromToolbar(Context context) {
        Context effective = context != null ? context : VixaImeDelegateBridge.activeContext();
        Object delegate = VixaImeDelegateBridge.activeDelegate();
        return pasteWithFeedback(effective, delegate, null);
    }

    static boolean pasteWithFeedback(Context context, Object delegate, View hapticView) {
        if (context == null || delegate == null) {
            return false;
        }
        CharSequence clipText = readClipboardText(context);
        if (clipText == null || clipText.length() == 0) {
            return false;
        }
        boolean pasted = false;
        if (VixaImeDelegateBridge.tryContextMenuPaste(delegate)) {
            pasted = true;
        } else if (VixaImeDelegateBridge.commitText(delegate, clipText)) {
            pasted = true;
        }
        if (pasted) {
            performSubtleHaptic(context, hapticView);
        }
        return pasted;
    }

    /** Safely reads the latest text item from {@link ClipboardManager}, or {@code null}. */
    public static CharSequence readClipboardText(Context context) {
        if (context == null) {
            return null;
        }
        try {
            Object service = context.getSystemService(Context.CLIPBOARD_SERVICE);
            if (!(service instanceof ClipboardManager)) {
                return null;
            }
            ClipboardManager cm = (ClipboardManager) service;
            if (!cm.hasPrimaryClip()) {
                return null;
            }
            ClipData clip = cm.getPrimaryClip();
            if (clip == null || clip.getItemCount() <= 0) {
                return null;
            }
            ClipData.Item item = clip.getItemAt(0);
            if (item == null) {
                return null;
            }
            CharSequence text = item.coerceToText(context);
            return (text == null || text.length() == 0) ? null : text;
        } catch (Throwable ignored) {
            return null;
        }
    }

    /** Fires subtle haptic feedback only when keyboard keypress vibration is enabled. */
    private static void performSubtleHaptic(Context context, View hapticView) {
        if (!isKeyboardVibrationEnabled(context)) {
            return;
        }
        try {
            if (hapticView != null) {
                if (GboardKeyboardRuntime.performHapticFeedback(
                        hapticView, HapticFeedbackConstants.LONG_PRESS)) {
                    return;
                }
            }
            Object svc = context.getSystemService(Context.VIBRATOR_SERVICE);
            if (svc instanceof Vibrator) {
                Vibrator vibrator = (Vibrator) svc;
                if (vibrator.hasVibrator()) {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        vibrator.vibrate(VibrationEffect.createPredefined(
                                VibrationEffect.EFFECT_CLICK));
                    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        vibrator.vibrate(VibrationEffect.createOneShot(
                                15L, VibrationEffect.DEFAULT_AMPLITUDE));
                    } else {
                        vibrator.vibrate(15L);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
    }

    private static boolean isKeyboardVibrationEnabled(Context context) {
        try {
            Context target = context;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N
                    && !context.isDeviceProtectedStorage()) {
                Context de = context.createDeviceProtectedStorageContext();
                if (de != null) {
                    target = de;
                }
            }
            SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(target);
            if (prefs == null) {
                return true;
            }
            return prefs.getBoolean("enable_vibrate_on_keypress", true);
        } catch (Throwable ignored) {
            return true;
        }
    }

    private static boolean isLongPressEnum(Object action) {
        if (action == null) {
            return false;
        }
        Object cached = cachedLongPressEnum;
        if (cached != null) {
            return action == cached;
        }
        if (action instanceof Enum && "LONG_PRESS".equals(((Enum<?>) action).name())) {
            cachedLongPressEnum = action;
            return true;
        }
        return false;
    }

    private static boolean isLongPressActionDef(Object actionDef) {
        try {
            Field f = cachedActionField;
            if (f == null || f.getDeclaringClass() != actionDef.getClass()) {
                f = findField(actionDef.getClass(), "c");
                cachedActionField = f;
            }
            return f != null && isLongPressEnum(f.get(actionDef));
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static Object resolvePressActionDef(Object softKeyDef) {
        try {
            Object press = cachedPressEnum;
            Method getter = cachedActionGetter;
            if (getter == null || getter.getDeclaringClass() != softKeyDef.getClass()) {
                Method fallback = null;
                for (Method m : softKeyDef.getClass().getDeclaredMethods()) {
                    Class<?>[] params = m.getParameterTypes();
                    if (params.length == 1 && params[0].isEnum()
                            && m.getReturnType().getName().endsWith(".ActionDef")) {
                        m.setAccessible(true);
                        if ("a".equals(m.getName())) {
                            getter = m;
                            break;
                        }
                        if (fallback == null) {
                            fallback = m;
                        }
                    }
                }
                if (getter == null) {
                    getter = fallback;
                }
                if (getter != null && press == null) {
                    Object[] constants = getter.getParameterTypes()[0].getEnumConstants();
                    if (constants != null) {
                        for (Object c : constants) {
                            if (c instanceof Enum && "PRESS".equals(((Enum<?>) c).name())) {
                                press = c;
                            } else if (c instanceof Enum
                                    && "LONG_PRESS".equals(((Enum<?>) c).name())) {
                                cachedLongPressEnum = c;
                            }
                        }
                    }
                }
                cachedActionGetter = getter;
                cachedPressEnum = press;
            }
            if (getter != null && press != null) {
                return getter.invoke(softKeyDef, press);
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static Field findField(Class<?> cls, String name) {
        Class<?> cur = cls;
        while (cur != null && cur != Object.class) {
            try {
                Field f = cur.getDeclaredField(name);
                f.setAccessible(true);
                return f;
            } catch (NoSuchFieldException ignored) {
                cur = cur.getSuperclass();
            }
        }
        return null;
    }

    static void resetForTests() {
        lastLongPressPasteAtMs = 0L;
        cachedLongPressEnum = null;
        cachedPressEnum = null;
        cachedActionGetter = null;
        cachedActionField = null;
        cachedKeyDatasField = null;
        cachedKeyCodeField = null;
        cachedKeyDataValueField = null;
    }
}
