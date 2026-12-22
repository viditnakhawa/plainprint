package com.plainprint.app.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Lightweight Material-style 24dp vector icons defined inline to avoid
 * bundling the ~11 MB material-icons-extended library.
 */
object AppIcons {

    val ArrowBack: ImageVector by lazy {
        vec("ArrowBack", autoMirror = true) {
            path(fill = SolidColor(Color.Black)) {
                moveTo(19f, 11f); horizontalLineTo(7.83f); lineToRelative(4.88f, -4.88f)
                curveToRelative(0.39f, -0.39f, 0.39f, -1.03f, 0f, -1.42f)
                curveToRelative(-0.39f, -0.39f, -1.02f, -0.39f, -1.41f, 0f)
                lineToRelative(-6.59f, 6.59f)
                curveToRelative(-0.39f, 0.39f, -0.39f, 1.02f, 0f, 1.41f)
                lineToRelative(6.59f, 6.59f)
                curveToRelative(0.39f, 0.39f, 1.02f, 0.39f, 1.41f, 0f)
                curveToRelative(0.39f, -0.39f, 0.39f, -1.02f, 0f, -1.41f)
                lineTo(7.83f, 13f); horizontalLineTo(19f)
                curveToRelative(0.55f, 0f, 1f, -0.45f, 1f, -1f)
                reflectiveCurveToRelative(-0.45f, -1f, -1f, -1f); close()
            }
        }
    }

    val Add: ImageVector by lazy {
        vec("Add") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(18f, 13f); horizontalLineToRelative(-5f); verticalLineToRelative(5f)
                curveToRelative(0f, 0.55f, -0.45f, 1f, -1f, 1f); reflectiveCurveToRelative(-1f, -0.45f, -1f, -1f)
                verticalLineToRelative(-5f); horizontalLineTo(6f)
                curveToRelative(-0.55f, 0f, -1f, -0.45f, -1f, -1f); reflectiveCurveToRelative(0.45f, -1f, 1f, -1f)
                horizontalLineToRelative(5f); verticalLineTo(6f)
                curveToRelative(0f, -0.55f, 0.45f, -1f, 1f, -1f); reflectiveCurveToRelative(1f, 0.45f, 1f, 1f)
                verticalLineToRelative(5f); horizontalLineToRelative(5f)
                curveToRelative(0.55f, 0f, 1f, 0.45f, 1f, 1f); reflectiveCurveToRelative(-0.45f, 1f, -1f, 1f); close()
            }
        }
    }

    val Remove: ImageVector by lazy {
        vec("Remove") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(18f, 13f); horizontalLineTo(6f)
                curveToRelative(-0.55f, 0f, -1f, -0.45f, -1f, -1f)
                reflectiveCurveToRelative(0.45f, -1f, 1f, -1f)
                horizontalLineToRelative(12f)
                curveToRelative(0.55f, 0f, 1f, 0.45f, 1f, 1f)
                reflectiveCurveToRelative(-0.45f, 1f, -1f, 1f); close()
            }
        }
    }

    val Check: ImageVector by lazy {
        vec("Check") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(9f, 16.17f); lineTo(5.53f, 12.7f)
                curveToRelative(-0.39f, -0.39f, -1.02f, -0.39f, -1.41f, 0f)
                curveToRelative(-0.39f, 0.39f, -0.39f, 1.02f, 0f, 1.41f)
                lineToRelative(4.18f, 4.18f)
                curveToRelative(0.39f, 0.39f, 1.02f, 0.39f, 1.41f, 0f)
                lineTo(20.29f, 7.71f)
                curveToRelative(0.39f, -0.39f, 0.39f, -1.02f, 0f, -1.41f)
                curveToRelative(-0.39f, -0.39f, -1.02f, -0.39f, -1.41f, 0f)
                lineTo(9f, 16.17f); close()
            }
        }
    }

    val Close: ImageVector by lazy {
        vec("Close") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(18.3f, 5.71f); curveToRelative(-0.39f, -0.39f, -1.02f, -0.39f, -1.41f, 0f)
                lineTo(12f, 10.59f); lineTo(7.11f, 5.7f)
                curveToRelative(-0.39f, -0.39f, -1.02f, -0.39f, -1.41f, 0f)
                curveToRelative(-0.39f, 0.39f, -0.39f, 1.02f, 0f, 1.41f)
                lineTo(10.59f, 12f); lineTo(5.7f, 16.89f)
                curveToRelative(-0.39f, 0.39f, -0.39f, 1.02f, 0f, 1.41f)
                curveToRelative(0.39f, 0.39f, 1.02f, 0.39f, 1.41f, 0f)
                lineTo(12f, 13.41f); lineToRelative(4.89f, 4.89f)
                curveToRelative(0.39f, 0.39f, 1.02f, 0.39f, 1.41f, 0f)
                curveToRelative(0.39f, -0.39f, 0.39f, -1.02f, 0f, -1.41f)
                lineTo(13.41f, 12f); lineToRelative(4.89f, -4.89f)
                curveToRelative(0.38f, -0.38f, 0.38f, -1.02f, 0f, -1.4f); close()
            }
        }
    }

    val Refresh: ImageVector by lazy {
        vec("Refresh") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(17.65f, 6.35f)
                curveTo(16.2f, 4.9f, 14.21f, 4f, 12f, 4f)
                curveToRelative(-4.42f, 0f, -7.99f, 3.58f, -7.99f, 8f)
                reflectiveCurveToRelative(3.57f, 8f, 7.99f, 8f)
                curveToRelative(3.73f, 0f, 6.84f, -2.55f, 7.73f, -6f)
                horizontalLineToRelative(-2.08f)
                curveToRelative(-0.82f, 2.33f, -3.04f, 4f, -5.65f, 4f)
                curveToRelative(-3.31f, 0f, -6f, -2.69f, -6f, -6f)
                reflectiveCurveToRelative(2.69f, -6f, 6f, -6f)
                curveToRelative(1.66f, 0f, 3.14f, 0.69f, 4.22f, 1.78f)
                lineTo(13f, 11f); horizontalLineToRelative(7f); verticalLineTo(4f)
                lineToRelative(-2.35f, 2.35f); close()
            }
        }
    }

    val Print: ImageVector by lazy {
        vec("Print") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(19f, 8f); horizontalLineTo(5f)
                curveToRelative(-1.66f, 0f, -3f, 1.34f, -3f, 3f); verticalLineToRelative(4f)
                curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f); horizontalLineToRelative(2f)
                verticalLineToRelative(2f); curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f)
                horizontalLineToRelative(8f); curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f)
                verticalLineToRelative(-2f); horizontalLineToRelative(2f)
                curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f); verticalLineToRelative(-4f)
                curveToRelative(0f, -1.66f, -1.34f, -3f, -3f, -3f); close()
                moveTo(16f, 19f); horizontalLineTo(8f); verticalLineToRelative(-5f); horizontalLineToRelative(8f); verticalLineToRelative(5f); close()
                moveTo(19f, 12f); curveToRelative(-0.55f, 0f, -1f, -0.45f, -1f, -1f)
                reflectiveCurveToRelative(0.45f, -1f, 1f, -1f); reflectiveCurveToRelative(1f, 0.45f, 1f, 1f)
                reflectiveCurveToRelative(-0.45f, 1f, -1f, 1f); close()
                moveTo(17f, 3f); horizontalLineTo(7f)
                curveToRelative(-0.55f, 0f, -1f, 0.45f, -1f, 1f); verticalLineToRelative(3f)
                horizontalLineToRelative(12f); verticalLineTo(4f)
                curveToRelative(0f, -0.55f, -0.45f, -1f, -1f, -1f); close()
            }
        }
    }

    val PrintDisabled: ImageVector by lazy {
        vec("PrintDisabled") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(19.1f, 17f); horizontalLineTo(20f); curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f)
                verticalLineToRelative(-4f); curveToRelative(0f, -1.66f, -1.34f, -3f, -3f, -3f)
                horizontalLineToRelative(-8.9f); lineToRelative(9f, 9f); close()
                moveTo(18f, 7f); verticalLineTo(4f); curveToRelative(0f, -0.55f, -0.45f, -1f, -1f, -1f)
                horizontalLineTo(7f); curveToRelative(-0.55f, 0f, -1f, 0.45f, -1f, 1f); verticalLineToRelative(0.6f)
                lineTo(8.4f, 7f); horizontalLineTo(18f); close()
                moveTo(2.12f, 2.88f); lineTo(0.71f, 4.29f); lineTo(4.42f, 8f)
                curveTo(3.04f, 8.27f, 2f, 9.52f, 2f, 11f); verticalLineToRelative(4f)
                curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f); horizontalLineToRelative(2f)
                verticalLineToRelative(2f); curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f)
                horizontalLineToRelative(8f); curveToRelative(0.67f, 0f, 1.26f, -0.34f, 1.62f, -0.85f)
                lineToRelative(2.26f, 2.26f); lineToRelative(1.41f, -1.41f); lineTo(2.12f, 2.88f); close()
                moveTo(8f, 19f); verticalLineToRelative(-5f); horizontalLineToRelative(2.42f); lineToRelative(5f, 5f); horizontalLineTo(8f); close()
            }
        }
    }

    val DocumentScanner: ImageVector by lazy {
        vec("DocumentScanner") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(7f, 3f); horizontalLineTo(4f); verticalLineToRelative(3f); horizontalLineTo(2f); verticalLineTo(3f)
                curveToRelative(0f, -1.1f, 0.9f, -2f, 2f, -2f); horizontalLineToRelative(3f); verticalLineTo(3f); close()
                moveTo(22f, 6f); verticalLineTo(3f); curveToRelative(0f, -1.1f, -0.9f, -2f, -2f, -2f)
                horizontalLineToRelative(-3f); verticalLineToRelative(2f); horizontalLineToRelative(3f); verticalLineToRelative(3f); horizontalLineTo(22f); close()
                moveTo(7f, 21f); horizontalLineTo(4f); verticalLineToRelative(-3f); horizontalLineTo(2f); verticalLineToRelative(3f)
                curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f); horizontalLineToRelative(3f); verticalLineTo(21f); close()
                moveTo(20f, 18f); verticalLineToRelative(3f); horizontalLineToRelative(-3f); verticalLineToRelative(2f)
                horizontalLineToRelative(3f); curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f); verticalLineToRelative(-3f); horizontalLineTo(20f); close()
                moveTo(17f, 6f); horizontalLineTo(7f); curveToRelative(-0.55f, 0f, -1f, 0.45f, -1f, 1f)
                verticalLineToRelative(10f); curveToRelative(0f, 0.55f, 0.45f, 1f, 1f, 1f)
                horizontalLineToRelative(10f); curveToRelative(0.55f, 0f, 1f, -0.45f, 1f, -1f)
                verticalLineTo(7f); curveToRelative(0f, -0.55f, -0.45f, -1f, -1f, -1f); close()
                moveTo(15f, 10f); horizontalLineTo(9f); verticalLineTo(8f); horizontalLineToRelative(6f); verticalLineTo(10f); close()
                moveTo(15f, 13f); horizontalLineTo(9f); verticalLineToRelative(-2f); horizontalLineToRelative(6f); verticalLineTo(13f); close()
                moveTo(15f, 16f); horizontalLineTo(9f); verticalLineToRelative(-2f); horizontalLineToRelative(6f); verticalLineTo(16f); close()
            }
        }
    }

    val AutoFixHigh: ImageVector by lazy {
        vec("AutoFixHigh") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(20f, 7f); lineToRelative(0.94f, -2.06f); lineTo(23f, 4f); lineToRelative(-2.06f, -0.94f)
                lineTo(20f, 1f); lineToRelative(-0.94f, 2.06f); lineTo(17f, 4f); lineToRelative(2.06f, 0.94f); close()
                moveTo(8.5f, 7f); lineToRelative(0.94f, -2.06f); lineTo(11.5f, 4f); lineToRelative(-2.06f, -0.94f)
                lineTo(8.5f, 1f); lineTo(7.56f, 3.06f); lineTo(5.5f, 4f); lineToRelative(2.06f, 0.94f); close()
                moveTo(20f, 12.5f); lineToRelative(-0.94f, 2.06f); lineTo(17f, 15.5f); lineToRelative(2.06f, 0.94f)
                lineTo(20f, 18.5f); lineToRelative(0.94f, -2.06f); lineTo(23f, 15.5f); lineToRelative(-2.06f, -0.94f); close()
                moveTo(17.71f, 9.12f); lineToRelative(-2.83f, -2.83f)
                curveToRelative(-0.39f, -0.39f, -1.02f, -0.39f, -1.41f, 0f)
                lineTo(2.29f, 17.46f); curveToRelative(-0.39f, 0.39f, -0.39f, 1.02f, 0f, 1.41f)
                lineToRelative(2.83f, 2.83f); curveToRelative(0.39f, 0.39f, 1.02f, 0.39f, 1.41f, 0f)
                lineTo(17.71f, 10.53f); curveToRelative(0.39f, -0.39f, 0.39f, -1.02f, 0f, -1.41f); close()
                moveTo(14.17f, 11.24f); lineToRelative(-1.41f, -1.41f); lineToRelative(1.41f, -1.41f)
                lineToRelative(1.41f, 1.41f); lineToRelative(-1.41f, 1.41f); close()
            }
        }
    }

    val Router: ImageVector by lazy {
        vec("Router") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(19f, 13f); horizontalLineToRelative(-2f); verticalLineToRelative(-3f)
                curveToRelative(0f, -0.55f, -0.45f, -1f, -1f, -1f); reflectiveCurveToRelative(-1f, 0.45f, -1f, 1f)
                verticalLineToRelative(3f); horizontalLineTo(5f); curveToRelative(-1.1f, 0f, -2f, 0.9f, -2f, 2f)
                verticalLineToRelative(4f); curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f)
                horizontalLineToRelative(14f); curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f)
                verticalLineToRelative(-4f); curveToRelative(0f, -1.1f, -0.9f, -2f, -2f, -2f); close()
                moveTo(8f, 18f); horizontalLineTo(6f); verticalLineToRelative(-2f); horizontalLineToRelative(2f); verticalLineToRelative(2f); close()
                moveTo(11.5f, 18f); horizontalLineToRelative(-2f); verticalLineToRelative(-2f); horizontalLineToRelative(2f); verticalLineToRelative(2f); close()
                moveTo(15f, 18f); horizontalLineToRelative(-2f); verticalLineToRelative(-2f); horizontalLineToRelative(2f); verticalLineToRelative(2f); close()
                moveTo(12.23f, 6.2f); curveToRelative(2.07f, -2.07f, 5.47f, -2.07f, 7.54f, 0f)
                curveToRelative(0.39f, 0.39f, 1.02f, 0.39f, 1.41f, 0f)
                curveToRelative(0.39f, -0.39f, 0.39f, -1.02f, 0f, -1.41f)
                curveToRelative(-2.86f, -2.86f, -7.51f, -2.86f, -10.37f, 0f)
                curveToRelative(-0.39f, 0.39f, -0.39f, 1.02f, 0f, 1.41f)
                curveToRelative(0.39f, 0.39f, 1.03f, 0.39f, 1.42f, 0f); close()
            }
        }
    }

    val Search: ImageVector by lazy {
        vec("Search") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(15.5f, 14f); horizontalLineToRelative(-0.79f); lineToRelative(-0.28f, -0.27f)
                curveToRelative(1.2f, -1.4f, 1.82f, -3.31f, 1.48f, -5.34f)
                curveToRelative(-0.47f, -2.78f, -2.79f, -5f, -5.59f, -5.34f)
                curveTo(6.08f, 2.53f, 2.53f, 6.08f, 3.05f, 10.32f)
                curveToRelative(0.34f, 2.8f, 2.56f, 5.12f, 5.34f, 5.59f)
                curveToRelative(2.03f, 0.34f, 3.94f, -0.28f, 5.34f, -1.48f)
                lineToRelative(0.27f, 0.28f); verticalLineToRelative(0.79f)
                lineToRelative(4.25f, 4.25f); curveToRelative(0.41f, 0.41f, 1.08f, 0.41f, 1.49f, 0f)
                curveToRelative(0.41f, -0.41f, 0.41f, -1.08f, 0f, -1.49f); lineTo(15.5f, 14f); close()
                moveTo(9.5f, 14f); curveTo(7.01f, 14f, 5f, 11.99f, 5f, 9.5f)
                reflectiveCurveTo(7.01f, 5f, 9.5f, 5f); reflectiveCurveTo(14f, 7.01f, 14f, 9.5f)
                reflectiveCurveTo(11.99f, 14f, 9.5f, 14f); close()
            }
        }
    }

    val History: ImageVector by lazy {
        vec("History") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(13f, 3f); curveToRelative(-4.97f, 0f, -9f, 4.03f, -9f, 9f); horizontalLineTo(1f)
                lineToRelative(3.89f, 3.89f); lineToRelative(0.07f, 0.14f); lineTo(9f, 12f); horizontalLineTo(6f)
                curveToRelative(0f, -3.87f, 3.13f, -7f, 7f, -7f); reflectiveCurveToRelative(7f, 3.13f, 7f, 7f)
                reflectiveCurveToRelative(-3.13f, 7f, -7f, 7f); curveToRelative(-1.93f, 0f, -3.68f, -0.79f, -4.94f, -2.06f)
                lineToRelative(-1.42f, 1.42f); curveTo(8.27f, 19.99f, 10.51f, 21f, 13f, 21f)
                curveToRelative(4.97f, 0f, 9f, -4.03f, 9f, -9f); reflectiveCurveToRelative(-4.03f, -9f, -9f, -9f); close()
                moveTo(12f, 8f); verticalLineToRelative(5f); lineToRelative(4.28f, 2.54f)
                lineToRelative(0.72f, -1.21f); lineToRelative(-3.5f, -2.08f); verticalLineTo(8f); horizontalLineTo(12f); close()
            }
        }
    }

    val ChevronRight: ImageVector by lazy {
        vec("ChevronRight", autoMirror = true) {
            path(fill = SolidColor(Color.Black)) {
                moveTo(9.29f, 6.71f); curveToRelative(-0.39f, 0.39f, -0.39f, 1.02f, 0f, 1.41f)
                lineTo(13.17f, 12f); lineToRelative(-3.88f, 3.88f)
                curveToRelative(-0.39f, 0.39f, -0.39f, 1.02f, 0f, 1.41f)
                curveToRelative(0.39f, 0.39f, 1.02f, 0.39f, 1.41f, 0f)
                lineToRelative(4.59f, -4.59f); curveToRelative(0.39f, -0.39f, 0.39f, -1.02f, 0f, -1.41f)
                lineTo(10.7f, 6.7f); curveToRelative(-0.38f, -0.38f, -1.02f, -0.38f, -1.41f, 0.01f); close()
            }
        }
    }

    val ChevronLeft: ImageVector by lazy {
        vec("ChevronLeft", autoMirror = true) {
            path(fill = SolidColor(Color.Black)) {
                moveTo(14.71f, 6.71f); curveToRelative(-0.39f, -0.39f, -1.02f, -0.39f, -1.41f, 0f)
                lineTo(8.71f, 11.3f); curveToRelative(-0.39f, 0.39f, -0.39f, 1.02f, 0f, 1.41f)
                lineToRelative(4.59f, 4.59f); curveToRelative(0.39f, 0.39f, 1.02f, 0.39f, 1.41f, 0f)
                curveToRelative(0.39f, -0.39f, 0.39f, -1.02f, 0f, -1.41f)
                lineTo(10.83f, 12f); lineToRelative(3.88f, -3.88f)
                curveToRelative(0.39f, -0.39f, 0.38f, -1.03f, 0f, -1.41f); close()
            }
        }
    }

    val ArrowUp: ImageVector by lazy {
        vec("ArrowUp") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(8.12f, 14.71f); lineTo(12f, 10.83f); lineToRelative(3.88f, 3.88f)
                curveToRelative(0.39f, 0.39f, 1.02f, 0.39f, 1.41f, 0f)
                curveToRelative(0.39f, -0.39f, 0.39f, -1.02f, 0f, -1.41f)
                lineTo(12.7f, 8.71f); curveToRelative(-0.39f, -0.39f, -1.02f, -0.39f, -1.41f, 0f)
                lineTo(6.7f, 13.3f); curveToRelative(-0.39f, 0.39f, -0.39f, 1.02f, 0f, 1.41f)
                curveToRelative(0.39f, 0.38f, 1.03f, 0.39f, 1.42f, 0f); close()
            }
        }
    }

    val ArrowDown: ImageVector by lazy {
        vec("ArrowDown") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(8.12f, 9.29f); lineTo(12f, 13.17f); lineToRelative(3.88f, -3.88f)
                curveToRelative(0.39f, -0.39f, 1.02f, -0.39f, 1.41f, 0f)
                curveToRelative(0.39f, 0.39f, 0.39f, 1.02f, 0f, 1.41f)
                lineToRelative(-4.59f, 4.59f); curveToRelative(-0.39f, 0.39f, -1.02f, 0.39f, -1.41f, 0f)
                lineTo(6.7f, 10.7f); curveToRelative(-0.39f, -0.39f, -0.39f, -1.02f, 0f, -1.41f)
                curveToRelative(0.39f, -0.38f, 1.03f, -0.39f, 1.42f, 0f); close()
            }
        }
    }

    val CheckCircle: ImageVector by lazy {
        vec("CheckCircle") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 2f); curveTo(6.48f, 2f, 2f, 6.48f, 2f, 12f)
                reflectiveCurveToRelative(4.48f, 10f, 10f, 10f); reflectiveCurveToRelative(10f, -4.48f, 10f, -10f)
                reflectiveCurveTo(17.52f, 2f, 12f, 2f); close()
                moveTo(9.29f, 16.29f); lineTo(5.7f, 12.7f)
                curveToRelative(-0.39f, -0.39f, -0.39f, -1.02f, 0f, -1.41f)
                curveToRelative(0.39f, -0.39f, 1.02f, -0.39f, 1.41f, 0f)
                lineTo(10f, 14.17f); lineToRelative(6.88f, -6.88f)
                curveToRelative(0.39f, -0.39f, 1.02f, -0.39f, 1.41f, 0f)
                curveToRelative(0.39f, 0.39f, 0.39f, 1.02f, 0f, 1.41f)
                lineToRelative(-7.59f, 7.59f); curveToRelative(-0.38f, 0.39f, -1.02f, 0.39f, -1.41f, 0f); close()
            }
        }
    }

    val ErrorOutline: ImageVector by lazy {
        vec("ErrorOutline") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(11f, 15f); horizontalLineToRelative(2f); verticalLineToRelative(2f); horizontalLineToRelative(-2f); close()
                moveTo(11f, 7f); horizontalLineToRelative(2f); verticalLineToRelative(6f); horizontalLineToRelative(-2f); close()
                moveTo(11.99f, 2f); curveTo(6.47f, 2f, 2f, 6.48f, 2f, 12f)
                reflectiveCurveToRelative(4.47f, 10f, 9.99f, 10f)
                curveTo(17.52f, 22f, 22f, 17.52f, 22f, 12f); reflectiveCurveTo(17.52f, 2f, 11.99f, 2f); close()
                moveTo(12f, 20f); curveToRelative(-4.42f, 0f, -8f, -3.58f, -8f, -8f)
                reflectiveCurveToRelative(3.58f, -8f, 8f, -8f); reflectiveCurveToRelative(8f, 3.58f, 8f, 8f)
                reflectiveCurveToRelative(-3.58f, 8f, -8f, 8f); close()
            }
        }
    }

    val Info: ImageVector by lazy {
        vec("Info") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 2f); curveTo(6.48f, 2f, 2f, 6.48f, 2f, 12f)
                reflectiveCurveToRelative(4.48f, 10f, 10f, 10f); reflectiveCurveToRelative(10f, -4.48f, 10f, -10f)
                reflectiveCurveTo(17.52f, 2f, 12f, 2f); close()
                moveTo(12f, 17f); curveToRelative(-0.55f, 0f, -1f, -0.45f, -1f, -1f)
                verticalLineToRelative(-4f); curveToRelative(0f, -0.55f, 0.45f, -1f, 1f, -1f)
                reflectiveCurveToRelative(1f, 0.45f, 1f, 1f); verticalLineToRelative(4f)
                curveToRelative(0f, 0.55f, -0.45f, 1f, -1f, 1f); close()
                moveTo(13f, 9f); horizontalLineToRelative(-2f); verticalLineTo(7f); horizontalLineToRelative(2f); verticalLineToRelative(2f); close()
            }
        }
    }

    val DeleteOutline: ImageVector by lazy {
        vec("DeleteOutline") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(6f, 19f); curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f); horizontalLineToRelative(8f)
                curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f); verticalLineTo(7f); horizontalLineTo(6f); verticalLineToRelative(12f); close()
                moveTo(8f, 9f); horizontalLineToRelative(8f); verticalLineToRelative(10f); horizontalLineTo(8f); verticalLineTo(9f); close()
                moveTo(15.5f, 4f); lineToRelative(-1f, -1f); horizontalLineToRelative(-5f); lineToRelative(-1f, 1f)
                horizontalLineTo(5f); verticalLineToRelative(2f); horizontalLineToRelative(14f); verticalLineTo(4f); close()
            }
        }
    }

    val DeleteSweep: ImageVector by lazy {
        vec("DeleteSweep") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(15f, 16f); horizontalLineToRelative(4f); verticalLineToRelative(2f); horizontalLineToRelative(-4f); close()
                moveTo(15f, 8f); horizontalLineToRelative(7f); verticalLineToRelative(2f); horizontalLineToRelative(-7f); close()
                moveTo(15f, 12f); horizontalLineToRelative(6f); verticalLineToRelative(2f); horizontalLineToRelative(-6f); close()
                moveTo(3f, 18f); curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f); horizontalLineToRelative(6f)
                curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f); verticalLineTo(8f); horizontalLineTo(3f); verticalLineToRelative(10f); close()
                moveTo(14f, 5f); horizontalLineToRelative(-3f); lineToRelative(-1f, -1f); horizontalLineTo(6f)
                lineTo(5f, 5f); horizontalLineTo(2f); verticalLineToRelative(2f); horizontalLineToRelative(12f); close()
            }
        }
    }

    val Description: ImageVector by lazy {
        vec("Description") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(14f, 2f); horizontalLineTo(6f); curveToRelative(-1.1f, 0f, -2f, 0.9f, -2f, 2f)
                verticalLineToRelative(16f); curveToRelative(0f, 1.1f, 0.89f, 2f, 2f, 2f)
                horizontalLineToRelative(12f); curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f)
                verticalLineTo(8f); lineToRelative(-6f, -6f); close()
                moveTo(16f, 18f); horizontalLineTo(8f); verticalLineToRelative(-2f); horizontalLineToRelative(8f); verticalLineToRelative(2f); close()
                moveTo(16f, 14f); horizontalLineTo(8f); verticalLineToRelative(-2f); horizontalLineToRelative(8f); verticalLineToRelative(2f); close()
                moveTo(13f, 9f); verticalLineTo(3.5f); lineTo(18.5f, 9f); horizontalLineTo(13f); close()
            }
        }
    }

    val FolderOpen: ImageVector by lazy {
        vec("FolderOpen") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(20f, 6f); horizontalLineToRelative(-8f); lineToRelative(-2f, -2f); horizontalLineTo(4f)
                curveToRelative(-1.1f, 0f, -2f, 0.9f, -2f, 2f); verticalLineToRelative(12f)
                curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f); horizontalLineToRelative(16f)
                curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f); verticalLineTo(8f)
                curveToRelative(0f, -1.1f, -0.9f, -2f, -2f, -2f); close()
                moveTo(20f, 18f); horizontalLineTo(4f); verticalLineTo(8f); horizontalLineToRelative(16f); verticalLineToRelative(10f); close()
            }
        }
    }

    val PhotoCamera: ImageVector by lazy {
        vec("PhotoCamera") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(12f, 15.2f); curveToRelative(1.77f, 0f, 3.2f, -1.43f, 3.2f, -3.2f)
                reflectiveCurveTo(13.77f, 8.8f, 12f, 8.8f); reflectiveCurveTo(8.8f, 10.23f, 8.8f, 12f)
                reflectiveCurveToRelative(1.43f, 3.2f, 3.2f, 3.2f); close()
                moveTo(9f, 2f); lineTo(7.17f, 4f); horizontalLineTo(4f)
                curveToRelative(-1.1f, 0f, -2f, 0.9f, -2f, 2f); verticalLineToRelative(12f)
                curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f); horizontalLineToRelative(16f)
                curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f); verticalLineTo(6f)
                curveToRelative(0f, -1.1f, -0.9f, -2f, -2f, -2f); horizontalLineToRelative(-3.17f)
                lineTo(15f, 2f); horizontalLineTo(9f); close()
                moveTo(12f, 17f); curveToRelative(-2.76f, 0f, -5f, -2.24f, -5f, -5f)
                reflectiveCurveToRelative(2.24f, -5f, 5f, -5f); reflectiveCurveToRelative(5f, 2.24f, 5f, 5f)
                reflectiveCurveToRelative(-2.24f, 5f, -5f, 5f); close()
            }
        }
    }

    val Tune: ImageVector by lazy {
        vec("Tune") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(3f, 17f); verticalLineToRelative(2f); horizontalLineToRelative(6f); verticalLineToRelative(-2f); horizontalLineTo(3f); close()
                moveTo(3f, 5f); verticalLineToRelative(2f); horizontalLineToRelative(10f); verticalLineTo(5f); horizontalLineTo(3f); close()
                moveTo(13f, 21f); verticalLineToRelative(-2f); horizontalLineToRelative(8f); verticalLineToRelative(-2f); horizontalLineToRelative(-8f)
                verticalLineToRelative(-2f); horizontalLineToRelative(-2f); verticalLineToRelative(6f); horizontalLineToRelative(2f); close()
                moveTo(7f, 9f); verticalLineToRelative(2f); horizontalLineTo(3f); verticalLineToRelative(2f); horizontalLineToRelative(4f)
                verticalLineToRelative(2f); horizontalLineToRelative(2f); verticalLineTo(9f); horizontalLineTo(7f); close()
                moveTo(21f, 13f); verticalLineToRelative(-2f); horizontalLineTo(11f); verticalLineToRelative(2f); horizontalLineToRelative(10f); close()
                moveTo(15f, 9f); horizontalLineToRelative(2f); verticalLineTo(7f); horizontalLineToRelative(4f); verticalLineTo(5f)
                horizontalLineToRelative(-4f); verticalLineTo(3f); horizontalLineToRelative(-2f); verticalLineToRelative(6f); close()
            }
        }
    }

    val RotateRight: ImageVector by lazy {
        vec("RotateRight") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(15.55f, 5.55f); lineTo(11f, 1f); verticalLineToRelative(3.07f)
                curveTo(7.06f, 4.56f, 4f, 7.92f, 4f, 12f); reflectiveCurveToRelative(3.05f, 7.44f, 7f, 7.93f)
                verticalLineToRelative(-2.02f); curveToRelative(-2.84f, -0.48f, -5f, -2.94f, -5f, -5.91f)
                reflectiveCurveToRelative(2.16f, -5.43f, 5f, -5.91f); verticalLineTo(10f); lineToRelative(4.55f, -4.45f); close()
                moveTo(19.93f, 11f); curveToRelative(-0.17f, -1.39f, -0.72f, -2.73f, -1.62f, -3.89f)
                lineToRelative(-1.42f, 1.42f); curveToRelative(0.54f, 0.75f, 0.88f, 1.6f, 1.02f, 2.47f)
                horizontalLineToRelative(2.02f); close()
                moveTo(13f, 17.9f); verticalLineToRelative(2.02f)
                curveToRelative(1.39f, -0.17f, 2.74f, -0.71f, 3.9f, -1.61f)
                lineToRelative(-1.44f, -1.44f); curveToRelative(-0.75f, 0.54f, -1.59f, 0.89f, -2.46f, 1.03f); close()
                moveTo(16.89f, 15.48f); lineToRelative(1.42f, 1.41f)
                curveToRelative(0.9f, -1.16f, 1.45f, -2.5f, 1.62f, -3.89f); horizontalLineToRelative(-2.02f)
                curveToRelative(-0.14f, 0.87f, -0.48f, 1.72f, -1.02f, 2.48f); close()
            }
        }
    }

    val CropSquare: ImageVector by lazy {
        vec("CropSquare") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(18f, 4f); horizontalLineTo(6f); curveToRelative(-1.1f, 0f, -2f, 0.9f, -2f, 2f)
                verticalLineToRelative(12f); curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f)
                horizontalLineToRelative(12f); curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f)
                verticalLineTo(6f); curveToRelative(0f, -1.1f, -0.9f, -2f, -2f, -2f); close()
                moveTo(18f, 18f); horizontalLineTo(6f); verticalLineTo(6f); horizontalLineToRelative(12f); verticalLineToRelative(12f); close()
            }
        }
    }

    val Layers: ImageVector by lazy {
        vec("Layers") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(11.99f, 18.54f); lineToRelative(-7.37f, -5.73f); lineTo(3f, 14.07f)
                lineToRelative(9f, 7f); lineToRelative(9f, -7f); lineToRelative(-1.63f, -1.27f)
                lineToRelative(-7.38f, 5.74f); close()
                moveTo(12f, 16f); lineToRelative(7.36f, -5.73f); lineTo(21f, 9f)
                lineToRelative(-9f, -7f); lineToRelative(-9f, 7f); lineToRelative(1.63f, 1.27f)
                lineTo(12f, 16f); close()
            }
        }
    }

    val PictureAsPdf: ImageVector by lazy {
        vec("PictureAsPdf") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(20f, 2f); horizontalLineTo(8f); curveToRelative(-1.1f, 0f, -2f, 0.9f, -2f, 2f)
                verticalLineToRelative(12f); curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f)
                horizontalLineToRelative(12f); curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f)
                verticalLineTo(4f); curveToRelative(0f, -1.1f, -0.9f, -2f, -2f, -2f); close()
                moveTo(11.5f, 9.5f); curveToRelative(0f, 0.83f, -0.67f, 1.5f, -1.5f, 1.5f)
                horizontalLineTo(9f); verticalLineToRelative(2f); horizontalLineTo(7.5f); verticalLineTo(7f)
                horizontalLineTo(10f); curveToRelative(0.83f, 0f, 1.5f, 0.67f, 1.5f, 1.5f); verticalLineToRelative(1f); close()
                moveTo(16.5f, 11.5f); curveToRelative(0f, 0.83f, -0.67f, 1.5f, -1.5f, 1.5f)
                horizontalLineToRelative(-2.5f); verticalLineTo(7f); horizontalLineTo(15f)
                curveToRelative(0.83f, 0f, 1.5f, 0.67f, 1.5f, 1.5f); verticalLineToRelative(3f); close()
                moveTo(20.5f, 8.5f); horizontalLineTo(19f); verticalLineToRelative(1f); horizontalLineToRelative(1.5f)
                verticalLineTo(11f); horizontalLineTo(19f); verticalLineToRelative(2f); horizontalLineToRelative(-1.5f)
                verticalLineTo(7f); horizontalLineToRelative(3f); verticalLineToRelative(1.5f); close()
                moveTo(4f, 6f); horizontalLineTo(2f); verticalLineToRelative(14f)
                curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f); horizontalLineToRelative(14f); verticalLineToRelative(-2f)
                horizontalLineTo(4f); verticalLineTo(6f); close()
            }
        }
    }

    val Image: ImageVector by lazy {
        vec("Image") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(21f, 19f); verticalLineTo(5f); curveToRelative(0f, -1.1f, -0.9f, -2f, -2f, -2f)
                horizontalLineTo(5f); curveToRelative(-1.1f, 0f, -2f, 0.9f, -2f, 2f)
                verticalLineToRelative(14f); curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f)
                horizontalLineToRelative(14f); curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f); close()
                moveTo(8.5f, 13.5f); lineToRelative(2.5f, 3.01f); lineTo(14.5f, 12f)
                lineToRelative(4.5f, 6f); horizontalLineTo(5f); lineToRelative(3.5f, -4.5f); close()
            }
        }
    }

    val Share: ImageVector by lazy {
        vec("Share") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(18f, 16.08f); curveToRelative(-0.76f, 0f, -1.44f, 0.3f, -1.96f, 0.77f)
                lineTo(8.91f, 12.7f); curveToRelative(0.05f, -0.23f, 0.09f, -0.46f, 0.09f, -0.7f)
                reflectiveCurveToRelative(-0.04f, -0.47f, -0.09f, -0.7f); lineToRelative(7.05f, -4.11f)
                curveToRelative(0.54f, 0.5f, 1.25f, 0.81f, 2.04f, 0.81f)
                curveToRelative(1.66f, 0f, 3f, -1.34f, 3f, -3f); reflectiveCurveToRelative(-1.34f, -3f, -3f, -3f)
                reflectiveCurveToRelative(-3f, 1.34f, -3f, 3f); curveToRelative(0f, 0.24f, 0.04f, 0.47f, 0.09f, 0.7f)
                lineTo(8.04f, 9.81f); curveTo(7.5f, 9.31f, 6.79f, 9f, 6f, 9f)
                curveToRelative(-1.66f, 0f, -3f, 1.34f, -3f, 3f); reflectiveCurveToRelative(1.34f, 3f, 3f, 3f)
                curveToRelative(0.79f, 0f, 1.5f, -0.31f, 2.04f, -0.81f); lineToRelative(7.12f, 4.16f)
                curveToRelative(-0.05f, 0.21f, -0.08f, 0.43f, -0.08f, 0.65f)
                curveToRelative(0f, 1.61f, 1.31f, 2.92f, 2.92f, 2.92f)
                reflectiveCurveToRelative(2.92f, -1.31f, 2.92f, -2.92f)
                curveToRelative(0f, -1.61f, -1.31f, -2.92f, -2.92f, -2.92f); close()
            }
        }
    }

    val Download: ImageVector by lazy {
        vec("Download") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(16.59f, 9f); horizontalLineTo(15f); verticalLineTo(4f)
                curveToRelative(0f, -0.55f, -0.45f, -1f, -1f, -1f); horizontalLineToRelative(-4f)
                curveToRelative(-0.55f, 0f, -1f, 0.45f, -1f, 1f); verticalLineToRelative(5f)
                horizontalLineTo(7.41f); curveToRelative(-0.89f, 0f, -1.34f, 1.08f, -0.71f, 1.71f)
                lineToRelative(4.59f, 4.59f); curveToRelative(0.39f, 0.39f, 1.02f, 0.39f, 1.41f, 0f)
                lineToRelative(4.59f, -4.59f); curveToRelative(0.63f, -0.63f, 0.19f, -1.71f, -0.7f, -1.71f); close()
                moveTo(5f, 19f); curveToRelative(0f, 0.55f, 0.45f, 1f, 1f, 1f); horizontalLineToRelative(12f)
                curveToRelative(0.55f, 0f, 1f, -0.45f, 1f, -1f); reflectiveCurveToRelative(-0.45f, -1f, -1f, -1f)
                horizontalLineTo(6f); curveToRelative(-0.55f, 0f, -1f, 0.45f, -1f, 1f); close()
            }
        }
    }

    val GridView: ImageVector by lazy {
        vec("GridView") {
            path(fill = SolidColor(Color.Black), pathFillType = PathFillType.EvenOdd) {
                moveTo(3f, 3f); verticalLineToRelative(8f); horizontalLineToRelative(8f); verticalLineTo(3f); horizontalLineTo(3f); close()
                moveTo(9f, 9f); horizontalLineTo(5f); verticalLineTo(5f); horizontalLineToRelative(4f); verticalLineToRelative(4f); close()
                moveTo(3f, 13f); verticalLineToRelative(8f); horizontalLineToRelative(8f); verticalLineToRelative(-8f); horizontalLineTo(3f); close()
                moveTo(9f, 19f); horizontalLineTo(5f); verticalLineToRelative(-4f); horizontalLineToRelative(4f); verticalLineToRelative(4f); close()
                moveTo(13f, 3f); verticalLineToRelative(8f); horizontalLineToRelative(8f); verticalLineTo(3f); horizontalLineToRelative(-8f); close()
                moveTo(19f, 9f); horizontalLineToRelative(-4f); verticalLineTo(5f); horizontalLineToRelative(4f); verticalLineToRelative(4f); close()
                moveTo(13f, 13f); verticalLineToRelative(8f); horizontalLineToRelative(8f); verticalLineToRelative(-8f); horizontalLineToRelative(-8f); close()
                moveTo(19f, 19f); horizontalLineToRelative(-4f); verticalLineToRelative(-4f); horizontalLineToRelative(4f); verticalLineToRelative(4f); close()
            }
        }
    }

    val Edit: ImageVector by lazy {
        vec("Edit") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(3f, 17.25f); verticalLineTo(21f); horizontalLineToRelative(3.75f)
                lineTo(17.81f, 9.94f); lineToRelative(-3.75f, -3.75f); lineTo(3f, 17.25f); close()
                moveTo(20.71f, 7.04f); curveToRelative(0.39f, -0.39f, 0.39f, -1.02f, 0f, -1.41f)
                lineToRelative(-2.34f, -2.34f); curveToRelative(-0.39f, -0.39f, -1.02f, -0.39f, -1.41f, 0f)
                lineToRelative(-1.83f, 1.83f); lineToRelative(3.75f, 3.75f); lineToRelative(1.83f, -1.83f); close()
            }
        }
    }

    val Crop: ImageVector by lazy {
        vec("Crop") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(17f, 15f); horizontalLineToRelative(2f); verticalLineTo(7f)
                curveToRelative(0f, -1.1f, -0.9f, -2f, -2f, -2f); horizontalLineTo(9f)
                verticalLineToRelative(2f); horizontalLineToRelative(8f); verticalLineToRelative(8f); close()
                moveTo(7f, 17f); verticalLineTo(1f); horizontalLineTo(5f); verticalLineToRelative(4f)
                horizontalLineTo(1f); verticalLineToRelative(2f); horizontalLineToRelative(4f); verticalLineToRelative(10f)
                curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f); horizontalLineToRelative(10f); verticalLineToRelative(4f)
                horizontalLineToRelative(2f); verticalLineToRelative(-4f); horizontalLineToRelative(4f); verticalLineToRelative(-2f); horizontalLineTo(7f); close()
            }
        }
    }

    val ContentCopy: ImageVector by lazy {
        vec("ContentCopy") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(16f, 1f); horizontalLineTo(4f); curveToRelative(-1.1f, 0f, -2f, 0.9f, -2f, 2f)
                verticalLineToRelative(14f); horizontalLineToRelative(2f); verticalLineTo(3f); horizontalLineToRelative(12f); verticalLineTo(1f); close()
                moveTo(19f, 5f); horizontalLineTo(8f); curveToRelative(-1.1f, 0f, -2f, 0.9f, -2f, 2f)
                verticalLineToRelative(14f); curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f)
                horizontalLineToRelative(11f); curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f)
                verticalLineTo(7f); curveToRelative(0f, -1.1f, -0.9f, -2f, -2f, -2f); close()
                moveTo(19f, 21f); horizontalLineTo(8f); verticalLineTo(7f); horizontalLineToRelative(11f); verticalLineToRelative(14f); close()
            }
        }
    }

    val AddPhotoAlternate: ImageVector by lazy {
        vec("AddPhotoAlternate") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(19f, 7f); verticalLineToRelative(2.99f); horizontalLineToRelative(-2f); verticalLineTo(7f)
                horizontalLineToRelative(-3f); verticalLineTo(5f); horizontalLineToRelative(3f); verticalLineTo(2f)
                horizontalLineToRelative(2f); verticalLineToRelative(3f); horizontalLineToRelative(3f); verticalLineToRelative(2f); horizontalLineToRelative(-3f); close()
                moveTo(16f, 11f); verticalLineTo(8f); horizontalLineToRelative(-3f); verticalLineTo(5f)
                horizontalLineTo(5f); curveToRelative(-1.1f, 0f, -2f, 0.9f, -2f, 2f); verticalLineToRelative(12f)
                curveToRelative(0f, 1.1f, 0.9f, 2f, 2f, 2f); horizontalLineToRelative(12f)
                curveToRelative(1.1f, 0f, 2f, -0.9f, 2f, -2f); verticalLineToRelative(-8f); horizontalLineToRelative(-3f); close()
                moveTo(5f, 19f); lineToRelative(3f, -4f); lineToRelative(2f, 3f); lineToRelative(3f, -4f)
                lineToRelative(4f, 5f); horizontalLineTo(5f); close()
            }
        }
    }

    val Draw: ImageVector by lazy {
        vec("Draw") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(18.85f, 10.39f); lineToRelative(1.06f, -1.06f); curveToRelative(0.78f, -0.78f, 0.78f, -2.05f, 0f, -2.83f)
                lineTo(18.5f, 5.09f); curveToRelative(-0.78f, -0.78f, -2.05f, -0.78f, -2.83f, 0f)
                lineToRelative(-1.06f, 1.06f); lineToRelative(4.24f, 4.24f); close()
                moveTo(17.44f, 11.8f); lineTo(13.2f, 7.56f); lineTo(4f, 16.76f); verticalLineTo(21f); horizontalLineToRelative(4.24f)
                lineToRelative(9.2f, -9.2f); close()
                moveTo(3f, 9f); curveToRelative(0f, -2.21f, 1.79f, -4f, 4f, -4f); curveToRelative(1.1f, 0f, 2f, 0.9f, 2f, 2f)
                curveToRelative(0f, 1.1f, -0.9f, 2f, -2f, 2f); curveTo(6.45f, 9f, 6f, 9.45f, 6f, 10f)
                curveToRelative(0f, 0.55f, 0.45f, 1f, 1f, 1f); horizontalLineToRelative(1.5f); verticalLineToRelative(2f); horizontalLineTo(7f)
                curveToRelative(-1.66f, 0f, -3f, -1.34f, -3f, -3f); close()
            }
        }
    }

    val TextFields: ImageVector by lazy {
        vec("TextFields") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(2.5f, 4f); verticalLineToRelative(3f); horizontalLineToRelative(5f); verticalLineToRelative(12f)
                horizontalLineToRelative(3f); verticalLineTo(7f); horizontalLineToRelative(5f); verticalLineTo(4f)
                horizontalLineTo(2.5f); close()
                moveTo(21.5f, 9f); horizontalLineToRelative(-9f); verticalLineToRelative(3f); horizontalLineToRelative(3f)
                verticalLineToRelative(7f); horizontalLineToRelative(3f); verticalLineToRelative(-7f); horizontalLineToRelative(3f)
                verticalLineTo(9f); close()
            }
        }
    }

    val Rectangle: ImageVector by lazy {
        vec("Rectangle") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(4f, 6f); horizontalLineToRelative(16f); curveToRelative(1.1f, 0f, 2f, 0.9f, 2f, 2f)
                verticalLineToRelative(8f); curveToRelative(0f, 1.1f, -0.9f, 2f, -2f, 2f)
                horizontalLineTo(4f); curveToRelative(-1.1f, 0f, -2f, -0.9f, -2f, -2f)
                verticalLineTo(8f); curveToRelative(0f, -1.1f, 0.9f, -2f, 2f, -2f); close()
            }
        }
    }

    val BrokenImage: ImageVector by lazy {
        vec("BrokenImage") {
            path(fill = SolidColor(Color.Black)) {
                moveTo(21f, 5f); verticalLineToRelative(6.59f); lineToRelative(-3f, -3.01f); lineToRelative(-4f, 4.01f)
                lineToRelative(-4f, -4f); lineToRelative(-4f, 4f); lineToRelative(-3f, -3.01f); verticalLineTo(5f)
                curveToRelative(0f, -1.1f, 0.9f, -2f, 2f, -2f); horizontalLineToRelative(14f)
                curveToRelative(1.1f, 0f, 2f, 0.9f, 2f, 2f); close()
                moveTo(18f, 11.42f); lineToRelative(3f, 3.01f); verticalLineTo(19f)
                curveToRelative(0f, 1.1f, -0.9f, 2f, -2f, 2f); horizontalLineTo(5f)
                curveToRelative(-1.1f, 0f, -2f, -0.9f, -2f, -2f); verticalLineToRelative(-6.58f)
                lineToRelative(3f, 2.99f); lineToRelative(4f, -4f); lineToRelative(4f, 4f); lineToRelative(4f, -3.99f); close()
            }
        }
    }

    private inline fun vec(
        name: String,
        autoMirror: Boolean = false,
        block: ImageVector.Builder.() -> Unit
    ): ImageVector = ImageVector.Builder(
        name = name,
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = 24f,
        viewportHeight = 24f,
        autoMirror = autoMirror
    ).apply(block).build()
}
