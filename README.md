# Android Screen Translate & Anki Vocabulary

Đồ án cuối kỳ Lập trình Di động trên Android Studio (Java + XML).

## Chức năng chính
1. **Dịch màn hình trực tiếp (Overlay Screen Translation):** Nút nổi bên cạnh (dịch vùng chọn / cả màn hình) và chế độ tự động dịch toàn màn hình bằng ML Kit OCR + On-device Translate.
2. **Lưu từ mới & Từ điển cá nhân:** Chạm từ mới khi đang đọc/dịch để lưu vào từ điển (Room DB), kèm câu ngữ cảnh và bộ thẻ.
3. **Học từ vựng kiểu Anki (SRS):** Flashcard kết hợp thuật toán lặp lại ngắt quãng SM-2 (Quên / Khó / Tốt / Dễ), phát âm Text-to-Speech và nhắc ôn tập hằng ngày.
4. **Tài khoản & Gói Pro (Freemium):** Free mặc định dịch Tiếng Anh → Tiếng Việt; nâng cấp Pro (Firebase Auth/Firestore) để mở khóa nhiều ngôn ngữ khác (Nhật, Hàn, Trung, Pháp...).

## Phân chia thư mục cho 4 thành viên (chống conflict Git)

| Thư mục (`app/src/main/java/com/dack/screentranslate/`) | Phụ trách | Phạm vi |
| :--- | :--- | :--- |
| `common/` | **Dùng chung** | Interface giao tiếp giữa 2 nhóm, `MainActivity` 4 tab, tiện ích chung |
| `feature_overlay/` | **Nhóm A — TV1** | ForegroundService, MediaProjection, nút nổi, dịch vùng chọn, vẽ đè bản dịch, Auto-Translate |
| `feature_pro_ml/` | **Nhóm A — TV2** | ML Kit OCR/Translate đa ngôn ngữ, Firebase Auth, quản lý Free/Pro, Nâng cấp Pro, Tab Trang chủ |
| `feature_dictionary/` | **Nhóm B — TV3** | Room DB (Entity/DAO/Repository), popup tách & lưu từ nhanh, Tab Từ điển, Lịch sử dịch |
| `feature_anki/` | **Nhóm B — TV4** | Thuật toán SM-2, Tab Học Anki, Flashcard lật thẻ, TTS phát âm, nhắc ôn tập |

## Quy ước đặt tên file XML trong `app/src/main/res/`
*(Android không cho phép tạo thư mục con trong `res/layout/` và không cho đặt file `.md` trong `res/`, nên đặt tên theo tiền tố để không đụng nhau)*
- **Chung:** `common_*.xml` · `res/values/strings_common.xml`
- **TV1 (Overlay):** `overlay_*.xml` · `res/values/strings_overlay.xml`
- **TV2 (ML Kit & Pro):** `home_*.xml`, `auth_*.xml`, `pro_*.xml` · `res/values/strings_pro.xml`
- **TV3 (Từ điển):** `dict_*.xml` · `res/values/strings_dict.xml`
- **TV4 (Học Anki):** `anki_*.xml` · `res/values/strings_anki.xml`
