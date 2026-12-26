package com.example.model

import androidx.compose.runtime.Immutable

enum class ScanFilter(val labelResName: String, val arabicLabel: String) {
    ORIGINAL("filter_original", "أصلي"),
    AUTO_ENHANCE("filter_auto_enhance", "تحسين تلقائي"),
    CRISP_WHITE("filter_crisp_white", "أبيض ناصع"),
    GRAYSCALE("filter_grayscale", "رمادي"),
    BLACK_AND_WHITE("filter_bw", "أبيض وأسود")
}

enum class EnhanceStrength(val arabicLabel: String) {
    LIGHT("خفيف"),
    MEDIUM("متوسط"),
    STRONG("قوي")
}

enum class ExportFormat(val arabicLabel: String, val extension: String, val mimeType: String) {
    PDF("ملف PDF", "pdf", "application/pdf"),
    JPG("صورة JPG", "jpg", "image/jpeg")
}

enum class PdfQuality(val arabicLabel: String, val jpegQuality: Int, val maxDimension: Int) {
    HIGH("عالية", 90, 2800),
    MEDIUM("متوسطة", 76, 2000),
    COMPACT("مضغوطة", 55, 1400)
}

enum class ScanMode(val arabicLabel: String) {
    DOCUMENT("مستند"),
    ID_CARD("بطاقة هوية")
}

@Immutable
data class NormalizedPoint(val x: Float, val y: Float) {
    fun coerced(): NormalizedPoint = NormalizedPoint(x.coerceIn(0f, 1f), y.coerceIn(0f, 1f))
}

@Immutable
data class QuadCorners(
    val topLeft: NormalizedPoint = NormalizedPoint(0.08f, 0.08f),
    val topRight: NormalizedPoint = NormalizedPoint(0.92f, 0.08f),
    val bottomRight: NormalizedPoint = NormalizedPoint(0.92f, 0.92f),
    val bottomLeft: NormalizedPoint = NormalizedPoint(0.08f, 0.92f)
) {
    fun asList(): List<NormalizedPoint> = listOf(topLeft, topRight, bottomRight, bottomLeft)

    fun encode(): String = asList().joinToString(",") { "${it.x},${it.y}" }

    companion object {
        fun decode(text: String): QuadCorners? {
            val v = text.split(",").mapNotNull { it.toFloatOrNull() }
            if (v.size != 8) return null
            return QuadCorners(
                NormalizedPoint(v[0], v[1]), NormalizedPoint(v[2], v[3]),
                NormalizedPoint(v[4], v[5]), NormalizedPoint(v[6], v[7])
            )
        }

        val FullFrame = QuadCorners(
            topLeft = NormalizedPoint(0f, 0f),
            topRight = NormalizedPoint(1f, 0f),
            bottomRight = NormalizedPoint(1f, 1f),
            bottomLeft = NormalizedPoint(0f, 1f)
        )

        val DefaultInset = QuadCorners(
            topLeft = NormalizedPoint(0.07f, 0.07f),
            topRight = NormalizedPoint(0.93f, 0.07f),
            bottomRight = NormalizedPoint(0.93f, 0.93f),
            bottomLeft = NormalizedPoint(0.07f, 0.93f)
        )
    }
}

@Immutable
data class EditablePage(
    val id: String,
    val originalPath: String,
    val croppedPath: String,
    val displayPath: String,
    val filter: ScanFilter = ScanFilter.AUTO_ENHANCE,
    val enhanceStrength: EnhanceStrength = EnhanceStrength.MEDIUM,
    val rotationDegrees: Int = 0,
    val corners: QuadCorners = QuadCorners.FullFrame,
    /** Rotation applied to the original image before [corners] were chosen. */
    val cropRotation: Int = 0,
    val ocrText: String = "",
    val hasSignature: Boolean = false
)
