# App-GhiAmCuocGoi

Ứng dụng Android tự động ghi âm cuộc gọi điện thoại (SIM) và cuộc gọi qua ứng dụng
(Zalo, Messenger, WhatsApp, Telegram, Viber…). Cài trực tiếp bằng APK, **không phát hành lên Google Play**.

## Cách hoạt động

| Thành phần | Vai trò |
|---|---|
| `CallDetectorService` (Accessibility) | Theo dõi `AudioManager.mode` mỗi giây: `MODE_IN_CALL` = gọi điện thoại, `MODE_IN_COMMUNICATION` = gọi qua app. Ghi nhận app đang mở để biết cuộc gọi từ Zalo/Messenger… Dịch vụ trợ năng cũng là điều kiện để Android 10+ cho phép ghi micro trong lúc gọi. |
| `RecordingService` (foreground, type microphone) | Ghi bằng `MediaRecorder` → AAC/M4A. Thử lần lượt các nguồn âm `VOICE_CALL → VOICE_COMMUNICATION → VOICE_RECOGNITION → MIC`. Sau cuộc gọi SIM, tra nhật ký cuộc gọi để gắn tên/số. |
| `RecordingRepo` | Lưu file tại `Android/data/com.ghiam.callrecorder/files/recordings/`, tên `yyyyMMdd_HHmmss__<nguồn>__<nhãn>.m4a`. |
| UI (Compose) | Hướng dẫn thiết lập, danh sách bản ghi (phát, tua, chia sẻ, xoá, lọc), cài đặt. |

## Build

Yêu cầu: JDK 17, Android SDK (compileSdk 36).

```bash
./gradlew assembleDebug          # app/build/outputs/apk/debug/app-debug.apk
./gradlew installDebug           # cài lên máy đang cắm USB
```

## Cài đặt trên điện thoại

1. Cài APK, mở app → **Cấp quyền** (micro, điện thoại, nhật ký cuộc gọi, danh bạ, thông báo).
2. **Bật dịch vụ trợ năng**: Cài đặt → Trợ năng → Ứng dụng đã cài → Ghi Âm Cuộc Gọi.
   - Android 13+: nếu bị mờ/“Cài đặt bị hạn chế” → Thông tin ứng dụng → ⋮ → *Cho phép cài đặt bị hạn chế*.
3. **Bỏ tối ưu pin** cho app (và trên Xiaomi/Oppo/Vivo: bật *Tự khởi chạy*).
4. Gọi thử rồi nghe lại. Nếu chỉ nghe giọng mình → đổi *Nguồn âm thanh* trong Cài đặt hoặc bật *Tự bật loa ngoài*.

## Giới hạn đã biết

- Chất lượng ghi giọng bên kia **phụ thuộc dòng máy / ROM**; không có cách nào đảm bảo trên mọi máy nếu không root.
- Một số app VoIP có thể bật chế độ gọi ngay khi đổ chuông → bản ghi có thể chứa đoạn chuông.
- Hãy tôn trọng quyền riêng tư: thông báo cho người bên kia khi ghi âm.
