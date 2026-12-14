package arcanum.parser

import java.io.File

internal actual fun parseParityFolder(): String? = System.getenv("ARCANUM_PARSE_PARITY")

internal actual val parseParityPlatform: String = "jvm"

internal actual fun readParityText(path: String): String = File(path).readText()

internal actual fun writeParityText(path: String, text: String, append: Boolean) =
    if (append) File(path).appendText(text) else File(path).writeText(text)
