package com.rexmee.m6101dprobe

import org.junit.Assert.*
import org.junit.Test

class ProbeContractTest {
    private val header = byteArrayOf(0, 97, 115, 109, 1, 0, 0, 0)

    @Test fun onlyExplicitBoundedWasmRequestsAccepted() {
        assertNull(ProbeContract.validate("trial_1", 1, "probe.wasm.i32", header))
        assertEquals(ProbeContract.UNSUPPORTED_ABI,
            ProbeContract.validate("trial_1", 2, "probe.wasm.i32", header))
        assertEquals(ProbeContract.INVALID_INPUT,
            ProbeContract.validate("bad/id", 1, "probe.wasm.i32", header))
        assertEquals(ProbeContract.INVALID_INPUT,
            ProbeContract.validate("ok", 1, "probe.wasm.i32", ByteArray(8193)))
        assertEquals(ProbeContract.INVALID_INPUT,
            ProbeContract.validate("ok", 1, "probe.wasm.i32", byteArrayOf(0, 1, 2)))
    }
}
