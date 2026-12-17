package com.dack.screentranslate.feature_anki.garden;

import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.AttributeSet;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.LinearInterpolator;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Custom View vẽ minh họa thực vật sắc nét bằng hình học Vector/Canvas cho cả 6 loài cây ({@link TreeSpecies})
 * qua 5 cấp sinh trưởng ({@link GrowthStage}), kèm chuyển động đung đưa nhẹ theo gió và hiệu ứng tưới sương.
 * <p>
 * Tự động dừng vòng lặp chuyển động khi View ẩn hoặc tách khỏi cửa sổ để tối ưu pin tuyệt đối.
 */
public class TreeArtworkView extends View {

    private TreeSpecies species = TreeSpecies.OAK_EMERALD;
    private GrowthStage stage = GrowthStage.SEED;
    private boolean lockedPreview = false;
    private boolean ambientAnimationEnabled = true;

    private float breezePhase = 0f;
    private float waterBurstProgress = -1f;

    @Nullable
    private ValueAnimator breezeAnimator;
    @Nullable
    private ValueAnimator burstAnimator;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint strokePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF ovalRect = new RectF();

    public TreeArtworkView(@NonNull Context context) {
        super(context);
        init();
    }

    public TreeArtworkView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public TreeArtworkView(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        strokePaint.setStyle(Paint.Style.STROKE);
        strokePaint.setStrokeCap(Paint.Cap.ROUND);
        strokePaint.setStrokeJoin(Paint.Join.ROUND);
    }

    public void setTreeState(@NonNull TreeSpecies species,
                             @NonNull GrowthStage stage,
                             boolean lockedPreview) {
        boolean changed = this.species != species
                || this.stage != stage
                || this.lockedPreview != lockedPreview;
        this.species = species;
        this.stage = stage;
        this.lockedPreview = lockedPreview;
        if (changed) {
            updateAnimatorState();
            invalidate();
        }
    }

    public void setAmbientAnimationEnabled(boolean enabled) {
        if (this.ambientAnimationEnabled != enabled) {
            this.ambientAnimationEnabled = enabled;
            updateAnimatorState();
        }
    }

    /**
     * Phát hiệu ứng giọt sương lan tỏa nuôi cây khi người dùng vừa ôn thẻ hoặc chạm vào cây.
     */
    public void playWaterBurst() {
        if (burstAnimator != null) {
            burstAnimator.cancel();
        }
        burstAnimator = ValueAnimator.ofFloat(0f, 1f);
        burstAnimator.setDuration(750L);
        burstAnimator.setInterpolator(new DecelerateInterpolator());
        burstAnimator.addUpdateListener(anim -> {
            waterBurstProgress = (float) anim.getAnimatedValue();
            invalidate();
        });
        burstAnimator.start();
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        updateAnimatorState();
    }

    @Override
    protected void onDetachedFromWindow() {
        stopAnimators();
        super.onDetachedFromWindow();
    }

    @Override
    protected void onVisibilityChanged(@NonNull View changedView, int visibility) {
        super.onVisibilityChanged(changedView, visibility);
        updateAnimatorState();
    }

    private void updateAnimatorState() {
        boolean shouldAnimate = ambientAnimationEnabled
                && !lockedPreview
                && isAttachedToWindow()
                && getVisibility() == VISIBLE
                && isShown();
        if (shouldAnimate) {
            if (breezeAnimator == null) {
                breezeAnimator = ValueAnimator.ofFloat(0f, (float) (Math.PI * 2.0));
                breezeAnimator.setDuration(4200L);
                breezeAnimator.setRepeatCount(ValueAnimator.INFINITE);
                breezeAnimator.setInterpolator(new LinearInterpolator());
                breezeAnimator.addUpdateListener(anim -> {
                    breezePhase = (float) anim.getAnimatedValue();
                    invalidate();
                });
            }
            if (!breezeAnimator.isStarted()) {
                breezeAnimator.start();
            }
        } else if (breezeAnimator != null && breezeAnimator.isRunning()) {
            breezeAnimator.cancel();
            breezePhase = 0f;
        }
    }

    private void stopAnimators() {
        if (breezeAnimator != null) {
            breezeAnimator.cancel();
        }
        if (burstAnimator != null) {
            burstAnimator.cancel();
            waterBurstProgress = -1f;
        }
    }

    @Override
    protected void onDraw(@NonNull Canvas canvas) {
        super.onDraw(canvas);
        float w = getWidth();
        float h = getHeight();
        if (w <= 4f || h <= 4f) {
            return;
        }

        float size = Math.min(w, h);
        float cx = w * 0.5f;
        float groundY = h * 0.80f;

        // 1. Vầng sáng nền dịu phía sau cây
        paint.setStyle(Paint.Style.FILL);
        int haloColor = lockedPreview ? 0x1664748B : applyAlpha(species.getCanopyHighlightColor(), 0.20f);
        paint.setColor(haloColor);
        canvas.drawCircle(cx, h * 0.48f, size * 0.40f, paint);

        // 2. Đảo cỏ / Chậu bonsai nền đất
        drawIslandOrPlanter(canvas, cx, groundY, size);

        // 3. Góc nghiêng nhẹ theo làn gió quanh gốc cây
        float swayDeg = (!lockedPreview && ambientAnimationEnabled && stage != GrowthStage.SEED)
                ? (float) Math.sin(breezePhase) * 2.1f
                : 0f;

        canvas.save();
        canvas.rotate(swayDeg, cx, groundY);

        GrowthStage renderStage = lockedPreview ? GrowthStage.MATURE : stage;
        if (renderStage == GrowthStage.SEED) {
            drawSeedStage(canvas, cx, groundY, size);
        } else if (renderStage == GrowthStage.SPROUT) {
            drawSproutStage(canvas, cx, groundY, size);
        } else {
            switch (species) {
                case SAKURA_BLOSSOM:
                    drawSakuraTree(canvas, cx, groundY, size, renderStage);
                    break;
                case BAMBOO_JADE:
                    drawBambooTree(canvas, cx, groundY, size, renderStage);
                    break;
                case SUNFLOWER_SOLAR:
                    drawSunflowerTree(canvas, cx, groundY, size, renderStage);
                    break;
                case NORDIC_PINE:
                    drawNordicPineTree(canvas, cx, groundY, size, renderStage);
                    break;
                case GOLDEN_BONSAI:
                    drawGoldenBonsaiTree(canvas, cx, groundY, size, renderStage);
                    break;
                case OAK_EMERALD:
                default:
                    drawOakTree(canvas, cx, groundY, size, renderStage);
                    break;
            }
        }
        canvas.restore();

        // 4. Đom đóm / hạt nắng khi cây đạt cấp Nở rộ
        if (!lockedPreview && stage == GrowthStage.BLOOMING) {
            drawBloomingSparkles(canvas, cx, groundY, size);
        }

        // 5. Hiệu ứng giọt sương lan tỏa khi tưới cây
        if (waterBurstProgress >= 0f && waterBurstProgress < 1f) {
            drawWaterBurstOverlay(canvas, cx, h * 0.48f, size, waterBurstProgress);
        }
    }

    private void drawIslandOrPlanter(@NonNull Canvas canvas, float cx, float groundY, float size) {
        if (species == TreeSpecies.GOLDEN_BONSAI && (lockedPreview || stage.getLevelIndex() >= GrowthStage.SAPLING.getLevelIndex())) {
            // Chậu gốm Bonsai đất nung cao cấp
            int potColor = lockedPreview ? 0xFF64748B : 0xFFB45309;
            int rimColor = lockedPreview ? 0xFF475569 : 0xFF92400E;
            float pw = size * 0.30f;
            float ph = size * 0.11f;

            path.reset();
            path.moveTo(cx - pw, groundY);
            path.lineTo(cx + pw, groundY);
            path.lineTo(cx + pw * 0.80f, groundY + ph);
            path.lineTo(cx - pw * 0.80f, groundY + ph);
            path.close();
            paint.setColor(potColor);
            canvas.drawPath(path, paint);

            ovalRect.set(cx - pw * 1.07f, groundY - size * 0.025f, cx + pw * 1.07f, groundY + size * 0.022f);
            paint.setColor(rimColor);
            canvas.drawRoundRect(ovalRect, size * 0.02f, size * 0.02f, paint);

            ovalRect.set(cx - pw * 0.86f, groundY - size * 0.036f, cx + pw * 0.86f, groundY + size * 0.008f);
            paint.setColor(lockedPreview ? 0xFF94A3B8 : 0xFF15803D);
            canvas.drawOval(ovalRect, paint);
            return;
        }

        // Đảo đất và thảm cỏ nổi tự nhiên
        float islandW = size * 0.34f;
        ovalRect.set(cx - islandW, groundY - size * 0.02f, cx + islandW, groundY + size * 0.11f);
        paint.setColor(lockedPreview ? 0xFF64748B : resolveTrunkOrEarthColor(0xFF78350F));
        canvas.drawOval(ovalRect, paint);

        ovalRect.set(cx - islandW * 1.04f, groundY - size * 0.055f, cx + islandW * 1.04f, groundY + size * 0.045f);
        paint.setColor(lockedPreview ? 0xFF94A3B8 : 0xFF16A34A);
        canvas.drawOval(ovalRect, paint);

        ovalRect.set(cx - islandW * 0.72f, groundY - size * 0.048f, cx + islandW * 0.72f, groundY + size * 0.018f);
        paint.setColor(lockedPreview ? 0xFFCBD5E1 : 0xFF4ADE80);
        canvas.drawOval(ovalRect, paint);
    }

    private void drawSeedStage(@NonNull Canvas canvas, float cx, float groundY, float size) {
        // Ụ đất ươm mầm + hạt giống phát sáng
        ovalRect.set(cx - size * 0.13f, groundY - size * 0.055f, cx + size * 0.13f, groundY + size * 0.015f);
        paint.setColor(resolveTrunkOrEarthColor(0xFF573326));
        canvas.drawOval(ovalRect, paint);

        canvas.save();
        canvas.rotate(-14f, cx, groundY - size * 0.06f);
        ovalRect.set(cx - size * 0.055f, groundY - size * 0.13f, cx + size * 0.055f, groundY - size * 0.02f);
        paint.setColor(species.getBloomAccentColor());
        canvas.drawOval(ovalRect, paint);
        canvas.restore();

        // Đầu chồi non bé xíu hé lên
        path.reset();
        path.moveTo(cx, groundY - size * 0.11f);
        path.quadTo(cx + size * 0.05f, groundY - size * 0.19f, cx + size * 0.09f, groundY - size * 0.15f);
        path.quadTo(cx + size * 0.04f, groundY - size * 0.11f, cx, groundY - size * 0.11f);
        paint.setColor(0xFF22C55E);
        canvas.drawPath(path, paint);
    }

    private void drawSproutStage(@NonNull Canvas canvas, float cx, float groundY, float size) {
        float stemTopY = groundY - size * 0.25f;
        strokePaint.setColor(0xFF15803D);
        strokePaint.setStrokeWidth(size * 0.036f);

        path.reset();
        path.moveTo(cx, groundY - size * 0.01f);
        path.quadTo(cx - size * 0.025f, groundY - size * 0.13f, cx, stemTopY);
        canvas.drawPath(path, strokePaint);

        // Lá mầm trái & phải
        drawLeafShape(canvas, cx, stemTopY + size * 0.03f, -size * 0.17f, -size * 0.11f,
                species.getCanopyPrimaryColor(), species.getCanopyHighlightColor());
        drawLeafShape(canvas, cx, stemTopY, size * 0.18f, -size * 0.13f,
                species.getCanopyHighlightColor(), species.getCanopyPrimaryColor());
    }

    private void drawLeafShape(@NonNull Canvas canvas,
                               float x0,
                               float y0,
                               float dx,
                               float dy,
                               int fillColor,
                               int highlightColor) {
        path.reset();
        path.moveTo(x0, y0);
        path.quadTo(x0 + dx * 0.35f, y0 + dy * 1.45f, x0 + dx, y0 + dy);
        path.quadTo(x0 + dx * 0.70f, y0 + dy * 0.05f, x0, y0);
        path.close();
        paint.setColor(fillColor);
        canvas.drawPath(path, paint);

        strokePaint.setColor(highlightColor);
        strokePaint.setStrokeWidth(Math.max(1.5f, Math.abs(dx) * 0.08f));
        canvas.drawLine(x0, y0, x0 + dx * 0.68f, y0 + dy * 0.68f, strokePaint);
    }

    private void drawOakTree(@NonNull Canvas canvas, float cx, float groundY, float size, @NonNull GrowthStage st) {
        float scale = st == GrowthStage.SAPLING ? 0.72f : 1.0f;
        int trunkCol = resolveTrunkOrEarthColor(species.getTrunkColor());
        int primaryCol = resolveColor(species.getCanopyPrimaryColor());
        int lightCol = resolveColor(species.getCanopyHighlightColor());

        float trunkH = size * 0.34f * scale;
        float trunkW = size * 0.055f * scale;

        // Thân gỗ sồi chắc khỏe
        path.reset();
        path.moveTo(cx - trunkW, groundY);
        path.lineTo(cx - trunkW * 0.55f, groundY - trunkH);
        path.lineTo(cx + trunkW * 0.55f, groundY - trunkH);
        path.lineTo(cx + trunkW, groundY);
        path.close();
        paint.setColor(trunkCol);
        canvas.drawPath(path, paint);

        // Chạc cành
        strokePaint.setColor(trunkCol);
        strokePaint.setStrokeWidth(trunkW * 0.75f);
        canvas.drawLine(cx, groundY - trunkH * 0.68f, cx - size * 0.11f * scale, groundY - trunkH * 1.05f, strokePaint);
        canvas.drawLine(cx, groundY - trunkH * 0.72f, cx + size * 0.11f * scale, groundY - trunkH * 1.05f, strokePaint);

        // Tán lá tròn đa tầng
        float canopyY = groundY - trunkH * 1.16f;
        paint.setColor(primaryCol);
        canvas.drawCircle(cx - size * 0.14f * scale, canopyY + size * 0.03f * scale, size * 0.15f * scale, paint);
        canvas.drawCircle(cx + size * 0.14f * scale, canopyY + size * 0.03f * scale, size * 0.15f * scale, paint);
        canvas.drawCircle(cx, canopyY - size * 0.08f * scale, size * 0.19f * scale, paint);

        paint.setColor(lightCol);
        canvas.drawCircle(cx - size * 0.07f * scale, canopyY - size * 0.11f * scale, size * 0.11f * scale, paint);
        canvas.drawCircle(cx + size * 0.09f * scale, canopyY - size * 0.02f * scale, size * 0.095f * scale, paint);

        if (!lockedPreview && st == GrowthStage.BLOOMING) {
            // Quả sồi vàng hổ phách khi nở rộ
            drawAcorn(canvas, cx - size * 0.14f, canopyY + size * 0.05f, size * 0.034f);
            drawAcorn(canvas, cx + size * 0.12f, canopyY + size * 0.04f, size * 0.034f);
            drawAcorn(canvas, cx + size * 0.01f, canopyY - size * 0.12f, size * 0.034f);
        }
    }

    private void drawAcorn(@NonNull Canvas canvas, float x, float y, float r) {
        paint.setColor(0xFFF59E0B);
        ovalRect.set(x - r * 0.75f, y - r * 0.4f, x + r * 0.75f, y + r * 1.1f);
        canvas.drawOval(ovalRect, paint);
        paint.setColor(0xFF78350F);
        ovalRect.set(x - r * 0.9f, y - r * 0.75f, x + r * 0.9f, y);
        canvas.drawOval(ovalRect, paint);
    }

    private void drawSakuraTree(@NonNull Canvas canvas, float cx, float groundY, float size, @NonNull GrowthStage st) {
        float scale = st == GrowthStage.SAPLING ? 0.74f : 1.0f;
        int trunkCol = resolveTrunkOrEarthColor(species.getTrunkColor());
        int pinkPrimary = resolveColor(species.getCanopyPrimaryColor());
        int pinkSoft = resolveColor(species.getCanopyHighlightColor());

        // Thân anh đào uốn cong mềm mại
        strokePaint.setColor(trunkCol);
        strokePaint.setStrokeWidth(size * 0.068f * scale);
        path.reset();
        path.moveTo(cx - size * 0.02f, groundY);
        path.quadTo(cx - size * 0.08f * scale, groundY - size * 0.18f * scale,
                cx + size * 0.02f * scale, groundY - size * 0.34f * scale);
        canvas.drawPath(path, strokePaint);

        strokePaint.setStrokeWidth(size * 0.038f * scale);
        canvas.drawLine(cx - size * 0.02f * scale, groundY - size * 0.24f * scale,
                cx - size * 0.15f * scale, groundY - size * 0.36f * scale, strokePaint);
        canvas.drawLine(cx + size * 0.01f * scale, groundY - size * 0.30f * scale,
                cx + size * 0.16f * scale, groundY - size * 0.39f * scale, strokePaint);

        // Mây hoa Sakura bồng bềnh
        float cy = groundY - size * 0.42f * scale;
        paint.setColor(pinkPrimary);
        canvas.drawCircle(cx - size * 0.15f * scale, cy + size * 0.04f * scale, size * 0.135f * scale, paint);
        canvas.drawCircle(cx + size * 0.15f * scale, cy + size * 0.02f * scale, size * 0.14f * scale, paint);
        canvas.drawCircle(cx, cy - size * 0.06f * scale, size * 0.18f * scale, paint);

        paint.setColor(pinkSoft);
        canvas.drawCircle(cx - size * 0.08f * scale, cy - size * 0.08f * scale, size * 0.11f * scale, paint);
        canvas.drawCircle(cx + size * 0.10f * scale, cy - size * 0.03f * scale, size * 0.10f * scale, paint);

        if (!lockedPreview && st.getLevelIndex() >= GrowthStage.MATURE.getLevelIndex()) {
            // Bông hoa 5 cánh trắng hồng & cánh hoa rơi
            drawSakuraFlower(canvas, cx - size * 0.09f, cy - size * 0.08f, size * 0.035f);
            drawSakuraFlower(canvas, cx + size * 0.09f, cy - size * 0.01f, size * 0.032f);
            if (st == GrowthStage.BLOOMING) {
                drawSakuraFlower(canvas, cx + size * 0.01f, cy - size * 0.16f, size * 0.036f);
                paint.setColor(0xFFF9A8D4);
                float drift = (float) Math.sin(breezePhase) * size * 0.03f;
                canvas.drawCircle(cx - size * 0.23f + drift, groundY - size * 0.20f, size * 0.016f, paint);
                canvas.drawCircle(cx + size * 0.22f + drift, groundY - size * 0.14f, size * 0.015f, paint);
            }
        }
    }

    private void drawSakuraFlower(@NonNull Canvas canvas, float x, float y, float r) {
        paint.setColor(0xFFFDF2F8);
        for (int i = 0; i < 5; i++) {
            double ang = (Math.PI * 2.0 * i) / 5.0;
            float px = x + (float) Math.cos(ang) * r * 0.68f;
            float py = y + (float) Math.sin(ang) * r * 0.68f;
            canvas.drawCircle(px, py, r * 0.52f, paint);
        }
        paint.setColor(0xFFEC4899);
        canvas.drawCircle(x, y, r * 0.26f, paint);
    }

    private void drawBambooTree(@NonNull Canvas canvas, float cx, float groundY, float size, @NonNull GrowthStage st) {
        int stalkCol = resolveColor(species.getCanopyPrimaryColor());
        int leafCol = resolveColor(species.getCanopyHighlightColor());
        int nodeCol = lockedPreview ? 0xFFCBD5E1 : 0xFFA7F3D0;

        int stalkCount = st == GrowthStage.SAPLING ? 1 : (st == GrowthStage.MATURE ? 2 : 3);
        float[] offsets = stalkCount == 1
                ? new float[]{0f}
                : (stalkCount == 2 ? new float[]{-0.07f, 0.07f} : new float[]{-0.11f, 0f, 0.11f});
        float[] heights = stalkCount == 1
                ? new float[]{0.44f}
                : (stalkCount == 2 ? new float[]{0.50f, 0.42f} : new float[]{0.46f, 0.58f, 0.42f});

        for (int i = 0; i < stalkCount; i++) {
            float sx = cx + offsets[i] * size;
            float sh = heights[i] * size;
            float sw = size * 0.042f;

            // Thân trúc xanh ngọc chia đốt
            ovalRect.set(sx - sw * 0.5f, groundY - sh, sx + sw * 0.5f, groundY);
            paint.setColor(stalkCol);
            canvas.drawRoundRect(ovalRect, sw * 0.4f, sw * 0.4f, paint);

            // Khớp đốt trúc sáng
            strokePaint.setColor(nodeCol);
            strokePaint.setStrokeWidth(size * 0.013f);
            for (int n = 1; n <= 3; n++) {
                float ny = groundY - (sh * n / 3.6f);
                canvas.drawLine(sx - sw * 0.65f, ny, sx + sw * 0.65f, ny, strokePaint);
            }

            // Chùm lá trúc sắc nét
            float topY = groundY - sh;
            drawLeafShape(canvas, sx, topY + size * 0.06f, -size * 0.13f, -size * 0.07f, leafCol, stalkCol);
            drawLeafShape(canvas, sx, topY + size * 0.02f, size * 0.13f, -size * 0.08f, stalkCol, leafCol);
        }

        if (!lockedPreview && st == GrowthStage.BLOOMING) {
            // Búp măng vàng ánh ngọc bên gốc
            path.reset();
            path.moveTo(cx + size * 0.17f, groundY);
            path.lineTo(cx + size * 0.21f, groundY - size * 0.11f);
            path.lineTo(cx + size * 0.25f, groundY);
            path.close();
            paint.setColor(0xFFFACC15);
            canvas.drawPath(path, paint);
        }
    }

    private void drawSunflowerTree(@NonNull Canvas canvas, float cx, float groundY, float size, @NonNull GrowthStage st) {
        float scale = st == GrowthStage.SAPLING ? 0.74f : 1.0f;
        int stemCol = resolveTrunkOrEarthColor(species.getTrunkColor());
        int leafCol = resolveColor(species.getCanopyHighlightColor());

        float stemH = size * 0.42f * scale;
        strokePaint.setColor(stemCol);
        strokePaint.setStrokeWidth(size * 0.048f * scale);
        path.reset();
        path.moveTo(cx, groundY);
        path.quadTo(cx + size * 0.03f * scale, groundY - stemH * 0.5f, cx, groundY - stemH);
        canvas.drawPath(path, strokePaint);

        // Cặp lá bản rộng
        drawLeafShape(canvas, cx, groundY - stemH * 0.42f, -size * 0.18f * scale, -size * 0.08f * scale, leafCol, stemCol);
        drawLeafShape(canvas, cx, groundY - stemH * 0.56f, size * 0.18f * scale, -size * 0.08f * scale, leafCol, stemCol);

        float headY = groundY - stemH;
        if (st == GrowthStage.SAPLING && !lockedPreview) {
            // Nụ hướng dương chúm chím
            paint.setColor(stemCol);
            canvas.drawCircle(cx, headY, size * 0.09f, paint);
            paint.setColor(0xFFFBBF24);
            canvas.drawCircle(cx, headY - size * 0.02f, size * 0.05f, paint);
            return;
        }

        // Vòng cánh hoa hướng dương tỏa nắng
        int petalCol = lockedPreview ? 0xFF94A3B8 : 0xFFF59E0B;
        int petalInnerCol = lockedPreview ? 0xFFCBD5E1 : 0xFFFDE047;
        int petalCount = 12;
        float petalDist = size * 0.115f * scale;
        float petalR = size * 0.048f * scale;

        paint.setColor(petalCol);
        for (int i = 0; i < petalCount; i++) {
            double ang = (Math.PI * 2.0 * i) / petalCount;
            float px = cx + (float) Math.cos(ang) * petalDist;
            float py = headY + (float) Math.sin(ang) * petalDist;
            canvas.drawCircle(px, py, petalR, paint);
        }
        paint.setColor(petalInnerCol);
        canvas.drawCircle(cx, headY, size * 0.105f * scale, paint);

        paint.setColor(lockedPreview ? 0xFF475569 : 0xFF573326);
        canvas.drawCircle(cx, headY, size * 0.075f * scale, paint);
    }

    private void drawNordicPineTree(@NonNull Canvas canvas, float cx, float groundY, float size, @NonNull GrowthStage st) {
        float scale = st == GrowthStage.SAPLING ? 0.74f : 1.0f;
        int trunkCol = resolveTrunkOrEarthColor(species.getTrunkColor());
        int pineDark = resolveColor(species.getCanopyPrimaryColor());
        int pineBright = resolveColor(species.getCanopyHighlightColor());

        // Thân thông thẳng đứng
        float trunkW = size * 0.045f * scale;
        ovalRect.set(cx - trunkW, groundY - size * 0.14f * scale, cx + trunkW, groundY);
        paint.setColor(trunkCol);
        canvas.drawRect(ovalRect, paint);

        // 3 tầng tháp lá thông
        int tiers = st == GrowthStage.SAPLING ? 2 : 3;
        for (int t = 0; t < tiers; t++) {
            float baseY = groundY - size * (0.10f + t * 0.13f) * scale;
            float topY = baseY - size * 0.23f * scale;
            float halfW = size * (0.24f - t * 0.045f) * scale;

            path.reset();
            path.moveTo(cx, topY);
            path.lineTo(cx + halfW, baseY);
            path.lineTo(cx - halfW, baseY);
            path.close();
            paint.setColor(t % 2 == 0 ? pineDark : pineBright);
            canvas.drawPath(path, paint);

            if (!lockedPreview && st == GrowthStage.BLOOMING && t == tiers - 1) {
                // Mũ tuyết trắng lấp lánh trên đỉnh thông Bắc Âu
                path.reset();
                path.moveTo(cx, topY);
                path.lineTo(cx + halfW * 0.45f, topY + (baseY - topY) * 0.42f);
                path.lineTo(cx - halfW * 0.45f, topY + (baseY - topY) * 0.42f);
                path.close();
                paint.setColor(0xFFE0F2FE);
                canvas.drawPath(path, paint);
            }
        }
    }

    private void drawGoldenBonsaiTree(@NonNull Canvas canvas, float cx, float groundY, float size, @NonNull GrowthStage st) {
        float scale = st == GrowthStage.SAPLING ? 0.76f : 1.0f;
        int trunkCol = resolveTrunkOrEarthColor(species.getTrunkColor());
        int goldPrimary = resolveColor(species.getCanopyPrimaryColor());
        int goldHighlight = resolveColor(species.getCanopyHighlightColor());

        // Thân Bonsai dáng chữ S nghệ thuật
        strokePaint.setColor(trunkCol);
        strokePaint.setStrokeWidth(size * 0.072f * scale);
        path.reset();
        path.moveTo(cx - size * 0.03f, groundY - size * 0.02f);
        path.cubicTo(
                cx - size * 0.17f * scale, groundY - size * 0.16f * scale,
                cx + size * 0.15f * scale, groundY - size * 0.24f * scale,
                cx - size * 0.02f * scale, groundY - size * 0.39f * scale
        );
        canvas.drawPath(path, strokePaint);

        // Các tầng mây lá Bonsai (Cloud pads)
        drawBonsaiCloudPad(canvas, cx - size * 0.16f * scale, groundY - size * 0.24f * scale,
                size * 0.13f * scale, goldPrimary, goldHighlight);
        drawBonsaiCloudPad(canvas, cx + size * 0.15f * scale, groundY - size * 0.30f * scale,
                size * 0.135f * scale, goldPrimary, goldHighlight);
        drawBonsaiCloudPad(canvas, cx - size * 0.02f * scale, groundY - size * 0.43f * scale,
                size * 0.165f * scale, goldPrimary, goldHighlight);
    }

    private void drawBonsaiCloudPad(@NonNull Canvas canvas,
                                    float x,
                                    float y,
                                    float rx,
                                    int darkCol,
                                    int lightCol) {
        float ry = rx * 0.52f;
        ovalRect.set(x - rx, y - ry, x + rx, y + ry);
        paint.setColor(darkCol);
        canvas.drawOval(ovalRect, paint);

        ovalRect.set(x - rx * 0.78f, y - ry * 1.05f, x + rx * 0.78f, y + ry * 0.45f);
        paint.setColor(lightCol);
        canvas.drawOval(ovalRect, paint);
    }

    private void drawBloomingSparkles(@NonNull Canvas canvas, float cx, float groundY, float size) {
        float pulse = 0.65f + 0.35f * (float) Math.sin(breezePhase * 2f);
        paint.setColor(applyAlpha(0xFFFBBF24, pulse));
        canvas.drawCircle(cx - size * 0.27f, groundY - size * 0.46f, size * 0.020f, paint);
        canvas.drawCircle(cx + size * 0.26f, groundY - size * 0.52f, size * 0.018f, paint);
        canvas.drawCircle(cx + size * 0.20f, groundY - size * 0.24f, size * 0.015f, paint);
    }

    private void drawWaterBurstOverlay(@NonNull Canvas canvas,
                                       float cx,
                                       float cy,
                                       float size,
                                       float progress) {
        float fade = 1f - progress;
        strokePaint.setColor(applyAlpha(0xFF0EA5E9, fade * 0.75f));
        strokePaint.setStrokeWidth(size * 0.022f);
        canvas.drawCircle(cx, cy, size * (0.14f + 0.32f * progress), strokePaint);

        paint.setColor(applyAlpha(0xFF38BDF8, fade));
        for (int i = 0; i < 6; i++) {
            double ang = (Math.PI * 2.0 * i) / 6.0 - Math.PI * 0.5;
            float dist = size * (0.10f + 0.28f * progress);
            float dx = cx + (float) Math.cos(ang) * dist;
            float dy = cy + (float) Math.sin(ang) * dist;
            canvas.drawCircle(dx, dy, size * 0.022f * fade, paint);
        }
    }

    private int resolveColor(int activeColor) {
        return lockedPreview ? 0xFF94A3B8 : activeColor;
    }

    private int resolveTrunkOrEarthColor(int activeColor) {
        if (lockedPreview) {
            return 0xFF64748B;
        }
        int nightMask = getResources().getConfiguration().uiMode
                & android.content.res.Configuration.UI_MODE_NIGHT_MASK;
        if (nightMask != android.content.res.Configuration.UI_MODE_NIGHT_YES) {
            return activeColor;
        }
        int a = (activeColor >>> 24) & 0xFF;
        int r = (activeColor >>> 16) & 0xFF;
        int g = (activeColor >>> 8) & 0xFF;
        int b = activeColor & 0xFF;
        r = Math.min(255, r + Math.round((235 - r) * 0.30f));
        g = Math.min(255, g + Math.round((215 - g) * 0.28f));
        b = Math.min(255, b + Math.round((195 - b) * 0.25f));
        return (a << 24) | (r << 16) | (g << 8) | b;
    }

    private static int applyAlpha(int rgbColor, float alphaFraction) {
        int a = Math.max(0, Math.min(255, Math.round(alphaFraction * 255f)));
        return (rgbColor & 0x00FFFFFF) | (a << 24);
    }
}
