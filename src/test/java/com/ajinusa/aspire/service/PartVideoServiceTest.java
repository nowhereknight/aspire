package com.ajinusa.aspire.service;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;

import javax.imageio.ImageIO;
import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.ajinusa.aspire.TestData;
import com.ajinusa.aspire.TestDb;
import com.ajinusa.aspire.util.UserException;

/**
 * "Part produced" media (owner, 2026-12-10): one MP4 video or PNG / JPEG picture per line, uploaded by
 * ADMIN on the line page; a subline without its own shows its main line's.
 */
class PartVideoServiceTest {

    private DataSource ds;
    private PartVideoService service;
    private long adminId;
    private long lineA;
    private long subA;

    @BeforeEach
    void setUp() throws Exception {
        ds = TestDb.create();
        service = new PartVideoService(ds);
        adminId = TestData.employee(ds, "1001", "ADMIN", "ACTIVE", null);
        new StructureImportService(ds).importCsv(new StringReader(
                "Line code,Line name,Parent line code,Section code,Section name,Station code,Station name\n"
                + "A-LINE,Line A,,S1,Section 1,A1,Station A1\n"
                + "A-SUB,Sub of A,A-LINE,S1,Sub section,AS1,Station AS1\n"), "s.csv", adminId, "UPLOAD");
        lineA = Long.parseLong(TestData.one(ds, "SELECT line_id FROM line WHERE line_code = 'A-LINE'"));
        subA = Long.parseLong(TestData.one(ds, "SELECT line_id FROM line WHERE line_code = 'A-SUB'"));
    }

    /** The start of a real MP4: a box size, then "ftyp", then a brand. */
    private static byte[] mp4(int length, byte fill) {
        byte[] data = new byte[length];
        java.util.Arrays.fill(data, fill);
        byte[] head = {0, 0, 0, 0x20, 'f', 't', 'y', 'p', 'i', 's', 'o', 'm'};
        System.arraycopy(head, 0, data, 0, head.length);
        return data;
    }

    /** A small real PNG picture. */
    private static byte[] png() throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(8, 5, BufferedImage.TYPE_INT_RGB), "png", out);
        return out.toByteArray();
    }

    @Test
    void onlyMp4VideosOrPicturesUpToTheLimit() throws Exception {
        assertThrows(UserException.class, () -> service.upload(adminId, lineA, null));
        assertThrows(UserException.class, () -> service.upload(adminId, lineA, new byte[0]));
        assertThrows(UserException.class, () -> service.upload(adminId, lineA,
                "not a video at all".getBytes(StandardCharsets.UTF_8)));
        assertThrows(UserException.class, () -> service.upload(adminId, lineA,
                mp4((int) PartVideoService.MAX_BYTES + 1, (byte) 1)));
        assertNull(service.own(lineA));
        assertEquals("0", TestData.one(ds, "SELECT COUNT(*) FROM audit_log WHERE action = 'LINE_PART_VIDEO'"));
    }

    @Test
    void uploadReplaceAndRemoveAreAudited() throws Exception {
        byte[] first = mp4(100, (byte) 1);
        service.upload(adminId, lineA, first);
        assertNotNull(service.own(lineA));
        assertTrue(service.own(lineA).isVideo());
        assertArrayEquals(first, (byte[]) service.content(lineA)[1]);

        byte[] second = mp4(200, (byte) 2);
        service.upload(adminId, lineA, second);
        assertArrayEquals(second, (byte[]) service.content(lineA)[1]);
        assertEquals("1", TestData.one(ds, "SELECT COUNT(*) FROM line_part_video"));

        assertTrue(service.remove(adminId, lineA));
        assertNull(service.content(lineA));
        assertFalse(service.remove(adminId, lineA));
        assertEquals("3", TestData.one(ds, "SELECT COUNT(*) FROM audit_log WHERE action = 'LINE_PART_VIDEO'"));
        assertTrue(TestData.one(ds, "SELECT details FROM audit_log WHERE action = 'LINE_PART_VIDEO' "
                + "ORDER BY audit_id FETCH FIRST 1 ROWS ONLY").startsWith("Line A: part video added"));
    }

    @Test
    void aPngPictureIsKeptWithItsType() throws Exception {
        byte[] picture = png();
        service.upload(adminId, lineA, picture);
        assertEquals("image/png", service.own(lineA).getContentType());
        assertFalse(service.own(lineA).isVideo());
        assertEquals("image/png", service.content(lineA)[0]);
        assertArrayEquals(picture, (byte[]) service.content(lineA)[1]);
        assertTrue(TestData.one(ds, "SELECT details FROM audit_log WHERE action = 'LINE_PART_VIDEO'")
                .startsWith("Line A: part picture added"));
    }

    @Test
    void aSublineShowsItsOwnElseItsMainLines() throws Exception {
        assertNull(service.shown(subA));
        service.upload(adminId, lineA, mp4(100, (byte) 1));
        // No file of its own: the subline shows the main line's.
        assertNull(service.own(subA));
        assertEquals(lineA, service.shown(subA).getLineId());

        service.upload(adminId, subA, png());
        assertEquals(subA, service.shown(subA).getLineId());
        assertEquals("image/png", service.shown(subA).getContentType());
        // The main line keeps its own.
        assertEquals(lineA, service.shown(lineA).getLineId());

        assertTrue(service.remove(adminId, subA));
        assertEquals(lineA, service.shown(subA).getLineId());
    }
}
