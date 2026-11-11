package com.rexmee.m6101dprobe

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Message
import android.os.Messenger
import android.os.Process
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

@RunWith(AndroidJUnit4::class)
class IsolatedWasmAndroidTest {
    private val context: Context get() = InstrumentationRegistry.getInstrumentation().targetContext

    // Standard Wasm MVP binary; the exported two-argument function is supplied
    // as bytes over Binder, not loaded from the APK as Dalvik/Java executable code.
    // The only change between these two independent algorithms is i32.add vs i32.sub.
    private fun module(opcode: String): ByteArray {
        val hex = "0061736d0100000001070160027f7f017f030201000707010361646400000a0901070020002001" +
            opcode + "0b"
        return hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray()
    }

    // (loop br 0) is an infinite Wasm loop: proves watchdog terminates
    // the *sandbox process*, not the instrumentation host.
    private fun infiniteLoop(): ByteArray = (
        "0061736d0100000001070160027f7f017f03020100070701036164640000" +
        "0a0b01090003400c000b41000b"
    ).chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    private class Session(private val context: Context) : AutoCloseable {
        private val connected = CountDownLatch(1)
        private val disconnected = CountDownLatch(1)
        private val resultQueue = LinkedBlockingQueue<Bundle>()
        private val thread = HandlerThread("rexmee-probe-test-reply").apply { start() }
        private val reply = Messenger(object : Handler(thread.looper) {
            override fun handleMessage(message: Message) {
                if (message.what == ProbeContract.RESPONSE) resultQueue.offer(message.data)
            }
        })
        private var remote: Messenger? = null
        private val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                remote = Messenger(requireNotNull(binder))
                connected.countDown()
            }
            override fun onServiceDisconnected(name: ComponentName?) {
                remote = null
                disconnected.countDown()
            }
        }
        private var bound = false

        init {
            bound = context.bindService(
                Intent(context, IsolatedWasmService::class.java), connection, Context.BIND_AUTO_CREATE)
            assertTrue("cannot bind isolated service", bound)
            assertTrue("isolated service did not connect", connected.await(20, TimeUnit.SECONDS))
        }

        fun request(id: String, wasm: ByteArray, version: Int = 1): Bundle? {
            resultQueue.clear()
            val request = Message.obtain(null, ProbeContract.REQUEST).apply {
                replyTo = reply
                data = Bundle().apply {
                    putString("requestId", id)
                    putInt("apiVersion", version)
                    putString("capability", ProbeContract.CAPABILITY)
                    putByteArray("wasm", wasm)
                    putInt("a", 5)
                    putInt("b", 7)
                }
            }
            requireNotNull(remote).send(request)
            return resultQueue.poll(8, TimeUnit.SECONDS)
        }

        fun awaitSandboxDeath(): Boolean = disconnected.await(9, TimeUnit.SECONDS)

        override fun close() {
            if (bound) context.unbindService(connection)
            bound = false
            thread.quitSafely()
        }
    }

    @Test fun realWasmPayloadChangesAlgorithmAcrossBinderWithoutHostCodeChange() {
        Session(context).use { session ->
            val add = requireNotNull(session.request("add_1", module("6a")))
            assertEquals("OK", add.getString("status"))
            assertEquals(12, add.getInt("value"))
            assertNotEquals("sandbox must have an isolated UID", Process.myUid(), add.getInt("sandboxUid"))
            assertNotEquals("sandbox must have a separate PID", Process.myPid(), add.getInt("sandboxPid"))
            assertFalse("sandbox must not inherit INTERNET permission", add.getBoolean("internetGranted"))

            val subtract = requireNotNull(session.request("sub_2", module("6b")))
            assertEquals("OK", subtract.getString("status"))
            assertEquals(-2, subtract.getInt("value"))
        }
    }

    @Test fun rejectsMalformedAndOversizedPayloadWithoutCrashingHost() {
        Session(context).use { session ->
            assertEquals(ProbeContract.INVALID_INPUT,
                requireNotNull(session.request("bad_1", byteArrayOf(1, 2, 3))).getString("status"))
            assertEquals(ProbeContract.INVALID_INPUT,
                requireNotNull(session.request("big_2", ByteArray(ProbeContract.MAX_MODULE_BYTES + 1))).getString("status"))
            assertEquals(ProbeContract.UNSUPPORTED_ABI,
                requireNotNull(session.request("abi_3", module("6a"), version = 2)).getString("status"))
            assertEquals("OK", requireNotNull(session.request("ok_4", module("6a"))).getString("status"))
        }
    }

    @Test fun runawayWasmKillsOnlySandboxAndHostCanRebind() {
        Session(context).use { session ->
            assertNull("infinite guest should not complete with a result",
                session.request("loop_1", infiniteLoop()))
            assertTrue("sandbox process must disconnect after watchdog kill",
                session.awaitSandboxDeath())
        }
        Session(context).use { recovered ->
            val result = requireNotNull(recovered.request("resume_2", module("6a")))
            assertEquals("OK", result.getString("status"))
            assertEquals(12, result.getInt("value"))
        }
    }
}
