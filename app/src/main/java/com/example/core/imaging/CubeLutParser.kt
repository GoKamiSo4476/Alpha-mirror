package com.example.core.imaging

import androidx.compose.runtime.Immutable
import java.io.BufferedReader
import java.io.File
import java.io.InputStream
import java.io.InputStreamReader
import kotlin.math.floor
import kotlin.math.pow

@Immutable
data class CinemaLut(
    val id: String,
    val name: String,
    val category: String,
    val description: String,
    val isBuiltIn: Boolean = true,
    val size: Int = 0,
    val data: FloatArray? = null, // flattened RGB triples for 3D .cube LUT
) {
    override fun equals(other: Any?): Boolean = other is CinemaLut && id == other.id && name == other.name
    override fun hashCode(): Int = id.hashCode()
}

object CubeLutParser {

    val builtInLuts: List<CinemaLut> = listOf(
        CinemaLut(
            id = "rec709",
            name = "Rec.709 Tự nhiên",
            category = "Chuẩn",
            description = "Màu chuẩn broadcast, độ tương phản cân bằng cho quay thông thường.",
        ),
        CinemaLut(
            id = "slog3",
            name = "S-Log3 → Rec.709",
            category = "Sony Log",
            description = "Khôi phục tương phản & bão hòa cho footage Sony S-Log3 / S-Gamut3.",
        ),
        CinemaLut(
            id = "clog3",
            name = "C-Log3 → Rec.709",
            category = "Canon Log",
            description = "Tông da ấm tự nhiên, nén highlight dịu cho Canon C-Log3.",
        ),
        CinemaLut(
            id = "vlog",
            name = "V-Log → Rec.709",
            category = "Panasonic",
            description = "Đẩy vùng shadow mượt và mở rộng dải midtone cho Lumix V-Log.",
        ),
        CinemaLut(
            id = "teal_orange",
            name = "Teal & Orange",
            category = "Điện ảnh",
            description = "Phong cách blockbuster: shadow xanh cyan, da & highlight vàng cam.",
        ),
        CinemaLut(
            id = "kodak_2383",
            name = "Kodak 2383 Print",
            category = "Film",
            description = "Mô phỏng phim rạp Kodak 2383 với tương phản đậm và highlight kem.",
        ),
        CinemaLut(
            id = "fuji_eterna",
            name = "Fuji Eterna Soft",
            category = "Film",
            description = "Tông phim dịu nhẹ, shadow xanh rêu thanh lịch cho phim tài liệu.",
        ),
        CinemaLut(
            id = "noir_bw",
            name = "Noir Đen Trắng",
            category = "Monochrome",
            description = "Trắng đen tương phản cao kiểu điện ảnh cổ điển.",
        ),
    )

    fun parseCube(stream: InputStream, id: String, fallbackName: String): CinemaLut? {
        return try {
            val reader = BufferedReader(InputStreamReader(stream))
            var size = 0
            var title = fallbackName
            val floats = ArrayList<Float>(17 * 17 * 17 * 3)

            reader.useLines { lines ->
                lines.forEach { raw ->
                    val line = raw.trim()
                    if (line.isEmpty() || line.startsWith("#")) return@forEach
                    when {
                        line.startsWith("TITLE", ignoreCase = true) -> {
                            title = line.substringAfter(" ").trim().trim('"').ifBlank { fallbackName }
                        }
                        line.startsWith("LUT_3D_SIZE", ignoreCase = true) -> {
                            size = line.substringAfter(" ").trim().toIntOrNull() ?: 0
                        }
                        line.startsWith("DOMAIN_MIN") || line.startsWith("DOMAIN_MAX") || line.startsWith("LUT_1D_SIZE") -> {
                            // Ignore optional headers for standard 0..1 3D LUTs
                        }
                        else -> {
                            val parts = line.split(Regex("\\s+"))
                            if (parts.size >= 3) {
                                val r = parts[0].toFloatOrNull()
                                val g = parts[1].toFloatOrNull()
                                val b = parts[2].toFloatOrNull()
                                if (r != null && g != null && b != null) {
                                    floats.add(r.coerceIn(0f, 1f))
                                    floats.add(g.coerceIn(0f, 1f))
                                    floats.add(b.coerceIn(0f, 1f))
                                }
                            }
                        }
                    }
                }
            }

            if (size !in 2..65) return null
            val expected = size * size * size * 3
            if (floats.size < expected) return null

            CinemaLut(
                id = id,
                name = title,
                category = "Tùy chỉnh (.cube)",
                description = "LUT 3D ${size}×${size}×${size} đã nhập từ thiết bị.",
                isBuiltIn = false,
                size = size,
                data = floats.toFloatArray(),
            )
        } catch (_: Throwable) {
            null
        }
    }

    fun parseCubeFile(file: File, id: String, name: String): CinemaLut? {
        if (!file.exists()) return null
        return file.inputStream().use { parseCube(it, id, name) }
    }

    /**
     * Evaluates a 3D .cube LUT via trilinear interpolation, or a built-in cinema transform.
     */
    fun applyLutPixel(
        lut: CinemaLut,
        rIn: Float,
        gIn: Float,
        bIn: Float,
        intensity: Float,
        outRgb: FloatArray,
    ) {
        val t = intensity.coerceIn(0f, 1f)
        if (!lut.isBuiltIn && lut.data != null && lut.size >= 2) {
            val n = lut.size
            val maxIdx = (n - 1).toFloat()
            val rf = rIn.coerceIn(0f, 1f) * maxIdx
            val gf = gIn.coerceIn(0f, 1f) * maxIdx
            val bf = bIn.coerceIn(0f, 1f) * maxIdx

            val r0 = floor(rf).toInt().coerceIn(0, n - 1)
            val g0 = floor(gf).toInt().coerceIn(0, n - 1)
            val b0 = floor(bf).toInt().coerceIn(0, n - 1)
            val r1 = (r0 + 1).coerceAtMost(n - 1)
            val g1 = (g0 + 1).coerceAtMost(n - 1)
            val b1 = (b0 + 1).coerceAtMost(n - 1)
            val dr = rf - r0
            val dg = gf - g0
            val db = bf - b0
            val data = lut.data

            fun idx(ri: Int, gi: Int, bi: Int) = ((bi * n + gi) * n + ri) * 3

            val i000 = idx(r0, g0, b0)
            val i100 = idx(r1, g0, b0)
            val i010 = idx(r0, g1, b0)
            val i110 = idx(r1, g1, b0)
            val i001 = idx(r0, g0, b1)
            val i101 = idx(r1, g0, b1)
            val i011 = idx(r0, g1, b1)
            val i111 = idx(r1, g1, b1)

            for (c in 0..2) {
                val c00 = data[i000 + c] + (data[i100 + c] - data[i000 + c]) * dr
                val c10 = data[i010 + c] + (data[i110 + c] - data[i010 + c]) * dr
                val c01 = data[i001 + c] + (data[i101 + c] - data[i001 + c]) * dr
                val c11 = data[i011 + c] + (data[i111 + c] - data[i011 + c]) * dr
                val c0 = c00 + (c10 - c00) * dg
                val c1 = c01 + (c11 - c01) * dg
                val v = c0 + (c1 - c0) * db
                val orig = when (c) {
                    0 -> rIn
                    1 -> gIn
                    else -> bIn
                }
                outRgb[c] = (orig + (v - orig) * t).coerceIn(0f, 1f)
            }
            return
        }

        var r = rIn
        var g = gIn
        var b = bIn
        when (lut.id) {
            "slog3" -> {
                r = sCurve(r.pow(0.92f), 1.38f, -0.04f)
                g = sCurve(g.pow(0.93f), 1.36f, -0.03f)
                b = sCurve(b.pow(0.96f), 1.35f, -0.02f)
                val luma = 0.2126f * r + 0.7152f * g + 0.0722f * b
                r = luma + (r - luma) * 1.32f
                g = luma + (g - luma) * 1.28f
                b = luma + (b - luma) * 1.26f
            }
            "clog3" -> {
                r = sCurve(r, 1.30f, 0.01f)
                g = sCurve(g, 1.28f, 0.0f)
                b = sCurve(b, 1.26f, -0.015f)
                val luma = 0.2126f * r + 0.7152f * g + 0.0722f * b
                r = luma + (r - luma) * 1.24f
                g = luma + (g - luma) * 1.22f
                b = luma + (b - luma) * 1.18f
            }
            "vlog" -> {
                r = sCurve(r, 1.34f, -0.02f)
                g = sCurve(g, 1.34f, -0.01f)
                b = sCurve(b, 1.32f, 0.0f)
                val luma = 0.2126f * r + 0.7152f * g + 0.0722f * b
                r = luma + (r - luma) * 1.28f
                g = luma + (g - luma) * 1.28f
                b = luma + (b - luma) * 1.25f
            }
            "teal_orange" -> {
                val luma = 0.2126f * r + 0.7152f * g + 0.0722f * b
                val shadowW = (1f - luma).coerceIn(0f, 1f).pow(1.4f)
                val highW = luma.coerceIn(0f, 1f).pow(1.2f)
                r = sCurve(r + highW * 0.14f - shadowW * 0.10f, 1.24f, 0f)
                g = sCurve(g + highW * 0.03f + shadowW * 0.04f, 1.18f, 0f)
                b = sCurve(b - highW * 0.10f + shadowW * 0.15f, 1.22f, 0f)
            }
            "kodak_2383" -> {
                r = sCurve(r, 1.38f, 0.018f) * 0.98f
                g = sCurve(g, 1.32f, 0.006f) * 0.96f
                b = sCurve(b, 1.28f, -0.018f) * 0.92f
                val luma = 0.2126f * r + 0.7152f * g + 0.0722f * b
                r = luma + (r - luma) * 1.14f
                g = luma + (g - luma) * 1.12f
                b = luma + (b - luma) * 1.06f
            }
            "fuji_eterna" -> {
                r = sCurve(r * 0.95f + 0.03f, 1.06f, -0.01f)
                g = sCurve(g * 0.97f + 0.035f, 1.05f, 0.01f)
                b = sCurve(b * 0.96f + 0.04f, 1.06f, 0.015f)
                val luma = 0.2126f * r + 0.7152f * g + 0.0722f * b
                r = luma + (r - luma) * 0.85f
                g = luma + (g - luma) * 0.88f
                b = luma + (b - luma) * 0.86f
            }
            "noir_bw" -> {
                val luma = sCurve(0.299f * r + 0.587f * g + 0.114f * b, 1.48f, -0.02f)
                r = luma
                g = luma
                b = luma
            }
            else -> {
                // Rec.709 neutral slight punch
                r = sCurve(r, 1.06f, 0f)
                g = sCurve(g, 1.06f, 0f)
                b = sCurve(b, 1.06f, 0f)
            }
        }
        outRgb[0] = (rIn + (r.coerceIn(0f, 1f) - rIn) * t).coerceIn(0f, 1f)
        outRgb[1] = (gIn + (g.coerceIn(0f, 1f) - gIn) * t).coerceIn(0f, 1f)
        outRgb[2] = (bIn + (b.coerceIn(0f, 1f) - bIn) * t).coerceIn(0f, 1f)
    }

    private fun sCurve(x: Float, contrast: Float, offset: Float): Float {
        val c = ((x - 0.5f) * contrast + 0.5f + offset).coerceIn(0f, 1f)
        return c * c * (3f - 2f * c) * 0.35f + c * 0.65f
    }
}
