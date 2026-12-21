package com.dack.screentranslate.feature_anki.ui.flag;

import android.content.Intent;
import android.content.res.ColorStateList;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.dack.screentranslate.R;
import com.dack.screentranslate.common.model.Flag;
import com.dack.screentranslate.common.utils.DataCallback;
import com.dack.screentranslate.common.utils.WindowInsetsHelper;
import com.dack.screentranslate.feature_anki.AnkiBackendFacade;
import com.dack.screentranslate.feature_anki.ui.AnkiDataBridge;
import com.dack.screentranslate.feature_anki.ui.AnkiUiMotion;
import com.dack.screentranslate.feature_anki.ui.FlashcardSessionActivity;
import com.dack.screentranslate.feature_anki.ui.card_manage.AnkiCardsActivity;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;
import com.google.firebase.Timestamp;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;

public class AnkiFlagsActivity extends AppCompatActivity {

    private static final Pattern HEX_COLOR_PATTERN = Pattern.compile("^#[0-9A-Fa-f]{6}$");
    private static final String[] PRESET_COLORS = {
            "#EF4444", "#F97316", "#EAB308", "#22C55E",
            "#06B6D4", "#3B82F6", "#A855F7", "#EC4899"
    };

    private ProgressBar progressBar;
    private View layoutEmpty;
    private FlagAdapter adapter;
    private final List<Flag> flags = new ArrayList<>();

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.anki_activity_flags);
        WindowInsetsHelper.setupActivityEdgeToEdge(
                this,
                findViewById(R.id.topBarAnkiFlags),
                findViewById(R.id.bottomBarAnkiFlags)
        );

        progressBar = findViewById(R.id.progressAnkiFlags);
        layoutEmpty = findViewById(R.id.layoutAnkiFlagsEmpty);

        RecyclerView rv = findViewById(R.id.rvAnkiFlagsList);
        rv.setLayoutManager(new LinearLayoutManager(this));
        adapter = new FlagAdapter();
        rv.setAdapter(adapter);

        findViewById(R.id.btnFlagsBack).setOnClickListener(v -> finish());
        View btnRefresh = findViewById(R.id.btnFlagsRefresh);
        btnRefresh.setOnClickListener(v -> {
            AnkiUiMotion.animateRefreshSpin(btnRefresh);
            loadFlags();
        });
        View fabAdd = findViewById(R.id.fabAnkiAddFlag);
        fabAdd.setOnClickListener(v -> showFlagEditorDialog(null));
        AnkiUiMotion.attachPressBounce(fabAdd);
    }

    @Override
    protected void onResume() {
        super.onResume();
        loadFlags();
    }

    private void loadFlags() {
        progressBar.setVisibility(View.VISIBLE);
        String userId = AnkiDataBridge.resolveCurrentUserId(this);
        try {
            AnkiBackendFacade.getInstance().getFlagsByUser(userId, new DataCallback<List<Flag>>() {
                @Override
                public void onSuccess(List<Flag> data) {
                    if (isFinishing()) {
                        return;
                    }
                    progressBar.setVisibility(View.GONE);
                    flags.clear();
                    if (data != null) {
                        flags.addAll(data);
                    }
                    adapter.notifyDataSetChanged();
                    layoutEmpty.setVisibility(flags.isEmpty() ? View.VISIBLE : View.GONE);
                }

                @Override
                public void onError(Exception e) {
                    if (isFinishing()) {
                        return;
                    }
                    progressBar.setVisibility(View.GONE);
                    layoutEmpty.setVisibility(flags.isEmpty() ? View.VISIBLE : View.GONE);
                    Toast.makeText(AnkiFlagsActivity.this,
                            e.getMessage() != null ? e.getMessage() : "Không thể tải danh sách cờ.",
                            Toast.LENGTH_SHORT).show();
                }
            });
        } catch (Exception e) {
            progressBar.setVisibility(View.GONE);
            layoutEmpty.setVisibility(flags.isEmpty() ? View.VISIBLE : View.GONE);
        }
    }

    private void showFlagActions(@NonNull Flag flag) {
        if (flag.getId() == null) {
            return;
        }
        String[] options = {
                "Xem danh sách thẻ gắn cờ này",
                "Ôn tập các thẻ gắn cờ này"
        };
        new MaterialAlertDialogBuilder(this)
                .setTitle(flag.getName())
                .setItems(options, (d, which) -> {
                    if (which == 0) {
                        Intent intent = new Intent(this, AnkiCardsActivity.class);
                        intent.putExtra(AnkiCardsActivity.EXTRA_FLAG_ID, flag.getId());
                        startActivity(intent);
                    } else {
                        Intent intent = new Intent(this, FlashcardSessionActivity.class);
                        intent.putExtra(FlashcardSessionActivity.EXTRA_FLAG_ID, flag.getId());
                        intent.putExtra(FlashcardSessionActivity.EXTRA_DECK_NAME, "Cờ: " + flag.getName());
                        startActivity(intent);
                    }
                })
                .show();
    }

    private void showFlagEditorDialog(@Nullable Flag editingFlag) {
        View view = LayoutInflater.from(this).inflate(R.layout.anki_dialog_flag, null);
        TextInputLayout tilName = view.findViewById(R.id.tilFlagDialogName);
        TextInputEditText etName = view.findViewById(R.id.etFlagDialogName);
        TextInputLayout tilColor = view.findViewById(R.id.tilFlagDialogColor);
        TextInputEditText etColor = view.findViewById(R.id.etFlagDialogColor);
        TextInputEditText etDesc = view.findViewById(R.id.etFlagDialogDesc);
        View preview = view.findViewById(R.id.viewFlagDialogPreview);
        LinearLayout presetsContainer = view.findViewById(R.id.layoutFlagColorPresets);

        boolean isEdit = editingFlag != null;
        int fallbackColor = getColor(R.color.brand_primary);
        String initialColor = isEdit && editingFlag.getColorCode() != null
                ? editingFlag.getColorCode()
                : PRESET_COLORS[0];

        if (isEdit) {
            etName.setText(editingFlag.getName());
            if (editingFlag.getDescription() != null) {
                etDesc.setText(editingFlag.getDescription());
            }
        }
        etColor.setText(initialColor);
        preview.setBackground(AnkiDataBridge.createCircleDrawable(
                AnkiDataBridge.parseHexOrDefault(initialColor, fallbackColor)));

        etColor.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                String text = s != null ? s.toString().trim() : "";
                preview.setBackground(AnkiDataBridge.createCircleDrawable(
                        AnkiDataBridge.parseHexOrDefault(text, fallbackColor)));
            }
        });

        float density = getResources().getDisplayMetrics().density;
        int swatchSize = Math.round(30f * density);
        int swatchMargin = Math.round(8f * density);
        for (String hex : PRESET_COLORS) {
            View chip = new View(this);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(swatchSize, swatchSize);
            lp.setMarginEnd(swatchMargin);
            chip.setLayoutParams(lp);
            chip.setBackground(AnkiDataBridge.createCircleDrawable(
                    AnkiDataBridge.parseHexOrDefault(hex, fallbackColor)));
            chip.setOnClickListener(v -> etColor.setText(hex));
            presetsContainer.addView(chip);
        }

        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle(isEdit ? "Sửa cờ" : "Tạo cờ mới")
                .setView(view)
                .setPositiveButton(R.string.common_save, null)
                .setNegativeButton(R.string.common_cancel, null)
                .create();

        dialog.setOnShowListener(d -> {
            Button positive = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            positive.setOnClickListener(v -> {
                String name = etName.getText() != null ? etName.getText().toString().trim() : "";
                String color = etColor.getText() != null ? etColor.getText().toString().trim().toUpperCase(Locale.ROOT) : "";
                String desc = etDesc.getText() != null ? etDesc.getText().toString().trim() : "";

                if (name.isEmpty()) {
                    tilName.setError("Tên cờ không được để trống");
                    return;
                }
                tilName.setError(null);

                if (!HEX_COLOR_PATTERN.matcher(color).matches()) {
                    tilColor.setError("Mã màu phải có dạng #RRGGBB (vd: #EF4444)");
                    return;
                }
                tilColor.setError(null);

                positive.setEnabled(false);
                String finalDesc = desc.isEmpty() ? null : desc;

                if (isEdit) {
                    Flag updated = new Flag(
                            editingFlag.getId(),
                            editingFlag.getUserId(),
                            name,
                            color,
                            finalDesc,
                            editingFlag.isSystemDefault(),
                            editingFlag.getCreatedAt()
                    );
                    AnkiBackendFacade.getInstance().updateFlag(updated, new DataCallback<Void>() {
                        @Override
                        public void onSuccess(Void result) {
                            if (!isFinishing()) {
                                dialog.dismiss();
                                Toast.makeText(AnkiFlagsActivity.this,
                                        "Đã cập nhật cờ \"" + name + "\".",
                                        Toast.LENGTH_SHORT).show();
                                loadFlags();
                            }
                        }

                        @Override
                        public void onError(Exception e) {
                            if (!isFinishing()) {
                                positive.setEnabled(true);
                                Toast.makeText(AnkiFlagsActivity.this,
                                        e.getMessage() != null ? e.getMessage() : "Không thể cập nhật cờ.",
                                        Toast.LENGTH_SHORT).show();
                            }
                        }
                    });
                } else {
                    String userId = AnkiDataBridge.resolveCurrentUserId(this);
                    Flag newFlag = new Flag(null, userId, name, color, finalDesc, false, Timestamp.now());
                    AnkiBackendFacade.getInstance().createFlag(newFlag, new DataCallback<Flag>() {
                        @Override
                        public void onSuccess(Flag created) {
                            if (!isFinishing()) {
                                dialog.dismiss();
                                Toast.makeText(AnkiFlagsActivity.this,
                                        "Đã tạo cờ \"" + name + "\".",
                                        Toast.LENGTH_SHORT).show();
                                loadFlags();
                            }
                        }

                        @Override
                        public void onError(Exception e) {
                            if (!isFinishing()) {
                                positive.setEnabled(true);
                                Toast.makeText(AnkiFlagsActivity.this,
                                        e.getMessage() != null ? e.getMessage() : "Không thể tạo cờ.",
                                        Toast.LENGTH_SHORT).show();
                            }
                        }
                    });
                }
            });
        });

        dialog.show();
    }

    private void confirmDeleteFlag(@NonNull Flag flag) {
        if (flag.getId() == null) {
            return;
        }
        AlertDialog dialog = new MaterialAlertDialogBuilder(this)
                .setTitle("Xóa cờ \"" + flag.getName() + "\"?")
                .setMessage("Các thẻ học đang gắn cờ này sẽ tự động được gỡ cờ (trở về trống).")
                .setPositiveButton(R.string.common_delete, null)
                .setNegativeButton(R.string.common_cancel, null)
                .create();

        dialog.setOnShowListener(d -> {
            Button positive = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
            positive.setTextColor(getColor(R.color.status_danger));
            positive.setOnClickListener(v -> {
                positive.setEnabled(false);
                AnkiBackendFacade.getInstance().deleteFlag(flag.getId(), new DataCallback<Void>() {
                    @Override
                    public void onSuccess(Void result) {
                        AnkiDataBridge.clearLocalFlagOnCards(AnkiFlagsActivity.this, flag.getId());
                        if (!isFinishing()) {
                            dialog.dismiss();
                            Toast.makeText(AnkiFlagsActivity.this,
                                    "Đã xóa cờ \"" + flag.getName() + "\".",
                                    Toast.LENGTH_SHORT).show();
                            loadFlags();
                        }
                    }

                    @Override
                    public void onError(Exception e) {
                        if (!isFinishing()) {
                            positive.setEnabled(true);
                            Toast.makeText(AnkiFlagsActivity.this,
                                    e.getMessage() != null ? e.getMessage() : "Không thể xóa cờ.",
                                    Toast.LENGTH_SHORT).show();
                        }
                    }
                });
            });
        });

        dialog.show();
    }

    private final class FlagAdapter extends RecyclerView.Adapter<FlagViewHolder> {

        @NonNull
        @Override
        public FlagViewHolder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
            View v = LayoutInflater.from(parent.getContext())
                    .inflate(R.layout.anki_item_flag, parent, false);
            return new FlagViewHolder(v);
        }

        @Override
        public void onBindViewHolder(@NonNull FlagViewHolder holder, int position) {
            Flag flag = flags.get(position);
            int color = AnkiDataBridge.parseHexOrDefault(flag.getColorCode(), getColor(R.color.brand_primary));
            android.graphics.drawable.GradientDrawable badgeBg = AnkiDataBridge.createSoftCircleDrawable(color);
            badgeBg.setShape(android.graphics.drawable.GradientDrawable.RECTANGLE);
            badgeBg.setCornerRadius(14f * holder.itemView.getResources().getDisplayMetrics().density);
            holder.viewCircle.setBackground(badgeBg);
            holder.ivFlagIcon.setImageTintList(ColorStateList.valueOf(color));
            holder.tvName.setText(flag.getName());
            holder.tvHex.setText(flag.getColorCode() != null ? flag.getColorCode().toUpperCase(Locale.ROOT) : "");
            holder.tvSystemBadge.setVisibility(flag.isSystemDefault() ? View.VISIBLE : View.GONE);

            String desc = flag.getDescription();
            if (desc != null && !desc.trim().isEmpty()) {
                holder.tvDesc.setVisibility(View.VISIBLE);
                holder.tvDesc.setText(desc.trim());
            } else {
                holder.tvDesc.setVisibility(View.GONE);
            }

            holder.layoutRow.setOnClickListener(v -> showFlagActions(flag));
            holder.btnEdit.setOnClickListener(v -> showFlagEditorDialog(flag));
            holder.btnDelete.setOnClickListener(v -> confirmDeleteFlag(flag));
        }

        @Override
        public int getItemCount() {
            return flags.size();
        }
    }

    private static final class FlagViewHolder extends RecyclerView.ViewHolder {
        final View layoutRow;
        final View viewCircle;
        final ImageView ivFlagIcon;
        final TextView tvName;
        final TextView tvSystemBadge;
        final TextView tvHex;
        final TextView tvDesc;
        final ImageButton btnEdit;
        final ImageButton btnDelete;

        FlagViewHolder(@NonNull View itemView) {
            super(itemView);
            layoutRow = itemView.findViewById(R.id.layoutFlagRow);
            viewCircle = itemView.findViewById(R.id.viewFlagColorCircle);
            ivFlagIcon = itemView.findViewById(R.id.ivFlagItemIcon);
            tvName = itemView.findViewById(R.id.tvFlagName);
            tvSystemBadge = itemView.findViewById(R.id.tvFlagSystemBadge);
            tvHex = itemView.findViewById(R.id.tvFlagHex);
            tvDesc = itemView.findViewById(R.id.tvFlagDescription);
            btnEdit = itemView.findViewById(R.id.btnFlagEdit);
            btnDelete = itemView.findViewById(R.id.btnFlagDelete);
        }
    }
}
