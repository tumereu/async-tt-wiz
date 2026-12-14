@file:OptIn(ExperimentalWasmJsInterop::class)

package arcanum.parser

// Node's process and file system (wasmJsNodeParityTest runs on Node).
private fun environment(name: String): String? = js("process.env[name] ?? null")

private fun readFile(path: String): String = js("process.getBuiltinModule('fs').readFileSync(path, 'utf8')")

private fun writeFile(path: String, text: String, append: Boolean): Unit =
    js("append ? process.getBuiltinModule('fs').appendFileSync(path, text) : process.getBuiltinModule('fs').writeFileSync(path, text)")

internal actual fun parseParityFolder(): String? = environment("ARCANUM_PARSE_PARITY")

internal actual val parseParityPlatform: String = "wasm"

internal actual fun readParityText(path: String): String = readFile(path)

internal actual fun writeParityText(path: String, text: String, append: Boolean) = writeFile(path, text, append)
