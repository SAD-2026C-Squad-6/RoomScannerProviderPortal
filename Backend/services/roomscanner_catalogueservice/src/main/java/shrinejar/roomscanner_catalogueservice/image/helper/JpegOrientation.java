package shrinejar.roomscanner_catalogueservice.image.helper;

import java.nio.BufferUnderflowException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;

/** Reads the EXIF orientation of a JPEG: 1 is upright, 2 to 8 say how a viewer must turn or mirror it. */
final class JpegOrientation {

    private static final int UPRIGHT = 1;
    private static final int APP1 = 0xE1;              // the segment that holds EXIF
    private static final int START_OF_SCAN = 0xDA;     // the picture itself; EXIF comes before it
    private static final int EXIF = 0x45786966;        // "Exif"
    private static final int ORIENTATION_TAG = 0x0112;

    private JpegOrientation() {}

    static int of(byte[] jpeg) {
        try {
            ByteBuffer data = ByteBuffer.wrap(jpeg).position(2);
            while ((data.get() & 0xFF) == 0xFF) {
                int marker = data.get() & 0xFF;
                int next = data.position() + (data.getShort() & 0xFFFF);
                if (marker == START_OF_SCAN) {
                    return UPRIGHT;
                }
                if (marker == APP1 && data.getInt() == EXIF) {
                    data.getShort();   // two zero bytes
                    return inExif(data.slice());
                }
                data.position(next);
            }
        } catch (BufferUnderflowException | IllegalArgumentException | IndexOutOfBoundsException ex) {
            // A damaged note only means the picture is shown as it was saved
        }
        return UPRIGHT;
    }

    private static int inExif(ByteBuffer exif) {
        exif.order(exif.getShort(0) == 0x4949 ? ByteOrder.LITTLE_ENDIAN : ByteOrder.BIG_ENDIAN);
        int directory = exif.getInt(4);
        int entries = exif.getShort(directory) & 0xFFFF;
        for (int index = 0; index < entries; index++) {
            int entry = directory + 2 + index * 12;
            if ((exif.getShort(entry) & 0xFFFF) == ORIENTATION_TAG) {
                int value = exif.getShort(entry + 8) & 0xFFFF;
                return value >= 1 && value <= 8 ? value : UPRIGHT;
            }
        }
        return UPRIGHT;
    }
}
