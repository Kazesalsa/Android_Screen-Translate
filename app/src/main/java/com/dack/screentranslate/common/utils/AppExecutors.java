package com.dack.screentranslate.common.utils;

import android.os.Handler;
import android.os.Looper;

import androidx.annotation.NonNull;

import java.util.Objects;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Bộ quản lý Thread Pool toàn cục cho ứng dụng (Singleton thread-safe).
 * <p>
 * Cung cấp 3 nhóm {@link Executor} tách biệt:
 * <ul>
 *     <li>{@link #diskIO()}: Single-thread executor cho các thao tác đọc/ghi Room DB tuần tự.</li>
 *     <li>{@link #networkIO()}: Fixed thread pool (3 luồng) cho Dictionary API &amp; đồng bộ mạng.</li>
 *     <li>{@link #mainThread()}: Chuyển kết quả về Main UI Thread qua {@link Handler}.</li>
 * </ul>
 * Hỗ trợ constructor công khai để Unit Test có thể inject synchronous {@link Executor}.
 */
public class AppExecutors {

    private static final int NETWORK_THREAD_COUNT = 3;

    private static volatile AppExecutors instance;

    @NonNull
    private final Executor diskIO;

    @NonNull
    private final Executor networkIO;

    @NonNull
    private final Executor mainThread;

    /**
     * Constructor công khai cho phép inject các {@link Executor} tùy chỉnh (ví dụ trong Unit Test).
     */
    public AppExecutors(@NonNull Executor diskIO,
                        @NonNull Executor networkIO,
                        @NonNull Executor mainThread) {
        this.diskIO = Objects.requireNonNull(diskIO, "diskIO executor must not be null");
        this.networkIO = Objects.requireNonNull(networkIO, "networkIO executor must not be null");
        this.mainThread = Objects.requireNonNull(mainThread, "mainThread executor must not be null");
    }

    /**
     * Lấy Singleton instance mặc định dùng cho môi trường Android runtime (double-checked locking).
     */
    @NonNull
    public static AppExecutors getInstance() {
        if (instance == null) {
            synchronized (AppExecutors.class) {
                if (instance == null) {
                    Executor disk = Executors.newSingleThreadExecutor(
                            new NamedThreadFactory("AppExecutors-DiskIO")
                    );
                    Executor network = Executors.newFixedThreadPool(
                            NETWORK_THREAD_COUNT,
                            new NamedThreadFactory("AppExecutors-NetworkIO")
                    );
                    instance = new AppExecutors(disk, network, new MainThreadExecutor());
                }
            }
        }
        return instance;
    }

    /**
     * Tạo instance chạy đồng bộ trên luồng hiện tại, tiện lợi cho Unit Test JVM.
     */
    @NonNull
    public static AppExecutors immediate() {
        Executor direct = Runnable::run;
        return new AppExecutors(direct, direct, direct);
    }

    @NonNull
    public Executor diskIO() {
        return diskIO;
    }

    @NonNull
    public Executor networkIO() {
        return networkIO;
    }

    @NonNull
    public Executor mainThread() {
        return mainThread;
    }

    private static final class MainThreadExecutor implements Executor {
        private final Handler mainThreadHandler = new Handler(Looper.getMainLooper());

        @Override
        public void execute(@NonNull Runnable command) {
            Objects.requireNonNull(command, "command must not be null");
            mainThreadHandler.post(command);
        }
    }

    private static final class NamedThreadFactory implements ThreadFactory {
        private final String prefix;
        private final AtomicInteger threadNumber = new AtomicInteger(1);

        NamedThreadFactory(@NonNull String prefix) {
            this.prefix = prefix;
        }

        @Override
        public Thread newThread(@NonNull Runnable runnable) {
            Thread thread = new Thread(runnable, prefix + "-" + threadNumber.getAndIncrement());
            thread.setDaemon(false);
            return thread;
        }
    }
}
