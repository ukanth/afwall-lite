package com.portgenix.lightwall;

import android.view.View;
import android.view.ViewGroup;

import androidx.core.graphics.Insets;
import androidx.core.view.ViewCompat;
import androidx.core.view.WindowInsetsCompat;

/**
 * Edge-to-edge is enforced from targetSdk 35, so activities draw under the system bars.
 * The toolbar grows by the status bar height (its colour fills the area behind it) and the
 * root is padded by the remaining insets, keeping toolbar actions out of the status bar.
 */
final class SystemBarInsets {

    private SystemBarInsets() {}

    static void apply(View root, View toolbar) {
        int toolbarHeight = toolbar.getLayoutParams().height;
        ViewCompat.setOnApplyWindowInsetsListener(root, (view, windowInsets) -> {
            Insets insets = windowInsets.getInsets(WindowInsetsCompat.Type.systemBars()
                    | WindowInsetsCompat.Type.displayCutout());
            view.setPadding(insets.left, 0, insets.right, insets.bottom);
            toolbar.setPadding(toolbar.getPaddingLeft(), insets.top,
                    toolbar.getPaddingRight(), toolbar.getPaddingBottom());
            ViewGroup.LayoutParams lp = toolbar.getLayoutParams();
            lp.height = toolbarHeight + insets.top;
            toolbar.setLayoutParams(lp);
            return WindowInsetsCompat.CONSUMED;
        });
    }
}
