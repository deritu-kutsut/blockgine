package dev.deritu.blockgine.asset;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;

/** Reads PNG and JPEG images. A small file cannot ask for gigabytes: the size is checked before decoding. */
public final class Images {
    private interface Use<T> {
        T with(ImageReader reader) throws IOException;
    }

    private Images() {}

    private static <T> T open(byte[] file, Use<T> use) throws IOException {
        try (var input = ImageIO.createImageInputStream(new ByteArrayInputStream(file))) {
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw new IOException("Unknown image format");
            ImageReader reader = readers.next();
            try {
                reader.setInput(input);
                return use.with(reader);
            } finally {
                reader.dispose();
            }
        } catch (RuntimeException e) {
            throw new IOException("Damaged image", e);
        }
    }

    /** {@code maxSide} is the longest side that is accepted. With {@code sample} over 0, pixels are skipped to get about that many on each side. */
    public static BufferedImage read(byte[] file, int maxSide, int sample) throws IOException {
        return open(file, reader -> {
            int width = reader.getWidth(0), height = reader.getHeight(0);
            if (width < 1 || height < 1 || width > maxSide || height > maxSide) throw new IOException("Image size not supported: " + width + " x " + height);
            var options = reader.getDefaultReadParam();
            if (sample > 0) options.setSourceSubsampling(Math.max(1, width / sample), Math.max(1, height / sample), 0, 0);
            return reader.read(0, options);
        });
    }

    /** The pixels of an image that brings numbers, such as a normal map: 0xAARRGGBB, as they are in the file. */
    public static int[] numbers(BufferedImage image) {
        int width = image.getWidth(), height = image.getHeight();
        int[] out = new int[width * height];
        if (image.getRaster().getNumBands() > 1 || image.getColorModel() instanceof java.awt.image.IndexColorModel || image.getSampleModel().getSampleSize(0) != 8) return image.getRGB(0, 0, width, height, out, 0, width);
        // Java would make the greys lighter.
        image.getRaster().getSamples(0, 0, width, height, 0, out);
        for (int i = 0; i < out.length; i++) out[i] = 0xFF000000 | out[i] * 0x010101;
        return out;
    }

    /** A PNG with these pixels, 0xAARRGGBB. */
    static byte[] png(int width, int height, int[] pixels) throws IOException {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(0, 0, width, height, pixels, 0, width);
        var out = new java.io.ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    /** The width and the height that the file says, without decoding it. */
    public static int[] size(byte[] file) throws IOException {
        return open(file, reader -> new int[] {reader.getWidth(0), reader.getHeight(0)});
    }

    public static boolean isPng(byte[] file) {
        return file.length > 24 && (file[0] & 0xFF) == 0x89 && file[1] == 'P' && file[2] == 'N' && file[3] == 'G';
    }

    /** The longest side, or 0 if it is not an image. */
    public static int side(byte[] file) {
        try {
            return open(file, reader -> Math.max(reader.getWidth(0), reader.getHeight(0)));
        } catch (IOException e) {
            return 0;
        }
    }

    public static boolean isJpeg(byte[] file) {
        return file.length > 3 && (file[0] & 0xFF) == 0xFF && (file[1] & 0xFF) == 0xD8;
    }
}
