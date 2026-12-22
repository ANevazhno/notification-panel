package local.notificationpanel;

import com.google.zxing.BarcodeFormat;
import com.google.zxing.common.BitMatrix;
import com.google.zxing.qrcode.QRCodeWriter;
import java.nio.ByteBuffer;
import java.util.Objects;

public final class HermesQrTest {
    private static final HermesQr QR = new HermesQr();

    private static void expect(String expected, String actual) {
        if (!Objects.equals(expected, actual)) throw new AssertionError("Unexpected QR result");
    }

    private static void check(String input, int turns, String expected) throws Exception {
        BitMatrix code = new QRCodeWriter().encode(input, BarcodeFormat.QR_CODE, 336, 336);
        for (int i = 0; i < turns; i++) code.rotate90();
        int w = 720, h = 480, stride = w + 16;
        ByteBuffer plane = ByteBuffer.allocateDirect(3 + stride * (h - 1) + w);
        for (int i = 0; i < plane.capacity(); i++) plane.put(i, (byte) 230);
        for (int y = 0; y < 336; y++)
            for (int x = 0; x < 336; x++)
                if (code.get(x, y)) plane.put(3 + (y + 60) * stride + x + 170, (byte) 20);
        plane.position(3);
        expect(expected, QR.decode(plane, w, h, stride));
    }

    public static void main(String[] args) throws Exception {
        String base = "https://panel.example:8443";
        for (int i = 0; i < 4; i++) check(base + "/", i, base);
        check("https://panel.example", 0, "https://panel.example");
        for (String invalid : new String[]{"http://panel.example", base + "/api/status",
                base + "?token=demo", base + "#fragment", "https://name:pass@panel.example",
                "https://panel.example:65536", "https://panel.example:0", "intent://panel",
                "WIFI:T:WPA;S:Example;;", base + "\n", "https://panel.example\\@other.example",
                "just text", "https://" + new String(new char[300]).replace('\0', 'a')})
            check(invalid, 0, HermesQr.INVALID);
        expect(null, QR.decode(ByteBuffer.allocate(300 * 300), 300, 300, 300));
        expect(null, QR.decode(ByteBuffer.allocate(20), 300, 300, 300));
        expect(null, QR.decode(ByteBuffer.allocate(300 * 300), 300, 300, 299));
        System.out.println("PASS HermesQr: 4 rotations, padded frames, origins, rejected codes, blank and short frames");
    }
}
