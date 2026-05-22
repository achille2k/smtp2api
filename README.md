# SMTP2API

**SMTP2API** là một bridge service nhận email qua giao thức SMTP, chuyển đổi nội dung email thành JSON và gọi đến REST API. Ngoài ra còn có một HTTP proxy server cho phép forward và transform JSON request đến các endpoint bên ngoài.

## Tính năng

- 📧 **SMTP Server**: Nhận email trên port tùy chỉnh (mặc định: 1025)
- 🔄 **Email → JSON**: Tự động parse và chuyển đổi email thành payload JSON
- 🌐 **HTTP Proxy Server**: Nhận HTTP POST request và forward đến endpoint tùy ý (mặc định port: 8082)
- 🔁 **Retry Logic**: Tự động retry khi API call thất bại
- 📝 **Rolling Logs**: Log xoay vòng theo ngày, tối đa 10MB/file, giữ 30 ngày
- ⚙️ **Config ngoài JAR**: Hỗ trợ override config mà không cần rebuild
- 🖥️ **Windows Service**: Chạy như Windows service qua WinSW

---

## Yêu cầu hệ thống

| Yêu cầu | Phiên bản |
|---|---|
| Java | 8 trở lên |
| Maven | 3.x trở lên (chỉ cần khi build) |

---

## Cấu trúc thư mục

```
smtp2api/
├── app/
│   └── src/
│       └── main/
│           ├── java/smtp2api/
│           │   └── App.java              # Source code chính
│           └── resources/
│               ├── application.properties # Config mặc định (đóng gói vào JAR)
│               └── logback.xml           # Cấu hình logging
├── service/
│   ├── smtp2api.exe                      # WinSW wrapper (Windows Service)
│   ├── smtp2api.xml                      # Cấu hình Windows service
│   ├── smtp2api.jar                      # JAR đã build (copy vào đây để cài service)
│   ├── install-service.bat               # Script cài đặt Windows service
│   └── uninstall-service.bat             # Script gỡ cài đặt Windows service
├── logs/                                 # Log files (tự động tạo khi chạy)
├── pom.xml                               # Maven build config
├── application.properties               # (Tùy chọn) Override config khi chạy
└── README.md
```

---

## Build

```bash
mvn clean package
```

Sau khi build, file JAR sẽ được tạo tại: `target/smtp2api.jar`

---

## Cấu hình

### File cấu hình

Ứng dụng tải config theo thứ tự ưu tiên:

1. **`application.properties`** ở thư mục chạy lệnh (override, không cần rebuild)
2. **`application.properties`** bên trong JAR (mặc định)

> **Khuyến nghị:** Tạo file `application.properties` bên ngoài JAR để dễ chỉnh sửa mà không cần rebuild.

### Tất cả tham số cấu hình

```properties
# =============================================
# SMTP Server
# =============================================
smtp.enable=true          # Bật/tắt SMTP server (true/false)
smtp.port=1025            # Port SMTP server lắng nghe

# =============================================
# HTTP Proxy Server
# =============================================
http.enable=true          # Bật/tắt HTTP proxy server (true/false)
http.port=8082            # Port HTTP server lắng nghe

# =============================================
# REST API gửi email (SMTP → API)
# =============================================
api.send.endpoint=https://your-api-endpoint.com/webhook
                          # URL API endpoint nhận email data
api.send.auth=            # Basic Auth theo định dạng "username:password"
                          # Để trống nếu không cần auth
api.send.timeout.seconds=30
                          # Timeout kết nối tới API (giây)
api.send.retry.enabled=true
                          # Bật/tắt retry khi API lỗi (true/false)
api.send.retry.attempts=3 # Số lần retry tối đa

# =============================================
# Thông tin ứng dụng
# =============================================
app.name=SMTP to API
app.version=1.0.0
```

---

## Chạy ứng dụng

### Chạy trực tiếp

```bash
# Chạy từ thư mục gốc project (để dùng application.properties ngoài JAR)
java -jar target/smtp2api.jar
```

### Chạy như Windows Service

#### 1. Build và chuẩn bị

```bat
mvn clean package
copy target\smtp2api.jar service\
```

#### 2. Cài đặt service

```bat
cd service
install-service.bat
```

Script sẽ tự động:
- Kiểm tra file `smtp2api.xml` và `smtp2api.jar`
- Tự động copy JAR từ `target\` nếu chưa có trong `service\`
- Cài đặt Windows service với WinSW

#### 3. Quản lý service

```bat
# Khởi động service
service\smtp2api.exe start

# Dừng service
service\smtp2api.exe stop

# Xem trạng thái
service\smtp2api.exe status

# Gỡ cài đặt service
cd service
uninstall-service.bat
```

> **Lưu ý:** Cần quyền Administrator để cài đặt/gỡ cài đặt Windows service.

---

## Cách hoạt động

### Luồng 1: SMTP → REST API

```
Email Client
    │  SMTP (port 1025)
    ▼
SMTP Server (SubEtha)
    │  Parse email
    ▼
JSON Payload:
{
  "from": "sender@example.com",
  "to": "recipient@example.com",
  "subject": "Tiêu đề email",
  "content": "Nội dung email..."
}
    │  HTTP POST + Basic Auth
    ▼
REST API Endpoint (api.send.endpoint)
```

**Ví dụ payload gửi đến API:**
```json
{
  "from": "sender@example.com",
  "to": "recipient@example.com",
  "subject": "Hello World",
  "content": "Đây là nội dung email."
}
```

**Điều kiện API call thành công:** API trả về HTTP 2xx và body JSON có `errorCode = "000"`.

---

### Luồng 2: HTTP Proxy + Transform

HTTP server nhận POST request, forward đến endpoint chỉ định, và có thể transform response JSON trước khi trả về.

**Request format:**
```json
{
  "endpoint": "https://api-target.com/data",
  "methodEndpoint": "POST",
  "formattedNumberFields": ["amount", "balance"],
  "formattedPercentFields": ["rate"],
  "removeFields": ["sensitiveField", "internalId"],
  "field1": "value1",
  "field2": "value2"
}
```

| Trường | Bắt buộc | Mô tả |
|---|---|---|
| `endpoint` | ✅ | URL endpoint đích |
| `methodEndpoint` | ❌ | HTTP method (`GET`, `POST`, ...). Mặc định: `POST` |
| `formattedNumberFields` | ❌ | Danh sách field cần format số (ví dụ: `1234567.89` → `1,234,567.89`) |
| `formattedPercentFields` | ❌ | Danh sách field cần format phần trăm (ví dụ: `0.15` → `15%`) |
| `removeFields` | ❌ | Danh sách field cần xóa khỏi response |
| Các field khác | ❌ | Sẽ được forward đến `endpoint` |

**Ví dụ thực tế:**
```bash
curl -X POST http://localhost:8082/ \
  -H "Content-Type: application/json" \
  -d '{
    "endpoint": "https://api.example.com/account",
    "methodEndpoint": "POST",
    "formattedNumberFields": ["balance"],
    "removeFields": ["internalId"],
    "accountId": "12345"
  }'
```

---

## Logging

Logs được ghi vào thư mục `logs/` (tương đối so với thư mục chạy ứng dụng).

### File log

| File | Mô tả |
|---|---|
| `logs/smtp2api.log` | Log hiện tại |
| `logs/smtp2api.YYYY-MM-DD.N.log` | Log đã xoay vòng theo ngày |

### Chính sách xoay vòng log

- Xoay vòng hàng ngày vào lúc 00:00
- Xoay vòng khi file đạt **10MB**
- Giữ tối đa **30 ngày** log

### Format log

```
2024-04-12 15:30:45.123 [main] INFO  smtp2api.App - Starting SMTP to API v1.0.0
│                        │      │     │              │
│                        │      │     │              └── Nội dung log
│                        │      │     └── Logger name
│                        │      └── Log level (DEBUG/INFO/WARN/ERROR)
│                        └── Thread name
└── Timestamp
```

### Xem log (Windows)

```bat
# Xem log hiện tại
type logs\smtp2api.log

# Theo dõi log real-time (PowerShell)
Get-Content logs\smtp2api.log -Wait

# Tìm lỗi
findstr /i "ERROR" logs\smtp2api.log
```

---

## Test gửi email

Dùng Telnet hoặc các SMTP client để test:

```bash
# Telnet (Windows: bật tính năng Telnet Client trước)
telnet localhost 1025

# Sau khi kết nối
EHLO test
MAIL FROM:<sender@test.com>
RCPT TO:<receiver@test.com>
DATA
Subject: Test Email

Nội dung email test.
.
QUIT
```

Hoặc dùng Python:

```python
import smtplib
from email.mime.text import MIMEText

msg = MIMEText("Nội dung email test")
msg['Subject'] = "Test từ Python"
msg['From'] = "sender@test.com"
msg['To'] = "receiver@test.com"

with smtplib.SMTP('localhost', 1025) as server:
    server.send_message(msg)
    print("Đã gửi email!")
```

---

## Xử lý lỗi thường gặp

### Port đã được sử dụng

```
Address already in use: bind
```

**Giải pháp:** Đổi `smtp.port` hoặc `http.port` trong `application.properties`.

```bash
# Kiểm tra port đang dùng (Windows)
netstat -ano | findstr :1025
```

### API không phản hồi

Kiểm tra log:
```bat
findstr /i "Error calling REST API" logs\smtp2api.log
```

Kiểm tra lại:
- URL `api.send.endpoint` có chính xác không?
- Server API có đang chạy không?
- Firewall có chặn kết nối không?

### Config không được load

Đảm bảo file `application.properties` nằm **cùng thư mục** với lệnh `java -jar`:

```bat
# Chạy từ thư mục chứa application.properties
cd C:\path\to\smtp2api
java -jar target\smtp2api.jar
```

### Service không khởi động

Xem log của WinSW tại `service\logs\` hoặc log ứng dụng tại `service\logs\smtp2api.log`.

---

## Dependencies

| Thư viện | Version | Mục đích |
|---|---|---|
| subethasmtp | 3.1.7 | SMTP server |
| jackson-databind | 2.9.8 | JSON parsing |
| logback-classic | 1.2.11 | Logging |
| slf4j-api | 1.7.36 | Logging API |

---

## Tài liệu bổ sung

- [CONFIG_GUIDE.md](CONFIG_GUIDE.md) — Hướng dẫn chi tiết về cấu hình
- [LOGGING_GUIDE.md](LOGGING_GUIDE.md) — Hướng dẫn xử lý sự cố logging
- [service/README.md](service/README.md) — Hướng dẫn cài đặt Windows service
