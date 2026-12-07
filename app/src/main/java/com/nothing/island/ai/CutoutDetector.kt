package com.nothing.island.ai

import android.content.Context
import android.graphics.Rect
import android.graphics.RectF
import android.os.Build
import android.view.DisplayCutout
import android.view.View
import android.view.WindowManager
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.unit.dp
import kotlin.math.abs

/**
 * Physical camera cutout form factor supported by Dot Island.
 * [PUNCH_HOLE] stays default for zero regression on punch-hole displays.
 */
enum class CutoutType(val displayLabel: String) {
    PUNCH_HOLE("Punch-Hole"),
    WATERDROP("Waterdrop"),
}

/** Canonical calibration preset values for a [CutoutType]. */
data class CutoutPreset(
    val cutoutType: CutoutType,
    val compactWidthDp: Float,
    val compactHeightDp: Float,
    val cornerRadiusDp: Float,
    val topMarginDp: Float,
    val compactTopCornerRadiusDp: Float,
    val expandedTopCornerRadiusDp: Float,
    val expandedBottomCornerRadiusDp: Float,
)

/** Framework-free representation of a [DisplayCutout] bounding rect for deterministic unit testing. */
data class CutoutRectBounds(
    val left: Int,
    val top: Int,
    val right: Int,
    val bottom: Int,
) {
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)
    val exactCenterX: Float get() = left + width / 2f
}

/**
 * Geometric description of the display cutout and camera punch-hole or waterdrop notch.
 */
data class CutoutGeometry(
    val hasCutout: Boolean,
    val boundingRect: Rect,
    val safeInsetTopPx: Int,
    val centerXpx: Float,
    val centerYpx: Float,
    val widthPx: Float,
    val heightPx: Float,
    val density: Float,
    val source: String,
    val detectedCutoutType: CutoutType = CutoutType.PUNCH_HOLE,
) {
    val safeInsetTopDp: Float get() = safeInsetTopPx / density
    val centerXDp: Float get() = centerXpx / density
    val centerYDp: Float get() = centerYpx / density
    val widthDp: Float get() = widthPx / density
    val heightDp: Float get() = heightPx / density
}

/**
 * CutoutDetector
 *
 * Uses WindowInsets and DisplayCutout APIs when available, and provides hardware-verified
 * calibration geometry for the Nothing Phone (4a) (model A069 / FroggerIND).
 */
object CutoutDetector {

    // Verified hardware measurements for Nothing Phone (4a) A069 (1224 x 2720 @ 480dpi, density=3.0)
    const val A069_DISPLAY_WIDTH_PX = 1224
    const val A069_DISPLAY_HEIGHT_PX = 2720
    const val A069_CUTOUT_LEFT_PX = 559
    const val A069_CUTOUT_RIGHT_PX = 665
    const val A069_CUTOUT_SAFE_INSET_TOP_PX = 162 // 54 dp
    const val A069_CAMERA_CENTER_X_PX = 612.0f   // 204 dp
    const val A069_CAMERA_CENTER_Y_PX = 81.6f    // 27.2 dp
    const val A069_CUTOUT_WIDTH_PX = 106.0f      // 35.33 dp

    // Configurable calibration defaults in DP
    const val DEFAULT_TOP_MARGIN_DP = 9.0f              // Vertical offset for compact capsule (27px on 3.0 density)
    const val DEFAULT_EXPANDED_TOP_MARGIN_DP = 18.0f    // Vertical offset for expanded card (trimmed to top of camera cutout)
    const val DEFAULT_COMPACT_WIDTH_DP = 124.0f         // Width of compact pill (372px)
    const val DEFAULT_COMPACT_VISIBLE_HEIGHT_DP = 36.0f // True visual height of capsule (108px)
    const val DEFAULT_COMPACT_CORNER_RADIUS_DP = 18.0f  // Half of height = perfect capsule silhouette (54px)
    const val DEFAULT_COMPACT_TOUCH_HEIGHT_DP = 58.0f   // WindowManager touch bridge height (174px, crosses 162px status bar)
    const val DEFAULT_COMPACT_HEIGHT_DP = 58.0f         // Backward-compatible touch window height
    const val DEFAULT_EXPANDED_WIDTH_DP = 390.0f
    const val DEFAULT_EXPANDED_HEIGHT_DP = 192.0f       // Trimmed expanded card height

    // Waterdrop / Teardrop / U-Notch calibration preset (flush top-bezel anchor)
    const val WATERDROP_COMPACT_WIDTH_DP = 156.0f
    const val WATERDROP_COMPACT_HEIGHT_DP = 40.0f
    const val WATERDROP_COMPACT_CORNER_RADIUS_DP = 20.0f
    const val WATERDROP_TOP_MARGIN_DP = 0.0f
    const val WATERDROP_COMPACT_TOP_CORNER_RADIUS_DP = 4.0f
    const val WATERDROP_EXPANDED_TOP_CORNER_RADIUS_DP = 8.0f
    const val WATERDROP_EXPANDED_BOTTOM_CORNER_RADIUS_DP = 20.0f

    const val WATERDROP_BOUNDING_WIDTH_MIN_PX = 70
    const val WATERDROP_BOUNDING_WIDTH_MAX_PX = 220

    /** Returns canonical calibration preset dimensions for [cutoutType]. */
    fun presetFor(cutoutType: CutoutType): CutoutPreset = when (cutoutType) {
        CutoutType.PUNCH_HOLE -> CutoutPreset(
            cutoutType = CutoutType.PUNCH_HOLE,
            compactWidthDp = DEFAULT_COMPACT_WIDTH_DP,
            compactHeightDp = DEFAULT_COMPACT_VISIBLE_HEIGHT_DP,
            cornerRadiusDp = DEFAULT_COMPACT_CORNER_RADIUS_DP,
            topMarginDp = DEFAULT_TOP_MARGIN_DP,
            compactTopCornerRadiusDp = DEFAULT_COMPACT_CORNER_RADIUS_DP,
            expandedTopCornerRadiusDp = 28.0f,
            expandedBottomCornerRadiusDp = 28.0f,
        )
        CutoutType.WATERDROP -> CutoutPreset(
            cutoutType = CutoutType.WATERDROP,
            compactWidthDp = WATERDROP_COMPACT_WIDTH_DP,
            compactHeightDp = WATERDROP_COMPACT_HEIGHT_DP,
            cornerRadiusDp = WATERDROP_COMPACT_CORNER_RADIUS_DP,
            topMarginDp = WATERDROP_TOP_MARGIN_DP,
            compactTopCornerRadiusDp = WATERDROP_COMPACT_TOP_CORNER_RADIUS_DP,
            expandedTopCornerRadiusDp = WATERDROP_EXPANDED_TOP_CORNER_RADIUS_DP,
            expandedBottomCornerRadiusDp = WATERDROP_EXPANDED_BOTTOM_CORNER_RADIUS_DP,
        )
    }

    /** Builds a [RoundedCornerShape] matching [cutoutType] for compact pills or expanded cards. */
    fun capsuleShape(
        cutoutType: CutoutType,
        bottomCornerRadiusDp: Float,
        isExpanded: Boolean = false,
    ): RoundedCornerShape = when (cutoutType) {
        CutoutType.PUNCH_HOLE -> RoundedCornerShape(bottomCornerRadiusDp.coerceAtLeast(0f).dp)
        CutoutType.WATERDROP -> {
            val topR = (if (isExpanded) WATERDROP_EXPANDED_TOP_CORNER_RADIUS_DP else WATERDROP_COMPACT_TOP_CORNER_RADIUS_DP).dp
            val botR = bottomCornerRadiusDp.coerceAtLeast(0f).dp
            RoundedCornerShape(
                topStart = topR,
                topEnd = topR,
                bottomStart = botR,
                bottomEnd = botR,
            )
        }
    }

    /**
     * Classifies a top display cutout as [CutoutType.WATERDROP] when a centered top-edge rect
     * (`top == 0`, width ~70px..220px) is present and (on API 31+ when `cutoutPath` is available)
     * the physical cutout path touches the top display edge (`cutoutPathTopPx <= 2dp`).
     */
    fun classifyCutoutType(
        boundingRects: List<CutoutRectBounds>,
        displayWidthPx: Int,
        cutoutPathTopPx: Float? = null,
        density: Float = 3.0f,
    ): CutoutType {
        if (boundingRects.isEmpty()) return CutoutType.PUNCH_HOLE
        val safeDisplayWidth = displayWidthPx.coerceAtLeast(0)
        val topCenterCandidate = boundingRects.firstOrNull { rect ->
            val isTopEdge = rect.top == 0
            val inWidthRange = rect.width in WATERDROP_BOUNDING_WIDTH_MIN_PX..WATERDROP_BOUNDING_WIDTH_MAX_PX
            val isCentered = if (safeDisplayWidth > 0) {
                abs(rect.exactCenterX - (safeDisplayWidth / 2f)) <= (safeDisplayWidth * 0.15f)
            } else {
                true
            }
            isTopEdge && rect.height > 0 && inWidthRange && isCentered
        } ?: return CutoutType.PUNCH_HOLE

        // Floating punch-hole cameras sit well below y=0 inside DisplayCutout.cutoutPath on API 31+.
        val maxFlushTopPx = 2.0f * density.coerceAtLeast(1.0f)
        if (cutoutPathTopPx != null && cutoutPathTopPx > maxFlushTopPx) {
            return CutoutType.PUNCH_HOLE
        }
        return if (topCenterCandidate.width in WATERDROP_BOUNDING_WIDTH_MIN_PX..WATERDROP_BOUNDING_WIDTH_MAX_PX) {
            CutoutType.WATERDROP
        } else {
            CutoutType.PUNCH_HOLE
        }
    }

    /**
     * Inspects `WindowInsets.displayCutout?.boundingRects` from an attached Activity/decor [View],
     * falling back to [detectCutout] when insets are unavailable.
     */
    fun detectCutoutFromView(view: View): CutoutGeometry {
        val context = view.context
        val density = context.resources.displayMetrics.density
        val displayWidthPx = view.width.takeIf { it > 0 } ?: context.resources.displayMetrics.widthPixels
        val cutout = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            view.rootWindowInsets?.displayCutout
        } else {
            null
        }
        if (cutout != null && cutout.boundingRects.isNotEmpty()) {
            return buildGeometryFromDisplayCutout(
                cutout = cutout,
                displayWidthPx = displayWidthPx,
                density = density,
                source = "DecorView WindowInsets",
            )
        }
        return detectCutout(context)
    }

    /**
     * Returns live physical viewport `(widthPx, heightPx)` using WindowMetrics (API 30+)
     * so AccessibilityService/Service contexts never read stale swapped DisplayMetrics after rotation.
     */
    fun currentDisplayBoundsPx(context: Context): Pair<Int, Int> {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
            val bounds = wm?.currentWindowMetrics?.bounds
            if (bounds != null && bounds.width() > 0 && bounds.height() > 0) {
                return bounds.width() to bounds.height()
            }
        }
        val dm = context.resources.displayMetrics
        return dm.widthPixels to dm.heightPixels
    }

    /**
     * Detects cutout geometry from system WindowMetrics or hardware baseline.
     */
    fun detectCutout(context: Context): CutoutGeometry {
        val density = context.resources.displayMetrics.density
        val (displayWidthPx, displayHeightPx) = currentDisplayBoundsPx(context)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val wm = context.getSystemService(Context.WINDOW_SERVICE) as? WindowManager
            val metrics = wm?.currentWindowMetrics
            val insets = metrics?.windowInsets
            val cutout: DisplayCutout? = insets?.displayCutout
            val isPortraitViewport = displayWidthPx <= displayHeightPx

            if (cutout != null && cutout.boundingRects.isNotEmpty() &&
                isPortraitViewport && cutout.safeInsetTop > 0
            ) {
                return buildGeometryFromDisplayCutout(
                    cutout = cutout,
                    displayWidthPx = displayWidthPx,
                    density = density,
                    source = "DisplayCutout API",
                )
            }
        }

        // Fallback: Hardware-calibrated profile for Nothing Phone (4a) A069 portrait top camera
        val portraitCenterX = if (displayWidthPx in 1..displayHeightPx && displayWidthPx != 1224) {
            displayWidthPx / 2.0f
        } else {
            A069_CAMERA_CENTER_X_PX
        }
        return CutoutGeometry(
            hasCutout = true,
            boundingRect = Rect(
                A069_CUTOUT_LEFT_PX,
                0,
                A069_CUTOUT_RIGHT_PX,
                A069_CUTOUT_SAFE_INSET_TOP_PX
            ),
            safeInsetTopPx = A069_CUTOUT_SAFE_INSET_TOP_PX,
            centerXpx = portraitCenterX,
            centerYpx = A069_CAMERA_CENTER_Y_PX,
            widthPx = A069_CUTOUT_WIDTH_PX,
            heightPx = A069_CUTOUT_SAFE_INSET_TOP_PX.toFloat(),
            density = if (density > 0f) density else 3.0f,
            source = "Nothing Phone (4a) Hardware Calibration",
            detectedCutoutType = CutoutType.PUNCH_HOLE,
        )
    }

    private fun buildGeometryFromDisplayCutout(
        cutout: DisplayCutout,
        displayWidthPx: Int,
        density: Float,
        source: String,
    ): CutoutGeometry {
        val rects = cutout.boundingRects
        val rect = rects.firstOrNull { it.top == 0 } ?: rects.first()
        val safeTop = cutout.safeInsetTop
        val centerX = rect.exactCenterX()
        val centerY = if (rect.height() > 0) rect.exactCenterY() else safeTop / 2.0f
        val width = rect.width().toFloat()
        val height = rect.height().toFloat()
        val cutoutPathTopPx: Float? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            cutout.cutoutPath?.let { path ->
                val bounds = RectF()
                @Suppress("DEPRECATION")
                path.computeBounds(bounds, true)
                if (bounds.isEmpty) null else bounds.top
            }
        } else {
            null
        }
        val detectedType = classifyCutoutType(
            boundingRects = rects.map { CutoutRectBounds(it.left, it.top, it.right, it.bottom) },
            displayWidthPx = displayWidthPx,
            cutoutPathTopPx = cutoutPathTopPx,
            density = density,
        )
        android.util.Log.i(
            "CutoutDetector",
            "source=$source rects=$rects safeTop=$safeTop width=${displayWidthPx} density=$density cutoutPathTopPx=$cutoutPathTopPx detected=$detectedType"
        )

        return CutoutGeometry(
            hasCutout = true,
            boundingRect = rect,
            safeInsetTopPx = safeTop,
            centerXpx = centerX,
            centerYpx = centerY,
            widthPx = width,
            heightPx = height,
            density = density,
            source = source,
            detectedCutoutType = detectedType,
        )
    }

    /**
     * Converts DP value to physical pixels using display density.
     */
    fun dpToPx(dp: Float, context: Context): Int {
        val density = context.resources.displayMetrics.density
        return (dp * density + 0.5f).toInt()
    }
}
