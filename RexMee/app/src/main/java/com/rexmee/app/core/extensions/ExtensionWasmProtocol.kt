package com.rexmee.app.core.extensions

/**
 * Narrow M6-101D executable extension ABI. Intentionally no arbitrary host
 * functions, network, file, account, or cloud access.
 */
object ExtensionWasmProtocol {
    const val REQUEST = 101
    const val RESPONSE = 102
    const val API_VERSION = 1
    const val CAPABILITY = "compute.i32.binary"
    const val MAX_MODULE_BYTES = 8 * 1024
    const val EXECUTION_DEADLINE_MS = 3_000L

    const val INVALID_INPUT = "INVALID_INPUT"
    const val UNSUPPORTED_ABI = "UNSUPPORTED_ABI"
    const val RUNTIME_ERROR = "RUNTIME_ERROR"
    const val BUSY = "BUSY"

    private val wasmHeader = byteArrayOf(0, 97, 115, 109, 1, 0, 0, 0)
    private val requestIdPattern = Regex("[A-Za-z0-9_-]{1,48}")

    fun validate(id: String, version: Int, capability: String, module: ByteArray?): String? {
        if (version != API_VERSION || capability != CAPABILITY) return UNSUPPORTED_ABI
        if (!requestIdPattern.matches(id)) return INVALID_INPUT
        if (module == null || module.size !in 8..MAX_MODULE_BYTES ||
            !module.copyOfRange(0, 8).contentEquals(wasmHeader)) return INVALID_INPUT
        return null
    }
}
