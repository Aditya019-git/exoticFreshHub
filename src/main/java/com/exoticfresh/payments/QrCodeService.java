package com.exoticfresh.payments;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.EncodeHintType;
import com.google.zxing.client.j2se.MatrixToImageWriter;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.math.BigDecimal;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Map;

/**
 * Generates real, scannable UPI Payment QR Codes (PNG bytes / Base64 Data URI)
 * for collecting the remaining 50% balance at/after wholesale delivery.
 */
@Service
public class QrCodeService {

    public String buildUpiUri(String vpa, String payeeName, BigDecimal amountInr, String transactionNote) {
        return "upi://pay?pa=" + encode(vpa)
                + "&pn=" + encode(payeeName)
                + "&am=" + amountInr.setScale(2).toPlainString()
                + "&cu=INR"
                + "&tn=" + encode(transactionNote);
    }

    public byte[] generateQrPngBytes(String content, int sizePx) {
        try {
            QRCodeWriter writer = new QRCodeWriter();
            BitMatrix matrix = writer.encode(content, BarcodeFormat.QR_CODE, sizePx, sizePx,
                    Map.of(EncodeHintType.MARGIN, 1));
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            MatrixToImageWriter.writeToStream(matrix, "PNG", out);
            return out.toByteArray();
        } catch (Exception ex) {
            throw new IllegalStateException("Failed to generate UPI QR code", ex);
        }
    }

    public String generateQrDataUri(String content, int sizePx) {
        byte[] png = generateQrPngBytes(content, sizePx);
        return "data:image/png;base64," + Base64.getEncoder().encodeToString(png);
    }

    private String encode(String s) {
        return URLEncoder.encode(s != null ? s : "", StandardCharsets.UTF_8).replace("+", "%20");
    }
}
