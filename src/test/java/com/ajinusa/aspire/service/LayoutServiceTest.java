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
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import javax.imageio.ImageIO;
import javax.sql.DataSource;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import com.ajinusa.aspire.TestData;
import com.ajinusa.aspire.TestDb;
import com.ajinusa.aspire.model.LayoutSpot;
import com.ajinusa.aspire.util.UserException;

/**
 * Layout pictures (owner, 2026-12-01): one per line (boxes over stations) and one per area
 * (the building, boxes over lines; two areas in one building share a picture).
 */
class LayoutServiceTest {

    private DataSource ds;
    private LayoutService service;
    private long adminId;
    private long lineA;
    private long subA;
    private long lineB;
    private long lineC;
    private long a1;
    private long b1;
    private long main1;
    private long main2;
    private long ckd;

    @BeforeEach
    void setUp() throws Exception {
        ds = TestDb.create();
        service = new LayoutService(ds);
        adminId = TestData.employee(ds, "1001", "ADMIN", "ACTIVE", null);
        new StructureImportService(ds).importCsv(new StringReader(
                "Line code,Line name,Parent line code,Section code,Section name,Station code,Station name\n"
                + "A-LINE,Line A,,S1,Section 1,A1,Station A1\n"
                + "A-SUB,Sub of A,A-LINE,S1,Sub section,AS1,Station AS1\n"
                + "B-LINE,Line B,,S1,Section 1,B1,Station B1\n"
                + "C-LINE,Line C,,S1,Section 1,C1,Station C1\n"), "s.csv", adminId, "UPLOAD");
        lineA = id("SELECT line_id FROM line WHERE line_code = 'A-LINE'");
        subA = id("SELECT line_id FROM line WHERE line_code = 'A-SUB'");
        lineB = id("SELECT line_id FROM line WHERE line_code = 'B-LINE'");
        lineC = id("SELECT line_id FROM line WHERE line_code = 'C-LINE'");
        a1 = id("SELECT station_id FROM station WHERE station_code = 'A1'");
        b1 = id("SELECT station_id FROM station WHERE station_code = 'B1'");
        // Main #1 (line A, its subline follows) and Main #2 (line B) share a building; CKD (line C).
        main1 = area("Main #1", lineA);
        main2 = area("Main #2", lineB);
        ckd = area("CKD", lineC);
    }

    private long area(String name, long lineId) throws Exception {
        TestData.exec(ds, "INSERT INTO area (name) VALUES (?)", name);
        long areaId = id("SELECT area_id FROM area WHERE name = '" + name + "'");
        TestData.exec(ds, "UPDATE line SET area_id = ? WHERE line_id = ?", areaId, lineId);
        return areaId;
    }

    private long id(String sql) throws Exception {
        return Long.parseLong(TestData.one(ds, sql));
    }

    private static byte[] picture(String format, int w, int h) throws Exception {
        BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(img, format, out);
        return out.toByteArray();
    }

    @Test
    void picturesAreCheckedByTheirContent() throws Exception {
        assertEquals("image/png", LayoutService.typeOf(picture("png", 40, 20)));
        assertEquals("image/jpeg", LayoutService.typeOf(picture("jpg", 40, 20)));
        assertArrayEquals(new int[] {40, 20}, LayoutService.sizeOf(picture("png", 40, 20)));

        // A text file (even if the browser calls it a picture), nothing, or too big: refused.
        byte[] text = "<svg onload=alert(1)>".getBytes(StandardCharsets.UTF_8);
        assertThrows(UserException.class, () -> service.upload(adminId, lineA, null, text));
        assertThrows(UserException.class, () -> service.upload(adminId, lineA, null, new byte[0]));
        assertThrows(UserException.class, () -> service.upload(adminId, lineA, null, new byte[LayoutService.MAX_BYTES + 1]));
        // Starts like a PNG but is not one.
        byte[] fake = new byte[] {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10, 1, 2, 3};
        assertThrows(UserException.class, () -> service.upload(adminId, lineA, null, fake));
        assertEquals(0, TestData.count(ds, "SELECT COUNT(*) FROM layout_image"));
    }

    @Test
    void uploadReplaceAndRemoveKeepOnePicturePerLine() throws Exception {
        assertNull(service.lineLayout(lineA).getImage());
        service.upload(adminId, lineA, null, picture("png", 800, 400));
        service.saveSpot(adminId, lineA, null, a1, null, 10, 20, 5, 5);

        // Replacing keeps the same picture row and its boxes.
        service.upload(adminId, lineA, null, picture("jpg", 1600, 800));
        LayoutService.Layout lay = service.lineLayout(lineA);
        assertEquals("image/jpeg", lay.getImage().getContentType());
        assertEquals(1600, lay.getImage().getWidth());
        assertEquals(1, lay.getSpots().size());
        assertEquals(1, TestData.count(ds, "SELECT COUNT(*) FROM layout_image"));
        assertNotNull(service.picture(lay.getImage().getImageId())[1]);
        assertEquals(Collections.singleton(lineA), service.linesWithPicture());

        // An area picture is separate.
        service.upload(adminId, null, main1, picture("png", 100, 100));
        assertEquals(2, TestData.count(ds, "SELECT COUNT(*) FROM layout_image"));

        assertTrue(service.removePicture(adminId, lineA, null));
        assertFalse(service.removePicture(adminId, lineA, null)); // nothing left: "nothing changed"
        assertEquals(0, TestData.count(ds, "SELECT COUNT(*) FROM layout_spot"));
        assertEquals(4, TestData.count(ds, "SELECT COUNT(*) FROM audit_log WHERE action = 'LAYOUT_IMAGE'"));
    }

    @Test
    void stationBoxesBelongToTheirLineAndStayInsideThePicture() throws Exception {
        assertThrows(UserException.class, () -> service.saveSpot(adminId, lineA, null, a1, null, 1, 1, 5, 5)); // no picture
        service.upload(adminId, lineA, null, picture("png", 800, 400));

        // A station of another line cannot be marked on this picture.
        assertThrows(UserException.class, () -> service.saveSpot(adminId, lineA, null, b1, null, 1, 1, 5, 5));
        // A box too small, or not a number, is refused.
        assertThrows(UserException.class, () -> service.saveSpot(adminId, lineA, null, a1, null, 1, 1, 0.1, 5));
        assertThrows(UserException.class, () -> service.saveSpot(adminId, lineA, null, a1, null, Double.NaN, 1, 5, 5));

        // Past the edge: kept inside the picture.
        service.saveSpot(adminId, lineA, null, a1, null, 97, -3, 10, 10);
        LayoutSpot s = service.lineLayout(lineA).getSpots().get(0);
        assertEquals(97, s.getX(), 0.001);
        assertEquals(0, s.getY(), 0.001);
        assertEquals(3, s.getW(), 0.001);
        assertEquals("Section 1", s.getSection().getName());

        // Marking again moves the box (still one per station).
        service.saveSpot(adminId, lineA, null, a1, null, 40, 40, 10, 10);
        List<LayoutSpot> spots = service.lineLayout(lineA).getSpots();
        assertEquals(1, spots.size());
        assertEquals(40, spots.get(0).getX(), 0.001);
        assertNotNull(service.lineLayout(lineA).getSpotOf().get(a1));

        assertTrue(service.removeSpot(adminId, lineA, null, a1, null));
        assertFalse(service.removeSpot(adminId, lineA, null, a1, null));
        assertEquals(3, TestData.count(ds, "SELECT COUNT(*) FROM audit_log WHERE action = 'LAYOUT_SPOT'"));
    }

    @Test
    void aBoxCanBeAShape() throws Exception {
        // An L-shaped line (owner, 2026-12-01): corners in percent; the outer box comes from them.
        service.upload(adminId, null, main1, picture("png", 1000, 500));
        service.saveSpot(adminId, null, main1, null, lineA, 0, 0, 0, 0, "10,10 50,10 50,20 20,20 20,60 10,60");
        LayoutSpot l = service.areaLayout(main1).getSpotOf().get(lineA);
        assertTrue(l.isShape());
        assertEquals(10, l.getX(), 0.001);
        assertEquals(10, l.getY(), 0.001);
        assertEquals(40, l.getW(), 0.001);
        assertEquals(50, l.getH(), 0.001);
        // Drawn inside its outer box: the first corner is the box's top left.
        assertTrue(l.getShapePoints().startsWith("0.00,0.00 100.00,0.00 100.00,20.00"), l.getShapePoints());

        // Corners past the edge are kept inside; too few corners, nonsense or a sliver: refused.
        service.saveSpot(adminId, null, main1, null, lineA, 0, 0, 0, 0, "-5,10 120,10 50,40");
        assertEquals(0, service.areaLayout(main1).getSpotOf().get(lineA).getX(), 0.001);
        assertThrows(UserException.class, () -> service.saveSpot(adminId, null, main1, null, lineA, 0, 0, 0, 0, "10,10 20,20"));
        assertThrows(UserException.class, () -> service.saveSpot(adminId, null, main1, null, lineA, 0, 0, 0, 0, "10,10 x,20 30,30"));
        assertThrows(UserException.class, () -> service.saveSpot(adminId, null, main1, null, lineA, 0, 0, 0, 0, "10,10 10.1,30 10.2,50"));

        // Marking it again as a rectangle makes it a plain box.
        service.saveSpot(adminId, null, main1, null, lineA, 5, 5, 10, 10, "");
        assertFalse(service.areaLayout(main1).getSpotOf().get(lineA).isShape());
    }

    @Test
    void twoAreasInOneBuildingShareOnePicture() throws Exception {
        service.upload(adminId, null, main1, picture("png", 1000, 500));
        // Main #2 uses Main #1's picture (same building).
        assertTrue(service.setLayoutFrom(adminId, main2, main1));
        assertFalse(service.setLayoutFrom(adminId, main2, main1)); // no change
        // Main #2 then cannot upload its own, Main #1 cannot share (others use its picture),
        // and nobody can use Main #2's (it uses another's itself).
        assertThrows(UserException.class, () -> service.upload(adminId, null, main2, picture("png", 10, 10)));
        assertThrows(UserException.class, () -> service.setLayoutFrom(adminId, main1, ckd));
        assertThrows(UserException.class, () -> service.setLayoutFrom(adminId, ckd, main2));

        // Lines of both areas are marked on the one picture; CKD's line is refused.
        service.saveSpot(adminId, null, main1, null, lineA, 10, 10, 20, 20);
        service.saveSpot(adminId, null, main1, null, subA, 10, 40, 20, 20);
        service.saveSpot(adminId, null, main1, null, lineB, 50, 10, 20, 20);
        assertThrows(UserException.class, () -> service.saveSpot(adminId, null, main1, null, lineC, 1, 1, 5, 5));
        // A station cannot be put on an area picture.
        assertThrows(UserException.class, () -> service.saveSpot(adminId, null, main1, a1, null, 1, 1, 5, 5));

        // Main #1: its lines lit, Main #2's greyed. A subline's box opens its main line's roster.
        LayoutService.Layout one = service.areaLayout(main1);
        assertEquals(3, one.getSpots().size());
        assertFalse(one.getSpotOf().get(lineA).isDim());
        assertFalse(one.getSpotOf().get(subA).isDim());
        assertTrue(one.getSpotOf().get(lineB).isDim());
        assertEquals(lineA, one.getSpotOf().get(subA).getRosterLineId());
        assertEquals(3, one.getLines().size()); // A, its subline, B can be marked
        assertEquals("Main #2", one.getSharedWith().get(0).getName());

        // Main #2: the same picture, the other way round.
        LayoutService.Layout two = service.areaLayout(main2);
        assertEquals(one.getImage().getImageId(), two.getImage().getImageId());
        assertEquals("Main #1", two.getSharedFrom().getName());
        assertTrue(two.getSpotOf().get(lineA).isDim());
        assertFalse(two.getSpotOf().get(lineB).isDim());

        // Roster list: areas with a picture, mine first (CKD has none yet).
        List<LayoutService.Layout> list = service.areaLayouts(Collections.singleton(lineB));
        assertEquals(2, list.size());
        assertEquals("Main #2", list.get(0).getArea().getName());

        // Home page: only my areas, MY lines lit.
        List<LayoutService.Layout> home = service.myAreaLayouts(Arrays.asList(subA));
        assertEquals(1, home.size());
        assertTrue(home.get(0).getSpotOf().get(lineA).isDim());
        assertFalse(home.get(0).getSpotOf().get(subA).isDim());

        // Areas screen: own picture / shared.
        assertTrue(service.areaPictures().getOwn().contains(main1));
        assertEquals("Main #1", service.areaPictures().getSharedFrom().get(main2));

        // Back to its own: Main #2 sees no picture until one is uploaded.
        assertTrue(service.setLayoutFrom(adminId, main2, null));
        assertNull(service.areaLayout(main2).getImage());
    }

    @Test
    void rosterShowsTheFamilysPictures() throws Exception {
        assertTrue(service.familyLayouts(lineA).isEmpty());
        service.upload(adminId, subA, null, picture("png", 100, 100));
        service.upload(adminId, lineA, null, picture("png", 100, 100));
        service.upload(adminId, lineB, null, picture("png", 100, 100));
        List<LayoutService.Layout> family = service.familyLayouts(lineA);
        assertEquals(2, family.size());
        assertEquals(lineA, family.get(0).getLine().getLineId()); // main line first
        assertEquals(subA, family.get(1).getLine().getLineId());
    }

    @Test
    void aLineCanUseAnotherLinesPicture() throws Exception {
        long as1 = id("SELECT station_id FROM station WHERE station_code = 'AS1'");
        // Only a line that has a picture can be chosen.
        assertThrows(UserException.class, () -> service.setLineLayoutFrom(adminId, subA, lineA));
        service.upload(adminId, lineA, null, picture("png", 100, 100));
        assertEquals(Collections.singletonList(lineA), ids(service.pictureSources()));

        // The subline uses line A's picture; its station is marked there, from line A's page.
        assertTrue(service.setLineLayoutFrom(adminId, subA, lineA));
        assertFalse(service.setLineLayoutFrom(adminId, subA, lineA)); // nothing changed
        service.saveSpot(adminId, lineA, null, a1, null, 10, 10, 5, 5);
        // ... or from the subline's own page (owner, 2026-12-02): saved on line A's picture.
        service.saveSpot(adminId, subA, null, as1, null, 30, 10, 5, 5);
        assertNotNull(service.lineLayout(lineA).getSpotOf().get(as1));
        // From the subline's page, line A's own boxes cannot be moved or removed.
        assertThrows(UserException.class, () -> service.saveSpot(adminId, subA, null, a1, null, 50, 50, 5, 5));
        assertThrows(UserException.class, () -> service.removeSpot(adminId, subA, null, a1, null));
        // Line B's station is not on that picture.
        assertThrows(UserException.class, () -> service.saveSpot(adminId, lineA, null, b1, null, 50, 10, 5, 5));
        // The subline cannot get its own picture while it uses line A's; line A cannot use another's.
        assertThrows(UserException.class, () -> service.upload(adminId, subA, null, picture("png", 100, 100)));
        service.upload(adminId, lineB, null, picture("png", 100, 100));
        assertThrows(UserException.class, () -> service.setLineLayoutFrom(adminId, lineA, lineB));

        // Line A's page: both stations, nothing greyed, "also used by" the subline.
        LayoutService.Layout own = service.lineLayout(lineA);
        assertEquals(2, own.getSpots().size());
        assertFalse(own.getSpotOf().get(as1).isDim());
        assertEquals(Collections.singletonList(subA), ids(own.getSharedWithLines()));
        // The subline's page: line A's picture, only its own station lit.
        LayoutService.Layout shared = service.lineLayout(subA);
        assertEquals(lineA, shared.getSharedFromLine().getLineId());
        assertEquals(own.getImage().getImageId(), shared.getImage().getImageId());
        assertTrue(shared.getSpotOf().get(a1).isDim());
        assertFalse(shared.getSpotOf().get(as1).isDim());
        assertEquals(1, shared.getLegendSections().size());

        // Roster of the family: the picture once, both lines lit.
        List<LayoutService.Layout> family = service.familyLayouts(lineA);
        assertEquals(1, family.size());
        assertFalse(family.get(0).getSpotOf().get(as1).isDim());
        assertFalse(family.get(0).getSpotOf().get(a1).isDim());
        assertEquals("Line A", service.linesSharingPicture().get(subA));

        // Line C uses it too (another family): on line C's roster, line A's stations are grey.
        assertTrue(service.setLineLayoutFrom(adminId, lineC, lineA));
        long c1 = id("SELECT station_id FROM station WHERE station_code = 'C1'");
        service.saveSpot(adminId, lineA, null, c1, null, 60, 10, 5, 5);
        LayoutService.Layout onC = service.familyLayouts(lineC).get(0);
        assertTrue(onC.getSpotOf().get(a1).isDim());
        assertFalse(onC.getSpotOf().get(c1).isDim());

        // Back to its own picture: none until one is uploaded.
        assertTrue(service.setLineLayoutFrom(adminId, subA, null));
        assertNull(service.lineLayout(subA).getImage());
        assertEquals(3, TestData.count(ds, "SELECT COUNT(*) FROM audit_log WHERE action = 'LAYOUT_IMAGE' AND entity = 'LINE'"));
    }

    @Test
    void autoloaderSymbolsGoOnTheLinePicture() throws Exception {
        // No picture yet: refused.
        assertThrows(UserException.class, () -> service.addMarker(adminId, lineA, "R", 10, 10, 8, 6));
        service.upload(adminId, lineA, null, picture("png", 100, 100));
        service.addMarker(adminId, lineA, "R", 10, 20, 8, 6);
        service.addMarker(adminId, lineA, "D", 90, 90, 30, 30); // kept inside the picture: 10 x 10
        // Wrong arrow, or a rectangle too small: refused.
        assertThrows(UserException.class, () -> service.addMarker(adminId, lineA, "X", 10, 10, 8, 6));
        assertThrows(UserException.class, () -> service.addMarker(adminId, lineA, "", 10, 10, 8, 6));
        assertThrows(UserException.class, () -> service.addMarker(adminId, lineA, "RL", 10, 10, 8, 6));
        assertThrows(UserException.class, () -> service.addMarker(adminId, lineA, "R", 10, 10, 0, 6));
        assertThrows(UserException.class, () -> service.addMarker(adminId, lineA, "R", Double.NaN, 10, 8, 6));

        List<com.ajinusa.aspire.model.LayoutMarker> m = service.lineLayout(lineA).getMarkers();
        assertEquals(2, m.size());
        assertEquals("AUTOLOADER", m.get(0).getKind());
        assertEquals(8.0, m.get(0).getW(), 0.001);
        assertEquals("D", m.get(1).getDirection());
        assertEquals(10.0, m.get(1).getW(), 0.001);
        assertEquals(10.0, m.get(1).getH(), 0.001);

        // A line using line A's picture sees (and can add) them there.
        assertTrue(service.setLineLayoutFrom(adminId, subA, lineA));
        assertEquals(2, service.lineLayout(subA).getMarkers().size());
        service.addMarker(adminId, subA, "L", 50, 50, 8, 6);
        assertEquals(3, service.lineLayout(lineA).getMarkers().size());

        // Remove one; another line's picture cannot remove it; removing the picture removes the rest.
        long first = m.get(0).getMarkerId();
        assertFalse(service.removeMarker(adminId, lineB, first));
        assertTrue(service.removeMarker(adminId, lineA, first));
        assertFalse(service.removeMarker(adminId, lineA, first));
        assertEquals(4, TestData.count(ds, "SELECT COUNT(*) FROM audit_log WHERE action = 'LAYOUT_MARKER'")); // 3 added, 1 removed
        assertTrue(service.removePicture(adminId, lineA, null));
        assertEquals(0, TestData.count(ds, "SELECT COUNT(*) FROM layout_marker"));
    }

    private static List<Long> ids(List<com.ajinusa.aspire.model.LineRow> lines) {
        List<Long> out = new java.util.ArrayList<Long>();
        for (com.ajinusa.aspire.model.LineRow l : lines) {
            out.add(l.getLineId());
        }
        return out;
    }
}
