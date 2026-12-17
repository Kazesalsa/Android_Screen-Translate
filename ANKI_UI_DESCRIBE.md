# Đặc tả Giao diện & Chức năng Module Anki (`feature_anki`)

Tài liệu này mô tả đầy đủ cấu trúc màn hình, danh sách chức năng, luồng tương tác, dữ liệu hiển thị, quy tắc kiểm tra hợp lệ (validation) và ánh xạ trực tiếp tới tầng Backend (`AnkiBackendFacade`, `AnkiTtsManager`) cho module **Học từ vựng Anki (SRS)**.

> **Phạm vi tài liệu:** Chỉ mô tả kiến trúc thông tin, chức năng, luồng nghiệp vụ và trạng thái dữ liệu. Toàn bộ phần thẩm mỹ (màu sắc, font chữ, kích thước, bo góc, hiệu ứng, icon) do bộ phận Frontend tự quyết định.

---

## 1. Kiến trúc tổng thể & Định vị trong ứng dụng

Trong ứng dụng hoàn chỉnh (`MainActivity` gồm 4 tab ở thanh điều hướng đáy / footer), toàn bộ tính năng Anki nằm trong **1 tab duy nhất** (`StudyFragment` — màn hình **Anki Hub**).

Màn hình **Anki Hub** đóng vai trò bảng điều khiển trung tâm, gom toàn bộ các chức năng con thành **lưới 2 cột gồm 6 ô chức năng** (theo bố cục 3 hàng × 2 cột), phía trên có khu vực tổng quan nhanh tiến độ trong ngày. Khi người dùng chạm vào từng ô, ứng dụng điều hướng sang màn hình con (hoặc mở BottomSheet/Dialog) tương ứng.

```text
MainActivity (Footer 4 Tab)
 └── Tab Anki: StudyFragment (Màn hình Anki Hub - 1 màn hình trung tâm)
      ├── [Khu vực tổng quan đầu màn hình] Tổng số thẻ cần học hôm nay + Chọn nhanh Deck gần nhất
      └── [Lưới 6 ô chức năng (2 cột × 3 hàng)]
           ├── Ô 1: Học từ vựng (Ôn tập SRS)      ──► Màn hình chọn Deck / FlashcardSessionActivity
           ├── Ô 2: Quản lý bộ thẻ (Decks)         ──► Màn hình danh sách cây Deck + Dialog Thêm/Sửa Deck
           ├── Ô 3: Quản lý từ & thẻ (Notes/Cards) ──► Màn hình duyệt Note & Card + Dialog Sửa Note
           ├── Ô 4: Thêm từ nhanh (Quick Add)      ──► Dialog / Màn hình thêm Note + sinh Card ngay
           ├── Ô 5: Quản lý cờ (Flags)             ──► Màn hình danh sách Cờ + Xem thẻ theo Cờ + Dialog Thêm/Sửa Cờ
           └── Ô 6: Cài đặt học & Nhắc nhở         ──► Màn hình Giới hạn học mỗi ngày & Cấu hình thông báo
```

---

## 2. Màn hình trung tâm: Anki Hub (`StudyFragment`)

### 2.1. Dữ liệu tải khi mở màn hình
1. Lấy `userId` của người dùng đang đăng nhập (từ Firebase Auth / session hiện tại).
2. Gọi song song:
   - `AnkiBackendFacade.getInstance().getUserById(userId, ...)` → lấy `dailyNewLimit`, `dailyReviewLimit`.
   - `AnkiBackendFacade.getInstance().getDecksByUser(userId, ...)` → lấy danh sách bộ thẻ.
   - `AnkiBackendFacade.getInstance().getFlagsByUser(userId, ...)` → lấy danh sách cờ (lưu cache chia sẻ cho các màn hình con).
3. Sau khi có danh sách `Deck`, gọi `getStudyStatsForDecks(userDecks, ...)` để lấy `Map<String, DeckStudyStats>` (tổng hợp sẵn số thẻ `New`, `Due`, `Total` cho từng Deck và toàn bộ Sub-deck con).

### 2.2. Thành phần trên màn hình Anki Hub

#### A. Khu vực tổng quan nhanh (đầu màn hình)
- Hiển thị tổng hợp từ tất cả các bộ thẻ gốc (`parentDeckId == null`):
  - Tổng số thẻ mới (`newCount`).
  - Tổng số thẻ đến hạn ôn hôm nay (`relearningDueCount + reviewDueCount`).
  - Hạn mức học hôm nay của người dùng (`dailyNewLimit` / `dailyReviewLimit`).
- Nút làm mới dữ liệu (hoặc hỗ trợ kéo để tải lại — Pull-to-Refresh).

#### B. Lưới 6 ô chức năng (2 cột × 3 hàng)
Mỗi ô hiển thị: **Tên chức năng**, **mô tả ngắn / chỉ số tóm tắt trực tiếp** (badge số liệu), và hành động khi chạm:

| Vị trí | Tên ô chức năng | Chỉ số tóm tắt trên ô | Hành động khi chạm |
| :---: | :--- | :--- | :--- |
| **Ô 1** | **Học từ vựng** | Số thẻ sẵn sàng học hôm nay (`totalStudyReady`) | Nếu đã có Deck chọn gần nhất: mở tùy chọn học nhanh hoặc mở danh sách chọn Deck để vào `FlashcardSessionActivity` |
| **Ô 2** | **Quản lý bộ thẻ** | Tổng số bộ thẻ hiện có | Mở màn hình **Quản lý bộ thẻ (Decks)** |
| **Ô 3** | **Quản lý từ & thẻ** | Tổng số thẻ trong kho (`totalCount`) | Mở màn hình **Quản lý từ & thẻ (Notes & Cards)** |
| **Ô 4** | **Thêm từ mới** | Phím tắt thêm nhanh | Mở thẳng **Form thêm Note + sinh Card** (cho chọn Deck đích ngay trong form) |
| **Ô 5** | **Quản lý cờ** | Số lượng cờ hiện có | Mở màn hình **Quản lý cờ (Flags)** |
| **Ô 6** | **Cài đặt & Nhắc học** | Hạn mức ngày hiện tại & trạng thái nhắc nhở | Mở màn hình **Cài đặt học & Nhắc ôn tập** |

### 2.3. Trạng thái màn hình Hub
- **Loading:** Hiển thị trạng thái đang tải khi lấy thống kê lần đầu.
- **Chưa có bộ thẻ nào:** Vẫn hiển thị đủ 6 ô; chạm Ô 1 (Học từ) hoặc Ô 4 (Thêm từ) sẽ nhắc người dùng tạo bộ thẻ đầu tiên hoặc mở thẳng dialog tạo Deck.
- **Lỗi tải dữ liệu:** Hiển thị thông báo lỗi và nút thử lại.

---

## 3. Chi tiết từng chức năng con

### Chức năng 1: Học từ vựng (`FlashcardSessionActivity` / `ui/study/`)

#### 3.1. Khởi tạo phiên học
- **Đầu vào:** `deckId` được chọn, `includeSubDecks` (mặc định `true` — học gộp cả bộ thẻ con), `dailyNewLimit` và `dailyReviewLimit` lấy từ `User`.
- **Chuỗi gọi Backend:**
  1. Gọi `getStudyQueue(deckId, dailyNewLimit, dailyReviewLimit, includeSubDecks, callback)` → trả về `List<Card>` đã tự động:
     - Loại bỏ các thẻ bị tạm ẩn (`isSuspended == true`).
     - Trừ số thẻ đã ôn/đã học mới kể từ `00:00` hôm nay vào hạn mức ngày.
     - Ưu tiên theo thứ tự: (1) `RELEARNING` với `interval == 0` cần ôn lại ngay → (2) `RELEARNING` đến hạn → (3) `REVIEW` đến hạn → (4) `NEW` trong hạn mức ngày.
  2. Từ `List<Card>` nhận được, gom danh sách các `deckId` duy nhất và gọi `getNotesByDecks(deckIds, callback)` để lập bảng tra cứu `noteId -> Note`.
  3. Khởi tạo `AnkiTtsManager(context)` (và bắt buộc gọi `shutdown()` khi thoát màn hình).

#### 3.2. Thành phần giao diện phiên học
- **Thanh tiến độ phiên học:**
  - Nút quay lại / đóng phiên học.
  - Bộ đếm số thẻ còn lại (`Remaining: X`) và thanh tiến độ (`đã hoàn thành / tổng số thẻ ban đầu`).
- **Thông tin ngữ cảnh trên thẻ (Header của thẻ):**
  - Nhãn chiều học (`cardType`: `FRONT_TO_BACK`, `BACK_TO_FRONT`, `LISTENING`).
  - Nhãn trạng thái hiện tại (`status`: `NEW`, `RELEARNING`, `REVIEW`) và chu kỳ hiện tại (`interval` ngày).
  - Nút **Phát âm (TTS)**: chạm để gọi `ttsManager.speak(note.getWord())`.
  - Nút **Gắn/Gỡ Cờ**: hiển thị trạng thái cờ hiện tại (`flagId` ánh xạ sang `Flag.colorCode` & `Flag.name`); chạm để mở danh sách chọn nhanh cờ của user + tùy chọn `"Gỡ cờ"` → gọi `assignFlagToCard(cardId, flagId, ...)`.
  - Menu phụ (tùy chọn): **Tạm ẩn thẻ này** (`toggleSuspendCard(cardId, true, ...)` rồi bỏ thẻ khỏi hàng đợi hiện tại).

#### 3.3. Luồng học thống nhất 3 bước trên mỗi thẻ

**Bước 1 — Mặt trước & Nhập đáp án (Trước khi lật thẻ):**
- Nội dung hiển thị ở Mặt trước phụ thuộc vào `card.getCardType()`:
  - `FRONT_TO_BACK`: Hiển thị `word`, `phonetic` (nếu có), `partOfSpeech` (nếu có). Người dùng nhập **nghĩa (`meaning`)**.
  - `BACK_TO_FRONT`: Hiển thị `meaning`. Người dùng nhập **từ vựng (`word`)**.
  - `LISTENING`: Tự động gọi `ttsManager.speak(note.getWord())` khi thẻ xuất hiện; hiển thị nút nghe lại (và `phonetic` nếu muốn gợi ý). Người dùng nhập **từ vựng (`word`)**.
- Khu vực thao tác bước 1:
  - Ô nhập liệu đáp án (tắt tự động sửa chính tả / gợi ý bàn phím để không lộ đáp án; hỗ trợ phím `Done` trên bàn phím).
  - Nút **Kiểm tra (`Check`)**: gọi `evaluateTypedAnswer(card, note, userInput)` (chưa lưu Firestore).
  - Nút **Bỏ qua (`Skip`)** (hoặc chạm vào thẻ để lật nhanh): gọi `createSkippedEvaluation(card, note)` — mặc định tính là **đúng 100% (`0%` lỗi)**, không bắt buộc nhập chữ.

**Bước 2 — Lật thẻ, hiển thị kết quả so sánh & 4 nút độ khó:**
- Ẩn ô nhập liệu và 2 nút `Check / Skip`; lật thẻ hiển thị Mặt sau.
- **Khu vực kết quả chấm đáp án (`TypedAnswerEvaluation`):**
  - Nếu người dùng chọn **Skip** (`eval.isSkipped() == true`): hiển thị thông báo đã bỏ qua (tính đúng 0% lỗi) và đáp án chuẩn (`eval.getExpectedAnswer()`).
  - Nếu người dùng chọn **Check**: hiển thị so sánh trực quan 2 dòng dựa trên dữ liệu từ `TypedAnswerEvaluation`:
    - **Dòng trên (bài nhập đã căn vị trí):** Duyệt theo `expectedGraphemes` và `matchedPositions`:
      - Vị trí `matchedPositions[i] == true`: hiển thị ký tự đó ở trạng thái **khớp đúng**.
      - Vị trí `matchedPositions[i] == false`: hiển thị dấu `-` ở trạng thái **thiếu/sai vị trí**.
      - Cuối dòng nối thêm toàn bộ `wrongTypedGraphemes` ở trạng thái **ký tự gõ sai/dư**.
    - **Mũi tên phân cách** (`↓`).
    - **Dòng dưới (đáp án chuẩn):** Hiển thị từng ký tự trong `expectedGraphemes` với 2 trạng thái **khớp đúng** (`true`) và **bị thiếu/sai** (`false`).
    - **Tóm tắt đánh giá:**
      - Nếu `eval.isExactMatch()`: báo chính xác `0%` lỗi.
      - Nếu có lỗi: hiển thị `wrongChars / totalExpectedChars`, phần trăm lỗi (`eval.getErrorPercentage()%`) và khoảng mức độ (`eval.getSeverityTier().getRangeLabel()` — thuộc 7 mức: `0%`, `1%–10%`, `10%–30%`, `30%–50%`, `50%–70%`, `70%–90%`, `90%–100%`).
      - *Lưu ý kỹ thuật đã có sẵn ở Backend:* Tiếng Việt có dấu (NFC/NFD) được đếm mỗi chữ kèm dấu là đúng 1 ký tự; chiều `FRONT_TO_BACK` tự tách nhiều nghĩa theo `,` `;` `/` và chọn phương án khớp tốt nhất.
- **Nội dung đầy đủ ở Mặt sau:**
  - `word`, `phonetic`, `partOfSpeech`, `meaning`, `exampleSentence` (nếu có), `exampleMeaning` (nếu có), ảnh minh họa `imageUrl` (nếu có), phát âm `audioUrl` / TTS.
- **4 nút chọn độ khó xuất hiện bên dưới thẻ:**
  - Trước khi hiển thị, gọi `previewNextIntervalDays(card, evaluation, difficulty)` cho cả 4 mức để hiển thị trước chính xác số ngày đến hạn trên từng nút:
    1. **Again** (`previewNextIntervalDays(..., AGAIN)` → luôn `0d`)
    2. **Hard** (`previewNextIntervalDays(..., HARD)`)
    3. **Medium** (`previewNextIntervalDays(..., MEDIUM)`)
    4. **Easy** (`previewNextIntervalDays(..., EASY)`)

**Bước 3 — Chốt đánh giá, tính ngày đến hạn & lưu Firestore:**
- Khi người dùng bấm 1 trong 4 nút độ khó:
  - Khóa tạm 4 nút tránh bấm đúp.
  - Gọi `submitStudyReview(card, evaluation, selectedDifficulty, callback)`.
  - Nếu thành công (`TypedReviewResult`):
    - Lấy thẻ ra khỏi đầu hàng đợi.
    - Nếu `updatedCard.getInterval() == 0` (chọn `Again` hoặc tỉ lệ sai `> 90%`): **đẩy thẻ về cuối hàng đợi phiên học hiện tại** để người dùng ôn lại ngay trong phiên.
    - Nếu `updatedCard.getInterval() > 0`: tăng số thẻ hoàn thành, tự động chuyển sang thẻ tiếp theo và reset về Bước 1.
  - Nếu lỗi mạng/Firestore (`onError`): Backend tự động rollback trạng thái `Card` về trước khi chấm; UI mở lại 4 nút và hiển thị thông báo lỗi để người dùng bấm thử lại.

#### 3.4. Trạng thái kết thúc / rỗng
- Khi hàng đợi hết thẻ: hiển thị màn hình hoàn thành phiên học (tổng số thẻ đã ôn trong phiên), kèm nút **Tải lại hàng đợi** và **Quay về Anki Hub**.

---

### Chức năng 2: Quản lý bộ thẻ (`ui/deck/`)

#### 3.5. Danh sách cây bộ thẻ
- **Nguồn dữ liệu:** `getDecksByUser(userId, ...)` + `getStudyStatsForDecks(decks, ...)`.
- **Hiển thị phân cấp:** Dựng cấu trúc cây từ `parentDeckId` (Deck gốc ở cấp 0, các Sub-deck thụt lề theo độ sâu `depth`).
- **Thông tin trên mỗi mục Deck:**
  - Tên bộ thẻ (`name`) và mô tả (`description`, ẩn nếu rỗng).
  - Thống kê từ `DeckStudyStats` (đã cộng gộp toàn bộ Sub-deck con): số thẻ **Mới (`newCount`)**, số thẻ **Cần ôn (`dueReviewTotal`)**, tổng số thẻ (`totalCount`).
  - Các hành động trực tiếp trên từng Deck:
    - **Học ngay:** Chuyển thẳng sang Chức năng 1 (`FlashcardSessionActivity`) với `deckId` này.
    - **Xem từ vựng:** Chuyển sang Chức năng 3 (lọc sẵn theo `deckId` này).
    - **Sửa Deck:** Mở Dialog Sửa Deck.
    - **Xóa Deck:** Mở hộp thoại xác nhận (cảnh báo sẽ xóa toàn bộ Sub-deck, Note và Card bên trong) → gọi `deleteDeck(deckId, ...)`.
- **Nút Thêm mới (`+`):** Mở Dialog Tạo Deck.

#### 3.6. Dialog Tạo / Sửa bộ thẻ
- **Các trường nhập:**
  - `name` (Bắt buộc, không rỗng).
  - `description` (Tùy chọn).
  - `parentDeckId` (Dropdown chọn `"Không có (Bộ thẻ gốc)"` hoặc 1 Deck hiện có; khi sửa, ẩn chính Deck đang sửa khỏi danh sách chọn cha).
- **Gọi Backend:** `createDeck(deck, ...)` hoặc `updateDeck(deck, ...)` (Backend đã kiểm tra quyền sở hữu và chặn tạo vòng lặp cây cha-con).

---

### Chức năng 3: Quản lý từ & thẻ (`ui/card_manage/`)

#### 3.7. Bộ lọc & Thanh điều khiển đầu màn hình
- **Bộ chọn Deck:** Dropdown chọn bộ thẻ đang xem (`getDecksByUser`).
- **Bộ lọc theo Cờ (`Flag`):** Dropdown hoặc danh sách tùy chọn (`"Tất cả"` hoặc chọn 1 `Flag` cụ thể).
  - Xem theo Deck + lọc Flag tại chỗ, hoặc xem toàn bộ thẻ gắn 1 cờ xuyên các Deck bằng `getCardsByFlag(flagId, ...)`.
- **Ô tìm kiếm cục bộ (tùy chọn):** Lọc nhanh theo `word` hoặc `meaning` trên danh sách đã tải.
- **Nút Thêm từ mới (`+`):** Mở Form Thêm Note (dùng chung với Chức năng 4).

#### 3.8. Danh sách `Note` và các `Card` sinh ra
- **Nguồn dữ liệu:** `getNotesByDeck(deckId, ...)` kết hợp `getCardsByDeck(deckId, ...)` và nhóm theo `noteId`.
- **Thông tin trên mỗi mục `Note`:**
  - `word`, `phonetic`, `partOfSpeech`, `meaning`, `exampleSentence` (nếu có).
  - Nút **Phát âm** (`AnkiTtsManager.speak(note.getWord())`).
  - Nút **Sửa Note** → mở Form Sửa Note (`updateNote`).
  - Nút **Xóa Note** → xác nhận xóa cascade (cảnh báo xóa cả các thẻ học sinh từ Note này) → gọi `deleteNoteCascade(noteId, ...)`.
- **Danh sách `Card` con thuộc `Note` đó:**
  - Mỗi thẻ hiển thị: chiều học (`cardType`), trạng thái (`status`), chu kỳ (`interval`), ngày đến hạn (`dueDate`).
  - Nút **Gắn / Gỡ Cờ**: mở danh sách cờ → gọi `assignFlagToCard(cardId, flagIdOrNull, ...)`.
  - Công tắc **Tạm ẩn (`isSuspended`)**: gạt bật/tắt gọi trực tiếp `toggleSuspendCard(cardId, isSuspended, ...)`; nếu lỗi phải tự gạt trả lại trạng thái cũ.

---

### Chức năng 4: Thêm từ nhanh (Quick Add Note)

Mở trực tiếp từ **Ô 4** trên Anki Hub hoặc từ nút `+` trong màn hình Quản lý từ & thẻ.

- **Các trường nhập:**
  - **Bộ thẻ đích (`deckId`):** Bắt buộc chọn 1 Deck (nếu mở từ trong 1 Deck thì chọn sẵn Deck đó).
  - **Từ vựng (`word`):** Bắt buộc.
  - **Phiên âm (`phonetic`):** Tùy chọn.
  - **Từ loại (`partOfSpeech`):** Tùy chọn (noun, verb, adj, adv...).
  - **Nghĩa (`meaning`):** Bắt buộc (có thể nhập nhiều nghĩa cách nhau bằng `,` hoặc `;`).
  - **Câu ví dụ (`exampleSentence`)** & **Nghĩa câu ví dụ (`exampleMeaning`):** Tùy chọn.
  - **Đường dẫn âm thanh (`audioUrl`)** & **Hình ảnh (`imageUrl`):** Tùy chọn (ẩn trong phần mở rộng nếu muốn gọn).
  - **Chọn chiều thẻ cần sinh (`List<CardType>`):** Bắt buộc chọn ít nhất 1 trong 3 tùy chọn:
    - `FRONT_TO_BACK` (mặc định chọn sẵn).
    - `BACK_TO_FRONT` (mặc định chọn sẵn).
    - `LISTENING` (tùy chọn).
    *(Khi ở chế độ **Sửa Note**, ẩn phần chọn chiều thẻ và chỉ cập nhật nội dung `Note`).*
- **Gọi Backend:** `createNoteWithCards(note, selectedCardTypes, ...)` — tự động lưu `Note` và sinh đồng thời các `Card` ở trạng thái `NEW` bằng `WriteBatch`.
- **Lưu xong:** Hiển thị thông báo thành công; tùy chọn **"Lưu & Thêm từ tiếp"** hoặc đóng form và cập nhật lại số liệu trên Anki Hub.

---

### Chức năng 5: Quản lý cờ (`ui/flag/`)

#### 3.9. Danh sách Cờ của người dùng
- **Nguồn dữ liệu:** `getFlagsByUser(userId, ...)`.
- **Hiển thị trên mỗi mục Cờ:**
  - Mẫu màu đại diện lấy từ `flag.getColorCode()` (mã Hex `#RRGGBB`).
  - Tên cờ (`name`), mã màu (`colorCode`), mô tả quy ước (`description`, nếu có).
  - Nhãn đánh dấu nếu là cờ mặc định hệ thống (`isSystemDefault == true`).
  - Các hành động:
    - **Chạm vào mục cờ:** Xem danh sách các thẻ đang gắn cờ này (`getCardsByFlag(flagId, ...)`).
    - **Sửa cờ:** Mở Dialog Sửa Cờ.
    - **Xóa cờ:** Hộp thoại xác nhận (thông báo rõ các thẻ đang gắn cờ này sẽ tự động được gỡ cờ về trống — `flag_id = null`) → gọi `deleteFlag(flagId, ...)`.
- **Nút Thêm cờ mới (`+`):** Mở Dialog Tạo Cờ.

#### 3.10. Dialog Tạo / Sửa Cờ
- **Các trường nhập:**
  - `name` (Bắt buộc).
  - `colorCode` (Bắt buộc, đúng định dạng `#RRGGBB` — có thể cung cấp bộ chọn màu nhanh kết hợp ô nhập mã Hex và ô xem trước màu từ `colorCode`).
  - `description` (Tùy chọn).
- **Gọi Backend:** `createFlag(flag, ...)` hoặc `updateFlag(flag, ...)` (Backend tự validate regex `^#[0-9A-Fa-f]{6}$`).

---

### Chức năng 6: Cài đặt học & Nhắc ôn tập

#### 3.11. Hạn mức học hằng ngày
- **Nguồn dữ liệu:** `User` hiện tại (`getUserById(userId, ...)`).
- **Các trường nhập:**
  - Số thẻ mới tối đa mỗi ngày (`dailyNewLimit` — số nguyên `>= 0`, mặc định `20`).
  - Số thẻ ôn tập tối đa mỗi ngày (`dailyReviewLimit` — số nguyên `>= 0`, mặc định `200`).
- **Hành động:** Nút **Lưu cài đặt** → gọi `updateDailyLimits(userId, dailyNewLimit, dailyReviewLimit, ...)` và cập nhật lại `User` trong cache.

#### 3.12. Thông báo nhắc ôn tập hằng ngày (`StudyReminderWorker`)
- **Công tắc Bật / Tắt nhắc ôn tập định kỳ:**
  - Khi bật: kiểm tra và xin quyền `android.permission.POST_NOTIFICATIONS` nếu thiết bị chạy **Android 13 (API 33) trở lên**.
  - Cho phép chọn chu kỳ nhắc (mặc định `12 giờ` hoặc `24 giờ`) → gọi `schedulePeriodicReminder(context, userId, repeatIntervalHours)`.
  - Khi tắt: gọi `cancelPeriodicReminder(context)`.
- **Nút Kiểm tra thông báo ngay (tùy chọn hỗ trợ người dùng):**
  - Xin quyền thông báo nếu chưa cấp → gọi `triggerImmediateReminder(context, userId)`.
  - Có thể lắng nghe `WorkManager.getInstance(context).getWorkInfoByIdLiveData(workId)` để đọc `StudyReminderWorker.KEY_DUE_COUNT` và phản hồi trực tiếp cho người dùng nếu hiện không có thẻ nào đến hạn (`dueCount == 0`).

---

## 4. Bảng ánh xạ nhanh API Backend cho đội Frontend

Toàn bộ màn hình chỉ cần gọi qua một điểm vào duy nhất: **`AnkiBackendFacade.getInstance()`** (kèm **`AnkiTtsManager`** cho phát âm).

| Màn hình / Chức năng | Phương thức Backend cần gọi |
| :--- | :--- |
| **Anki Hub** | `getUserById`, `getDecksByUser`, `getFlagsByUser`, `getStudyStatsForDecks` |
| **Học từ vựng (SRS)** | `getStudyQueue`, `getNotesByDecks`, `evaluateTypedAnswer`, `createSkippedEvaluation`, `previewNextIntervalDays`, `submitStudyReview`, `assignFlagToCard`, `toggleSuspendCard`, `AnkiTtsManager.speak` |
| **Quản lý bộ thẻ** | `getDecksByUser`, `getStudyStatsForDecks`, `createDeck`, `updateDeck`, `deleteDeck` |
| **Quản lý từ & thẻ** | `getNotesByDeck`, `getCardsByDeck`, `getCardsByNote`, `getCardsByFlag`, `updateNote`, `deleteNoteCascade`, `assignFlagToCard`, `toggleSuspendCard`, `AnkiTtsManager.speak` |
| **Thêm từ nhanh** | `getDecksByUser`, `createNoteWithCards` |
| **Quản lý cờ** | `getFlagsByUser`, `createFlag`, `updateFlag`, `deleteFlag`, `getCardsByFlag` |
| **Cài đặt & Nhắc nhở** | `getUserById`, `updateDailyLimits`, `schedulePeriodicReminder`, `cancelPeriodicReminder`, `triggerImmediateReminder` |

---

## 5. Lưu ý bắt buộc cho đội Frontend khi tích hợp

1. **Vòng đời bất đồng bộ (Async Safety):** Mọi lời gọi `DataCallback<T>` đều chạy bất đồng bộ với Firestore; trong `onSuccess` / `onError` của Fragment/Activity cần kiểm tra màn hình còn tồn tại (`isAdded() && binding != null` hoặc `!isFinishing()`) trước khi cập nhật UI.
2. **Chống bấm đúp khi ghi dữ liệu:** Khóa nút hành động (tạo/sửa/xóa/chọn độ khó) trong lúc chờ Firestore trả kết quả và mở lại ở cả `onSuccess` lẫn `onError`.
3. **Đồng bộ dữ liệu khi quay lại Anki Hub:** Khi người dùng quay lại `StudyFragment` sau khi học xong hoặc thêm/xóa Deck, Note, Flag, cần gọi lại `onResume` / refresh để cập nhật đúng số đếm trên 6 ô chức năng.
4. **Giải phóng TTS:** Mọi màn hình khởi tạo `AnkiTtsManager` phải gọi `ttsManager.shutdown()` trong `onDestroy()` / `onDestroyView()` để tránh rò rỉ tài nguyên hệ thống.
5. **Quy ước tên file tài nguyên (theo `README.md`):** Toàn bộ layout/string của module Anki đặt tiền tố `anki_*.xml` và `res/values/strings_anki.xml` để tránh xung đột Git với các thành viên khác.
