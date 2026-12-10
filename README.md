# Camera ảo VCAM

VCAM là mô-đun camera ảo Android dựa trên Xposed / LSPosed / LSPatch. Ứng dụng có thể thay thế hình ảnh camera thật bằng video, hình ảnh hoặc luồng mạng, đồng thời cung cấp các tùy chọn điều khiển phát media.

## Tính năng chính

- Thay hình ảnh camera bằng video cục bộ.
- Hỗ trợ Camera1 và Camera2.
- Hỗ trợ thay thế kết quả chụp ảnh bằng hình ảnh.
- Các chế độ điều khiển micro và âm thanh có sẵn của VCAM.
- Phát ngẫu nhiên, chuyển video từ thanh thông báo và sử dụng luồng mạng.
- Hỗ trợ LSPosed, LSPatch, EdXposed và Xposed truyền thống.

## Hướng dẫn cơ bản

Cài đặt và kích hoạt mô-đun, sau đó thêm ứng dụng mục tiêu vào phạm vi hoạt động (scope). Đưa video vào thư mục:

```
Bộ nhớ trong/DCIM/Camera1/
```

Có thể chọn video trực tiếp trong giao diện quản lý của VCAM. Để sử dụng theo cách thủ công, đặt tên video là `virtual.mp4`. Khi ứng dụng mục tiêu mở camera, VCAM sẽ sử dụng nguồn video đã cấu hình.

Nếu ứng dụng mục tiêu không truy cập được bộ nhớ dùng chung, hãy kiểm tra tùy chọn thư mục riêng và hướng dẫn tương ứng trong phần cài đặt.

## Lưu ý

Khả năng Hook phụ thuộc vào cách từng ứng dụng và thiết bị triển khai camera. Nếu gặp màn hình đen, hình ảnh lỗi hoặc sai hướng, hãy kiểm tra độ phân giải, định dạng mã hóa và đường dẫn video.

Dự án chỉ dành cho học tập, nghiên cứu và mục đích hợp pháp. Hãy tuân thủ pháp luật hiện hành.

## Giấy phép

MIT License
