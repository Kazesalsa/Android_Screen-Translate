package com.dack.screentranslate.common;

import android.app.Activity;
import android.app.Application;
import android.os.Bundle;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.dack.screentranslate.common.utils.PrefsManager;
import com.dack.screentranslate.feature_dictionary.DictionaryModule;
import com.dack.screentranslate.feature_overlay.service.ScreenTranslateService;
import com.dack.screentranslate.feature_pro_ml.ml.MlKitTranslateManager;

/**
 * Application toàn cục của Screen Translate:
 * <ul>
 *     <li>Áp dụng ngay chế độ Sáng/Tối người dùng đã lưu ngay khi khởi động tiến trình.</li>
 *     <li>Cung cấp một {@link MlKitTranslateManager} cấp Application cho {@link DictionaryModule} để
 *         tra cứu từ trên Overlay vẫn dịch offline mượt mà ngay cả khi {@code MainActivity} đã đóng.</li>
 *     <li>Đếm chính xác số Activity đang hiển thị ({@code startedCount}) trên toàn bộ 9 màn hình của app
 *         để tạm ẩn lớp dịch màn hình và ngăn Auto-Translate/Phụ đề tự chụp đè lên chính giao diện app.</li>
 * </ul>
 */
public class ScreenTranslateApp extends Application {

    private MlKitTranslateManager appWordTranslator;
    private int startedActivityCount = 0;

    @Override
    public void onCreate() {
        super.onCreate();
        PrefsManager.getInstance(this).applySavedTheme();

        appWordTranslator = new MlKitTranslateManager();
        DictionaryModule.getInstance(this).registerWordTranslator(appWordTranslator);

        registerActivityLifecycleCallbacks(new ActivityLifecycleCallbacks() {
            @Override
            public void onActivityCreated(@NonNull Activity activity, @Nullable Bundle savedInstanceState) {
            }

            @Override
            public void onActivityStarted(@NonNull Activity activity) {
                boolean wasInBackground = startedActivityCount == 0;
                startedActivityCount++;
                if (wasInBackground) {
                    ScreenTranslateService.notifyAppVisibility(ScreenTranslateApp.this, true);
                }
            }

            @Override
            public void onActivityResumed(@NonNull Activity activity) {
            }

            @Override
            public void onActivityPaused(@NonNull Activity activity) {
            }

            @Override
            public void onActivityStopped(@NonNull Activity activity) {
                startedActivityCount = Math.max(0, startedActivityCount - 1);
                if (startedActivityCount == 0 && !activity.isChangingConfigurations()) {
                    ScreenTranslateService.notifyAppVisibility(ScreenTranslateApp.this, false);
                }
            }

            @Override
            public void onActivitySaveInstanceState(@NonNull Activity activity, @NonNull Bundle outState) {
            }

            @Override
            public void onActivityDestroyed(@NonNull Activity activity) {
            }
        });
    }
}
