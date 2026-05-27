# 📬 SMTP2API — Enterprise Integration Bridge

[![Java Version](https://img.shields.io/badge/Java-8%2B-orange.svg?style=flat-square)](https://www.oracle.com/java/)
[![Build Tool](https://img.shields.io/badge/Maven-3.x-blue.svg?style=flat-square)](https://maven.apache.org/)
[![WinSW Wrapper](https://img.shields.io/badge/Service-Windows%20WinSW-brightgreen.svg?style=flat-square)](https://github.com/winsw/winsw)
[![Status](https://img.shields.io/badge/Status-Stable-success.svg?style=flat-square)](#)

**SMTP2API** là một dịch vụ cầu nối (Bridge Service) hiệu năng cao được thiết kế để kết nối các hệ thống gửi email truyền thống (giao thức SMTP) và các dịch vụ HTTP/REST API hiện đại. Ngoài ra, dịch vụ còn cung cấp một **HTTP Proxy Server** tích hợp hỗ trợ chuyển tiếp và biến đổi linh hoạt (transform) payload JSON gửi tới các API bên ngoài.

> [!NOTE]  
> Dịch vụ có cấu trúc nhẹ, dễ dàng cấu hình và có thể chạy trực tiếp bằng dòng lệnh hoặc cài đặt làm **Windows Service** chạy ngầm trong hệ thống doanh nghiệp.

---

## 📌 Mục Lục

1. [Tính Năng Nổi Bật](#-tính-năng-nổi-bật)
2. [Yêu Cầu Hệ Thống](#-yêu-cầu-hệ-thống)
3. [Cấu Trúc Thư Mục Project](#-cấu-trúc-thư-mục-project)
4. [Hướng Dẫn Build & Đóng Gói](#-hướng-dẫn-build--đóng-gói)
5. [Cấu Hình Chi Tiết](#-cấu-hình-chi-tiết)
6. [Nguyên Lý & Luồng Hoạt Động](#-nguyên-lý--luồng-hoạt-đồng)
7. [Hướng Dẫn Chạy Ứng Dụng](#-hướng-dẫn-chạy-ứng-dụng)
8. [Cơ Chế Logging](#-cơ-chế-logging)
9. [Kịch Bản Kiểm Thử (Test Scenarios)](#-kịch-bản-kiểm-thử-test-scenarios)
10. [Xử Lý Sự Cố Thường Gặp (Troubleshooting)](#-xử-lý-sự-cố-thường-gặp-troubleshooting)
11. [Danh Sách Thư Viện Sử Dụng (Dependencies)](#-danh-sách-thư-viện-sử-dụng-dependencies)
12. [Tài Liệu Hướng Dẫn Liên Quan](#-tài-liệu-hướng-dẫn-liên-quan)

---

## 🚀 Tính Năng Nổi Bật

*   📧 **SMTP Bridge Server**: Lắng nghe và nhận email thời gian thực qua SMTP trên port tùy cấu hình (mặc định: `1025`).
*   🔄 **Chuyển Đổi Email → JSON**: Tự động phân tích cú pháp MIME của email, trích xuất thông tin người gửi, người nhận, tiêu đề, nội dung (`plain-text` hoặc `html`) thành cấu trúc JSON chuẩn mực.
*   🌐 **HTTP Proxy Server**: Lắng nghe trên port tùy cấu hình (mặc định: `8082`) hỗ trợ tiếp nhận JSON request, tự động bóc tách các trường điều khiển để chuyển tiếp đến API đích.
*   🛠️ **Biến Đổi Response Linh Hoạt (Transforming)**: Cho phép cấu hình format định dạng số (`formattedNumberFields`), định dạng phần trăm (`formattedPercentFields`) và loại bỏ trường nhạy cảm (`removeFields`) trong response trả về cho client.
*   🔁 **Cơ Chế Retry Thông Minh**: Hỗ trợ tự động thử lại khi gọi REST API thất bại với thuật toán tăng dần khoảng thời gian chờ (Incremental Backoff Delay).
*   📝 **Hệ Thống Rolling Logs Chuẩn Enterprise**: Cấu hình Logback ghi log đồng thời ra console và file xoay vòng hàng ngày hoặc khi đạt kích thước giới hạn (10MB/file), lưu trữ 30 ngày.
*   ⚙️ **Cấu Hình Năng Động**: Cho phép ghi đè mọi cấu hình thông qua file `application.properties` đặt ngoài file JAR mà không cần biên dịch lại mã nguồn.
*   🖥️ **Sẵn Sàng Làm Windows Service**: Tích hợp sẵn bộ wrapper WinSW kèm các script đóng gói cài đặt tự động.

---

## 💻 Yêu Cầu Hệ Thống

| Thành Phần | Yêu Cầu Tối Thiểu | Khuyến Nghị |
| :--- | :--- | :--- |
| **Java Runtime Environment (JRE)** | Java 8 (hoặc mới hơn) | OpenJDK 8 / OpenJDK 11 |
| **Maven (Build tool)** | 3.x trở lên | 3.8.x |
| **Hệ Điều Hành** | Windows 7 / Server 2012 trở lên | Windows 10 / Server 2016+ (hoặc Linux) |

---

## 📂 Cấu Trúc Thư Mục Project

```
smtp2api/
├── app/
│   └── src/
│       └── main/
│           ├── java/smtp2api/
│           │   └── App.java              # Mã nguồn chính của ứng dụng
│           └── resources/
│               ├── application.properties # Cấu hình mặc định (đóng gói trong JAR)
│               └── logback.xml           # Cấu hình logging Logback
├── service/
│   ├── smtp2api.exe                      # WinSW Executable wrapper cho Windows Service
│   ├── smtp2api.xml                      # File cấu hình service cho WinSW
│   ├── smtp2api.jar                      # Bản build JAR sau khi copy qua để cài service
│   ├── install-service.bat               # Script cài đặt Windows Service
│   └── uninstall-service.bat             # Script gỡ bỏ Windows Service
├── logs/                                 # Thư mục lưu trữ log (tự động tạo)
├── pom.xml                               # File cấu hình Maven Project
├── CONFIG_GUIDE.md                       # Hướng dẫn cấu hình chi tiết
├── LOGGING_GUIDE.md                      # Hướng dẫn xử lý sự cố logging
├── INPUT_INTEGRATION_SURVEY.md           # Tài liệu khảo sát tích hợp đầu vào chi tiết
└── README.md                             # Tài liệu này
```

---

## 🛠️ Hướng Dẫn Build & Đóng Gói

Để biên dịch và đóng gói ứng dụng thành file JAR độc lập (Fat JAR bao gồm đầy đủ dependencies), bạn mở PowerShell hoặc Command Prompt tại thư mục gốc và chạy lệnh sau:

```bash
mvn clean package
```

Sau khi hoàn tất, file JAR đóng gói sẽ được tạo ra tại:
*   `target/smtp2api.jar`

---

## ⚙️ Cấu Hình Chi Tiết

Dịch vụ áp dụng cơ chế tải cấu hình theo thứ tự ưu tiên:
1.  **File cấu hình ngoài**: File `application.properties` nằm cùng thư mục chạy lệnh `java -jar` (Ưu tiên cao nhất).
2.  **File cấu hình tích hợp**: File `application.properties` nằm trong file JAR (Cấu hình mặc định của project).

### Các Tham Số Cấu Hình Trong `application.properties`

```properties
# ==============================================================================
# 1. SMTP SERVER CONFIGURATION
# ==============================================================================
smtp.enable=true                 # Bật (true) hoặc tắt (false) SMTP Server
smtp.port=1025                   # Port lắng nghe nhận email
smtp.host=localhost              # Địa chỉ máy chủ SMTP (thông tin định danh)

# ==============================================================================
# 2. HTTP PROXY SERVER CONFIGURATION
# ==============================================================================
http.enable=true                 # Bật (true) hoặc tắt (false) HTTP Proxy Server
http.port=8082                   # Port lắng nghe tiếp nhận HTTP request

# ==============================================================================
# 3. OUTBOUND REST API WEBHOOK (SMTP -> API)
# ==============================================================================
api.send.endpoint=https://your-api-endpoint.com/webhook
                                 # URL Endpoint nhận dữ liệu email dạng JSON
api.send.auth=username:password  # Cấu hình Basic Authentication (để trống nếu không dùng)
api.send.timeout.seconds=30      # Thời gian timeout kết nối & đọc phản hồi (giây)
api.send.retry.enabled=true      # Kích hoạt cơ chế tự động thử lại khi lỗi kết nối
api.send.retry.attempts=3        # Số lần tối đa thực hiện gọi lại (gồm lần đầu)

# ==============================================================================
# 4. APPLICATION METADATA
# ==============================================================================
app.name=SMTP to API             # Tên hiển thị ứng dụng trong log
app.version=1.0.0                # Phiên bản ứng dụng hiện tại
```

---

## 🔄 Nguyên Lý & Luồng Hoạt Động

### Kênh 1: Luồng SMTP → REST API

Khi một email được gửi tới SMTP port của `smtp2api`:

```
 [SMTP Client] (Gửi Mail)
       │  Giao thức SMTP (Port 1025)
       ▼
 [SubEtha SMTP Server]
       │  Bóc tách tiêu đề, gửi luồng nhận InputStream
       ▼
 [Email Parser (App.java)]
       │  Đọc cấu trúc MIME, phân tích UTF-8, chuyển đổi nội dung
       ▼
 [JSON Payload Generation]
       │  Đóng gói thành map JSON: {from, to, subject, content}
       ▼
 [REST API Webhook Target]
       │  Gửi HTTP POST + Basic Auth (Nếu cấu hình)
       ▼
 [API Response Verification]
       │  Xác thực thành công nếu HTTP 2xx & Body có errorCode = "000"
       └─ [Nếu lỗi mạng/HTTP: Kích hoạt cơ chế Retry với delay: attempt * 1s]
```

#### JSON Payload cấu trúc đầu ra gửi tới Webhook:
```json
{
  "from": "sender@example.com",
  "to": "recipient@example.com",
  "subject": "Tiêu đề Email Test",
  "content": "Nội dung văn bản được bóc tách từ body email."
}
```

---

### Kênh 2: Luồng HTTP Proxy & Transform

Khi client gửi request POST tới HTTP Proxy:

```
 [Client HTTP Post]
       │  POST http://localhost:8082/ kèm JSON payload cấu hình
       ▼
 [HTTP Proxy Server]
       │  Bóc tách và gỡ bỏ các tham số điều khiển:
       │  - "endpoint": API đích cần forward
       │  - "methodEndpoint": HTTP Method (POST, PUT, GET...)
       │  - "formattedNumberFields": Danh sách trường cần format số
       │  - "formattedPercentFields": Danh sách trường cần format %
       │  - "removeFields": Danh sách trường cần xóa bỏ khỏi response
       ▼
 [Forward Request]
       │  Gọi trực tiếp tới endpoint đích bên ngoài với payload còn lại
       ▼
 [Receive Response]
       │  Tiếp nhận response trả về dưới dạng JSON
       ▼
 [Data Transformation]
       │  - Định dạng số: 1234567.89 -> "1,234,567.89" (#,##0.00)
       │  - Định dạng phần trăm: 0.075 -> "7.5%" (#,##0.##%)
       │  - Xóa bỏ đệ quy các trường chỉ định khỏi JSON response
       ▼
 [Return Client]
       │  Trả về JSON đã xử lý đẹp mắt cho client gửi ban đầu
```

---

## 🏃 Hướng Dẫn Chạy Ứng Dụng

### Phương Án 1: Chạy Bằng Dòng Lệnh Trực Tiếp (CLI)

Di chuyển vào thư mục gốc của project (nơi chứa file cấu hình `application.properties` để ghi đè cấu hình trong JAR) và chạy:

```bash
java -jar target/smtp2api.jar
```

---

### Phương Án 2: Chạy Như Một Windows Service (WinSW)

Project đã tích hợp sẵn bộ wrapper của WinSW phục vụ cài đặt Windows Service chạy ngầm tự động.

#### 🏁 Bước 1: Chuẩn bị bản build
Biên dịch dự án và copy file JAR vào thư mục `service`:
```bat
mvn clean package
copy target\smtp2api.jar service\
```

#### 🛠️ Bước 2: Cài đặt dịch vụ vào Windows
Mở Command Prompt với quyền **Administrator**, di chuyển vào thư mục `service` và chạy script cài đặt:
```bat
cd service
install-service.bat
```
*(Script sẽ tự động kiểm tra sự tồn tại của file cấu hình `smtp2api.xml`, wrapper `smtp2api.exe` và cài đặt dịch vụ).*

#### ⚙️ Bước 3: Quản lý dịch vụ
Bạn có thể sử dụng các lệnh trực tiếp từ command prompt (Admin):
*   **Khởi động service:** `service\smtp2api.exe start`
*   **Dừng service:** `service\smtp2api.exe stop`
*   **Xem trạng thái:** `service\smtp2api.exe status`
*   **Gỡ bỏ cài đặt service:**
    ```bat
    cd service
    uninstall-service.bat
    ```

---

## 📝 Cơ Chế Logging

Hệ thống logging được triển khai qua **Logback** bất đồng bộ (Async Appender) đảm bảo hiệu năng và không chặn I/O xử lý chính.

### File logs được phân loại:
*   `logs/smtp2api.log`: Log chi tiết hoạt động hiện tại.
*   `logs/smtp2api.YYYY-MM-DD.N.log`: Log lịch sử tự động xoay vòng theo ngày và kích thước file tối đa 10MB.

### Lệnh hữu ích để theo dõi Log trên Windows (PowerShell):
```powershell
# Xem log thời gian thực
Get-Content logs\smtp2api.log -Wait

# Tìm kiếm log có chứa thông tin lỗi
Select-String -Path logs\smtp2api.log -Pattern "ERROR"
```

---

## 🧪 Kịch Bản Kiểm Thử (Test Scenarios)

### 1. Test Gửi Email SMTP bằng Python Script
Bạn có thể sử dụng script Python ngắn gọn sau để tạo email MIME multipart gửi qua cổng SMTP:

```python
import smtplib
from email.mime.text import MIMEText
from email.mime.multipart import MIMEMultipart

msg = MIMEMultipart()
msg['Subject'] = 'Kiem Thu SMTP2API'
msg['From'] = 'sender@test-domain.com'
msg['To'] = 'receiver@test-domain.com'
msg.attach(MIMEText('Chao ban, day la email thu nghiem chuyen doi SMTP sang REST API.', 'plain', 'utf-8'))

try:
    with smtplib.SMTP('localhost', 1025) as server:
        server.send_message(msg)
        print("Đã gửi email kiểm thử thành công qua SMTP port 1025!")
except Exception as e:
    print(f"Lỗi gửi email: {e}")
```

---

### 2. Test Gọi HTTP Proxy Bằng `curl`
Gửi request chuyển tiếp kèm định dạng số và loại bỏ trường nhạy cảm:

```bash
curl -X POST http://localhost:8082/ \
  -H "Content-Type: application/json" \
  -d '{
    "endpoint": "https://api.mockaroo.com/api/test-endpoint",
    "methodEndpoint": "POST",
    "formattedNumberFields": ["revenue", "balance"],
    "formattedPercentFields": ["growthRate"],
    "removeFields": ["internalHash", "dbConnection"],
    "projectId": "PRJ-9999"
  }'
```

---

## ❓ Xử Lý Sự Cố Thường Gặp (Troubleshooting)

### 1. Lỗi `Address already in use: bind`
*   **Nguyên nhân:** Cổng `1025` (SMTP) hoặc `8082` (HTTP) đã bị chiếm bởi một ứng dụng khác trên máy của bạn.
*   **Giải pháp:** Mở file `application.properties` ngoài JAR, đổi giá trị cấu hình `smtp.port` hoặc `http.port` sang một cổng trống khác (ví dụ: `1026` và `8083`).

### 2. Không thấy file log sinh ra trong thư mục `logs/`
*   **Nguyên nhân:** Lỗi phân quyền ghi file của tài khoản chạy Java đối với thư mục chứa ứng dụng.
*   **Giải pháp:** Chạy ứng dụng dưới quyền Administrator hoặc phân quyền ghi (Write Permission) cho thư mục chạy ứng dụng.

### 3. API Webhook nhận Mail báo lỗi, cơ chế retry không hoạt động
*   **Nguyên nhân:** API đích không trả về đúng định dạng JSON phản hồi nghiệp vụ quy ước.
*   **Giải pháp:** Đảm bảo API webhook phản hồi HTTP Status `2xx` kèm theo body chứa `{"errorCode": "000"}` hoặc `{"ErrorCode": "000"}`.

---

## 📦 Danh Sách Thư Viện Sử Dụng (Dependencies)

Các thư viện chính được liệt kê trong `pom.xml` bao gồm:
*   **SubEtha SMTP (`subethasmtp` v3.1.7)**: Dùng để dựng bộ khung máy chủ nhận mail SMTP nhẹ.
*   **Jackson Databind (`jackson-databind` v2.9.8)**: Xử lý chuyển đổi, ánh xạ cấu trúc Object sang JSON và ngược lại.
*   **Logback Classic (`logback-classic` v1.2.11)**: Hiện thực hóa cấu trúc ghi logs xoay vòng hiệu năng cao.
*   **SLF4J API (`slf4j-api` v1.7.36)**: Thư viện chuẩn hóa giao tiếp Logs.

---

## 📖 Tài Liệu Hướng Dẫn Liên Quan

*   [CONFIG_GUIDE.md](CONFIG_GUIDE.md) — Tài liệu chi tiết các cấu hình nâng cao.
*   [LOGGING_GUIDE.md](LOGGING_GUIDE.md) — Hướng dẫn tinh chỉnh logs và cấu trúc Logback.
*   [INPUT_INTEGRATION_SURVEY.md](INPUT_INTEGRATION_SURVEY.md) — Hướng dẫn khảo sát kỹ thuật tích hợp API đầu vào và xử lý lỗi chi tiết.
*   [service/README.md](service/README.md) — Hướng dẫn triển khai Windows Service chi tiết với WinSW.
