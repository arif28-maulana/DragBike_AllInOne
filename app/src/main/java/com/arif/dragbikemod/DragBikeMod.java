package com.arif.dragbikemod;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.io.File;
import java.text.NumberFormat;
import java.util.Locale;
import java.util.concurrent.Executors;

public final class DragBikeMod {

    static {
        System.loadLibrary("dragbikemod");
    }

    private static final String PREFS_NAME = "dragbike_mod_prefs";
    private static final String KEY_OFFSET_A = "offset_a";
    private static final String KEY_OFFSET_B = "offset_b";
    private static final String KEY_OFFSET_C = "offset_c";
    private static final String KEY_OFFSET_D = "offset_d";

    // Dark Glassmorphism palette
    private static final int COLOR_GLASS_BG = Color.argb(228, 15, 19, 28);
    private static final int COLOR_GLASS_CARD = Color.argb(175, 25, 32, 46);
    private static final int COLOR_GLASS_BORDER = Color.argb(85, 148, 163, 184);
    private static final int COLOR_ACCENT_CYAN = Color.rgb(56, 189, 248);
    private static final int COLOR_ACCENT_EMERALD = Color.rgb(16, 185, 129);
    private static final int COLOR_TEXT_PRIMARY = Color.rgb(241, 245, 249);
    private static final int COLOR_TEXT_SECONDARY = Color.rgb(148, 163, 184);
    private static final int COLOR_TAB_INACTIVE = Color.argb(190, 30, 41, 59);

    private static boolean sInitialized = false;

    private DragBikeMod() {
    }

    // Native JNI bindings (implemented in native-lib.cpp)
    public static native void nativeSetParamA(int rpmLimit);
    public static native void nativeSetParamB(float torqueMultiplier);
    public static native void nativeSetParamC(int maxSpeedCap);
    public static native void nativeSetModeD(boolean enabled);
    public static native void nativeSetModeE(boolean enabled);
    public static native void nativeSetOffsets(long offsetA, long offsetB, long offsetC, long offsetD);
    public static native String nativeExportSymbolTable(String outputPath);

    /**
     * Single static entry point for initializing the floating HUD overlay.
     */
    public static void init(final Context context) {
        if (context == null) {
            return;
        }
        final Context appContext = context.getApplicationContext();

        if (!Settings.canDrawOverlays(appContext)) {
            new Handler(Looper.getMainLooper()).post(() ->
                    Toast.makeText(appContext, "Izin SYSTEM_ALERT_WINDOW belum diberikan.", Toast.LENGTH_SHORT).show()
            );
            return;
        }

        Runnable setupTask = () -> {
            if (sInitialized) {
                return;
            }
            sInitialized = true;
            createAndAttachOverlay(appContext);
        };

        if (Looper.myLooper() == Looper.getMainLooper()) {
            setupTask.run();
        } else {
            new Handler(Looper.getMainLooper()).post(setupTask);
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private static void createAndAttachOverlay(final Context ctx) {
        final WindowManager windowManager = (WindowManager) ctx.getSystemService(Context.WINDOW_SERVICE);
        if (windowManager == null) {
            sInitialized = false;
            return;
        }

        final int overlayType = Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;

        final WindowManager.LayoutParams params = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                overlayType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
                PixelFormat.TRANSLUCENT
        );
        params.gravity = Gravity.TOP | Gravity.START;
        params.x = dp(ctx, 16);
        params.y = dp(ctx, 80);

        final FrameLayout rootContainer = new FrameLayout(ctx);

        // 1. Floating Icon Button (Collapsed State)
        final TextView floatingIcon = new TextView(ctx);
        floatingIcon.setText("DB");
        floatingIcon.setTextColor(COLOR_ACCENT_CYAN);
        floatingIcon.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        floatingIcon.setTypeface(Typeface.DEFAULT_BOLD);
        floatingIcon.setGravity(Gravity.CENTER);
        floatingIcon.setBackground(createGlassDrawable(COLOR_GLASS_BG, COLOR_ACCENT_CYAN, dp(ctx, 24), dp(ctx, 2)));
        floatingIcon.setElevation(dp(ctx, 8));
        FrameLayout.LayoutParams iconLp = new FrameLayout.LayoutParams(dp(ctx, 48), dp(ctx, 48));
        rootContainer.addView(floatingIcon, iconLp);

        // 2. Expanded Control Panel
        final LinearLayout panelContainer = new LinearLayout(ctx);
        panelContainer.setOrientation(LinearLayout.VERTICAL);
        panelContainer.setBackground(createGlassDrawable(COLOR_GLASS_BG, COLOR_GLASS_BORDER, dp(ctx, 16), dp(ctx, 1)));
        panelContainer.setPadding(dp(ctx, 14), dp(ctx, 12), dp(ctx, 14), dp(ctx, 14));
        panelContainer.setElevation(dp(ctx, 12));
        panelContainer.setVisibility(View.GONE);
        FrameLayout.LayoutParams panelLp = new FrameLayout.LayoutParams(dp(ctx, 316), ViewGroup.LayoutParams.WRAP_CONTENT);
        rootContainer.addView(panelContainer, panelLp);

        // Header Row
        LinearLayout headerRow = new LinearLayout(ctx);
        headerRow.setOrientation(LinearLayout.HORIZONTAL);
        headerRow.setGravity(Gravity.CENTER_VERTICAL);
        panelContainer.addView(headerRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        LinearLayout titleCol = new LinearLayout(ctx);
        titleCol.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams titleColLp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        headerRow.addView(titleCol, titleColLp);

        TextView titleView = new TextView(ctx);
        titleView.setText("DRAGBIKE HUD");
        titleView.setTextColor(COLOR_TEXT_PRIMARY);
        titleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        titleView.setTypeface(Typeface.DEFAULT_BOLD);
        titleCol.addView(titleView);

        TextView subtitleView = new TextView(ctx);
        subtitleView.setText("arm64-v8a // runtime diagnostics");
        subtitleView.setTextColor(COLOR_ACCENT_CYAN);
        subtitleView.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        titleCol.addView(subtitleView);

        Button closeBtn = new Button(ctx);
        closeBtn.setText("✕");
        closeBtn.setTextColor(COLOR_TEXT_PRIMARY);
        closeBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        closeBtn.setPadding(0, 0, 0, 0);
        closeBtn.setBackground(createGlassDrawable(COLOR_TAB_INACTIVE, COLOR_GLASS_BORDER, dp(ctx, 8), dp(ctx, 1)));
        headerRow.addView(closeBtn, new LinearLayout.LayoutParams(dp(ctx, 32), dp(ctx, 32)));

        // Tab Switcher Row
        LinearLayout tabRow = new LinearLayout(ctx);
        tabRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams tabRowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        tabRowLp.topMargin = dp(ctx, 10);
        tabRowLp.bottomMargin = dp(ctx, 10);
        panelContainer.addView(tabRow, tabRowLp);

        final Button tab1Btn = createTabButton(ctx, "Telemetry & Tuning", true);
        final Button tab2Btn = createTabButton(ctx, "Runtime Inspector", false);

        LinearLayout.LayoutParams tabBtnLp1 = new LinearLayout.LayoutParams(0, dp(ctx, 34), 1f);
        tabBtnLp1.rightMargin = dp(ctx, 4);
        LinearLayout.LayoutParams tabBtnLp2 = new LinearLayout.LayoutParams(0, dp(ctx, 34), 1f);
        tabBtnLp2.leftMargin = dp(ctx, 4);
        tabRow.addView(tab1Btn, tabBtnLp1);
        tabRow.addView(tab2Btn, tabBtnLp2);

        // Scrollable Content Area
        ScrollView scrollView = new ScrollView(ctx);
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 340));
        panelContainer.addView(scrollView, scrollLp);

        FrameLayout tabContentHost = new FrameLayout(ctx);
        scrollView.addView(tabContentHost, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        final LinearLayout tab1Layout = buildTelemetryTab(ctx);
        final LinearLayout tab2Layout = buildInspectorTab(ctx);
        tab2Layout.setVisibility(View.GONE);

        tabContentHost.addView(tab1Layout);
        tabContentHost.addView(tab2Layout);

        // Tab Switching Logic
        tab1Btn.setOnClickListener(v -> {
            tab1Layout.setVisibility(View.VISIBLE);
            tab2Layout.setVisibility(View.GONE);
            styleTabButton(ctx, tab1Btn, true);
            styleTabButton(ctx, tab2Btn, false);
        });

        tab2Btn.setOnClickListener(v -> {
            tab1Layout.setVisibility(View.GONE);
            tab2Layout.setVisibility(View.VISIBLE);
            styleTabButton(ctx, tab1Btn, false);
            styleTabButton(ctx, tab2Btn, true);
        });

        // Toggle Expand / Collapse
        final Runnable togglePanel = () -> {
            boolean expanding = panelContainer.getVisibility() != View.VISIBLE;
            if (expanding) {
                floatingIcon.setVisibility(View.GONE);
                panelContainer.setVisibility(View.VISIBLE);
                params.flags = WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL;
            } else {
                panelContainer.setVisibility(View.GONE);
                floatingIcon.setVisibility(View.VISIBLE);
                params.flags = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE;
            }
            windowManager.updateViewLayout(rootContainer, params);
        };

        closeBtn.setOnClickListener(v -> togglePanel.run());

        // Draggable + Tap Touch Listener for Floating Icon
        floatingIcon.setOnTouchListener(new View.OnTouchListener() {
            private int initialX;
            private int initialY;
            private float initialTouchX;
            private float initialTouchY;
            private boolean isClick;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        initialX = params.x;
                        initialY = params.y;
                        initialTouchX = event.getRawX();
                        initialTouchY = event.getRawY();
                        isClick = true;
                        return true;

                    case MotionEvent.ACTION_MOVE:
                        int dx = Math.round(event.getRawX() - initialTouchX);
                        int dy = Math.round(event.getRawY() - initialTouchY);
                        if (Math.abs(dx) > 10 || Math.abs(dy) > 10) {
                            isClick = false;
                        }
                        params.x = initialX + dx;
                        params.y = initialY + dy;
                        windowManager.updateViewLayout(rootContainer, params);
                        return true;

                    case MotionEvent.ACTION_UP:
                        if (isClick) {
                            togglePanel.run();
                        }
                        return true;
                }
                return false;
            }
        });

        // Allow dragging the expanded panel by its header as well
        headerRow.setOnTouchListener(new View.OnTouchListener() {
            private int initialX;
            private int initialY;
            private float initialTouchX;
            private float initialTouchY;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        initialX = params.x;
                        initialY = params.y;
                        initialTouchX = event.getRawX();
                        initialTouchY = event.getRawY();
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        params.x = initialX + Math.round(event.getRawX() - initialTouchX);
                        params.y = initialY + Math.round(event.getRawY() - initialTouchY);
                        windowManager.updateViewLayout(rootContainer, params);
                        return true;
                }
                return false;
            }
        });

        // Load saved offsets on startup
        loadAndSendSavedOffsets(ctx);

        windowManager.addView(rootContainer, params);
    }

    private static LinearLayout buildTelemetryTab(final Context ctx) {
        LinearLayout container = new LinearLayout(ctx);
        container.setOrientation(LinearLayout.VERTICAL);

        final NumberFormat numFmt = NumberFormat.getIntegerInstance(Locale.US);

        // Parameter A: RPM Limit (10,000 - 35,000)
        final TextView rpmValueText = createSliderCard(ctx, container, "Parameter A - RPM Limit", "10,000 RPM",
                250, 0, progress -> {
                    int rpm = 10000 + (progress * 100);
                    nativeSetParamA(rpm);
                    return numFmt.format(rpm) + " RPM";
                });
        rpmValueText.setText("10,000 RPM");

        // Parameter B: Torque Multiplier (1.0x - 5.0x)
        createSliderCard(ctx, container, "Parameter B - Torque Multiplier", "1.0x",
                40, 0, progress -> {
                    float mult = 1.0f + (progress * 0.1f);
                    nativeSetParamB(mult);
                    return String.format(Locale.US, "%.1fx", mult);
                });

        // Parameter C: Max Speed Cap (150 - 500)
        createSliderCard(ctx, container, "Parameter C - Max Speed Cap", "150 km/h",
                350, 0, progress -> {
                    int speed = 150 + progress;
                    nativeSetParamC(speed);
                    return speed + " km/h";
                });

        // Switch Mode D: Currency Test Flag
        createSwitchCard(ctx, container, "Mode D - Currency Test Flag",
                (buttonView, isChecked) -> nativeSetModeD(isChecked));

        // Switch Mode E: Traction Stabilizer
        createSwitchCard(ctx, container, "Mode E - Traction Stabilizer",
                (buttonView, isChecked) -> nativeSetModeE(isChecked));

        return container;
    }

    private static LinearLayout buildInspectorTab(final Context ctx) {
        final LinearLayout container = new LinearLayout(ctx);
        container.setOrientation(LinearLayout.VERTICAL);

        // Export Symbol Table Button
        Button exportBtn = new Button(ctx);
        exportBtn.setText("EXPORT SYMBOL TABLE");
        exportBtn.setTextColor(Color.rgb(10, 15, 25));
        exportBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        exportBtn.setTypeface(Typeface.DEFAULT_BOLD);
        exportBtn.setBackground(createGlassDrawable(COLOR_ACCENT_CYAN, COLOR_ACCENT_CYAN, dp(ctx, 10), 0));
        LinearLayout.LayoutParams exportLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 40));
        exportLp.bottomMargin = dp(ctx, 8);
        container.addView(exportBtn, exportLp);

        // Status TextView
        final TextView statusText = new TextView(ctx);
        statusText.setText("Status: Siap melakukan inspeksi runtime libil2cpp.so.");
        statusText.setTextColor(COLOR_TEXT_SECONDARY);
        statusText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        statusText.setPadding(dp(ctx, 10), dp(ctx, 8), dp(ctx, 10), dp(ctx, 8));
        statusText.setBackground(createGlassDrawable(COLOR_GLASS_CARD, COLOR_GLASS_BORDER, dp(ctx, 10), dp(ctx, 1)));
        LinearLayout.LayoutParams statusLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        statusLp.bottomMargin = dp(ctx, 10);
        container.addView(statusText, statusLp);

        exportBtn.setOnClickListener(v -> {
            statusText.setText("Status: Memindai simbol IL2CPP...");
            File extDir = ctx.getExternalFilesDir(null);
            final String dumpPath = new File(extDir != null ? extDir : ctx.getFilesDir(), "dump.cs").getAbsolutePath();
            Executors.newSingleThreadExecutor().execute(() -> {
                final String result = nativeExportSymbolTable(dumpPath);
                new Handler(Looper.getMainLooper()).post(() -> statusText.setText(result));
            });
        });

        // Offset Configuration Card
        LinearLayout offsetCard = new LinearLayout(ctx);
        offsetCard.setOrientation(LinearLayout.VERTICAL);
        offsetCard.setPadding(dp(ctx, 10), dp(ctx, 10), dp(ctx, 10), dp(ctx, 10));
        offsetCard.setBackground(createGlassDrawable(COLOR_GLASS_CARD, COLOR_GLASS_BORDER, dp(ctx, 10), dp(ctx, 1)));
        container.addView(offsetCard, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView offsetHeader = new TextView(ctx);
        offsetHeader.setText("Konfigurasi RVA Offset (Hex)");
        offsetHeader.setTextColor(COLOR_TEXT_PRIMARY);
        offsetHeader.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        offsetHeader.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams headerLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        headerLp.bottomMargin = dp(ctx, 8);
        offsetCard.addView(offsetHeader, headerLp);

        SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);

        final EditText editA = createOffsetInput(ctx, offsetCard, "Offset Param A (RPM)", prefs.getString(KEY_OFFSET_A, ""));
        final EditText editB = createOffsetInput(ctx, offsetCard, "Offset Param B (Torque)", prefs.getString(KEY_OFFSET_B, ""));
        final EditText editC = createOffsetInput(ctx, offsetCard, "Offset Param C (Speed)", prefs.getString(KEY_OFFSET_C, ""));
        final EditText editD = createOffsetInput(ctx, offsetCard, "Offset Mode D (Currency)", prefs.getString(KEY_OFFSET_D, ""));

        Button saveApplyBtn = new Button(ctx);
        saveApplyBtn.setText("SIMPAN & TERAPKAN");
        saveApplyBtn.setTextColor(Color.rgb(10, 15, 25));
        saveApplyBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        saveApplyBtn.setTypeface(Typeface.DEFAULT_BOLD);
        saveApplyBtn.setBackground(createGlassDrawable(COLOR_ACCENT_EMERALD, COLOR_ACCENT_EMERALD, dp(ctx, 8), 0));
        LinearLayout.LayoutParams saveLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 38));
        saveLp.topMargin = dp(ctx, 6);
        offsetCard.addView(saveApplyBtn, saveLp);

        saveApplyBtn.setOnClickListener(v -> {
            String strA = editA.getText().toString().trim();
            String strB = editB.getText().toString().trim();
            String strC = editC.getText().toString().trim();
            String strD = editD.getText().toString().trim();

            prefs.edit()
                    .putString(KEY_OFFSET_A, strA)
                    .putString(KEY_OFFSET_B, strB)
                    .putString(KEY_OFFSET_C, strC)
                    .putString(KEY_OFFSET_D, strD)
                    .apply();

            long offA = parseHexOffset(strA);
            long offB = parseHexOffset(strB);
            long offC = parseHexOffset(strC);
            long offD = parseHexOffset(strD);

            nativeSetOffsets(offA, offB, offC, offD);
            statusText.setText(String.format(Locale.US,
                    "Offset diterapkan: A=0x%X, B=0x%X, C=0x%X, D=0x%X", offA, offB, offC, offD));
        });

        return container;
    }

    private interface SliderFormatter {
        String onProgressChanged(int progress);
    }

    private static TextView createSliderCard(
            Context ctx,
            LinearLayout parent,
            String label,
            String initialValue,
            int max,
            int initialProgress,
            final SliderFormatter formatter
    ) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setPadding(dp(ctx, 10), dp(ctx, 8), dp(ctx, 10), dp(ctx, 8));
        card.setBackground(createGlassDrawable(COLOR_GLASS_CARD, COLOR_GLASS_BORDER, dp(ctx, 10), dp(ctx, 1)));
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.bottomMargin = dp(ctx, 8);
        parent.addView(card, cardLp);

        LinearLayout topRow = new LinearLayout(ctx);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        card.addView(topRow, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        TextView labelTv = new TextView(ctx);
        labelTv.setText(label);
        labelTv.setTextColor(COLOR_TEXT_PRIMARY);
        labelTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        topRow.addView(labelTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final TextView valueTv = new TextView(ctx);
        valueTv.setText(initialValue);
        valueTv.setTextColor(COLOR_ACCENT_CYAN);
        valueTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        valueTv.setTypeface(Typeface.DEFAULT_BOLD);
        topRow.addView(valueTv);

        SeekBar seekBar = new SeekBar(ctx);
        seekBar.setMax(max);
        seekBar.setProgress(initialProgress);
        LinearLayout.LayoutParams sbLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sbLp.topMargin = dp(ctx, 4);
        card.addView(seekBar, sbLp);

        seekBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar sb, int progress, boolean fromUser) {
                valueTv.setText(formatter.onProgressChanged(progress));
            }

            @Override
            public void onStartTrackingTouch(SeekBar sb) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar sb) {
            }
        });

        return valueTv;
    }

    private static void createSwitchCard(
            Context ctx,
            LinearLayout parent,
            String label,
            CompoundButton.OnCheckedChangeListener listener
    ) {
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setPadding(dp(ctx, 10), dp(ctx, 8), dp(ctx, 10), dp(ctx, 8));
        card.setBackground(createGlassDrawable(COLOR_GLASS_CARD, COLOR_GLASS_BORDER, dp(ctx, 10), dp(ctx, 1)));
        LinearLayout.LayoutParams cardLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cardLp.bottomMargin = dp(ctx, 8);
        parent.addView(card, cardLp);

        TextView labelTv = new TextView(ctx);
        labelTv.setText(label);
        labelTv.setTextColor(COLOR_TEXT_PRIMARY);
        labelTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        card.addView(labelTv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        Switch toggle = new Switch(ctx);
        toggle.setOnCheckedChangeListener(listener);
        card.addView(toggle);
    }

    private static EditText createOffsetInput(Context ctx, LinearLayout parent, String label, String savedValue) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rowLp.bottomMargin = dp(ctx, 6);
        parent.addView(row, rowLp);

        TextView tv = new TextView(ctx);
        tv.setText(label);
        tv.setTextColor(COLOR_TEXT_SECONDARY);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        row.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        EditText et = new EditText(ctx);
        et.setHint("0x000000");
        et.setHintTextColor(Color.argb(110, 148, 163, 184));
        et.setText(savedValue);
        et.setTextColor(COLOR_TEXT_PRIMARY);
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        et.setSingleLine(true);
        et.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        et.setPadding(dp(ctx, 8), dp(ctx, 4), dp(ctx, 8), dp(ctx, 4));
        et.setBackground(createGlassDrawable(Color.argb(180, 15, 23, 42), COLOR_GLASS_BORDER, dp(ctx, 6), dp(ctx, 1)));
        row.addView(et, new LinearLayout.LayoutParams(dp(ctx, 115), dp(ctx, 32)));

        return et;
    }

    private static void loadAndSendSavedOffsets(Context ctx) {
        SharedPreferences prefs = ctx.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        long offA = parseHexOffset(prefs.getString(KEY_OFFSET_A, ""));
        long offB = parseHexOffset(prefs.getString(KEY_OFFSET_B, ""));
        long offC = parseHexOffset(prefs.getString(KEY_OFFSET_C, ""));
        long offD = parseHexOffset(prefs.getString(KEY_OFFSET_D, ""));
        nativeSetOffsets(offA, offB, offC, offD);
    }

    private static long parseHexOffset(String hex) {
        if (hex == null || hex.isEmpty()) {
            return 0L;
        }
        String clean = hex.trim();
        if (clean.startsWith("0x") || clean.startsWith("0X")) {
            clean = clean.substring(2);
        }
        if (clean.isEmpty()) {
            return 0L;
        }
        try {
            return Long.parseUnsignedLong(clean, 16);
        } catch (NumberFormatException e) {
            return 0L;
        }
    }

    private static Button createTabButton(Context ctx, String text, boolean active) {
        Button btn = new Button(ctx);
        btn.setText(text);
        btn.setAllCaps(false);
        btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        btn.setTypeface(Typeface.DEFAULT_BOLD);
        btn.setPadding(dp(ctx, 4), 0, dp(ctx, 4), 0);
        styleTabButton(ctx, btn, active);
        return btn;
    }

    private static void styleTabButton(Context ctx, Button btn, boolean active) {
        if (active) {
            btn.setTextColor(Color.rgb(10, 15, 25));
            btn.setBackground(createGlassDrawable(COLOR_ACCENT_CYAN, COLOR_ACCENT_CYAN, dp(ctx, 8), 0));
        } else {
            btn.setTextColor(COLOR_TEXT_SECONDARY);
            btn.setBackground(createGlassDrawable(COLOR_TAB_INACTIVE, COLOR_GLASS_BORDER, dp(ctx, 8), dp(ctx, 1)));
        }
    }

    private static GradientDrawable createGlassDrawable(int fillColor, int strokeColor, int cornerRadiusPx, int strokeWidthPx) {
        GradientDrawable gd = new GradientDrawable();
        gd.setShape(GradientDrawable.RECTANGLE);
        gd.setColor(fillColor);
        gd.setCornerRadius(cornerRadiusPx);
        if (strokeWidthPx > 0) {
            gd.setStroke(strokeWidthPx, strokeColor);
        }
        return gd;
    }

    private static int dp(Context ctx, int dp) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, dp, ctx.getResources().getDisplayMetrics()));
    }
}
