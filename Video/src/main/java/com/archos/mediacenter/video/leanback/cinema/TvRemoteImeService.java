package com.archos.mediacenter.video.leanback.cinema;

import android.content.ComponentName;
import android.content.Context;
import android.inputmethodservice.InputMethodService;
import android.os.Build;
import android.text.InputType;
import android.provider.Settings;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.ExtractedTextRequest;
import android.view.inputmethod.InputMethodManager;
import android.view.KeyEvent;

/** A headless input method for committing remote edits into the active TV editor. */
public final class TvRemoteImeService extends InputMethodService {
    private static TvRemoteImeService active;
    private EditorInfo editor;

    @Override public boolean onEvaluateInputViewShown() { return false; }

    @Override public void onStartInput(EditorInfo info, boolean restarting) {
        super.onStartInput(info, restarting);
        active = this;
        if (!restarting || editor == null) editor = info;
        CinemaLinkServer.editorFocusChanged();
    }

    @Override public void onFinishInput() {
        editor = null;
        if (active == this) active = null;
        super.onFinishInput();
        CinemaLinkServer.editorFocusChanged();
    }

    static EditorInfo focusedEditor() {
        return active != null && active.getCurrentInputConnection() != null
                && active.editor != null
                && (active.editor.inputType & InputType.TYPE_MASK_CLASS) != InputType.TYPE_NULL
                ? active.editor : null;
    }

    static boolean editText(int move, int delete, int backspace, String insert) {
        if (focusedEditor() == null) return false;
        var connection = active.getCurrentInputConnection();
        if (move == 0 && delete == 0 && backspace == 0) {
            return insert.isEmpty() || connection.commitText(insert, 1);
        }
        connection.beginBatchEdit();
        try {
            if (backspace > 0) {
                CharSequence selected = connection.getSelectedText(0);
                if (selected != null && selected.length() > 0) return connection.commitText(insert, 1);
                CharSequence preceding = connection.getTextBeforeCursor(backspace * 2, 0);
                if (preceding != null && preceding.length() > 0) {
                    int end = preceding.length();
                    int points = Math.min(backspace, Character.codePointCount(preceding, 0, end));
                    int units = end - Character.offsetByCodePoints(preceding, end, -points);
                    if (!connection.deleteSurroundingText(units, 0)) return false;
                } else if (!(Build.VERSION.SDK_INT >= 24
                        && connection.deleteSurroundingTextInCodePoints(backspace, 0))
                        && !connection.deleteSurroundingText(backspace, 0)) return false;
            } else if (move == 0 && delete > 0) {
                CharSequence selected = connection.getSelectedText(0);
                if (selected != null && selected.length() > 0) return connection.commitText(insert, 1);
                if (!connection.deleteSurroundingText(0, delete)) return false;
            } else if (move == -delete && move < 0) {
                if (!connection.deleteSurroundingText(delete, 0)) return false;
            } else {
                var extracted = connection.getExtractedText(new ExtractedTextRequest(), 0);
                if (extracted == null || extracted.text == null) return false;
                var range = CinemaLinkServer.editRange(extracted.text, extracted.selectionStart,
                        extracted.selectionEnd, move, delete, 0, !insert.isEmpty());
                if (!connection.setSelection(extracted.startOffset + range.start(),
                        extracted.startOffset + range.start())) return false;
                if (range.end() > range.start()
                        && !connection.deleteSurroundingText(0, range.end() - range.start())) return false;
            }
            if (!insert.isEmpty()) connection.commitText(insert, 1);
            return true;
        } finally {
            connection.endBatchEdit();
        }
    }

    static boolean submitEditor() {
        var info = focusedEditor();
        if (info == null) return false;
        var connection = active.getCurrentInputConnection();
        if (info.actionId != 0 && connection.performEditorAction(info.actionId)) return true;
        int action = info.imeOptions & EditorInfo.IME_MASK_ACTION;
        if (action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED
                && connection.performEditorAction(action)) return true;
        if (!connection.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_ENTER))) return false;
        connection.sendKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_ENTER));
        return true;
    }

    /** Repairs a stale selection of the Remote Keys IME after it has been disabled. */
    static void restoreTvKeyboard(Context context) {
        if (context == null) return;
        var resolver = context.getContentResolver();
        String selected = Settings.Secure.getString(resolver, Settings.Secure.DEFAULT_INPUT_METHOD);
        var remote = new ComponentName(context, TvRemoteImeService.class);
        if (selected == null || !remote.equals(ComponentName.unflattenFromString(selected))) return;
        var manager = context.getSystemService(InputMethodManager.class);
        if (manager == null) return;
        try {
            var enabled = manager.getEnabledInputMethodList();
            for (var method : enabled) {
                if (remote.equals(method.getComponent())) return;
            }
            for (var method : enabled) {
                if (!isKeyboard(method)) continue;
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
