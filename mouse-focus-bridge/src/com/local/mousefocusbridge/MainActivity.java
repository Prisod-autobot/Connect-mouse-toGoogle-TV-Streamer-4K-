package com.local.mousefocusbridge;

import android.accessibilityservice.AccessibilityServiceInfo;
import android.app.Activity;
import android.content.Intent;
import android.graphics.Color;
import android.os.Bundle;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityManager;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

public final class MainActivity extends Activity {
    private TextView status;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(72, 48, 72, 48);
        root.setBackgroundColor(Color.rgb(20, 33, 61));

        TextView title = text("Mouse Focus Bridge", 32, Color.WHITE);
        root.addView(title, matchWrap());

        status = text("", 22, Color.WHITE);
        status.setPadding(0, 28, 0, 28);
        root.addView(status, matchWrap());

        TextView help = text(
                "ทำงานเฉพาะ MonoMax และ YouTube TV\n\n" +
                "• ชี้เมาส์: ย้าย focus\n" +
                "• คลิกซ้าย: เลือก\n" +
                "• ล้อเมาส์: ขึ้น/ลง\n" +
                "• กดล้อกลาง: สลับเป็นซ้าย/ขวา\n" +
                "• คลิกขวา: Back\n\n" +
                "JioSphere และแอปอื่นจะใช้เมาส์แบบปกติ",
                20, Color.LTGRAY);
        root.addView(help, matchWrap());

        Button settingsButton = new Button(this);
        settingsButton.setText("เปิดการตั้งค่า Accessibility");
        settingsButton.setTextSize(20);
        settingsButton.setFocusable(true);
        settingsButton.setOnClickListener(v -> startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)));
        LinearLayout.LayoutParams buttonParams = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        buttonParams.topMargin = 32;
        root.addView(settingsButton, buttonParams);

        setContentView(root);
    }

    @Override
    protected void onResume() {
        super.onResume();
        boolean enabled = false;
        AccessibilityManager manager = getSystemService(AccessibilityManager.class);
        List<AccessibilityServiceInfo> services = manager.getEnabledAccessibilityServiceList(
                AccessibilityServiceInfo.FEEDBACK_ALL_MASK);
        for (AccessibilityServiceInfo service : services) {
            if (service.getResolveInfo() != null
                    && getPackageName().equals(service.getResolveInfo().serviceInfo.packageName)) {
                enabled = true;
                break;
            }
        }
        status.setText(enabled ? "สถานะ: เปิดใช้งานแล้ว" : "สถานะ: ยังไม่ได้เปิด Accessibility Service");
        status.setTextColor(enabled ? Color.rgb(76, 217, 100) : Color.rgb(255, 149, 0));
    }

    private TextView text(String value, int size, int color) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        return view;
    }

    private static LinearLayout.LayoutParams matchWrap() {
        return new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
    }
}
