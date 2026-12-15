package com.youthimpacthub.lingjindu.rokid

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * 眼镜端图标走 ImageVector 自己画（单绿屏只描边/单色，Icon() 靠 tint 上色）。
 * 图标源数据与手机端 phone/.../mobile/Icons.kt 同一份（蒋老师给的 SVG，viewBox 1024）。
 */
private fun filledPaths(vararg paths: String, viewport: Float = 1024f): ImageVector {
    val b = ImageVector.Builder(
        name = "icon",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = viewport,
        viewportHeight = viewport,
    )
    paths.forEach { b.addPath(pathData = addPathNodes(it), fill = SolidColor(Color.Black)) }
    return b.build()
}

object Ic {
    /** 人脸识别（同手机端 Ic.face，viewBox 1024，实心）。 */
    val face: ImageVector by lazy {
        filledPaths(
            "M92 377c24.6 0 45-20.4 45-45V182c0-24.6 20.4-45 45-45H332c24.6 0 45-20.4 45-45S356.6 47 33" +
                "2 47H182C107.6 47 47 107.6 47 182V332c0 24.6 20.4 45 45 45zM332 887H182c-24.6 0-45-20.4-45" +
                "-45V692c0-24.6-20.4-45-45-45s-45 20.4-45 45v150c0 74.4 60.6 135 135 135H332c24.6 0 45-20.4" +
                " 45-45s-20.4-45-45-45zM932 647c-24.6 0-45 20.4-45 45v150c0 24.6-20.4 45-45 45H692c-24.6 0-" +
                "45 20.4-45 45s20.4 45 45 45h150c74.4 0 135-60.6 135-135V692c0-24.6-20.4-45-45-45zM842 47H6" +
                "92c-24.6 0-45 20.4-45 45s20.4 45 45 45h150c24.6 0 45 20.4 45 45V332c0 24.6 20.4 45 45 45s4" +
                "5-20.4 45-45V182c0-74.4-60.6-135-135-135z",
            "M701 763.4c5.4 20.4 23.4 33.6 43.8 33.6 3.6 0 7.2 0 11.4-1.2 24-6 38.4-30.6 32.4-54.6a283." +
                "98 283.98 0 0 0-201-202.8c52.8-27.6 90-82.2 90-145.8 0-91.2-73.8-165-165-165S347.6 301.4 3" +
                "47.6 392.6c0 63.6 36.6 118.8 90 145.8-96.6 26.4-175.2 102-201 202.8a45 45 0 0 0 87 22.2 19" +
                "5.24 195.24 0 0 1 378 0zM512 317a75 75 0 1 1 0 150 75 75 0 0 1 0-150z",
        )
    }
}
