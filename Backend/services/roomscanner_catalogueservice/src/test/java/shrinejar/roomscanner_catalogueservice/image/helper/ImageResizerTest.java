package shrinejar.roomscanner_catalogueservice.image.helper;

import static org.assertj.core.api.Assertions.assertThat;

import java.awt.image.BufferedImage;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.zip.CRC32;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import shrinejar.roomscanner_catalogueservice.image.TestImages;
import shrinejar.roomscanner_catalogueservice.image.storage.ImageFiles;

class ImageResizerTest {

    @ParameterizedTest
    @CsvSource({ "4000,3000,1600,1200,400,300", "900,1800,800,1600,200,400", "1000,500,1000,500,400,200", "1,1,1,1,1,1" })
    void makesBothSizesInProportionAndNeverEnlarges(int width, int height, int fullWidth, int fullHeight, int thumbWidth, int thumbHeight) {
        ImageFiles files = ImageResizer.resize(TestImages.jpeg(width, height), ImageTypes.JPEG).orElseThrow();

        assertThat(files.contentType()).isEqualTo(ImageTypes.JPEG);
        assertThat(ImageTypes.detect(files.full())).contains(ImageTypes.JPEG);
        assertSize(files.full(), fullWidth, fullHeight);
        assertSize(files.thumbnail(), thumbWidth, thumbHeight);
    }

    @Test
    void aPngStaysAPngAndKeepsItsTransparency() {
        byte[] clear = TestImages.write(new BufferedImage(500, 500, BufferedImage.TYPE_INT_ARGB), "png");

        ImageFiles files = ImageResizer.resize(clear, ImageTypes.PNG).orElseThrow();

        assertThat(ImageTypes.detect(files.thumbnail())).contains(ImageTypes.PNG);
        assertThat(TestImages.read(files.thumbnail()).getRGB(10, 10) >>> 24).isZero();
    }

    // The saved picture is red on its left. Each value names the side that must be red once it is turned as asked
    @ParameterizedTest
    @CsvSource({ "1,left", "2,right", "3,right", "4,left", "5,top", "6,top", "7,bottom", "8,bottom" })
    void turnsPhonePhotosTheRightWayUp(int orientation, String redSide) {
        ImageFiles files = ImageResizer.resize(TestImages.jpegWithOrientation(80, 40, orientation), ImageTypes.JPEG).orElseThrow();

        boolean sideways = orientation >= 5;
        assertSize(files.full(), sideways ? 40 : 80, sideways ? 80 : 40);
        BufferedImage picture = TestImages.read(files.full());
        int right = picture.getWidth() - 1;
        int bottom = picture.getHeight() - 1;
        int x = switch (redSide) { case "left" -> 5; case "right" -> right - 5; default -> right / 2; };
        int y = switch (redSide) { case "top" -> 5; case "bottom" -> bottom - 5; default -> bottom / 2; };
        assertThat(isRed(picture.getRGB(x, y))).isTrue();
        assertThat(isRed(picture.getRGB(right - x, bottom - y))).isFalse();
    }

    @Test
    void dropsWhatTheCameraHidInTheFile() {
        byte[] original = TestImages.jpegWithOrientation(80, 40, 6);

        ImageFiles files = ImageResizer.resize(original, ImageTypes.JPEG).orElseThrow();

        assertThat(new String(original, StandardCharsets.ISO_8859_1)).contains("Exif");
        assertThat(new String(files.full(), StandardCharsets.ISO_8859_1)).doesNotContain("Exif");
    }

    @Test
    void refusesDamagedAndHugePictures() {
        assertThat(ImageResizer.resize(Arrays.copyOf(TestImages.jpeg(100, 100), 20), ImageTypes.JPEG)).isEmpty();
        assertThat(ImageResizer.resize(Arrays.copyOf(TestImages.png(100, 100), 20), ImageTypes.PNG)).isEmpty();

        // A tiny file that claims to be 20000 x 20000 is refused before it is unpacked
        assertThat(ImageResizer.resize(claimSize(TestImages.png(10, 10), 20_000), ImageTypes.PNG)).isEmpty();
    }

    @Test
    void aBrokenTurnNoteIsIgnored() {
        assertThat(JpegOrientation.of(TestImages.jpegWithOrientation(8, 8, 6))).isEqualTo(6);
        assertThat(JpegOrientation.of(TestImages.jpegWithOrientation(8, 8, 99))).isEqualTo(1);
        assertThat(JpegOrientation.of(Arrays.copyOf(TestImages.jpegWithOrientation(8, 8, 6), 25))).isEqualTo(1);
        assertThat(JpegOrientation.of(new byte[0])).isEqualTo(1);
    }

    private static void assertSize(byte[] bytes, int width, int height) {
        BufferedImage picture = TestImages.read(bytes);
        assertThat(picture.getWidth()).isEqualTo(width);
        assertThat(picture.getHeight()).isEqualTo(height);
    }

    private static boolean isRed(int rgb) {
        return ((rgb >> 16) & 0xFF) > 180 && (rgb & 0xFF) < 80;
    }

    // Rewrites the width and height in a PNG's header, with a correct checksum
    private static byte[] claimSize(byte[] png, int edge) {
        ByteBuffer data = ByteBuffer.wrap(png.clone());
        data.putInt(16, edge).putInt(20, edge);
        CRC32 checksum = new CRC32();
        checksum.update(data.array(), 12, 17);
        return data.putInt(29, (int) checksum.getValue()).array();
    }
}
