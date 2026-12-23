package com.evertrail.gymcoach.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Lightweight 24x24 vector icons matching Material Symbols style without adding
 * the heavy material-icons-extended Gradle dependency.
 */
object GymIcons {
    private fun strokeIcon(
        name: String,
        strokeWidth: Float = 2f,
        block: PathBuilder.() -> Unit
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(
            fill = null,
            stroke = SolidColor(Color.Black),
            strokeLineWidth = strokeWidth,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
            pathBuilder = block
        )
    }.build()

    private fun fillIcon(
        name: String,
        block: PathBuilder.() -> Unit
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(
            fill = SolidColor(Color.Black),
            stroke = null,
            pathBuilder = block
        )
    }.build()

    val Home: ImageVector by lazy {
        strokeIcon("Home") {
            moveTo(3f, 10.5f)
            lineTo(12f, 3f)
            lineTo(21f, 10.5f)
            moveTo(5.5f, 9.5f)
            verticalLineTo(20f)
            horizontalLineTo(10f)
            verticalLineTo(14.5f)
            horizontalLineTo(14f)
            verticalLineTo(20f)
            horizontalLineTo(18.5f)
            verticalLineTo(9.5f)
        }
    }

    val Videocam: ImageVector by lazy {
        strokeIcon("Videocam") {
            moveTo(3f, 7f)
            horizontalLineTo(15f)
            verticalLineTo(17f)
            horizontalLineTo(3f)
            close()
            moveTo(15f, 10.5f)
            lineTo(21f, 7f)
            verticalLineTo(17f)
            lineTo(15f, 13.5f)
            close()
        }
    }

    val CustomTune: ImageVector by lazy {
        strokeIcon("CustomTune") {
            moveTo(4f, 6f); horizontalLineTo(10f)
            moveTo(14f, 6f); horizontalLineTo(20f)
            moveTo(10f, 4f); verticalLineTo(8f)
            moveTo(4f, 12f); horizontalLineTo(14f)
            moveTo(18f, 12f); horizontalLineTo(20f)
            moveTo(14f, 10f); verticalLineTo(14f)
            moveTo(4f, 18f); horizontalLineTo(7f)
            moveTo(11f, 18f); horizontalLineTo(20f)
            moveTo(7f, 16f); verticalLineTo(20f)
        }
    }

    val Profile: ImageVector by lazy {
        strokeIcon("Profile") {
            moveTo(12f, 4.5f)
            curveTo(14.2f, 4.5f, 16f, 6.3f, 16f, 8.5f)
            curveTo(16f, 10.7f, 14.2f, 12.5f, 12f, 12.5f)
            curveTo(9.8f, 12.5f, 8f, 10.7f, 8f, 8.5f)
            curveTo(8f, 6.3f, 9.8f, 4.5f, 12f, 4.5f)
            close()
            moveTo(4.5f, 20f)
            curveTo(4.5f, 16.5f, 7.8f, 14.5f, 12f, 14.5f)
            curveTo(16.2f, 14.5f, 19.5f, 16.5f, 19.5f, 20f)
        }
    }

    val Dumbbell: ImageVector by lazy {
        strokeIcon("Dumbbell", strokeWidth = 2.1f) {
            moveTo(6.5f, 17.5f); lineTo(17.5f, 6.5f)
            moveTo(4f, 13f); lineTo(11f, 20f)
            moveTo(2f, 15.5f); lineTo(8.5f, 22f)
            moveTo(13f, 4f); lineTo(20f, 11f)
            moveTo(15.5f, 2f); lineTo(22f, 8.5f)
        }
    }

    val BodyScan: ImageVector by lazy {
        strokeIcon("BodyScan") {
            moveTo(12f, 3.5f)
            curveTo(13f, 3.5f, 13.8f, 4.3f, 13.8f, 5.3f)
            curveTo(13.8f, 6.3f, 13f, 7.1f, 12f, 7.1f)
            curveTo(11f, 7.1f, 10.2f, 6.3f, 10.2f, 5.3f)
            curveTo(10.2f, 4.3f, 11f, 3.5f, 12f, 3.5f)
            close()
            moveTo(5f, 9.5f); lineTo(19f, 9.5f)
            moveTo(12f, 9.5f); verticalLineTo(15f)
            moveTo(12f, 15f); lineTo(9f, 21f)
            moveTo(12f, 15f); lineTo(15f, 21f)
        }
    }

    val VideoLibrary: ImageVector by lazy {
        strokeIcon("VideoLibrary") {
            moveTo(5f, 3.5f)
            horizontalLineTo(14f)
            lineTo(19f, 8.5f)
            verticalLineTo(20.5f)
            horizontalLineTo(5f)
            close()
            moveTo(14f, 3.5f); verticalLineTo(8.5f); horizontalLineTo(19f)
            moveTo(12f, 17f); verticalLineTo(11.5f)
            moveTo(9.5f, 14f); lineTo(12f, 11.5f); lineTo(14.5f, 14f)
        }
    }

    val ArrowBack: ImageVector by lazy {
        strokeIcon("ArrowBack") {
            moveTo(19f, 12f); horizontalLineTo(5f)
            moveTo(11f, 6f); lineTo(5f, 12f); lineTo(11f, 18f)
        }
    }

    val ChevronRight: ImageVector by lazy {
        strokeIcon("ChevronRight") {
            moveTo(9f, 6f); lineTo(15f, 12f); lineTo(9f, 18f)
        }
    }

    val ChevronDown: ImageVector by lazy {
        strokeIcon("ChevronDown") {
            moveTo(6f, 9f); lineTo(12f, 15f); lineTo(18f, 9f)
        }
    }

    val ChevronUp: ImageVector by lazy {
        strokeIcon("ChevronUp") {
            moveTo(6f, 15f); lineTo(12f, 9f); lineTo(18f, 15f)
        }
    }

    val CheckCircle: ImageVector by lazy {
        strokeIcon("CheckCircle") {
            moveTo(12f, 3f)
            curveTo(16.97f, 3f, 21f, 7.03f, 21f, 12f)
            curveTo(21f, 16.97f, 16.97f, 21f, 12f, 21f)
            curveTo(7.03f, 21f, 3f, 16.97f, 3f, 12f)
            curveTo(3f, 7.03f, 7.03f, 3f, 12f, 3f)
            close()
            moveTo(8.5f, 12.2f); lineTo(10.8f, 14.5f); lineTo(15.8f, 9.5f)
        }
    }

    val Verified: ImageVector by lazy {
        CheckCircle
    }

    val Lock: ImageVector by lazy {
        strokeIcon("Lock") {
            moveTo(5.5f, 11f); horizontalLineTo(18.5f); verticalLineTo(20.5f); horizontalLineTo(5.5f); close()
            moveTo(8f, 11f)
            verticalLineTo(8f)
            curveTo(8f, 5.8f, 9.8f, 4f, 12f, 4f)
            curveTo(14.2f, 4f, 16f, 5.8f, 16f, 8f)
            verticalLineTo(11f)
        }
    }

    val Warning: ImageVector by lazy {
        strokeIcon("Warning") {
            moveTo(12f, 3.5f); lineTo(21f, 19.5f); horizontalLineTo(3f); close()
            moveTo(12f, 9.5f); verticalLineTo(13.5f)
            moveTo(12f, 16.5f); verticalLineTo(16.8f)
        }
    }

    // No AiSparkle: the sparkle glyph is an AI-template tell. Coach
    // surfaces use Videocam / Chart, which say what the feature does.

    val FlipCamera: ImageVector by lazy {
        strokeIcon("FlipCamera") {
            moveTo(4f, 10f)
            curveTo(4.8f, 6.6f, 8f, 4f, 12f, 4f)
            curveTo(15f, 4f, 17.6f, 5.4f, 19f, 7.6f)
            moveTo(19f, 4f); verticalLineTo(7.6f); horizontalLineTo(15.4f)
            moveTo(20f, 14f)
            curveTo(19.2f, 17.4f, 16f, 20f, 12f, 20f)
            curveTo(9f, 20f, 6.4f, 18.6f, 5f, 16.4f)
            moveTo(5f, 20f); verticalLineTo(16.4f); horizontalLineTo(8.6f)
        }
    }

    val VolumeOn: ImageVector by lazy {
        strokeIcon("VolumeOn") {
            moveTo(4f, 9.5f); horizontalLineTo(8f); lineTo(13f, 5.5f); verticalLineTo(18.5f); lineTo(8f, 14.5f); horizontalLineTo(4f); close()
            moveTo(16.2f, 8.8f); curveTo(17.5f, 10.5f, 17.5f, 13.5f, 16.2f, 15.2f)
            moveTo(18.8f, 6.5f); curveTo(21f, 9.5f, 21f, 14.5f, 18.8f, 17.5f)
        }
    }

    val VolumeOff: ImageVector by lazy {
        strokeIcon("VolumeOff") {
            moveTo(4f, 9.5f); horizontalLineTo(8f); lineTo(13f, 5.5f); verticalLineTo(18.5f); lineTo(8f, 14.5f); horizontalLineTo(4f); close()
            moveTo(16.5f, 9.5f); lineTo(21f, 14.5f)
            moveTo(21f, 9.5f); lineTo(16.5f, 14.5f)
        }
    }

    val Bolt: ImageVector by lazy {
        fillIcon("Bolt") {
            moveTo(13.5f, 2f); lineTo(5f, 13.5f); horizontalLineTo(11f); lineTo(9.5f, 22f); lineTo(19f, 10.5f); horizontalLineTo(13f); close()
        }
    }

    val StopCircle: ImageVector by lazy {
        strokeIcon("StopCircle") {
            moveTo(12f, 3f)
            curveTo(16.97f, 3f, 21f, 7.03f, 21f, 12f)
            curveTo(21f, 16.97f, 16.97f, 21f, 12f, 21f)
            curveTo(7.03f, 21f, 3f, 16.97f, 3f, 12f)
            curveTo(3f, 7.03f, 7.03f, 3f, 12f, 3f)
            close()
            moveTo(9f, 9f); horizontalLineTo(15f); verticalLineTo(15f); horizontalLineTo(9f); close()
        }
    }

    val PlayCircle: ImageVector by lazy {
        strokeIcon("PlayCircle") {
            moveTo(12f, 3f)
            curveTo(16.97f, 3f, 21f, 7.03f, 21f, 12f)
            curveTo(21f, 16.97f, 16.97f, 21f, 12f, 21f)
            curveTo(7.03f, 21f, 3f, 16.97f, 3f, 12f)
            curveTo(3f, 7.03f, 7.03f, 3f, 12f, 3f)
            close()
            moveTo(10f, 8.5f); lineTo(16f, 12f); lineTo(10f, 15.5f); close()
        }
    }

    val Ruler: ImageVector by lazy {
        strokeIcon("Ruler") {
            moveTo(3f, 16f); lineTo(16f, 3f); lineTo(21f, 8f); lineTo(8f, 21f); close()
            moveTo(7.5f, 11.5f); lineTo(9.5f, 13.5f)
            moveTo(10.5f, 8.5f); lineTo(12.5f, 10.5f)
            moveTo(13.5f, 5.5f); lineTo(15.5f, 7.5f)
        }
    }

    val Add: ImageVector by lazy {
        strokeIcon("Add") {
            moveTo(12f, 5f); verticalLineTo(19f)
            moveTo(5f, 12f); horizontalLineTo(19f)
        }
    }

    val Delete: ImageVector by lazy {
        strokeIcon("Delete") {
            moveTo(4f, 6.5f); horizontalLineTo(20f)
            moveTo(9f, 6.5f); verticalLineTo(4f); horizontalLineTo(15f); verticalLineTo(6.5f)
            moveTo(6.5f, 6.5f); lineTo(7.5f, 20f); horizontalLineTo(16.5f); lineTo(17.5f, 6.5f)
            moveTo(10f, 10.5f); verticalLineTo(16.5f)
            moveTo(14f, 10.5f); verticalLineTo(16.5f)
        }
    }

    val Copy: ImageVector by lazy {
        strokeIcon("Copy") {
            moveTo(9f, 9f); horizontalLineTo(19.5f); verticalLineTo(20f); horizontalLineTo(9f); close()
            moveTo(5f, 15f); horizontalLineTo(4.5f); verticalLineTo(4f); horizontalLineTo(15f); verticalLineTo(5f)
        }
    }

    val Key: ImageVector by lazy {
        strokeIcon("Key") {
            moveTo(8f, 8f)
            curveTo(10.4f, 8f, 12.2f, 9.8f, 12.2f, 12f)
            curveTo(12.2f, 14.2f, 10.4f, 16f, 8f, 16f)
            curveTo(5.6f, 16f, 3.8f, 14.2f, 3.8f, 12f)
            curveTo(3.8f, 9.8f, 5.6f, 8f, 8f, 8f)
            close()
            moveTo(12.2f, 12f); horizontalLineTo(21f)
            moveTo(18f, 12f); verticalLineTo(15.2f)
            moveTo(20.5f, 12f); verticalLineTo(14.5f)
        }
    }

    val Calendar: ImageVector by lazy {
        strokeIcon("Calendar") {
            moveTo(4f, 6f); horizontalLineTo(20f); verticalLineTo(20f)
            horizontalLineTo(4f); close()
            moveTo(4f, 10.5f); horizontalLineTo(20f)
            moveTo(8f, 3.5f); verticalLineTo(8f)
            moveTo(16f, 3.5f); verticalLineTo(8f)
        }
    }

    val Moon: ImageVector by lazy {
        strokeIcon("Moon") {
            moveTo(20.5f, 14.8f)
            curveTo(19.2f, 17.8f, 16.2f, 20f, 12.8f, 20f)
            curveTo(8f, 20f, 4f, 16f, 4f, 11.2f)
            curveTo(4f, 7.8f, 6.2f, 4.8f, 9.2f, 3.5f)
            curveTo(8f, 5.2f, 7.4f, 7.3f, 7.8f, 9.5f)
            curveTo(8.4f, 13f, 11.2f, 15.8f, 14.7f, 16.4f)
            curveTo(16.8f, 16.8f, 18.9f, 16.2f, 20.5f, 14.8f)
            close()
        }
    }

    val List: ImageVector by lazy {
        strokeIcon("List") {
            moveTo(4f, 6f); horizontalLineTo(4.8f)
            moveTo(9f, 6f); horizontalLineTo(20f)
            moveTo(4f, 12f); horizontalLineTo(4.8f)
            moveTo(9f, 12f); horizontalLineTo(20f)
            moveTo(4f, 18f); horizontalLineTo(4.8f)
            moveTo(9f, 18f); horizontalLineTo(20f)
        }
    }

    val Play: ImageVector by lazy {
        strokeIcon("Play") {
            moveTo(8f, 5.5f); lineTo(18.5f, 12f); lineTo(8f, 18.5f); close()
        }
    }

    val Repeat: ImageVector by lazy {
        strokeIcon("Repeat") {
            moveTo(16.5f, 3f); lineTo(20f, 6.5f); lineTo(16.5f, 10f)
            moveTo(20f, 6.5f); horizontalLineTo(8f)
            curveTo(5.8f, 6.5f, 4f, 8.3f, 4f, 10.5f)
            moveTo(7.5f, 21f); lineTo(4f, 17.5f); lineTo(7.5f, 14f)
            moveTo(4f, 17.5f); horizontalLineTo(16f)
            curveTo(18.2f, 17.5f, 20f, 15.7f, 20f, 13.5f)
        }
    }

    val Search: ImageVector by lazy {
        strokeIcon("Search") {
            moveTo(11f, 4.5f)
            curveTo(14.6f, 4.5f, 17.5f, 7.4f, 17.5f, 11f)
            curveTo(17.5f, 14.6f, 14.6f, 17.5f, 11f, 17.5f)
            curveTo(7.4f, 17.5f, 4.5f, 14.6f, 4.5f, 11f)
            curveTo(4.5f, 7.4f, 7.4f, 4.5f, 11f, 4.5f)
            close()
            moveTo(15.8f, 15.8f); lineTo(20.5f, 20.5f)
        }
    }

    val Filter: ImageVector by lazy {
        strokeIcon("Filter") {
            moveTo(4f, 5f); horizontalLineTo(20f)
            lineTo(14f, 12.5f); verticalLineTo(19f)
            lineTo(10f, 17f); verticalLineTo(12.5f); close()
        }
    }

    val Timer: ImageVector by lazy {
        strokeIcon("Timer") {
            moveTo(9.5f, 3f); horizontalLineTo(14.5f)
            moveTo(12f, 3f); verticalLineTo(6.5f)
            moveTo(12f, 6.5f)
            curveTo(15.9f, 6.5f, 19f, 9.6f, 19f, 13.5f)
            curveTo(19f, 17.4f, 15.9f, 20.5f, 12f, 20.5f)
            curveTo(8.1f, 20.5f, 5f, 17.4f, 5f, 13.5f)
            curveTo(5f, 9.6f, 8.1f, 6.5f, 12f, 6.5f)
            close()
            moveTo(12f, 10f); verticalLineTo(13.5f); horizontalLineTo(15f)
        }
    }

    val Trophy: ImageVector by lazy {
        strokeIcon("Trophy") {
            moveTo(7f, 4f); horizontalLineTo(17f); verticalLineTo(9f)
            curveTo(17f, 12f, 15f, 14f, 12f, 14f)
            curveTo(9f, 14f, 7f, 12f, 7f, 9f); close()
            moveTo(7f, 6f); horizontalLineTo(4.5f)
            curveTo(4.5f, 9f, 6f, 10.6f, 7.6f, 10.9f)
            moveTo(17f, 6f); horizontalLineTo(19.5f)
            curveTo(19.5f, 9f, 18f, 10.6f, 16.4f, 10.9f)
            moveTo(12f, 14f); verticalLineTo(20.5f)
            moveTo(8.5f, 20.5f); horizontalLineTo(15.5f)
        }
    }

    val Bell: ImageVector by lazy {
        strokeIcon("Bell") {
            moveTo(6f, 17f)
            curveTo(7.5f, 15.5f, 8f, 14f, 8f, 10.5f)
            curveTo(8f, 7f, 9.8f, 4.5f, 12f, 4.5f)
            curveTo(14.2f, 4.5f, 16f, 7f, 16f, 10.5f)
            curveTo(16f, 14f, 16.5f, 15.5f, 18f, 17f)
            close()
            moveTo(10f, 20f)
            curveTo(10.7f, 21f, 13.3f, 21f, 14f, 20f)
        }
    }

    val Export: ImageVector by lazy {
        strokeIcon("Export") {
            moveTo(12f, 15f); verticalLineTo(4f)
            moveTo(8f, 8f); lineTo(12f, 4f); lineTo(16f, 8f)
            moveTo(5f, 12f); verticalLineTo(20f)
            horizontalLineTo(19f); verticalLineTo(12f)
        }
    }

    val History: ImageVector by lazy {
        strokeIcon("History") {
            moveTo(4.5f, 8f)
            curveTo(6f, 5f, 9f, 3.5f, 12.5f, 3.8f)
            curveTo(17f, 4.2f, 20.5f, 7.8f, 20.5f, 12.5f)
            curveTo(20.5f, 17.2f, 16.8f, 20.8f, 12f, 20.8f)
            curveTo(7.2f, 20.8f, 3.5f, 17.2f, 3.5f, 12.5f)
            curveTo(3.5f, 11f, 3.8f, 9.5f, 4.5f, 8f)
            moveTo(3.5f, 4.5f); lineTo(4.5f, 8f); horizontalLineTo(8f)
            moveTo(12f, 8f); verticalLineTo(12.5f); horizontalLineTo(15f)
        }
    }

    val Chart: ImageVector by lazy {
        strokeIcon("Chart") {
            moveTo(4f, 4f); verticalLineTo(20f); horizontalLineTo(20f)
            moveTo(7.5f, 16f); lineTo(11f, 11.5f); lineTo(14f, 13.5f); lineTo(18f, 8f)
        }
    }
}
