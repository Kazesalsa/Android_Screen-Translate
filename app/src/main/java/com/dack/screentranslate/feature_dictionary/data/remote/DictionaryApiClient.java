package com.dack.screentranslate.feature_dictionary.data.remote;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.dack.screentranslate.feature_dictionary.domain.tokenizer.WordTokenizer;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.UnsupportedEncodingException;
import java.net.HttpURLConnection;
import java.net.MalformedURLException;
import java.net.URI;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

/**
 * HTTP client gọi Free Dictionary API ({@code https://api.dictionaryapi.dev/api/v2/entries/en/{word}})
 * bằng {@link HttpURLConnection} thuần Java (không thêm dependency ngoài).
 * <p>
 * Hỗ trợ inject {@link HttpTransport} qua constructor để kiểm thử đơn vị (Unit Test) không cần mạng thật.
 */
public class DictionaryApiClient {

    public static final String BASE_URL = "https://api.dictionaryapi.dev/api/v2/entries/en/";
    public static final int CONNECT_TIMEOUT_MS = 5_000;
    public static final int READ_TIMEOUT_MS = 8_000;

    /**
     * Phân loại kết quả tra cứu HTTP để tầng domain quyết định fallback (stemming khi 404 vs degradation khi lỗi mạng).
     */
    public enum LookupOutcome {
        /** Tìm thấy và phân tích thành công dữ liệu từ điển. */
        FOUND,
        /** Không có mục từ tương ứng (HTTP 404 hoặc mảng rỗng). */
        NOT_FOUND,
        /** Lỗi mạng, timeout, HTTP 5xx/429 hoặc dữ liệu JSON hỏng. */
        ERROR
    }

    /**
     * Phản hồi HTTP thô từ lớp vận chuyển mạng {@link HttpTransport}.
     */
    public static final class HttpResponse {
        private final int statusCode;

        @Nullable
        private final String body;

        public HttpResponse(int statusCode, @Nullable String body) {
            this.statusCode = statusCode;
            this.body = body;
        }

        public int getStatusCode() {
            return statusCode;
        }

        @Nullable
        public String getBody() {
            return body;
        }
    }

    /**
     * Giao diện vận chuyển HTTP GET có thể thay thế bằng fake/mock trong Unit Test.
     */
    public interface HttpTransport {
        @NonNull
        HttpResponse get(@NonNull String url, int connectTimeoutMs, int readTimeoutMs) throws IOException;
    }

    /**
     * Kết quả tra cứu bất biến trả về từ {@link #fetchWord(String)}.
     */
    public static final class ApiResult {

        @NonNull
        private final LookupOutcome outcome;

        @Nullable
        private final DictionaryEntryDto entry;

        @Nullable
        private final Exception error;

        private ApiResult(@NonNull LookupOutcome outcome,
                          @Nullable DictionaryEntryDto entry,
                          @Nullable Exception error) {
            this.outcome = Objects.requireNonNull(outcome, "outcome must not be null");
            this.entry = entry;
            this.error = error;
        }

        @NonNull
        public static ApiResult found(@NonNull DictionaryEntryDto entry) {
            Objects.requireNonNull(entry, "entry must not be null");
            return new ApiResult(LookupOutcome.FOUND, entry, null);
        }

        @NonNull
        public static ApiResult notFound() {
            return new ApiResult(LookupOutcome.NOT_FOUND, null, null);
        }

        @NonNull
        public static ApiResult error(@NonNull Exception error) {
            Objects.requireNonNull(error, "error must not be null");
            return new ApiResult(LookupOutcome.ERROR, null, error);
        }

        @NonNull
        public LookupOutcome getOutcome() {
            return outcome;
        }

        @Nullable
        public DictionaryEntryDto getEntry() {
            return entry;
        }

        @Nullable
        public Exception getError() {
            return error;
        }

        public boolean isFound() {
            return outcome == LookupOutcome.FOUND && entry != null;
        }
    }

    @NonNull
    private final String baseUrl;

    @NonNull
    private final HttpTransport transport;

    private final int connectTimeoutMs;
    private final int readTimeoutMs;

    public DictionaryApiClient() {
        this(BASE_URL, new DefaultHttpTransport(), CONNECT_TIMEOUT_MS, READ_TIMEOUT_MS);
    }

    public DictionaryApiClient(@NonNull HttpTransport transport) {
        this(BASE_URL, transport, CONNECT_TIMEOUT_MS, READ_TIMEOUT_MS);
    }

    public DictionaryApiClient(@NonNull String baseUrl,
                               @NonNull HttpTransport transport,
                               int connectTimeoutMs,
                               int readTimeoutMs) {
        this.baseUrl = Objects.requireNonNull(baseUrl, "baseUrl must not be null");
        this.transport = Objects.requireNonNull(transport, "transport must not be null");
        this.connectTimeoutMs = connectTimeoutMs > 0 ? connectTimeoutMs : CONNECT_TIMEOUT_MS;
        this.readTimeoutMs = readTimeoutMs > 0 ? readTimeoutMs : READ_TIMEOUT_MS;
    }

    /**
     * Tra cứu đồng bộ một từ tiếng Anh từ Free Dictionary API.
     * Cần được gọi trên luồng nền (ví dụ {@code AppExecutors.networkIO()}).
     */
    @NonNull
    public ApiResult fetchWord(@Nullable String word) {
        String normalized = WordTokenizer.normalizeWord(word);
        if (normalized.isEmpty()) {
            return ApiResult.notFound();
        }

        String requestUrl = buildRequestUrl(baseUrl, normalized);
        HttpResponse response;
        try {
            response = transport.get(requestUrl, connectTimeoutMs, readTimeoutMs);
        } catch (IOException e) {
            return ApiResult.error(e);
        } catch (RuntimeException e) {
            return ApiResult.error(e);
        }

        int statusCode = response.getStatusCode();
        if (statusCode == HttpURLConnection.HTTP_NOT_FOUND) {
            return ApiResult.notFound();
        }

        if (statusCode >= 200 && statusCode < 300) {
            String body = response.getBody();
            DictionaryEntryDto parsed = DictionaryApiParser.parseApiResponse(body);
            if (parsed != null) {
                return ApiResult.found(parsed);
            }
            if (isEmptyJsonArray(body)) {
                return ApiResult.notFound();
            }
            return ApiResult.error(new IOException("Invalid dictionary API response for word: " + normalized));
        }

        return ApiResult.error(new IOException("Dictionary API returned HTTP " + statusCode + " for word: " + normalized));
    }

    /**
     * Ghép URL chuẩn RFC 3986 path segment (mã hóa UTF-8 và đổi {@code +} thành {@code %20}).
     */
    @NonNull
    public static String buildRequestUrl(@NonNull String baseUrl, @NonNull String normalizedWord) {
        String encoded;
        try {
            // Dùng overload (String, String) thay vì (String, Charset) để tương thích Android minSdk 26
            encoded = URLEncoder.encode(normalizedWord, StandardCharsets.UTF_8.name())
                    .replace("+", "%20");
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException("UTF-8 encoding is unavailable", e);
        }
        return baseUrl + encoded;
    }

    /**
     * Kiểm tra chuỗi JSON có phải mảng rỗng {@code []} (kể cả khi có khoảng trắng bên trong như {@code [ ]}).
     */
    private static boolean isEmptyJsonArray(@Nullable String body) {
        if (body == null) {
            return false;
        }
        String trimmed = body.trim();
        if (trimmed.length() < 2
                || trimmed.charAt(0) != '['
                || trimmed.charAt(trimmed.length() - 1) != ']') {
            return false;
        }
        for (int i = 1; i < trimmed.length() - 1; i++) {
            char ch = trimmed.charAt(i);
            if (ch != ' ' && ch != '\t' && ch != '\r' && ch != '\n') {
                return false;
            }
        }
        return true;
    }

    /**
     * Triển khai {@link HttpTransport} mặc định dựa trên {@link HttpURLConnection}.
     */
    private static final class DefaultHttpTransport implements HttpTransport {

        @NonNull
        @Override
        public HttpResponse get(@NonNull String url, int connectTimeoutMs, int readTimeoutMs) throws IOException {
            HttpURLConnection connection = null;
            try {
                URL targetUrl;
                try {
                    targetUrl = URI.create(url).toURL();
                } catch (IllegalArgumentException e) {
                    throw new MalformedURLException(e.getMessage());
                }
                connection = (HttpURLConnection) targetUrl.openConnection();
                connection.setRequestMethod("GET");
                connection.setConnectTimeout(connectTimeoutMs);
                connection.setReadTimeout(readTimeoutMs);
                connection.setInstanceFollowRedirects(true);
                connection.setRequestProperty("Accept", "application/json");
                connection.setRequestProperty("User-Agent", "ScreenTranslateAndroid/1.0");

                int statusCode = connection.getResponseCode();
                InputStream stream = (statusCode >= 200 && statusCode < 400)
                        ? connection.getInputStream()
                        : connection.getErrorStream();
                String body = readStream(stream);
                return new HttpResponse(statusCode, body);
            } finally {
                if (connection != null) {
                    connection.disconnect();
                }
            }
        }

        @Nullable
        private static String readStream(@Nullable InputStream stream) throws IOException {
            if (stream == null) {
                return null;
            }
            StringBuilder sb = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                char[] buffer = new char[2048];
                int read;
                while ((read = reader.read(buffer)) != -1) {
                    sb.append(buffer, 0, read);
                }
            }
            return sb.toString();
        }
    }
}
