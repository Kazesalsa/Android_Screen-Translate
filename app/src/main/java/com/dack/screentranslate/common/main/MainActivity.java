package com.dack.screentranslate.common.main;

import android.content.Intent;
import android.os.Bundle;
import android.view.Gravity;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;

import com.dack.screentranslate.common.config.FirestoreSeeder;
import com.dack.screentranslate.feature_anki.debug_sandbox.AnkiSandboxActivity;

public class MainActivity extends AppCompatActivity {

    private TextView statusTextView;
    private Button seedButton;

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER);
        root.setPadding(48, 48, 48, 48);

        statusTextView = new TextView(this);
        statusTextView.setText("Đang kết nối và khởi tạo dữ liệu mẫu trên Cloud Firestore...");
        statusTextView.setGravity(Gravity.CENTER);
        statusTextView.setTextSize(16f);

        seedButton = new Button(this);
        seedButton.setText("Seed lại dữ liệu mẫu");
        seedButton.setOnClickListener(v -> runSeed());

        Button sandboxButton = new Button(this);
        sandboxButton.setText("Mở Anki Debug Sandbox");
        sandboxButton.setOnClickListener(v -> startActivity(new Intent(this, AnkiSandboxActivity.class)));

        LinearLayout.LayoutParams btnParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        btnParams.topMargin = 32;

        root.addView(statusTextView);
        root.addView(seedButton, btnParams);
        root.addView(sandboxButton, btnParams);
        setContentView(root);

        runSeed();
    }

    private void runSeed() {
        seedButton.setEnabled(false);
        statusTextView.setText("Đang ghi 5 collection (users, flags, decks, notes, cards)...");

        FirestoreSeeder.seedSampleData(new FirestoreSeeder.SeedCallback() {
            @Override
            public void onSuccess() {
                statusTextView.setText("Thành công! Đã tạo 5 collection mẫu trên Cloud Firestore:\nusers, flags, decks, notes, cards.");
                seedButton.setEnabled(true);
            }

            @Override
            public void onError(@NonNull Exception e) {
                statusTextView.setText("Lỗi ghi Firestore:\n" + e.getMessage());
                seedButton.setEnabled(true);
            }
        });
    }
}
