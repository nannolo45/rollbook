package app.rollbook.core.export

import app.rollbook.core.model.Camera
import app.rollbook.core.model.FilmFormat
import app.rollbook.core.model.FilmStock
import app.rollbook.core.model.FilmType
import app.rollbook.core.model.Frame
import app.rollbook.core.model.Lens
import app.rollbook.core.model.Roll
import app.rollbook.core.model.RollColour
import app.rollbook.core.model.RollStatus
import java.time.Instant
import java.time.ZoneId
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class RollPackTest {
    private val pack = RollPack(
        roll = Roll(
            id = 1, number = 47, colour = RollColour.OCHRE, stockId = "kodak-portra-400", shotIso = 400,
            cameraId = 1, lensId = 1, framesTotal = 4, status = RollStatus.LOADED, lab = null,
            loadedAt = Instant.parse("2026-12-14T10:00:00Z"), finishedAt = null,
        ),
        stock = FilmStock("kodak-portra-400", "Kodak", "Portra 400", 400, FilmType.COLOR_NEG),
        camera = Camera(1, "Leica M6", format = FilmFormat.MM35),
        lenses = mapOf(1L to Lens(1, "Summicron 35", 35, 2.0, 16.0, "M")),
        frames = listOf(
            Frame(10, 1, 1, takenAt = Instant.parse("2026-12-14T10:05:00Z"), note = "Slate"),
            Frame(
                11, 1, 3, shutterSeconds = 1.0 / 250, aperture = 8.0, ev100 = 12.3333, focusMetres = 3.0,
                lat = 52.4986, lon = 13.418, takenAt = Instant.parse("2026-12-20T12:42:10Z"),
                note = "Man with bike, \"backlit\"\nby the canal",
            ),
        ),
        zone = ZoneId.of("Europe/Berlin"),
    )

    @Test fun folderName() = assertEquals("047_Portra400_M6_2026-12", pack.folderName)

    @Test fun csv() {
        val expected = """
            roll,frame,film,iso,camera,lens,focal_mm,shutter,aperture,focus_m,latitude,longitude,taken_at,note
            047,1,Kodak Portra 400,400,Leica M6,Summicron 35,35,,,,,,2026-12-14T11:05:00+01:00,Slate
            047,2,Kodak Portra 400,400,Leica M6,,,,,,,,,
            047,3,Kodak Portra 400,400,Leica M6,Summicron 35,35,1/250,8,3,52.498600,13.418000,2026-12-20T13:42:10+01:00,"Man with bike, ""backlit"" by the canal"
            047,4,Kodak Portra 400,400,Leica M6,,,,,,,,,
        """.trimIndent() + "\n"
        assertEquals(expected, RollPackCsv.write(pack))
    }

    @Test fun exiftoolArgs() {
        val out = ExifToolArgs.write(pack)
        val frame3 = out.substringAfter("# frame 3\n").substringBefore("\n\n")
        val expected = """
            -ExposureTime=1/250
            -FNumber=8
            -ISO=400
            -Model=Leica M6
            -LensModel=Summicron 35
            -FocalLength=35
            -SubjectDistance=3
            -DateTimeOriginal=2026:12:20 13:42:10
            -OffsetTimeOriginal=+01:00
            -GPSLatitude=52.498600
            -GPSLatitudeRef=N
            -GPSLongitude=13.418000
            -GPSLongitudeRef=E
            -ImageDescription=Man with bike, "backlit" by the canal
            -XMP-lr:HierarchicalSubject+=film|Kodak Portra 400
            -XMP-lr:HierarchicalSubject+=camera|Leica M6
            -XMP-lr:HierarchicalSubject+=roll|047
        """.trimIndent()
        assertEquals(expected, frame3.trimEnd())
        // Unlogged frames still get the roll's tags, and nothing blank.
        val frame2 = out.substringAfter("# frame 2\n").substringBefore("\n\n")
        assertTrue(frame2.startsWith("-ISO=400"))
        assertTrue(frame2.lines().none { it.endsWith("=") })
        assertEquals(4, Regex("^# frame ", RegexOption.MULTILINE).findAll(out).count())
    }

    @Test fun json() {
        val out = RollPackJson.write(pack)
        assertTrue(out.contains("\"folder\": \"047_Portra400_M6_2026-12\""))
        assertTrue(out.contains("\"note\": \"Man with bike, \\\"backlit\\\"\\nby the canal\""))
        assertTrue(out.contains("\"ev100\": 12.33"))
        assertTrue(out.contains("\"takenAt\": \"2026-12-20T13:42:10+01:00\""))
        // Nulls are left out rather than written.
        assertTrue(!out.contains("null"))
    }
}
