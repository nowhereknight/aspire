package com.ajinusa.aspire.util;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.Base64;

import javax.imageio.ImageIO;

/**
 * Checks a signature drawn on screen (owner, 2026-12-01; js/signature-pad.js sends it
 * as a "data:image/png;base64,..." text). Accepted only if it really is a PNG picture
 * (read with the JDK's ImageIO, no extra library), not too big, and something was
 * actually drawn on it (an empty box is refused).
 */
public final class SignatureImage {

    /** Largest PNG accepted (a signature is usually 5-30 KB). */
    public static final int MAX_BYTES = 300 * 1024;
    private static final int MAX_SIDE = 2000;
    /** At least this many inked pixels: a real stroke, not a stray tap. */
    private static final int MIN_INK = 60;
    private static final String PREFIX = "data:image/png;base64,";

    private SignatureImage() {
    }

    /**
     * The PNG bytes of a drawn signature.
     *
     * @throws UserException cert.signRequired (nothing drawn) or cert.signatureBad (not a usable picture)
     */
    public static byte[] decode(String dataUrl) {
        if (dataUrl == null || dataUrl.trim().isEmpty()) {
            throw new UserException("cert.signRequired");
        }
        String text = dataUrl.trim();
        if (!text.startsWith(PREFIX) || text.length() > PREFIX.length() + (MAX_BYTES * 4 / 3) + 8) {
            throw new UserException("cert.signatureBad");
        }
        byte[] png;
        try {
            png = Base64.getDecoder().decode(text.substring(PREFIX.length()));
        } catch (IllegalArgumentException e) {
            throw new UserException("cert.signatureBad");
        }
        check(png);
        return png;
    }

    /** Checks PNG bytes (see decode). */
    public static void check(byte[] png) {
        if (png == null || png.length < 8 || png.length > MAX_BYTES
                || (png[0] & 0xFF) != 0x89 || png[1] != 'P' || png[2] != 'N' || png[3] != 'G') {
            throw new UserException("cert.signatureBad");
        }
        BufferedImage img;
        try {
            img = ImageIO.read(new ByteArrayInputStream(png));
        } catch (IOException | RuntimeException e) {
            throw new UserException("cert.signatureBad");
        }
        if (img == null || img.getWidth() > MAX_SIDE || img.getHeight() > MAX_SIDE) {
            throw new UserException("cert.signatureBad");
        }
        if (ink(img) < MIN_INK) {
            throw new UserException("cert.signRequired");
        }
    }

    /** Pixels that are drawn: not transparent and not near-white. */
    private static int ink(BufferedImage img) {
        int n = 0;
        for (int y = 0; y < img.getHeight(); y++) {
            for (int x = 0; x < img.getWidth(); x++) {
                int argb = img.getRGB(x, y);
                int a = argb >>> 24;
                int r = (argb >> 16) & 0xFF;
                int g = (argb >> 8) & 0xFF;
                int b = argb & 0xFF;
                if (a > 64 && (r + g + b) < 600) {
                    n++;
                    if (n >= MIN_INK) {
                        return n;
                    }
                }
            }
        }
        return n;
    }
}
