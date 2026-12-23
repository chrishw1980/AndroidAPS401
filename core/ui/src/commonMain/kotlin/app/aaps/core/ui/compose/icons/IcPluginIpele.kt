package app.aaps.core.ui.compose.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Icon for IPELE Pump Plugin.
 *
 * Bounding box: (viewport: 24x24, ~70% width)
 *
 * @see IcPluginIpelePreview
 */
val IcPluginIpele: ImageVector by lazy {
    ImageVector.Builder(
        name = "IcPluginIpele",
        defaultWidth = 48.dp,
        defaultHeight = 48.dp,
        viewportWidth = 24f,
        viewportHeight = 24f
    ).apply {
        // Pump body
        path(
            fill = SolidColor(Color.Black),
            fillAlpha = 0.8f,
            stroke = null,
            strokeAlpha = 1f,
            strokeLineWidth = 1f,
            strokeLineCap = StrokeCap.Butt,
            strokeLineJoin = StrokeJoin.Miter,
            strokeLineMiter = 1f
        ) {
            moveTo(7f, 2f)
            horizontalLineTo(17f)
            curveTo(18.1f, 2f, 19f, 2.9f, 19f, 4f)
            verticalLineTo(20f)
            curveTo(19f, 21.1f, 18.1f, 22f, 17f, 22f)
            horizontalLineTo(7f)
            curveTo(5.9f, 22f, 5f, 21.1f, 5f, 20f)
            verticalLineTo(4f)
            curveTo(5f, 2.9f, 5.9f, 2f, 7f, 2f)
            close()
        }
        // Screen
        path(
            fill = SolidColor(Color.Black),
            fillAlpha = 0.25f,
            stroke = null,
            strokeAlpha = 1f,
            strokeLineWidth = 1f,
            strokeLineCap = StrokeCap.Butt,
            strokeLineJoin = StrokeJoin.Miter,
            strokeLineMiter = 1f
        ) {
            moveTo(7f, 4.5f)
            horizontalLineTo(17f)
            verticalLineTo(10.5f)
            horizontalLineTo(7f)
            close()
        }
        // Insulin drop on the screen
        path(
            fill = SolidColor(Color.Black),
            fillAlpha = 0.9f,
            stroke = null,
            strokeAlpha = 1f,
            strokeLineWidth = 1f,
            strokeLineCap = StrokeCap.Butt,
            strokeLineJoin = StrokeJoin.Miter,
            strokeLineMiter = 1f
        ) {
            moveTo(12f, 5.6f)
            curveTo(12f, 5.6f, 10.3f, 7.5f, 10.3f, 8.6f)
            curveTo(10.3f, 9.5f, 11.1f, 10.3f, 12f, 10.3f)
            curveTo(12.9f, 10.3f, 13.7f, 9.5f, 13.7f, 8.6f)
            curveTo(13.7f, 7.5f, 12f, 5.6f, 12f, 5.6f)
            close()
        }
        // Up button
        path(
            fill = SolidColor(Color.Black),
            fillAlpha = 1f,
            stroke = null,
            strokeAlpha = 1f,
            strokeLineWidth = 1f,
            strokeLineCap = StrokeCap.Butt,
            strokeLineJoin = StrokeJoin.Miter,
            strokeLineMiter = 1f
        ) {
            moveTo(12f, 12.3f)
            lineTo(14.3f, 14.6f)
            horizontalLineTo(12.9f)
            verticalLineTo(16.4f)
            horizontalLineTo(11.1f)
            verticalLineTo(14.6f)
            horizontalLineTo(9.7f)
            close()
        }
        // Down button
        path(
            fill = SolidColor(Color.Black),
            fillAlpha = 1f,
            stroke = null,
            strokeAlpha = 1f,
            strokeLineWidth = 1f,
            strokeLineCap = StrokeCap.Butt,
            strokeLineJoin = StrokeJoin.Miter,
            strokeLineMiter = 1f
        ) {
            moveTo(12f, 20f)
            lineTo(14.3f, 17.7f)
            horizontalLineTo(12.9f)
            verticalLineTo(16f)
            horizontalLineTo(11.1f)
            verticalLineTo(17.7f)
            horizontalLineTo(9.7f)
            close()
        }
    }.build()
}
