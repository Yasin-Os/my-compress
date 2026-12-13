package com.yasin.mycompress.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Lightweight built-in vector icon set (eliminates ~10 MB material-icons-extended APK bloat)
 * including the signature "Squeezed File" My Compressor brand mark.
 */
object MyCompressIcons {

    /**
     * Brand mark: Smooth cubic-Bezier elastic hourglass document squeezed at the waist
     * by precision press jaws & inward chevrons, with pinched compression bars inside.
     */
    val SqueezedFileLogo: ImageVector by lazy {
        ImageVector.Builder(
            name = "SqueezedFileLogo",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            // Smooth cubic-Bezier elastic hourglass-squeezed document outline + folded ear
            path(
                fill = SolidColor(Color.Transparent),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.85f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(7.8f, 2.8f)
                lineTo(14.0f, 2.8f)
                lineTo(17.4f, 6.2f)
                // Upper-right flare curving smoothly into pinched waist (15.1, 12.0)
                curveTo(17.4f, 8.2f, 15.1f, 9.6f, 15.1f, 12.0f)
                // Pinched waist flaring smoothly out to bottom-right (17.4, 19.6)
                curveTo(15.1f, 14.4f, 17.4f, 15.8f, 17.4f, 19.6f)
                quadTo(17.4f, 21.2f, 15.8f, 21.2f)
                lineTo(8.2f, 21.2f)
                quadTo(6.6f, 21.2f, 6.6f, 19.6f)
                // Bottom-left flare curving smoothly into pinched waist (8.9, 12.0)
                curveTo(6.6f, 15.8f, 8.9f, 14.4f, 8.9f, 12.0f)
                // Pinched waist flaring smoothly out to top-left (6.6, 4.4)
                curveTo(8.9f, 9.6f, 6.6f, 8.2f, 6.6f, 4.4f)
                quadTo(6.6f, 2.8f, 7.8f, 2.8f)
                close()

                // Rounded top-right folded ear
                moveTo(13.9f, 3.0f)
                lineTo(13.9f, 5.4f)
                quadTo(13.9f, 6.3f, 14.8f, 6.3f)
                lineTo(17.2f, 6.3f)
            }
            // Internal pinched compression bars (wide top/bottom -> narrow waist)
            path(
                fill = SolidColor(Color.Transparent),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.55f,
                strokeLineCap = StrokeCap.Round
            ) {
                moveTo(9.4f, 8.6f)
                lineTo(14.6f, 8.6f)
                moveTo(10.6f, 12.0f)
                lineTo(13.4f, 12.0f)
                moveTo(9.4f, 15.4f)
                lineTo(14.6f, 15.4f)
            }
            // Left vice-press chevron & force bar (»|)
            path(
                fill = SolidColor(Color.Transparent),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(1.6f, 12.0f)
                lineTo(5.6f, 12.0f)
                moveTo(3.5f, 9.7f)
                lineTo(5.8f, 12.0f)
                lineTo(3.5f, 14.3f)
            }
            // Right vice-press chevron & force bar (|«)
            path(
                fill = SolidColor(Color.Transparent),
                stroke = SolidColor(Color.Black),
                strokeLineWidth = 1.9f,
                strokeLineCap = StrokeCap.Round,
                strokeLineJoin = StrokeJoin.Round
            ) {
                moveTo(22.4f, 12.0f)
                lineTo(18.4f, 12.0f)
                moveTo(20.5f, 9.7f)
                lineTo(18.2f, 12.0f)
                lineTo(20.5f, 14.3f)
            }
        }.build()
    }

    val Photo: ImageVector by lazy {
        strokeIcon("Photo") {
            moveTo(4f, 5f)
            lineTo(20f, 5f)
            lineTo(20f, 19f)
            lineTo(4f, 19f)
            close()
            moveTo(4f, 15.5f)
            lineTo(9f, 11f)
            lineTo(13.5f, 15f)
            lineTo(16.5f, 12.5f)
            lineTo(20f, 16f)
            moveTo(8.5f, 8.5f)
            lineTo(8.51f, 8.5f)
        }
    }

    val Folder: ImageVector by lazy {
        strokeIcon("Folder") {
            moveTo(3f, 6.5f)
            lineTo(9.5f, 6.5f)
            lineTo(11.5f, 8.5f)
            lineTo(21f, 8.5f)
            lineTo(21f, 18.5f)
            lineTo(3f, 18.5f)
            close()
        }
    }

    val ArchiveFile: ImageVector by lazy {
        strokeIcon("ArchiveFile") {
            moveTo(6f, 3f)
            lineTo(14.5f, 3f)
            lineTo(18.5f, 7f)
            lineTo(18.5f, 21f)
            lineTo(6f, 21f)
            close()
            moveTo(10f, 8f)
            lineTo(14f, 8f)
            moveTo(10f, 12f)
            lineTo(14f, 12f)
            moveTo(10f, 16f)
            lineTo(14f, 16f)
        }
    }

    val Video: ImageVector by lazy {
        strokeIcon("Video") {
            moveTo(3f, 6f)
            lineTo(16f, 6f)
            lineTo(16f, 18f)
            lineTo(3f, 18f)
            close()
            moveTo(16f, 10f)
            lineTo(21f, 7f)
            lineTo(21f, 17f)
            lineTo(16f, 14f)
        }
    }

    val Settings: ImageVector by lazy {
        strokeIcon("Settings") {
            // Sliders / tuning icon: ultra-clean and recognizable
            moveTo(4f, 7f)
            lineTo(20f, 7f)
            moveTo(4f, 12f)
            lineTo(20f, 12f)
            moveTo(4f, 17f)
            lineTo(20f, 17f)
            moveTo(9f, 5f)
            lineTo(9f, 9f)
            moveTo(15f, 10f)
            lineTo(15f, 14f)
            moveTo(11f, 15f)
            lineTo(11f, 19f)
        }
    }

    val Trash: ImageVector by lazy {
        strokeIcon("Trash") {
            moveTo(4f, 7f)
            lineTo(20f, 7f)
            moveTo(9f, 7f)
            lineTo(9f, 4.5f)
            lineTo(15f, 4.5f)
            lineTo(15f, 7f)
            moveTo(6.5f, 7f)
            lineTo(7.5f, 20f)
            lineTo(16.5f, 20f)
            lineTo(17.5f, 7f)
            moveTo(10.5f, 11f)
            lineTo(10.5f, 16.5f)
            moveTo(13.5f, 11f)
            lineTo(13.5f, 16.5f)
        }
    }

    val SpeedBolt: ImageVector by lazy {
        ImageVector.Builder(
            name = "SpeedBolt",
            defaultWidth = 24.dp,
            defaultHeight = 24.dp,
            viewportWidth = 24f,
            viewportHeight = 24f
        ).apply {
            path(
                fill = SolidColor(Color.Black),
                pathFillType = PathFillType.NonZero
            ) {
                moveTo(13.5f, 2f)
                lineTo(5.5f, 13.5f)
                lineTo(11.5f, 13.5f)
                lineTo(10.5f, 22f)
                lineTo(18.5f, 10.5f)
                lineTo(12.5f, 10.5f)
                close()
            }
        }.build()
    }

    val ArrowBack: ImageVector by lazy {
        strokeIcon("ArrowBack") {
            moveTo(19f, 12f)
            lineTo(5f, 12f)
            moveTo(11.5f, 5.5f)
            lineTo(5f, 12f)
            lineTo(11.5f, 18.5f)
        }
    }

    val Pause: ImageVector by lazy {
        strokeIcon("Pause") {
            moveTo(9f, 5.5f)
            lineTo(9f, 18.5f)
            moveTo(15f, 5.5f)
            lineTo(15f, 18.5f)
        }
    }

    val Play: ImageVector by lazy {
        strokeIcon("Play") {
            moveTo(7.5f, 5.5f)
            lineTo(18f, 12f)
            lineTo(7.5f, 18.5f)
            close()
        }
    }

    val ShieldCheck: ImageVector by lazy {
        strokeIcon("ShieldCheck") {
            moveTo(12f, 3f)
            lineTo(19f, 6f)
            lineTo(19f, 11.5f)
            quadTo(19f, 17.5f, 12f, 21f)
            quadTo(5f, 17.5f, 5f, 11.5f)
            lineTo(5f, 6f)
            close()
            moveTo(8.8f, 12.2f)
            lineTo(11f, 14.4f)
            lineTo(15.4f, 9.8f)
        }
    }

    val Share: ImageVector by lazy {
        strokeIcon("Share") {
            moveTo(16f, 5f)
            lineTo(19f, 5f)
            lineTo(19f, 8f)
            moveTo(10f, 14f)
            lineTo(19f, 5f)
            moveTo(19f, 13f)
            lineTo(19f, 19f)
            lineTo(5f, 19f)
            lineTo(5f, 5f)
            lineTo(11f, 5f)
        }
    }

    val OpenFile: ImageVector by lazy {
        strokeIcon("OpenFile") {
            moveTo(14f, 4f)
            lineTo(20f, 4f)
            lineTo(20f, 10f)
            moveTo(20f, 4f)
            lineTo(11f, 13f)
            moveTo(11f, 6f)
            lineTo(5f, 6f)
            lineTo(5f, 19f)
            lineTo(18f, 19f)
            lineTo(18f, 13f)
        }
    }

    val Home: ImageVector by lazy {
        strokeIcon("Home") {
            moveTo(3.5f, 10.5f)
            lineTo(12f, 3.5f)
            lineTo(20.5f, 10.5f)
            moveTo(6f, 9f)
            lineTo(6f, 19.5f)
            lineTo(18f, 19.5f)
            lineTo(18f, 9f)
            moveTo(10f, 19.5f)
            lineTo(10f, 14f)
            lineTo(14f, 14f)
            lineTo(14f, 19.5f)
        }
    }

    val History: ImageVector by lazy {
        strokeIcon("History") {
            moveTo(4.5f, 12f)
            quadTo(4.5f, 5f, 12f, 5f)
            quadTo(19.5f, 5f, 19.5f, 12f)
            quadTo(19.5f, 19f, 12f, 19f)
            quadTo(6.5f, 19f, 5f, 15f)
            moveTo(4f, 8.5f)
            lineTo(4.5f, 12.2f)
            lineTo(8.2f, 11.5f)
            moveTo(12f, 8.5f)
            lineTo(12f, 12.3f)
            lineTo(15f, 14f)
        }
    }

    val Palette: ImageVector by lazy {
        strokeIcon("Palette") {
            moveTo(12f, 3.5f)
            quadTo(20.5f, 3.5f, 20.5f, 11.5f)
            quadTo(20.5f, 15.5f, 17f, 15.5f)
            lineTo(15.2f, 15.5f)
            quadTo(13.8f, 15.5f, 13.8f, 17f)
            quadTo(13.8f, 20.5f, 11.2f, 20.5f)
            quadTo(3.5f, 20.5f, 3.5f, 12f)
            quadTo(3.5f, 3.5f, 12f, 3.5f)
            close()
            moveTo(8f, 10.5f)
            lineTo(8.05f, 10.5f)
            moveTo(11.5f, 7.8f)
            lineTo(11.55f, 7.8f)
            moveTo(15.5f, 9.8f)
            lineTo(15.55f, 9.8f)
        }
    }

    val SystemUpdate: ImageVector by lazy {
        strokeIcon("SystemUpdate") {
            moveTo(7f, 3.5f)
            lineTo(17f, 3.5f)
            quadTo(18.5f, 3.5f, 18.5f, 5f)
            lineTo(18.5f, 19f)
            quadTo(18.5f, 20.5f, 17f, 20.5f)
            lineTo(7f, 20.5f)
            quadTo(5.5f, 20.5f, 5.5f, 19f)
            lineTo(5.5f, 5f)
            quadTo(5.5f, 3.5f, 7f, 3.5f)
            close()
            moveTo(12f, 8.2f)
            lineTo(12f, 15.2f)
            moveTo(9.2f, 12.6f)
            lineTo(12f, 15.4f)
            lineTo(14.8f, 12.6f)
        }
    }

    val ChevronRight: ImageVector by lazy {
        strokeIcon("ChevronRight") {
            moveTo(9.5f, 6.5f)
            lineTo(15f, 12f)
            lineTo(9.5f, 17.5f)
        }
    }

    private inline fun strokeIcon(
        name: String,
        crossinline builder: androidx.compose.ui.graphics.vector.PathBuilder.() -> Unit
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        path(
            fill = SolidColor(Color.Transparent),
            stroke = SolidColor(Color.Black),
            strokeLineWidth = 2.0f,
            strokeLineCap = StrokeCap.Round,
            strokeLineJoin = StrokeJoin.Round,
            pathBuilder = builder
        )
    }.build()
}
