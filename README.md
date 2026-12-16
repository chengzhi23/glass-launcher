# Glass Launcher

Launcher Android nhẹ (APK ~1 MB), phong cách kính mờ kiểu iOS/Cutefish.

**Tải APK:** xem mục [Releases](../../releases).

## Có gì

- Màn hình chính: widget, lưới icon theo cài đặt, nhiều trang, dock kính mờ với các app mặc định (Điện thoại, Tin nhắn, Trình duyệt, Máy ảnh).
- Kính mờ thật trên mọi máy Android 8 trở lên: hình nền được làm mờ sẵn một lần ở độ phân giải thấp (như iOS), nên nghiêng máy không phải làm mờ lại.
  Hình nền đứng yên thì không vẽ lại gì.
- Hiệu ứng vào màn hình chính sau khi mở khóa: hình nền nét lại và thu về, icon bay vào theo kiểu sóng (560 ms, nhanh hơn thông số trên canvas).
  Bắt đầu ngay khi launcher hiện lên sau màn khóa, không chờ One UI chạy xong hiệu ứng của nó.
- Màn hình chờ khi vừa cài hoặc cập nhật: hình nền mờ, vòng xoay, chặn chạm cho tới khi app, hình nền và kính mờ đã sẵn sàng (tối đa 8 giây).
- Bấm "Mở" sau khi cài (khi Glass là launcher mặc định) đi thẳng vào màn hình chính, không mở thêm một bản Glass thứ hai.
- Hình nền nghiêng theo máy (parallax). Cảm biến chỉ chạy khi đang ở màn hình chính.
- Icon mọi app được cắt về cùng một kiểu bo góc.
- Mở app có hiệu ứng phóng to từ icon.
- **Chế độ chỉnh** (nhấn giữ app hoặc chỗ trống): icon rung, kéo thả tự do vào ô bất kỳ kể cả dock (tối đa 4); ô cũ để trống, các app khác không dồn, giữ ở mép màn hình để sang trang.
  Nút − trên app: ẩn khỏi màn hình chính hoặc gỡ cài đặt. Nút − trên widget để xóa widget. Có Hoàn tác.
- **Widget** (nút "+ Widget" trong chế độ chỉnh, hoặc Tùy chỉnh › Thêm widget): màn chọn widget như iOS, có tìm kiếm,
  widget nổi bật (chạm là thêm), danh sách theo app; mở một app để vuốt xem từng cỡ rồi bấm Thêm widget.
  - Widget riêng, nền đặc như iOS, 3 cỡ (Nhỏ 2×2, Vừa 4×2, Lớn 4×4): **Đồng hồ** (mặt kim; giờ và ngày; thêm Tokyo,
    Paris, New York), **Thời tiết** (Open-Meteo, vị trí gần đúng, cập nhật 30 phút một lần), **Ảnh** (chọn tối đa
    20 ảnh bằng trình chọn ảnh của Android, mỗi giờ một ảnh; trong chế độ chỉnh chạm để chọn lại).
  - Widget Android của các app trên máy: lần đầu Android hỏi cho phép, app nào có màn cài đặt widget thì mở màn đó.
  - Widget chiếm một khối ô của lưới, đặt xen giữa app ở bất kỳ đâu. Widget mới vào chỗ trống đầu tiên của trang đang xem;
    app bị che dồn sang ô trống kế tiếp, tràn thì sang trang sau.
  - Kéo widget như kéo app (nhấn giữ, hoặc kéo luôn trong chế độ chỉnh), giữ ở mép để sang trang khác, thả lên widget
    cùng cỡ để đổi chỗ. App chỉ dồn tạm khi đang kéo: hủy kéo, thả lại chỗ cũ hay chỗ không đặt được thì không gì thay đổi.
    Xóa widget để trống ô của nó, không app nào dịch chuyển.
- **Tùy chỉnh** (răng cưa trong chế độ chỉnh): số cột và số hàng app, cỡ icon, tên app, thêm widget, dock,
  app đã ẩn, nút ẩn tất cả app (sau đó kéo từng app từ Thư viện hay Tìm kiếm ra lại), độ mờ và độ đục kính, làm tối và làm mờ hình nền, cử chỉ vuốt xuống, bật/tắt hiệu ứng.
- **Tìm kiếm** (nút "Tìm kiếm" trên dock hoặc vuốt xuống, vuốt lên để về): nút giãn ra thành thanh tìm kiếm nằm ngay trên bàn phím, như iOS.
  Lướt sang trang khác thì nút tạm thành chấm trang. Phía sau chỉ còn hình nền mờ.
  Nhấn giữ một app trong tìm kiếm rồi kéo ra để đặt nó vào màn hình chính (kể cả app đã ẩn).
  Gõ không dấu vẫn ra ("may anh" ra "Máy ảnh"), Enter mở kết quả đầu, tìm trên web.
  Có thể đổi vuốt xuống thành mở thông báo.
- **Thư viện ứng dụng** (vuốt sang trái qua trang cuối, như iOS): app chia nhóm theo loại Android cung cấp
  (Mạng xã hội, Tiện ích, Năng suất, Giải trí…), thêm Gợi ý và Mới thêm. Bấm vào nhóm, các app bay ra như iOS.
  Bấm thanh trên cùng hoặc vuốt xuống để xem mọi app theo A–Z. Nhấn giữ rồi kéo app ra màn hình chính.
- **Bản Tin** (ở trang đầu, vuốt sang phải, như màn Hôm nay của iOS): bản tin hằng ngày từ
  summarize.rootxploit.io.vn, chia mục, có tóm tắt AI, bấm bài để mở trong trình duyệt, ngôi sao để lưu đọc sau.
  Tải mỗi ngày một lần sau 7:30 giờ Việt Nam; mất mạng thì hiện bản lần trước.
  Bản Tin và widget Thời tiết là hai phần dùng mạng (quyền Internet). Thời tiết cần thêm quyền vị trí gần đúng,
  chỉ hỏi khi thêm widget này.

## Màn khóa: cách an toàn

Launcher **không** thay màn khóa. Màn khóa thật của Samsung chỉnh bằng Good Lock (LockStar, ClockFace, Wonderland, QuickStar).
Khi tắt màn hình, launcher về trạng thái chờ. Khi hệ thống báo đã mở khóa (`ACTION_USER_PRESENT`), launcher chạy hiệu ứng.
Mã PIN và vân tay vẫn là của hệ thống.

## Dùng

- **Đổi hình nền:** Tùy chỉnh › Kính & hình nền › Đổi hình nền. Ảnh được đặt luôn làm hình nền hệ thống
  (màn hình chính và màn khóa), nên màn khóa Samsung cùng ảnh với launcher.
- **Đặt làm launcher mặc định:** Cài đặt › Ứng dụng › Chọn ứng dụng mặc định › Ứng dụng màn hình chính › Glass.

## Build

Cần JDK 17 trở lên và Android SDK (platform 35, build-tools).

```bash
# Tạo file local.properties trỏ tới SDK
echo "sdk.dir=$HOME/Android/Sdk" > local.properties

./gradlew assembleRelease          # APK: app/build/outputs/apk/release/app-release.apk
adb install -r app/build/outputs/apk/release/app-release.apk
```

Bản release được ký bằng khóa debug để tiện cài cho riêng bạn. Muốn chia sẻ thì ký bằng khóa riêng.

## Cấu trúc

| File | Vai trò |
|---|---|
| `MainActivity.kt` | Activity màn hình chính, nối các phần lại |
| `HomeScreen.kt` | Giao diện: trang icon, widget, dock, hiệu ứng vào, chế độ chỉnh, kéo thả |
| `SettingsSheet.kt` | Màn Tùy chỉnh |
| `Search.kt` | Màn tìm kiếm |
| `AppLibrary.kt` | Thư viện ứng dụng |
| `NewsScreen.kt` | Màn Bản Tin |
| `NewsRepository.kt` | Tải, đọc và lưu bản tin, bài đã lưu |
| `NetImage.kt` | Tải ảnh bài viết (giữ trong bộ nhớ) |
| `Settings.kt` | Các cài đặt và nơi lưu |
| `LayoutStore.kt` | Thứ tự app, dock, app đã ẩn, số lần mở |
| `Ui.kt` | Hộp thoại, thông báo nhỏ, icon nét |
| `Glass.kt` | Vẽ hình nền và tấm kính mờ |
| `WallpaperBlur.kt` | Làm mờ sẵn hình nền cho kính |
| `EntranceController.kt` | Nghe tắt màn hình và mở khóa |
| `AppRepository.kt` | Danh sách app, dock mặc định, mở app |
| `IconShaper.kt` | Cắt icon về cùng kiểu bo góc |
| `WallpaperStore.kt` | Hình nền mặc định, chọn ảnh, lưu ảnh, đặt hình nền hệ thống |
| `TiltSensor.kt` | Parallax theo độ nghiêng |
| `Loading.kt` | Màn hình chờ khi vừa cài hoặc cập nhật |
| `Widgets.kt` | Widget trên các trang: loại, cỡ, ô trên lưới, dồn app khỏi ô có widget, nơi lưu |
| `WidgetViews.kt` | Vẽ widget Đồng hồ, Thời tiết, Ảnh và khung cho widget Android |
| `WidgetGallery.kt` | Màn chọn widget |
| `AppWidgets.kt` | Nhúng widget Android (AppWidgetHost) |
| `Weather.kt` | Lấy thời tiết từ Open-Meteo theo vị trí |

## Chưa có (bước sau)

Thư mục, ngăn kéo app, đổi cỡ widget, màn Sửa widget (chọn thành phố cho Thời tiết).

## Giấy phép bên thứ ba

Font chữ tiêu đề Bản Tin là UnifrakturMaguntia, dùng giấy phép SIL Open Font License 1.1
(`licenses/UnifrakturMaguntia-OFL.txt`).
