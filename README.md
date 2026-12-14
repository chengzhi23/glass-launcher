# Glass Launcher

Launcher Android nhẹ (APK ~0,8 MB), phong cách kính mờ kiểu iOS/Cutefish.

**Tải APK:** xem mục [Releases](../../releases).

## Có gì

- Màn hình chính: widget đồng hồ, lưới icon 4 cột, nhiều trang, dock kính mờ với các app mặc định (Điện thoại, Tin nhắn, Trình duyệt, Máy ảnh).
- Kính mờ thật (blur trên GPU bằng `RenderEffect`) từ Android 12. Máy cũ hơn thì dùng lớp mờ trong suốt.
- Hiệu ứng vào màn hình chính sau khi mở khóa: hình nền nét lại và thu về, icon bay vào theo kiểu sóng (đúng thông số trên canvas).
- Hình nền nghiêng theo máy (parallax). Cảm biến chỉ chạy khi đang ở màn hình chính.
- Icon mọi app được cắt về cùng một kiểu bo góc.
- Mở app có hiệu ứng phóng to từ icon.

## Màn khóa: cách an toàn

Launcher **không** thay màn khóa. Màn khóa thật của Samsung chỉnh bằng Good Lock (LockStar, ClockFace, Wonderland, QuickStar).
Khi tắt màn hình, launcher về trạng thái chờ. Khi hệ thống báo đã mở khóa (`ACTION_USER_PRESENT`), launcher chạy hiệu ứng.
Mã PIN và vân tay vẫn là của hệ thống.

## Dùng

- **Đổi hình nền:** nhấn giữ chỗ trống trên màn hình chính, chọn ảnh. Ảnh được lưu trong bộ nhớ riêng của app.
  Launcher tự vẽ hình nền để kính mờ làm mờ đúng phần phía sau. Muốn màn khóa cùng ảnh thì đặt ảnh đó làm hình nền hệ thống.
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
| `HomeScreen.kt` | Giao diện: trang icon, widget, dock, hiệu ứng vào |
| `Glass.kt` | Vẽ hình nền và tấm kính mờ |
| `EntranceController.kt` | Nghe tắt màn hình và mở khóa |
| `AppRepository.kt` | Danh sách app, dock mặc định, mở app |
| `IconShaper.kt` | Cắt icon về cùng kiểu bo góc |
| `WallpaperStore.kt` | Hình nền mặc định, chọn ảnh, lưu ảnh |
| `TiltSensor.kt` | Parallax theo độ nghiêng |

## Chưa có (bước sau)

Kéo thả sắp xếp icon, thư mục, ngăn kéo app và tìm kiếm, widget thời tiết.
