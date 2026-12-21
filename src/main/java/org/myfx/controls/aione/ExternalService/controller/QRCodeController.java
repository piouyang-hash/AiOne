package org.myfx.controls.aione.ExternalService.controller;

import com.google.zxing.*;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import com.google.zxing.qrcode.decoder.ErrorCorrectionLevel;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 极简二维码生成控制器
 * 访问地址：http://localhost:8080/qrcode/任意内容
 * 示例：http://localhost:8080/qrcode/login?sessionId=xxx
 */
@RestController
@RequestMapping("/qrcode")
public class QRCodeController {

    // 二维码默认配置（固定值，方便理解）
    private static final int WIDTH = 200;    // 宽度200px
    private static final int HEIGHT = 200;   // 高度200px
    private static final String FORMAT = "PNG"; // 图片格式

    /**
     * 生成自定义内容的二维码
     * @param content 二维码内容（URL、文本等）
     * @return PNG格式二维码图片
     */
    @GetMapping(value = "/{content}", produces = MediaType.IMAGE_PNG_VALUE)
    public ResponseEntity<byte[]> generateQRCode(@PathVariable String content) {
        try {
            // 1. 配置二维码参数（固定写法，记住即可）
            Map<EncodeHintType, Object> hints = new HashMap<>();
            hints.put(EncodeHintType.CHARACTER_SET, "UTF-8"); // 字符编码
            hints.put(EncodeHintType.ERROR_CORRECTION, ErrorCorrectionLevel.M); // 纠错级别
            hints.put(EncodeHintType.MARGIN, 1); // 边距1px

            // 2. 生成二维码矩阵（ZXing核心API）
            QRCodeWriter writer = new QRCodeWriter();
            BitMatrix matrix = writer.encode(
                    content,                  // 二维码内容
                    BarcodeFormat.QR_CODE,    // 条码类型（固定QR_CODE）
                    WIDTH, HEIGHT,            // 尺寸
                    hints                     // 配置参数
            );

            // 3. 矩阵转图片字节数组（输出到浏览器）
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            MatrixToImageWriter.writeToStream(matrix, FORMAT, out);

            // 4. 返回图片响应
            return ResponseEntity.ok()
                    .contentType(MediaType.IMAGE_PNG)
                    .body(out.toByteArray());

        } catch (WriterException | IOException e) {
            // 异常处理（简化版）
            e.printStackTrace();
            return ResponseEntity.badRequest().body(null);
        }
    }

    /**
     * 生成登录专用二维码（模拟登录场景）
     * 自动生成唯一会话ID，无需手动输入
     * 访问地址：http://localhost:8080/qrcode/login
     */
    @GetMapping(value = "/login", produces = MediaType.IMAGE_PNG_VALUE)
    public ResponseEntity<byte[]> generateLoginQRCode() {
        // 生成唯一会话ID（登录二维码核心标识）
        String sessionId = UUID.randomUUID().toString();
        // 构建登录二维码内容（自定义协议，手机APP可识别）
        String loginContent = "myapp://login?sessionId=" + sessionId;

        // 复用上面的二维码生成逻辑
        return generateQRCode(loginContent);
    }

    /**
     * 生成WiFi连接二维码
     * 扫码自动连接WiFi：YourWiFiSSID / 密码：your_wifi_password / 加密：WPA2
     * 访问地址：http://localhost:8080/qrcode/wifi
     */
    @GetMapping(value = "/wifi", produces = MediaType.IMAGE_PNG_VALUE)
    public ResponseEntity<byte[]> generateWiFiQRCode() {
        // ✅ WiFi二维码标准固定格式（核心！）
        // 格式规则：WIFI:T:加密方式;S:WiFi名称;P:密码;;
        String wifiContent = "WIFI:T:WPA2;S:CMCC-23ky;P:t3gdmn9b;;";

        // 直接复用你写好的二维码生成方法
        return generateQRCode(wifiContent);
    }
}