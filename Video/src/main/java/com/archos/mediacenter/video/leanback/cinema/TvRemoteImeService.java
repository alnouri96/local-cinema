package com.archos.mediacenter.video.leanback.cinema;

import android.content.ComponentName;
import android.content.Context;
import android.inputmethodservice.InputMethodService;
import android.os.Build;
import android.provider.Settings;
import android.view.inputmethod.InputMethodManager;
import android.view.KeyEvent;

/** Legacy input method retained so the TV can restore its regular keyboard after an upgrade. */
public final class TvRemoteImeService extends InputMethodService {
    @Override public boolean onEvaluateInputViewShown() { return false; }

    @Override public void onStartInput(android.view.inputmethod.EditorInfo info, boolean restarting) {
        super.onStartInput(info, restarting);
        if (Build.VERSION.SDK_INT >= 28 && switchToPreviousInputMethod()) return;
        restoreTvKeyboard(this);
    }

    /** Repairs a previous selection of the Remote Keys IME without changing an active TV keyboard. */
    static void restoreTvKeyboard(Context context) {
        if (context == null) return;
        var resolver = context.getContentResolver();
        String selected = Settings.Secure.getString(resolver, Settings.Secure.DEFAULT_INPUT_METHOD);
        var remote = new ComponentName(context, TvRemoteImeService.class);
        if (selected == null || !remote.equals(ComponentName.unflattenFromString(selected))) return;
        var manager = context.getSystemService(InputMethodManager.class);
        if (manager == null) return;
        try {
            for (var method : manager.getEnabledInputMethodList()) {
                if (remote.equals(method.getComponent()) || !isKeyboard(method)) continue;
                // Respect a change made in system settings while looking up enabled keyboards.
                if (selected.equals(Settings.Secure.getString(resolver, Settings.Secure.DEFAULT_INPUT_METHOD))) {
                    Settings.Secure.putString(resolver, Settings.Secure.DEFAULT_INPUT_METHOD, method.getId());
                }
                return;
            }
        } catch (SecurityException ignored) {
            // Only Android or an app with WRITE_SECURE_SETTINGS can change the selected keyboard.
        }
    }

    private static boolean isKeyboard(android.view.inputmethod.InputMethodInfo method) {
        if (method.getSubtypeCount() == 0) return true;
        for (int i = 0; i < method.getSubtypeCount(); i++) {
            var subtype = method.getSubtypeAt(i);
            if (!subtype.isAuxiliary() && "keyboard".equalsIgnoreCase(subtype.getMode())) return true;
        }
        return false;
    }

    // Let Android handle physical keys, including repeated volume presses.
    @Override public boolean onKeyDown(int keyCode, KeyEvent event) {
        return super.onKeyDown(keyCode, event);
    }

    @Override public boolean onKeyUp(int keyCode, KeyEvent event) {
        return super.onKeyUp(keyCode, event);
    }

}
