package com.liquidglass.launcher.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.animation.OvershootInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.liquidglass.launcher.engine.GlassStyleHelper;
import com.liquidglass.launcher.model.AppItem;
import com.liquidglass.launcher.model.LauncherPrefs;
import com.liquidglass.launcher.util.DisplayUtil;

/**
 * Floating frosted liquid-glass context menu shown when long-pressing an app icon.
 */
public class GlassPopupMenu extends FrameLayout {
    public interface Listener {
        void onPinToggle(AppItem item);
        void onRename(AppItem item);
        void onAppInfo(AppItem item);
        void onUninstall(AppItem item);
        void onOpenSettings();
        void onDismissed();
    }

    private final LauncherPrefs prefs;
    private final Listener listener;
    private final LinearLayout card;
    private final RectF rect = new RectF();

    public GlassPopupMenu(Context context, LauncherPrefs prefs, Listener listener) {
        super(context);
        this.prefs = prefs;
        this.listener = listener;
        setVisibility(GONE);
        setClickable(true);
        setOnClickListener(v -> hide());

        card = new LinearLayout(context) {
            @Override
            protected void onDraw(Canvas canvas) {
                rect.set(DisplayUtil.dp(context, 2f), DisplayUtil.dp(context, 2f),
                        getWidth() - DisplayUtil.dp(context, 2f), getHeight() - DisplayUtil.dp(context, 2f));
                GlassStyleHelper.drawLiquidGlassPanel(canvas, rect, DisplayUtil.dp(context, 22f), prefs, true);
            }
        };
        card.setWillNotDraw(false);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setClickable(true);
        int pad = DisplayUtil.dpInt(context, 8f);
        card.setPadding(pad, pad, pad, pad);
        addView(card, new LayoutParams(DisplayUtil.dpInt(context, 218f), LayoutParams.WRAP_CONTENT));
    }

    public boolean isShowing() {
        return getVisibility() == VISIBLE;
    }

    public void showForApp(AppItem item, float anchorX, float anchorY) {
        card.removeAllViews();
        boolean isLight = prefs.isWallpaperLight();
        int tc = isLight ? 0xFF131B2E : 0xFFF7FAFF;

        TextView title = new TextView(getContext());
        title.setText(item.getDisplayLabel());
        title.setTextColor(tc);
        title.setTextSize(14f);
        title.setTypeface(null, Typeface.BOLD);
        title.setSingleLine(true);
        title.setPadding(DisplayUtil.dpInt(getContext(), 14f), DisplayUtil.dpInt(getContext(), 10f),
                DisplayUtil.dpInt(getContext(), 14f), DisplayUtil.dpInt(getContext(), 6f));
        card.addView(title);

        if (item.isInternalShortcut) {
            addRow("Open Settings", tc, () -> { hide(); listener.onOpenSettings(); });
        } else {
            addRow(item.isDock ? "Unpin from Dock" : "Pin to Dock", tc,
                    () -> { hide(); listener.onPinToggle(item); });
            addRow("Rename App", tc, () -> { hide(); listener.onRename(item); });
            addRow("App Info", tc, () -> { hide(); listener.onAppInfo(item); });
            if (!item.isSystemApp) {
                addRow("Uninstall", isLight ? 0xFFD92D20 : 0xFFFF7A70,
                        () -> { hide(); listener.onUninstall(item); });
            }
            addRow("Launcher Settings", tc, () -> { hide(); listener.onOpenSettings(); });
        }

        positionAndAnimate(anchorX, anchorY);
    }

    private void addRow(String label, int color, Runnable action) {
        TextView tv = new TextView(getContext());
        tv.setText(label);
        tv.setTextColor(color);
        tv.setTextSize(14.5f);
        tv.setGravity(Gravity.CENTER_VERTICAL);
        tv.setPadding(DisplayUtil.dpInt(getContext(), 14f), DisplayUtil.dpInt(getContext(), 11f),
                DisplayUtil.dpInt(getContext(), 14f), DisplayUtil.dpInt(getContext(), 11f));
        tv.setOnClickListener(v -> action.run());
        card.addView(tv, new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT));
    }

    private void positionAndAnimate(float anchorX, float anchorY) {
        setVisibility(VISIBLE);
        card.measure(MeasureSpec.makeMeasureSpec(DisplayUtil.dpInt(getContext(), 218f), MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        int cw = card.getMeasuredWidth();
        int ch = card.getMeasuredHeight();
        int w = getWidth() > 0 ? getWidth() : getResources().getDisplayMetrics().widthPixels;
        int h = getHeight() > 0 ? getHeight() : getResources().getDisplayMetrics().heightPixels;

        float tx = DisplayUtil.clampf(anchorX - cw * 0.5f, DisplayUtil.dp(getContext(), 14f),
                w - cw - DisplayUtil.dp(getContext(), 14f));
        float ty = anchorY - ch - DisplayUtil.dp(getContext(), 26f);
        if (ty < DisplayUtil.dp(getContext(), 48f)) ty = anchorY + DisplayUtil.dp(getContext(), 26f);
        ty = DisplayUtil.clampf(ty, DisplayUtil.dp(getContext(), 44f), h - ch - DisplayUtil.dp(getContext(), 48f));

        LayoutParams lp = (LayoutParams) card.getLayoutParams();
        lp.leftMargin = Math.round(tx);
        lp.topMargin = Math.round(ty);
        card.setLayoutParams(lp);

        card.setAlpha(0f);
        card.setScaleX(0.76f);
        card.setScaleY(0.76f);
        card.animate().alpha(1f).scaleX(1f).scaleY(1f)
                .setDuration(240)
                .setInterpolator(new OvershootInterpolator(1.6f)).start();
    }

    public void hide() {
        if (getVisibility() != VISIBLE) return;
        card.animate().alpha(0f).scaleX(0.84f).scaleY(0.84f)
                .setDuration(140)
                .withEndAction(() -> {
                    setVisibility(GONE);
                    if (listener != null) listener.onDismissed();
                }).start();
    }
}
