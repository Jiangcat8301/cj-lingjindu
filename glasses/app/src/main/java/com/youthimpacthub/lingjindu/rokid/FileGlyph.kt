package com.youthimpacthub.lingjindu.rokid

import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily

/**
 * 文件格式图标：字体来自蒋老师给的 iconfont 包（res/font/iconfont.ttf，PUA 码位）。
 * 与手机端 FileGlyph 同一份映射；认不出的退到通用 bin 图标。
 */
object FileGlyph {
    val family: FontFamily by lazy { FontFamily(Font(R.font.iconfont)) }

    private val MAP: Map<String, Char> = mapOf(
        "pdf" to '\uE68E',
        "doc" to '\uE68F', "docx" to '\uE679',
        "xls" to '\uE619', "xlsx" to '\uE618', "csv" to '\uE617',
        "ppt" to '\uE6F7', "pptx" to '\uE610',
        "jpg" to '\uE715', "jpeg" to '\uE715', "png" to '\uE715', "webp" to '\uE715', "jfif" to '\uE715',
        "bmp" to '\uE63B', "gif" to '\uE71F', "svg" to '\uE727', "ico" to '\uE6DF',
        "psd" to '\uE692', "ai" to '\uE61E', "eps" to '\uE691', "cdr" to '\uE65C', "cad" to '\uE614', "dwg" to '\uE614',
        "mp4" to '\uE693', "m4v" to '\uE693', "mov" to '\uE690', "avi" to '\uE60F', "wmv" to '\uE60E',
        "mpg" to '\uE6AA', "mpeg" to '\uE6AA', "3gp" to '\uE68C', "mpa" to '\uE6C1',
        "mp3" to '\uE612', "wav" to '\uE612', "flac" to '\uE612', "m4a" to '\uE69C',
        "aac" to '\uE61B', "ogg" to '\uE6B4', "mid" to '\uE6A2', "midi" to '\uE6A2',
        "zip" to '\uE733', "rar" to '\uE733', "7z" to '\uE733', "gz" to '\uE6CD', "tgz" to '\uE6CD',
        "tar" to '\uE6CD', "gzip" to '\uE68A', "iso" to '\uE77F', "cab" to '\uE649',
        "exe" to '\uE611', "msi" to '\uE6B0', "apk" to '\uE624', "app" to '\uE625',
        "dmg" to '\uE753', "rpm" to '\uE761', "pkg" to '\uE6D4', "jar" to '\uE69A', "dll" to '\uE6CE',
        "bin" to '\uE63C', "com" to '\uE664', "mdb" to '\uE6A3',
        "txt" to '\uE615', "md" to '\uE615', "log" to '\uE615',
        "xml" to '\uE613', "json" to '\uE613', "sql" to '\uE616', "db" to '\uE72A',
        "js" to '\uE713', "ts" to '\uE713', "html" to '\uE713', "css" to '\uE713',
        "cpp" to '\uE650', "c" to '\uE650', "h" to '\uE650', "hpp" to '\uE650', "lua" to '\uE69D',
        "pages" to '\uE6B7', "ps" to '\uE737',
    )

    fun of(name: String): Char {
        val ext = name.substringAfterLast('.', "").lowercase()
        return MAP[ext] ?: '\uE63C'
    }
}
