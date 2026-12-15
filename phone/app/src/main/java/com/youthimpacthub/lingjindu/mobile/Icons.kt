package com.youthimpacthub.lingjindu.mobile

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/**
 * 图标全部走 ImageVector 自己画：不引 material-icons-extended（多 3MB 且形状和设计稿不一致）。
 * stroke 版的 Icon() 靠 ColorFilter.tint 上色，这里的 SolidColor(Black) 只是占位。
 */
private fun stroke(path: String, strokeWidth: Float = 2f, viewport: Float = 24f): ImageVector =
    ImageVector.Builder(
        name = "icon",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = viewport,
        viewportHeight = viewport,
    ).addPath(
        pathData = addPathNodes(path),
        fill = null,
        stroke = SolidColor(Color.Black),
        strokeLineWidth = strokeWidth,
        strokeLineCap = StrokeCap.Round,
        strokeLineJoin = StrokeJoin.Round,
    ).build()

private fun filled(path: String, viewport: Float = 1024f): ImageVector =
    ImageVector.Builder(
        name = "icon",
        defaultWidth = 24.dp,
        defaultHeight = 24.dp,
        viewportWidth = viewport,
        viewportHeight = viewport,
    ).addPath(
        pathData = addPathNodes(path),
        fill = SolidColor(Color.Black),
    ).build()

object Ic {
    val chat: ImageVector by lazy {
        // 宽气泡 + 左下尾巴（原来那条路径画出来接近圆形，不像对话气泡）
        stroke("M6 5h12a3 3 0 0 1 3 3v5a3 3 0 0 1-3 3h-7.3L6 20v-4a3 3 0 0 1-3-3V8a3 3 0 0 1 3-3z")
    }
    val agent: ImageVector by lazy {
        stroke("M12 2v3M7 8h10a2 2 0 0 1 2 2v6a2 2 0 0 1-2 2H7a2 2 0 0 1-2-2v-6a2 2 0 0 1 2-2zM9.5 13v.5M14.5 13v.5")
    }
    val sliders: ImageVector by lazy {
        stroke("M4 7h9M17 7h3M4 17h3M11 17h9M15 4v6M9 14v6")
    }
    val scan: ImageVector by lazy {
        stroke("M4 9V6a2 2 0 0 1 2-2h3M15 4h3a2 2 0 0 1 2 2v3M20 15v3a2 2 0 0 1-2 2h-3M9 20H6a2 2 0 0 1-2-2v-3M4 12h16")
    }
    val close: ImageVector by lazy { stroke("M6 6l12 12M18 6L6 18") }
    /** 话筒（chat 页中间大按钮）。 */
    val mic: ImageVector by lazy {
        stroke("M12 3a3 3 0 0 0-3 3v6a3 3 0 0 0 6 0V6a3 3 0 0 0-3-3zM5 11a7 7 0 0 0 14 0M12 18v3M8 21h8")
    }
    val bolt: ImageVector by lazy { stroke("M13 2 5 14h6l-1 8 8-12h-6z") }

    /** 手电筒（HTML 原型 scan.flash 同款路径）。 */
    val flash: ImageVector by lazy {
        stroke("M6 9V6a2 2 0 0 1 2-2h8a2 2 0 0 1 2 2v3M6 9h12v10a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2Z")
    }

    /** 手电筒关闭态（叠一条斜线，对齐原型 .flash-off）。 */
    val flashOff: ImageVector by lazy {
        stroke("M6 9V6a2 2 0 0 1 2-2h8a2 2 0 0 1 2 2v3M6 9h12v10a2 2 0 0 1-2 2H8a2 2 0 0 1-2-2ZM3 3l18 18")
    }

    /** 从相册选图（HTML 原型 scan.gallery 同款路径）。 */
    val gallery: ImageVector by lazy {
        stroke("M3 3h18v18H3zM9 9a2 2 0 1 0 0-.01M21 15l-3.1-3.1a2 2 0 0 0-2.8 0L6 21")
    }

    /** 确认（勾）。 */
    val check: ImageVector by lazy { stroke("M4 12.5 9.5 18 20 6.5") }

    /** 上滑箭头（手势提示）。 */
    val arrowUp: ImageVector by lazy { stroke("M12 19V5M6 11l6-6 6 6") }

    /** 下滑箭头（手势提示）。 */
    val arrowDown: ImageVector by lazy { stroke("M12 5v14M6 13l6 6 6-6") }

    /** 蒋老师给的「上下文」SVG（viewBox 1024，实心）。 */
    val ctx: ImageVector by lazy {
        filled(
            "M384 85.333333a42.666667 42.666667 0 0 0-42.666667 42.666667v128a42.666667 42.666667 0 0 0 42.666667" +
                " 42.666667h512a42.666667 42.666667 0 0 0 42.666667-42.666667V128a42.666667 42.666667 0 0 0-42.666667" +
                "-42.666667zM341.333333 725.333333a42.666667 42.666667 0 0 0-42.666666 42.666667v128a42.666667 42.666667" +
                " 0 0 0 42.666666 42.666667h128a42.666667 42.666667 0 0 0 42.666667-42.666667v-128a42.666667 42.666667 0" +
                " 0 0-42.666667-42.666667zM128 405.333333a42.666667 42.666667 0 0 0-42.666667 42.666667v128a42.666667" +
                " 42.666667 0 0 0 42.666667 42.666667h128a42.666667 42.666667 0 0 0 42.666667-42.666667v-128" +
                "a42.666667 42.666667 0 0 0-42.666667-42.666667zM448 411.349333a42.666667 42.666667 0 0 0-42.666667" +
                " 42.666667v116.053333a42.666667 42.666667 0 0 0 42.666667 42.666667H725.333333a42.666667 42.666667 0" +
                " 0 0 42.666667-42.666667v-116.053333a42.666667 42.666667 0 0 0-42.666667-42.666667z",
        )
    }

    /** 蒋老师给的「磁盘」SVG（viewBox 1024，实心）。 */
    val disk: ImageVector by lazy {
        filled(
            "M123.6385189 75.09333333h679.63259221l131.41181668 131.41181668a48.54518557 48.54518557 0 0 1" +
                " 14.22373888 34.32144554V900.3614811a48.54518557 48.54518557 0 0 1-48.54518557 48.54518557H123.6385189" +
                "a48.54518557 48.54518557 0 0 1-48.54518557-48.54518557V123.6385189a48.54518557 48.54518557 0 0 1" +
                " 48.54518557-48.54518557z m145.63555555 48.54518557v242.72592555h436.90666667V123.6385189H269.27407445z" +
                " m-48.54518556 388.3614811v339.81629667h582.54222222v-339.81629667H220.72888889z m339.81629668-339.81629667" +
                "h97.09036998v145.63555555h-97.09036998V172.18370333z",
        )
    }

    /** 蒋老师给的「选择会话」SVG（viewBox 1024，实心）。 */
    val sessions: ImageVector by lazy {
        filled(
            "M187.392 70.656q28.672 0 48.64 19.456t19.968 48.128l0 52.224q0 28.672-19.968 48.64" +
                "t-48.64 19.968l-54.272 0q-27.648 0-47.616-19.968t-19.968-48.64l0-52.224q0-28.672" +
                " 19.968-48.128t47.616-19.456l54.272 0zM889.856 70.656q27.648 0 47.616 19.456" +
                "t19.968 48.128l0 52.224q0 28.672-19.968 48.64t-47.616 19.968l-437.248 0" +
                "q-28.672 0-48.64-19.968t-19.968-48.64l0-52.224q0-28.672 19.968-48.128" +
                "t48.64-19.456l437.248 0zM187.392 389.12q28.672 0 48.64 19.968t19.968 48.64" +
                "l0 52.224q0 27.648-19.968 47.616t-48.64 19.968l-54.272 0q-27.648 0-47.616-19.968" +
                "t-19.968-47.616l0-52.224q0-28.672 19.968-48.64t47.616-19.968l54.272 0zM889.856" +
                " 389.12q27.648 0 47.616 19.968t19.968 48.64l0 52.224q0 27.648-19.968 47.616" +
                "t-47.616 19.968l-437.248 0q-28.672 0-48.64-19.968t-19.968-47.616l0-52.224" +
                "q0-28.672 19.968-48.64t48.64-19.968l437.248 0zM187.392 708.608q28.672 0 48.64" +
                " 19.968t19.968 47.616l0 52.224q0 28.672-19.968 48.64t-48.64 19.968l-54.272 0" +
                "q-27.648 0-47.616-19.968t-19.968-48.64l0-52.224q0-27.648 19.968-47.616" +
                "t47.616-19.968l54.272 0zM889.856 708.608q27.648 0 47.616 19.968t19.968 47.616" +
                "l0 52.224q0 28.672-19.968 48.64t-47.616 19.968l-437.248 0q-28.672 0-48.64-19.968" +
                "t-19.968-48.64l0-52.224q0-27.648 19.968-47.616t48.64-19.968l437.248 0z",
        )
    }
}
