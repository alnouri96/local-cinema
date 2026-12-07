package com.archos.mediacenter.video.leanback.cinema;

import android.app.Activity;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.Color;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.TextView;

import androidx.appcompat.app.AlertDialog;

import com.archos.mediacenter.video.R;
import com.archos.mediacenter.video.player.PlayerActivity;

import java.util.ArrayDeque;

import static com.archos.mediacenter.video.leanback.cinema.CinemaUi.dp;

/** Shared window chrome for playback settings, including nested AppCompat pickers. */
public final class CinemaPlayerGlass {
    public static final String EXTRA_PLAYER_SIDEBAR = "cinema_player_sidebar";

    private CinemaPlayerGlass() {}

    static Activity player(Context context) {
        while (context instanceof ContextWrapper wrapper) {
            if (context instanceof CinemaHlsActivity || context instanceof PlayerActivity) return (Activity) context;
            context = wrapper.getBaseContext();
        }
        return null;
    }

    static boolean hasOpenWindows(Activity player) {
        var stack = (WindowStack) player.getWindow().getDecorView().getTag(R.id.cinema_player_glass_windows);
        return stack != null && !stack.windows.isEmpty();
    }

    // A nested picker keeps its parent's focus and scroll position, while only the top window paints.
    static void track(Activity player, Window window) {
        View host = player.getWindow().getDecorView();
        WindowStack existing = (WindowStack) host.getTag(R.id.cinema_player_glass_windows);
        WindowStack stack = existing != null ? existing : new WindowStack();
        host.setTag(R.id.cinema_player_glass_windows, stack);
        View decor = window.getDecorView();
        View.OnAttachStateChangeListener listener = new View.OnAttachStateChangeListener() {
            @Override public void onViewAttachedToWindow(View view) {
                Window previous = stack.windows.peekLast();
                if (previous != null) setVisible(previous, false);
                stack.windows.addLast(window);
                setVisible(window, true);
                if (player instanceof CinemaHlsActivity media3) media3.playerDialogsChanged();
            }

            @Override public void onViewDetachedFromWindow(View view) {
                boolean wasTop = stack.windows.peekLast() == window;
                stack.windows.remove(window);
                if (wasTop && !stack.windows.isEmpty()) setVisible(stack.windows.getLast(), true);
                if (player instanceof CinemaHlsActivity media3) media3.playerDialogsChanged();
            }
        };
        decor.addOnAttachStateChangeListener(listener);
        if (decor.isAttachedToWindow()) listener.onViewAttachedToWindow(decor);
    }

    private static final class WindowStack {
        final ArrayDeque<Window> windows = new ArrayDeque<>();
    }

    private static void setVisible(Window window, boolean visible) {
        WindowManager.LayoutParams attrs = window.getAttributes();
        float alpha = visible ? 1f : 0f;
        float dim = visible ? 0.25f : 0f;
        if (attrs.alpha == alpha && attrs.dimAmount == dim) return;
        attrs.alpha = alpha;
        attrs.dimAmount = dim;
        window.setAttributes(attrs);
    }

    public static void styleAlert(AlertDialog dialog) {
        Window window = dialog.getWindow();
        Activity owner = player(dialog.getContext());
        if (owner != null) track(owner, window);
        FocusGlowHelper.watch(window.getDecorView());
        View panel = dialog.findViewById(androidx.appcompat.R.id.parentPanel);
        if (panel != null) panel.setBackgroundColor(Color.TRANSPARENT);
        TextView title = dialog.findViewById(androidx.appcompat.R.id.alertTitle);
        if (title == null) return;
        View top = dialog.findViewById(androidx.appcompat.R.id.topPanel);
        View template = dialog.findViewById(androidx.appcompat.R.id.title_template);
        if (top != null) top.setPadding(0, 0, 0, 0);
        if (template != null) template.setPadding(0, 0, 0, 0);
        Context c = title.getContext();
        title.setPaddingRelative(dp(c, 15), dp(c, 10), dp(c, 15), dp(c, 8));
        title.setTextSize(18);
        title.setTextColor(CinemaSettingsStyle.GLOW);
    }
}
