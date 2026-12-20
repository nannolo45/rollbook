package app.rollbook.core.export

import java.time.format.DateTimeFormatter

/** One row per frame 1..framesTotal; unlogged frames have blank cells. */
object RollPackCsv {
    private val HEADER = listOf(
        "roll", "frame", "film", "iso", "camera", "lens", "focal_mm", "shutter", "aperture", "focus_m",
        "latitude", "longitude", "taken_at", "note",
    )

    fun write(pack: RollPack): String = buildString {
        appendLine(HEADER.joinToString(","))
        for (n in 1..pack.roll.framesTotal) {
            val f = pack.frame(n)
            val lens = f?.let { pack.lensFor(it) }
            val cells = listOf(
                pack.paddedNumber,
                n.toString(),
                pack.stock.fullName,
                pack.roll.shotIso.toString(),
                pack.camera?.name.orEmpty(),
                lens?.name.orEmpty(),
                (f?.focalLengthMm ?: lens?.focalLengthMm)?.toString().orEmpty(),
                f?.shutterSeconds?.let(Format::shutter).orEmpty(),
                f?.aperture?.let(Format::aperture).orEmpty(),
                f?.focusMetres?.let { Format.num(it, 2) }.orEmpty(),
                f?.lat?.let(Format::coord).orEmpty(),
                f?.lon?.let(Format::coord).orEmpty(),
                f?.takenAt?.atZone(pack.zone)?.format(DateTimeFormatter.ISO_OFFSET_DATE_TIME).orEmpty(),
                f?.note?.let(Format::oneLine).orEmpty(),
            )
            appendLine(cells.joinToString(",") { csvCell(it) })
        }
    }

    private fun csvCell(s: String): String =
        if (s.any { it == ',' || it == '"' || it == '\n' || it == '\r' }) "\"" + s.replace("\"", "\"\"") + "\"" else s
}

/**
 * ExifTool arguments: one block per frame, headed "# frame N". The desktop matching script pairs each block with a
 * scan file and adds the file name and -execute. Tags whose value is unknown are left out, never written blank.
 */
object ExifToolArgs {
    private val EXIF_DATE = DateTimeFormatter.ofPattern("yyyy:MM:dd HH:mm:ss")
    private val EXIF_OFFSET = DateTimeFormatter.ofPattern("xxx")

    fun write(pack: RollPack): String = buildString {
        appendLine("# Rollbook roll pack ${pack.paddedNumber}, ${pack.stock.fullName}, folder ${pack.folderName}")
        for (n in 1..pack.roll.framesTotal) {
            val f = pack.frame(n)
            val lens = f?.let { pack.lensFor(it) } ?: pack.lens
            appendLine()
            appendLine("# frame $n")
            f?.shutterSeconds?.let { appendLine("-ExposureTime=${Format.shutter(it)}") }
            f?.aperture?.let { appendLine("-FNumber=${Format.num(it)}") }
            appendLine("-ISO=${pack.roll.shotIso}")
            pack.camera?.let { appendLine("-Model=${it.name}") }
            lens?.let { appendLine("-LensModel=${it.name}") }
            (f?.focalLengthMm ?: lens?.focalLengthMm)?.let { appendLine("-FocalLength=$it") }
            f?.focusMetres?.let { appendLine("-SubjectDistance=${Format.num(it, 2)}") }
            f?.takenAt?.atZone(pack.zone)?.let {
                appendLine("-DateTimeOriginal=${EXIF_DATE.format(it)}")
                appendLine("-OffsetTimeOriginal=${EXIF_OFFSET.format(it)}")
            }
            if (f?.lat != null && f.lon != null) {
                appendLine("-GPSLatitude=${Format.coordAbs(f.lat)}")
                appendLine("-GPSLatitudeRef=${if (f.lat >= 0) "N" else "S"}")
                appendLine("-GPSLongitude=${Format.coordAbs(f.lon)}")
                appendLine("-GPSLongitudeRef=${if (f.lon >= 0) "E" else "W"}")
            }
            f?.note?.let(Format::oneLine)?.takeIf { it.isNotEmpty() }?.let { appendLine("-ImageDescription=$it") }
            pack.keywords().forEach { appendLine("-XMP-lr:HierarchicalSubject+=$it") }
        }
    }
}

/** The roll, its gear and stock, and the logged frames. Hand-written so the output is stable for golden tests. */
object RollPackJson {
    const val FORMAT_VERSION = 1

    fun write(pack: RollPack): String {
        val r = pack.roll
        val root = linkedMapOf<String, Any?>(
            "format" to "rollbook-roll-pack",
            "version" to FORMAT_VERSION,
            "folder" to pack.folderName,
            "roll" to linkedMapOf(
                "number" to r.number,
                "colour" to r.colour.name.lowercase(),
                "shotIso" to r.shotIso,
                "framesTotal" to r.framesTotal,
                "status" to r.status.name.lowercase(),
                "lab" to r.lab,
                "loadedAt" to r.loadedAt.toString(),
                "finishedAt" to r.finishedAt?.toString(),
            ),
            "film" to linkedMapOf(
                "id" to pack.stock.id,
                "maker" to pack.stock.maker,
                "name" to pack.stock.name,
                "iso" to pack.stock.iso,
                "type" to pack.stock.type.name.lowercase(),
            ),
            "camera" to pack.camera?.let { linkedMapOf("name" to it.name, "format" to it.format.name.lowercase()) },
            "lens" to pack.lens?.let { lensMap(it) },
            "keywords" to pack.keywords(),
            "frames" to pack.frames.sortedBy { it.number }.map { f ->
                linkedMapOf(
                    "number" to f.number,
                    "shutter" to f.shutterSeconds?.let(Format::shutter),
                    "shutterSeconds" to f.shutterSeconds,
                    "aperture" to f.aperture,
                    "ev100" to f.ev100?.let { Math.round(it * 100) / 100.0 },
                    "focusMetres" to f.focusMetres,
                    "focalLengthMm" to f.focalLengthMm,
                    "lens" to f.lensId?.let { pack.lenses[it] }?.let { lensMap(it) },
                    "lat" to f.lat,
                    "lon" to f.lon,
                    "takenAt" to f.takenAt.atZone(pack.zone).format(DateTimeFormatter.ISO_OFFSET_DATE_TIME),
                    "note" to f.note,
                )
            },
        )
        return buildString { value(root, 0); append('\n') }
    }

    private fun lensMap(l: app.rollbook.core.model.Lens) = linkedMapOf(
        "name" to l.name, "focalLengthMm" to l.focalLengthMm, "maxAperture" to l.maxAperture,
    )

    private fun StringBuilder.value(v: Any?, indent: Int) {
        when (v) {
            null -> append("null")
            is String -> string(v)
            is Boolean, is Int, is Long -> append(v.toString())
            is Double -> append(if (v == Math.floor(v) && !v.isInfinite() && kotlin.math.abs(v) < 1e15) v.toLong().toString() else v.toString())
            is Map<*, *> -> {
                val entries = v.entries.filter { it.value != null }
                if (entries.isEmpty()) { append("{}"); return }
                append("{\n")
                entries.forEachIndexed { i, (k, x) ->
                    pad(indent + 1); string(k.toString()); append(": "); value(x, indent + 1)
                    append(if (i < entries.size - 1) ",\n" else "\n")
                }
                pad(indent); append('}')
            }
            is List<*> -> {
                if (v.isEmpty()) { append("[]"); return }
                append("[\n")
                v.forEachIndexed { i, x ->
                    pad(indent + 1); value(x, indent + 1)
                    append(if (i < v.size - 1) ",\n" else "\n")
                }
                pad(indent); append(']')
            }
            else -> string(v.toString())
        }
    }

    private fun StringBuilder.pad(n: Int) = repeat(n) { append("  ") }

    private fun StringBuilder.string(s: String) {
        append('"')
        for (c in s) when (c) {
            '"' -> append("\\\"")
            '\\' -> append("\\\\")
            '\n' -> append("\\n")
            '\r' -> append("\\r")
            '\t' -> append("\\t")
            else -> if (c < ' ') append("\\u%04x".format(c.code)) else append(c)
        }
        append('"')
    }
}
