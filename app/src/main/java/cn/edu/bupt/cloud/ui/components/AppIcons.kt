package cn.edu.bupt.cloud.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Hand-crafted minimalist stroke icons (24dp viewport) to avoid bundling
 * the multi-megabyte material-icons-extended library.
 */
object AppIcons {

    private fun icon(name: String, block: ImageVector.Builder.() -> Unit): ImageVector {
        return ImageVector.Builder(
            name = name,
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply(block).build()
    }

    private val stroke = SolidColor(Color.Black)

    val Today: ImageVector by lazy {
        icon("Today") {
            path(stroke = stroke, strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(4f, 6f); lineTo(20f, 6f); lineTo(20f, 20f); lineTo(4f, 20f); close()
                moveTo(8f, 3f); lineTo(8f, 7f)
                moveTo(16f, 3f); lineTo(16f, 7f)
                moveTo(4f, 11f); lineTo(20f, 11f)
                moveTo(9f, 15.5f); lineTo(11.2f, 17.5f); lineTo(15.5f, 13.5f)
            }
        }
    }

    val Timetable: ImageVector by lazy {
        icon("Timetable") {
            path(stroke = stroke, strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(4f, 5f); lineTo(20f, 5f); lineTo(20f, 19f); lineTo(4f, 19f); close()
                moveTo(9.5f, 5f); lineTo(9.5f, 19f)
                moveTo(15f, 5f); lineTo(15f, 19f)
                moveTo(4f, 10f); lineTo(20f, 10f)
                moveTo(4f, 14.5f); lineTo(20f, 14.5f)
            }
        }
    }

    val Ucloud: ImageVector by lazy {
        icon("Ucloud") {
            path(stroke = stroke, strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(4f, 5f); lineTo(20f, 5f); lineTo(20f, 19f); lineTo(4f, 19f); close()
                moveTo(8f, 10f); lineTo(16f, 10f)
                moveTo(8f, 14f); lineTo(13f, 14f)
            }
        }
    }

    val Campus: ImageVector by lazy {
        icon("Campus") {
            path(stroke = stroke, strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(4f, 20f); lineTo(20f, 20f)
                moveTo(6f, 20f); lineTo(6f, 8f); lineTo(12f, 4f); lineTo(18f, 8f); lineTo(18f, 20f)
                moveTo(10f, 20f); lineTo(10f, 14f); lineTo(14f, 14f); lineTo(14f, 20f)
                moveTo(10f, 10f); lineTo(14f, 10f)
            }
        }
    }

    val Planner: ImageVector by lazy {
        icon("Planner") {
            path(stroke = stroke, strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(9f, 6f); lineTo(20f, 6f)
                moveTo(9f, 12f); lineTo(20f, 12f)
                moveTo(9f, 18f); lineTo(20f, 18f)
                moveTo(4.5f, 6f); lineTo(5.5f, 6f)
                moveTo(4.5f, 12f); lineTo(5.5f, 12f)
                moveTo(4.5f, 18f); lineTo(5.5f, 18f)
            }
        }
    }

    val QrScan: ImageVector by lazy {
        icon("QrScan") {
            path(stroke = stroke, strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(4f, 8f); lineTo(4f, 4f); lineTo(8f, 4f)
                moveTo(16f, 4f); lineTo(20f, 4f); lineTo(20f, 8f)
                moveTo(20f, 16f); lineTo(20f, 20f); lineTo(16f, 20f)
                moveTo(8f, 20f); lineTo(4f, 20f); lineTo(4f, 16f)
                moveTo(4f, 12f); lineTo(20f, 12f)
            }
        }
    }

    val Settings: ImageVector by lazy {
        icon("Settings") {
            // Unmistakable connected cog/gear outline + center axle circle
            path(stroke = stroke, strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(10.3f, 3.2f); lineTo(13.7f, 3.2f); lineTo(14.3f, 5.4f)
                lineTo(16.1f, 6.2f); lineTo(18.0f, 5.0f); lineTo(20.4f, 7.4f)
                lineTo(19.1f, 9.3f); lineTo(19.9f, 11.1f); lineTo(21.8f, 11.7f)
                lineTo(21.8f, 15.1f); lineTo(19.6f, 15.7f); lineTo(18.8f, 17.5f)
                lineTo(20.0f, 19.4f); lineTo(17.6f, 21.8f); lineTo(15.7f, 20.5f)
                lineTo(13.9f, 21.3f); lineTo(13.3f, 22.8f); lineTo(10.7f, 22.8f)
                lineTo(10.1f, 21.3f); lineTo(8.3f, 20.5f); lineTo(6.4f, 21.8f)
                lineTo(4.0f, 19.4f); lineTo(5.2f, 17.5f); lineTo(4.4f, 15.7f)
                lineTo(2.2f, 15.1f); lineTo(2.2f, 11.7f); lineTo(4.1f, 11.1f)
                lineTo(4.9f, 9.3f); lineTo(3.6f, 7.4f); lineTo(6.0f, 5.0f)
                lineTo(7.9f, 6.2f); lineTo(9.7f, 5.4f); close()
                moveTo(15.2f, 13.0f)
                arcTo(3.2f, 3.2f, 0f, true, true, 8.8f, 13.0f)
                arcTo(3.2f, 3.2f, 0f, true, true, 15.2f, 13.0f)
            }
        }
    }

    val Refresh: ImageVector by lazy {
        icon("Refresh") {
            path(stroke = stroke, strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(20f, 12f)
                arcTo(8f, 8f, 0f, true, true, 17.6f, 6.3f)
                moveTo(20f, 4f); lineTo(20f, 8.5f); lineTo(15.5f, 8.5f)
            }
        }
    }

    val Plus: ImageVector by lazy {
        icon("Plus") {
            path(stroke = stroke, strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round) {
                moveTo(12f, 5f); lineTo(12f, 19f)
                moveTo(5f, 12f); lineTo(19f, 12f)
            }
        }
    }

    val Check: ImageVector by lazy {
        icon("Check") {
            path(stroke = stroke, strokeLineWidth = 2f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(5f, 12.5f); lineTo(10f, 17.5f); lineTo(19f, 7f)
            }
        }
    }

    val Close: ImageVector by lazy {
        icon("Close") {
            path(stroke = stroke, strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round) {
                moveTo(6f, 6f); lineTo(18f, 18f)
                moveTo(18f, 6f); lineTo(6f, 18f)
            }
        }
    }

    val ChevronLeft: ImageVector by lazy {
        icon("ChevronLeft") {
            path(stroke = stroke, strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(15f, 6f); lineTo(9f, 12f); lineTo(15f, 18f)
            }
        }
    }

    val ChevronRight: ImageVector by lazy {
        icon("ChevronRight") {
            path(stroke = stroke, strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(9f, 6f); lineTo(15f, 12f); lineTo(9f, 18f)
            }
        }
    }

    val FlashOn: ImageVector by lazy {
        icon("FlashOn") {
            path(stroke = stroke, strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(13f, 2f); lineTo(5f, 13f); lineTo(11.5f, 13f); lineTo(10f, 22f); lineTo(19f, 10.5f); lineTo(12.5f, 10.5f); close()
            }
        }
    }

    val FlashOff: ImageVector by lazy {
        icon("FlashOff") {
            path(stroke = stroke, strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(13f, 3f); lineTo(11f, 7f); lineTo(18f, 11f); lineTo(15f, 15f)
                moveTo(9f, 9f); lineTo(6f, 13f); lineTo(11.5f, 13f); lineTo(10.5f, 20f)
                moveTo(4f, 4f); lineTo(20f, 20f)
            }
        }
    }

    val Image: ImageVector by lazy {
        icon("Image") {
            path(stroke = stroke, strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(4f, 5f); lineTo(20f, 5f); lineTo(20f, 19f); lineTo(4f, 19f); close()
                moveTo(4f, 16f); lineTo(9.5f, 11f); lineTo(14f, 15f); lineTo(16.5f, 13f); lineTo(20f, 16.5f)
                moveTo(8.5f, 9f); lineTo(8.6f, 9f)
            }
        }
    }

    val Upload: ImageVector by lazy {
        icon("Upload") {
            path(stroke = stroke, strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 16f); lineTo(12f, 4f)
                moveTo(7.5f, 8.5f); lineTo(12f, 4f); lineTo(16.5f, 8.5f)
                moveTo(4f, 16f); lineTo(4f, 20f); lineTo(20f, 20f); lineTo(20f, 16f)
            }
        }
    }

    val Delete: ImageVector by lazy {
        icon("Delete") {
            path(stroke = stroke, strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(4f, 7f); lineTo(20f, 7f)
                moveTo(9f, 7f); lineTo(9f, 4f); lineTo(15f, 4f); lineTo(15f, 7f)
                moveTo(6.5f, 7f); lineTo(7.5f, 20f); lineTo(16.5f, 20f); lineTo(17.5f, 7f)
            }
        }
    }

    val Clock: ImageVector by lazy {
        icon("Clock") {
            path(stroke = stroke, strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 3f)
                arcTo(9f, 9f, 0f, true, true, 11.99f, 3f)
                moveTo(12f, 7f); lineTo(12f, 12f); lineTo(15.5f, 14f)
            }
        }
    }

    val Pin: ImageVector by lazy {
        icon("Pin") {
            path(stroke = stroke, strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 21f); lineTo(6.5f, 13.5f)
                arcTo(6.5f, 6.5f, 0f, true, true, 17.5f, 13.5f)
                lineTo(12f, 21f)
                moveTo(12f, 9f); lineTo(12.1f, 9f)
            }
        }
    }

    val Search: ImageVector by lazy {
        icon("Search") {
            path(stroke = stroke, strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(11f, 4.5f)
                arcTo(6.5f, 6.5f, 0f, true, true, 10.99f, 4.5f)
                moveTo(16f, 16f); lineTo(20f, 20f)
            }
        }
    }

    val Tools: ImageVector by lazy {
        icon("Tools") {
            path(stroke = stroke, strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(4f, 4f); lineTo(10.5f, 4f); lineTo(10.5f, 10.5f); lineTo(4f, 10.5f); close()
                moveTo(13.5f, 4f); lineTo(20f, 4f); lineTo(20f, 10.5f); lineTo(13.5f, 10.5f); close()
                moveTo(4f, 13.5f); lineTo(10.5f, 13.5f); lineTo(10.5f, 20f); lineTo(4f, 20f); close()
                moveTo(13.5f, 13.5f); lineTo(20f, 13.5f); lineTo(20f, 20f); lineTo(13.5f, 20f); close()
            }
        }
    }

    val Exam: ImageVector by lazy {
        icon("Exam") {
            path(stroke = stroke, strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(6f, 3.5f); lineTo(15f, 3.5f); lineTo(19f, 7.5f); lineTo(19f, 20.5f); lineTo(6f, 20.5f); close()
                moveTo(14.5f, 3.5f); lineTo(14.5f, 8f); lineTo(19f, 8f)
                moveTo(9f, 11.5f); lineTo(15.5f, 11.5f)
                moveTo(9f, 15.5f); lineTo(13.5f, 15.5f)
            }
        }
    }

    val Globe: ImageVector by lazy {
        icon("Globe") {
            path(stroke = stroke, strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 3f)
                arcTo(9f, 9f, 0f, true, true, 11.99f, 3f)
                moveTo(3.5f, 9f); lineTo(20.5f, 9f)
                moveTo(3.5f, 15f); lineTo(20.5f, 15f)
                moveTo(12f, 3f)
                curveTo(14.8f, 6.2f, 14.8f, 17.8f, 12f, 21f)
                moveTo(12f, 3f)
                curveTo(9.2f, 6.2f, 9.2f, 17.8f, 12f, 21f)
            }
        }
    }

    val ChevronDown: ImageVector by lazy {
        icon("ChevronDown") {
            path(stroke = stroke, strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(6f, 9f); lineTo(12f, 15f); lineTo(18f, 9f)
            }
        }
    }

    val ChevronUp: ImageVector by lazy {
        icon("ChevronUp") {
            path(stroke = stroke, strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(6f, 15f); lineTo(12f, 9f); lineTo(18f, 15f)
            }
        }
    }

    val ExternalLink: ImageVector by lazy {
        icon("ExternalLink") {
            path(stroke = stroke, strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(14f, 4f); lineTo(20f, 4f); lineTo(20f, 10f)
                moveTo(20f, 4f); lineTo(11f, 13f)
                moveTo(18f, 13.5f); lineTo(18f, 19.5f); lineTo(4.5f, 19.5f); lineTo(4.5f, 6f); lineTo(10.5f, 6f)
            }
        }
    }

    val FileDoc: ImageVector by lazy {
        icon("FileDoc") {
            path(stroke = stroke, strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(6f, 3.5f); lineTo(14f, 3.5f); lineTo(18.5f, 8f); lineTo(18.5f, 20.5f); lineTo(6f, 20.5f); close()
                moveTo(13.5f, 3.5f); lineTo(13.5f, 8.5f); lineTo(18.5f, 8.5f)
                moveTo(9f, 13f); lineTo(15f, 13f)
                moveTo(9f, 16.5f); lineTo(13.5f, 16.5f)
            }
        }
    }
}
