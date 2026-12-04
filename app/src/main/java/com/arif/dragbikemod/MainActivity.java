package com.arif.dragbikemod;

import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Bundle;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

public class MainActivity extends Activity {

    private static final int REQ_OVERLAY_PERMISSION = 1001;
    private TextView statusLabel;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setBackgroundColor(Color.rgb(11, 15, 23));
        int pad = dp(24);
        root.setPadding(pad, pad, pad, pad);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setGravity(Gravity.CENTER_HORIZONTAL);
        card.setPadding(dp(20), dp(24), dp(20), dp(24));

        GradientDrawable cardBg = new GradientDrawable();
        cardBg.setColor(Color.argb(220, 19, 25, 38));
        cardBg.setCornerRadius(dp(18));
        cardBg.setStroke(dp(1), Color.argb(90, 148, 163, 184));
        card.setBackground(cardBg);

        TextView title = new TextView(this);
        title.setText("DragBikeMod HUD");
        title.setTextColor(Color.rgb(241, 245, 249));
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 20);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        card.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("Floating Performance HUD & Runtime Diagnostics (arm64-v8a)");
        subtitle.setTextColor(Color.rgb(148, 163, 184));
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        subtitle.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        subLp.topMargin = dp(6);
        subLp.bottomMargin = dp(18);
        card.addView(subtitle, subLp);

        statusLabel = new TextView(this);
        statusLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        statusLabel.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams statusLp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        statusLp.bottomMargin = dp(18);
        card.addView(statusLabel, statusLp);

        Button actionBtn = new Button(this);
        actionBtn.setText("Launch Floating HUD");
        actionBtn.setTextColor(Color.rgb(10, 15, 25));
        actionBtn.setTypeface(Typeface.DEFAULT_BOLD);
        GradientDrawable btnBg = new GradientDrawable();
        btnBg.setColor(Color.rgb(56, 189, 248));
        btnBg.setCornerRadius(dp(10));
        actionBtn.setBackground(btnBg);
        card.addView(actionBtn, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(44)));

        root.addView(card, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        setContentView(root);

        actionBtn.setOnClickListener(v -> {
            if (!Settings.canDrawOverlays(this)) {
                Intent intent = new Intent(
                        Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        Uri.parse("package:" + getPackageName())
                );
                startActivityForResult(intent, REQ_OVERLAY_PERMISSION);
            } else {
                DragBikeMod.init(getApplicationContext());
                updateStatus();
            }
        });

        updateStatus();
        if (Settings.canDrawOverlays(this)) {
            DragBikeMod.init(getApplicationContext());
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_OVERLAY_PERMISSION) {
            updateStatus();
            if (Settings.canDrawOverlays(this)) {
                DragBikeMod.init(getApplicationContext());
            }
        }
    }

    private void updateStatus() {
        if (Settings.canDrawOverlays(this)) {
            statusLabel.setText("Izin Overlay: AKTIF");
            statusLabel.setTextColor(Color.rgb(16, 185, 129));
        } else {
            statusLabel.setText("Izin Overlay: DIPERLUKAN");
            statusLabel.setTextColor(Color.rgb(248, 113, 113));
        }
    }

    private int dp(int value) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, value, getResources().getDisplayMetrics()));
    }
}
