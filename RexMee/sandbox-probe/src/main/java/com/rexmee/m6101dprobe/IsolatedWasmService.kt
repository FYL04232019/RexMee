package com.rexmee.m6101dprobe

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
 * Executable Wasm proof, deliberately not registered in the production RexMee app.
 *
 * This process cannot read the host's app-private data or inherit host permissions.
 * There are NO WASI imports, no Android host functions, no filesystem/network bridge.
 * Timeout kills only the isolated sandbox process, never the host.
 * This is not a general safe plugin runtime: memory/fuel limits and signing gates remain open.
 */
class IsolatedWasmService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private val busy = AtomicBoolean(false)
    private val input = Messenger(object : Handler(Looper.getMainLooper()) {
        override fun handleMessage(message: Message) {
            if (message.what == ProbeContract.REQUEST) execute(message)
            else super.handleMessage(message)
        }
    })

    override fun onBind(intent: Intent?): IBinder = input.binder

    private fun respond(target: Messenger, requestId: String, status: String, value: Int? = null) {
        val body = Bundle().apply {
            putString("requestId", requestId)
            putString("status", status)
            if (value != null) putInt("value", value)
            putInt("sandboxUid", Process.myUid())
            putInt("sandboxPid", Process.myPid())
            putBoolean("internetGranted",
                checkSelfPermission(Manifest.permission.INTERNET) == PackageManager.PERMISSION_GRANTED)
        }
        val message = Message.obtain(null, ProbeContract.RESPONSE).apply { data = body }
        try { target.send(message) } catch (_: RemoteException) { /* Caller went away. */ }
    }

    private fun execute(message: Message) {
        val target = message.replyTo ?: return
        val data = message.data
        val id = data.getString("requestId").orEmpty()
        val module = data.getByteArray("wasm")
        val error = ProbeContract.validate(
            id, data.getInt("apiVersion", -1), data.getString("capability").orEmpty(), module)
        if (error != null) {
            respond(target, id, error)
            return
        }
        if (!busy.compareAndSet(false, true)) {
            respond(target, id, ProbeContract.BUSY)
            return
        }
        val safeModule = requireNotNull(module)
        val a = data.getInt("a")
        val b = data.getInt("b")

        // A runaway guest cannot rely on Java Thread.interrupt().
        // The watchdog runs on the service main looper while Wasm runs on a worker.
        val watchdog = Runnable { Process.killProcess(Process.myPid()) }
        main.postDelayed(watchdog, ProbeContract.EXECUTION_DEADLINE_MS)
        Thread({
            val outcome = try {
                val wasm = Parser.parse(safeModule)
                // No import providers: modules requesting host functions cannot instantiate.
                val instance = Instance.builder(wasm).build()
                val result = instance.export("add").apply(a.toLong(), b.toLong())
                check(result.size == 1)
                Pair("OK", result[0].toInt())
            } catch (_: Throwable) {
                Pair(ProbeContract.RUNTIME_ERROR, null)
            }
            main.post {
                main.removeCallbacks(watchdog)
                busy.set(false)
                respond(target, id, outcome.first, outcome.second)
            }
        }, "rexmee-wasm-probe-worker").start()
    }
}
