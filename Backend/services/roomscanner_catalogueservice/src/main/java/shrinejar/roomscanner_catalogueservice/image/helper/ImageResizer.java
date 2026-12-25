package shrinejar.roomscanner_catalogueservice.image.helper;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.Optional;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReadParam;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;

import shrinejar.roomscanner_catalogueservice.image.storage.ImageFiles;

/**
 * Makes the thumbnail and the full size of an uploaded picture. Small pictures are never enlarged. Saving a new
 * file also drops what a camera hides in the original, such as where the photo was taken.
 */
public final class ImageResizer {

    static final int THUMBNAIL_EDGE = 400;     // longest side, in pixels
    static final int FULL_EDGE = 1600;
    static final long MAX_PIXELS = 100_000_000L;   // a small file can unpack into a huge picture and fill the memory
    private static final float JPEG_QUALITY = 0.85f;

    private ImageResizer() {}

    /** Empty when the file cannot be read as a picture. */
    public static Optional<ImageFiles> resize(byte[] bytes, String contentType) {
        try {
            Optional<BufferedImage> read = read(bytes, contentType);
            if (read.isEmpty()) {
                return Optional.empty();
            }
            BufferedImage full = scale(read.get(), FULL_EDGE);
            if (ImageTypes.JPEG.equals(contentType)) {
                full = upright(full, JpegOrientation.of(bytes));
            }
            return Optional.of(new ImageFiles(contentType, write(scale(full, THUMBNAIL_EDGE), contentType), write(full, contentType)));
        } catch (IOException | RuntimeException ex) {
            // Damaged files, and rare kinds Java cannot read (such as CMYK JPEG), end up here
            return Optional.empty();
        }
    }

    // A very large picture is read at every 2nd, 3rd... pixel, still at least twice the full size
    private static Optional<BufferedImage> read(byte[] bytes, String contentType) throws IOException {
        ImageReader reader = ImageIO.getImageReadersByMIMEType(contentType).next();
        try (MemoryCacheImageInputStream input = new MemoryCacheImageInputStream(new ByteArrayInputStream(bytes))) {
            reader.setInput(input, true, true);
            int width = reader.getWidth(0);
            int height = reader.getHeight(0);
            if ((long) width * height > MAX_PIXELS) {
                return Optional.empty();
            }
            int step = Math.max(1, Math.max(width, height) / (2 * FULL_EDGE));
            ImageReadParam options = reader.getDefaultReadParam();
            options.setSourceSubsampling(step, step, 0, 0);
            return Optional.of(reader.read(0, options));
        } finally {
            reader.dispose();
        }
    }

    // Halving step by step first keeps small results sharp
    private static BufferedImage scale(BufferedImage image, int maxEdge) {
        int longest = Math.max(image.getWidth(), image.getHeight());
        BufferedImage current = image;
        while (longest / 2 >= maxEdge) {
            current = draw(current, half(current.getWidth()), half(current.getHeight()));
            longest = Math.max(current.getWidth(), current.getHeight());
        }
        double factor = Math.min(1.0, (double) maxEdge / longest);
        return draw(current, Math.max(1, (int) Math.round(current.getWidth() * factor)), Math.max(1, (int) Math.round(current.getHeight() * factor)));
    }

    private static int half(int length) {
        return Math.max(1, length / 2);
    }

    private static BufferedImage draw(BufferedImage image, int width, int height) {
        BufferedImage result = new BufferedImage(width, height, typeFor(image));
        Graphics2D graphics = result.createGraphics();
        graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        graphics.drawImage(image, 0, 0, width, height, null);
        graphics.dispose();
        return result;
    }

    private static int typeFor(BufferedImage image) {
        return image.getColorModel().hasAlpha() ? BufferedImage.TYPE_INT_ARGB : BufferedImage.TYPE_INT_RGB;
    }

    // Phones save photos sideways with a note saying how to turn them. The note is lost in the new file, so turn it here
    private static BufferedImage upright(BufferedImage image, int orientation) {
        int width = image.getWidth();
        int height = image.getHeight();
        AffineTransform turn = switch (orientation) {
            case 2 -> new AffineTransform(-1, 0, 0, 1, width, 0);
            case 3 -> new AffineTransform(-1, 0, 0, -1, width, height);
            case 4 -> new AffineTransform(1, 0, 0, -1, 0, height);
            case 5 -> new AffineTransform(0, 1, 1, 0, 0, 0);
            case 6 -> new AffineTransform(0, 1, -1, 0, height, 0);
            case 7 -> new AffineTransform(0, -1, -1, 0, height, width);
            case 8 -> new AffineTransform(0, -1, 1, 0, 0, width);
            default -> null;
        };
        if (turn == null) {
            return image;
        }
        boolean sideways = orientation >= 5;
        BufferedImage result = new BufferedImage(sideways ? height : width, sideways ? width : height, typeFor(image));
        Graphics2D graphics = result.createGraphics();
        graphics.drawImage(image, turn, null);
        graphics.dispose();
        return result;
    }

    private static byte[] write(BufferedImage image, String contentType) throws IOException {
        ImageWriter writer = ImageIO.getImageWritersByMIMEType(contentType).next();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (MemoryCacheImageOutputStream output = new MemoryCacheImageOutputStream(bytes)) {
            writer.setOutput(output);
            ImageWriteParam options = writer.getDefaultWriteParam();
            if (ImageTypes.JPEG.equals(contentType)) {
                options.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
                options.setCompressionQuality(JPEG_QUALITY);
            }
            writer.write(null, new IIOImage(image, null, null), options);
        } finally {
            writer.dispose();
        }
        return bytes.toByteArray();
    }
}
