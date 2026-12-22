package local.notificationpanel;

import com.google.zxing.BinaryBitmap;
import com.google.zxing.PlanarYUVLuminanceSource;
import com.google.zxing.ReaderException;
import com.google.zxing.common.HybridBinarizer;
import com.google.zxing.qrcode.QRCodeReader;
import java.nio.ByteBuffer;

/** Frames are camera Y planes, including row padding. Never return arbitrary QR text. */
final class HermesQr {
    static final String INVALID = "";
    private final QRCodeReader reader = new QRCodeReader();
    private byte[] pixels = new byte[0];

    // null means keep looking. An empty string means a QR was read but is not a panel origin.
    String decode(ByteBuffer y, int width, int height, int stride) {
        if (width <= 0 || height <= 0 || stride < width || width > 4096 || height > 4096
                || (long) stride * (height - 1) + width > y.remaining()) return null;
        if (pixels.length != width * height) pixels = new byte[width * height];
        int start = y.position();
        for (int i = 0; i < height; i++) {
            y.position(start + i * stride);
            y.get(pixels, i * width, width);
        }
        PlanarYUVLuminanceSource source = new PlanarYUVLuminanceSource(
                pixels, width, height, 0, 0, width, height, false);
        try {
            String text = reader.decode(new BinaryBitmap(new HybridBinarizer(source))).getText();
            if (text == null || text.length() > 300 || !text.matches("[!-~]+")) return INVALID;
            String address = HermesStatus.origin(text);
            return address == null ? INVALID : address;
        } catch (ReaderException | RuntimeException unreadable) {
            return null;
        } finally {
            reader.reset();
        }
    }
}
