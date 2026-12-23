package com.liquidglass.launcher.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.RectF;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.animation.OvershootInterpolator;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import com.liquidglass.launcher.engine.GlassStyleHelper;
import com.liquidglass.launcher.engine.LiquidGlassIconEngine;
import com.liquidglass.launcher.model.AppItem;
import com.liquidglass.launcher.model.LauncherPrefs;
import com.liquidglass.launcher.util.DisplayUtil;

import java.util.ArrayList;
import java.util.List;

/**
 * Translucent liquid-glass quick search overlay (triggered by swipe or optional glass pill).
 * This is strictly an instant filter search overlay — NOT an app drawer!
 */
public class GlassSearchOverlay extends FrameLayout {
    public interface Listener {
        void onAppSelected(AppItem item, LiquidIconView view, float rawX, float rawY);
        void onClosed();
    }

    private final LauncherPrefs prefs;
    private final LiquidGlassIconEngine iconEngine;
    private final Listener listener;
    private final EditText searchInput;
    private final GridLayout resultsGrid;
    private final TextView emptyView;
    private final List<AppItem> sourceApps = new ArrayList<>();
    private final RectF cardRect = new RectF();
    private final LinearLayout card;

    public GlassSearchOverlay(Context context, LauncherPrefs prefs,
                              LiquidGlassIconEngine iconEngine, Listener listener) {
        super(context);
        this.prefs = prefs;
        this.iconEngine = iconEngine;
        this.listener = listener;
        setVisibility(GONE);
        setClickable(true);
        setBackgroundColor(0x55081020);
        setOnClickListener(v -> hide());

        card = new LinearLayout(context) {
            @Override
            protected void onDraw(Canvas canvas) {
                cardRect.set(DisplayUtil.dp(context, 2f), DisplayUtil.dp(context, 2f),
                        getWidth() - DisplayUtil.dp(context, 2f), getHeight() - DisplayUtil.dp(context, 2f));
                GlassStyleHelper.drawLiquidGlassPanel(canvas, cardRect, DisplayUtil.dp(context, 28f), prefs, true);
            }
        };
        card.setWillNotDraw(false);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setClickable(true);
        int pad = DisplayUtil.dpInt(context, 18f);
        card.setPadding(pad, pad, pad, pad);

        LayoutParams cardLp = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        cardLp.gravity = Gravity.TOP | Gravity.CENTER_HORIZONTAL;
        cardLp.leftMargin = DisplayUtil.dpInt(context, 16f);
        cardLp.rightMargin = DisplayUtil.dpInt(context, 16f);
        cardLp.topMargin = DisplayUtil.dpInt(context, 62f);
        cardLp.bottomMargin = DisplayUtil.dpInt(context, 32f);
        addView(card, cardLp);

        LinearLayout header = new LinearLayout(context);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        searchInput = new EditText(context);
        searchInput.setHint("Search any app…");
        searchInput.setSingleLine(true);
        searchInput.setTextSize(16f);
        searchInput.setBackground(GlassStyleHelper.makeGlassCardDrawable(context, prefs, 20f));
        searchInput.setPadding(DisplayUtil.dpInt(context, 16f), DisplayUtil.dpInt(context, 11f),
                DisplayUtil.dpInt(context, 16f), DisplayUtil.dpInt(context, 11f));
        LinearLayout.LayoutParams inpLp = new LinearLayout.LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f);
        header.addView(searchInput, inpLp);

        TextView closeBtn = new TextView(context);
        closeBtn.setText("✕");
        closeBtn.setTextSize(18f);
        closeBtn.setGravity(Gravity.CENTER);
        closeBtn.setPadding(DisplayUtil.dpInt(context, 14f), 0, DisplayUtil.dpInt(context, 4f), 0);
        closeBtn.setOnClickListener(v -> hide());
        header.addView(closeBtn);
        card.addView(header);

        emptyView = new TextView(context);
        emptyView.setText("No matching apps");
        emptyView.setGravity(Gravity.CENTER);
        emptyView.setPadding(0, DisplayUtil.dpInt(context, 24f), 0, DisplayUtil.dpInt(context, 12f));
        emptyView.setVisibility(GONE);
        card.addView(emptyView);

        ScrollView sv = new ScrollView(context);
        sv.setVerticalScrollBarEnabled(false);
        resultsGrid = new GridLayout(context);
        resultsGrid.setColumnCount(4);
        sv.addView(resultsGrid);
        LinearLayout.LayoutParams svLp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT, DisplayUtil.dpInt(context, 310f));
        svLp.topMargin = DisplayUtil.dpInt(context, 12f);
        card.addView(sv, svLp);

        searchInput.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {
                filter(s == null ? "" : s.toString());
            }
            @Override public void afterTextChanged(Editable s) {}
        });
    }

    public void setApps(List<AppItem> apps) {
        sourceApps.clear();
        sourceApps.addAll(apps);
    }

    public void show() {
        boolean isLight = prefs.isWallpaperLight();
        int tc = isLight ? 0xFF131B2E : 0xFFF8FAFF;
        searchInput.setTextColor(tc);
        searchInput.setHintTextColor(isLight ? 0x88131B2E : 0x99F8FAFF);
        emptyView.setTextColor(tc);
        searchInput.setText("");
        filter("");

        setVisibility(VISIBLE);
        setAlpha(0f);
        animate().alpha(1f).setDuration(180).start();
        card.setScaleX(0.86f);
        card.setScaleY(0.86f);
        card.setTranslationY(-DisplayUtil.dp(getContext(), 28f));
        card.animate().scaleX(1f).scaleY(1f).translationY(0f)
                .setDuration(300)
                .setInterpolator(new OvershootInterpolator(1.3f)).start();

        searchInput.requestFocus();
        InputMethodManager imm = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) {
            searchInput.postDelayed(() -> imm.showSoftInput(searchInput, InputMethodManager.SHOW_IMPLICIT), 120);
        }
    }

    public void hide() {
        if (getVisibility() != VISIBLE) return;
        InputMethodManager imm = (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
        if (imm != null) imm.hideSoftInputFromWindow(searchInput.getWindowToken(), 0);
        animate().alpha(0f).setDuration(160).withEndAction(() -> {
            setVisibility(GONE);
            if (listener != null) listener.onClosed();
        }).start();
    }

    public boolean isShowing() {
        return getVisibility() == VISIBLE;
    }

    private void filter(String query) {
        resultsGrid.removeAllViews();
        String q = query.trim().toLowerCase();
        int colCount = prefs.getGridCols();
        resultsGrid.setColumnCount(colCount);
        int cellW = (getResources().getDisplayMetrics().widthPixels - DisplayUtil.dpInt(getContext(), 68f)) / colCount;
        int cellH = DisplayUtil.dpInt(getContext(), 92f);

        int added = 0;
        for (AppItem a : sourceApps) {
            if (!q.isEmpty() && !a.getDisplayLabel().toLowerCase().contains(q)
                    && !a.packageName.toLowerCase().contains(q)) {
                continue;
            }
            if (q.isEmpty() && added >= colCount * 3) break;
            final LiquidIconView iv = new LiquidIconView(getContext(), prefs, iconEngine);
            iv.bind(a, true);
            GridLayout.LayoutParams glp = new GridLayout.LayoutParams();
            glp.width = cellW;
            glp.height = cellH;
            iv.setLayoutParams(glp);
            iv.setOnClickListener(v -> {
                int[] loc = new int[2];
                v.getLocationOnScreen(loc);
                hide();
                if (listener != null) {
                    listener.onAppSelected(a, iv, loc[0] + v.getWidth() * 0.5f, loc[1] + v.getHeight() * 0.5f);
                }
            });
            resultsGrid.addView(iv);
            added++;
        }
        emptyView.setVisibility(added == 0 ? VISIBLE : GONE);
    }
}
