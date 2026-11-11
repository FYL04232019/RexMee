package com.rexmee.app.core.extensions

import android.Manifest
import android.app.Service
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.Message
import android.os.Messenger
import android.os.Process
import android.os.RemoteException
import com.dylibso.chicory.runtime.Instance
import com.dylibso.chicory.wasm.Parser
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Dedicated isolated-UID interpreter for signed modules prepared by the host.
 * No WASI, JNI, privileged imports or access to the host's app-private data.
 * A runaway module kills this isolated process, not RexMee's main process.
 *
 * Security note: first ABI is i32 binary only; memory/fuel review and broader
 * APIs are NOT approved. No implicit use in media/cloud operations.
 */
class ExtensionWasmService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private val busy = AtomicBoolean(false)
    private val incoming = Messenger(object : Handler(Looper.getMainLooper()) {
        override fun handleMessage(message: Message) {
            if (message.what == ExtensionWasmProtocol.REQUEST) execute(message)
            else super.handleMessage(message)
        }
    })

    override fun onBind(intent: Intent?): IBinder = incoming.binder

    private fun respond(target: Messenger, requestId: String, status: String, value: Int? = null) {
        val payload = Bundle().apply {
            putString("requestId", requestId)
            putString("status", status)
            if (value != null) putInt("value", value)
            putInt("sandboxUid", Process.myUid())
            putInt("sandboxPid", Process.myPid())
            putBoolean("internetGranted",
                checkSelfPermission(Manifest.permission.INTERNET) == PackageManager.PERMISSION_GRANTED)
        }
        try {
            target.send(Message.obtain(null, ExtensionWasmProtocol.RESPONSE).apply { data = payload })
        } catch (_: RemoteException) { /* Caller disconnected. */ }
    }

    private fun execute(message: Message) {
        val target = message.replyTo ?: return
        val data = message.data
        val id = data.getString("requestId").orEmpty()
        val module = data.getByteArray("wasm")
        val error = ExtensionWasmProtocol.validate(
            id, data.getInt("apiVersion", -1),
            data.getString("capability").orEmpty(), module)
        if (error != null) {
            respond(target, id, error)
            return
        }
        if (!busy.compareAndSet(false, true)) {
            respond(target, id, ExtensionWasmProtocol.BUSY)
            return
        }
        val acceptedBytes = requireNotNull(module)
        val a = data.getInt("a")
        val b = data.getInt("b")
        val watchdog = Runnable { Process.killProcess(Process.myPid()) }
        main.postDelayed(watchdog, ExtensionWasmProtocol.EXECUTION_DEADLINE_MS)
        Thread({
            val outcome = try {
                val parsed = Parser.parse(acceptedBytes)
                // No providers: imported WASI/Android/host functions cannot be linked.
                val instance = Instance.builder(parsed).build()
                val result = instance.export("add").apply(a.toLong(), b.toLong())
                check(result.size == 1)
                Pair("OK", result[0].toInt())
            } catch (_: Throwable) {
                Pair(ExtensionWasmProtocol.RUNTIME_ERROR, null)
            }
            main.post {
                main.removeCallbacks(watchdog)
                busy.set(false)
                respond(target, id, outcome.first, outcome.second)
            }
        }, "rexmee-isolated-wasm").start()
    }
}
