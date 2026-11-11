package com.rexmee.m6101dprobe

/**
 * M6-101D feasibility-only Binder protocol. NOT a public RexMee extension API.
 * The host sends only a small self-contained, import-free Wasm module + integers.
 */
object ProbeContract {
    const val REQUEST = 101
    const val RESPONSE = 102
    const val API_VERSION = 1
    const val CAPABILITY = "probe.wasm.i32"
    const val MAX_MODULE_BYTES = 8 * 1024
    const val EXECUTION_DEADLINE_MS = 3_000L

    const val INVALID_INPUT = "INVALID_INPUT"
    const val UNSUPPORTED_ABI = "UNSUPPORTED_ABI"
    const val RUNTIME_ERROR = "RUNTIME_ERROR"
    const val BUSY = "BUSY"
    // A process-killing timeout is reported by the client as a Binder disconnect.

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
