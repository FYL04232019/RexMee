package com.rexmee.app.core.extensions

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
import com.rexmee.app.storage.VerifiedWasmSnapshot
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

data class ExtensionWasmResult(
    val value: Int,
    val isolatedPid: Int,
    val isolatedUid: Int
)

/**
 * Blocking host connector: call ONLY from a worker Thread.
 * Binds private isolated service; never sends cloud data or application credentials.
 * Session is scoped to a single invocation and always unbinds on failure.
 */
class ExtensionWasmClient(private val context: Context) {
    fun run(snapshot: VerifiedWasmSnapshot, a: Int, b: Int): ExtensionWasmResult {
        require(Thread.currentThread() != context.mainLooper.thread) { "Wasm 不允许阻塞主线程" }
        require(snapshot.module.size in 8..ExtensionWasmProtocol.MAX_MODULE_BYTES) {
            "Wasm 模块大小无效"
        }
        val results = LinkedBlockingQueue<Bundle>(1)
        val connected = CountDownLatch(1)
        val receiverThread = HandlerThread("rexmee-wasm-host-reply").apply { start() }
        val reply = Messenger(object : Handler(receiverThread.looper) {
            override fun handleMessage(msg: Message) {
                if (msg.what == ExtensionWasmProtocol.RESPONSE) results.offer(msg.data)
            }
        })
        var service: Messenger? = null
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
                if (binder != null) service = Messenger(binder)
                connected.countDown()
            }
            override fun onServiceDisconnected(name: ComponentName?) {
                service = null
                connected.countDown()
            }
            override fun onNullBinding(name: ComponentName?) {
                connected.countDown()
            }
        }
        var bound = false
        try {
            bound = context.bindService(
                Intent(context, ExtensionWasmService::class.java), connection,
                Context.BIND_AUTO_CREATE)
            require(bound && connected.await(10, TimeUnit.SECONDS) && service != null) {
                "隔离执行进程无法连接"
            }
            val id = "rxp_" + System.nanoTime().toString().replace("-", "")
            val packet = Message.obtain(null, ExtensionWasmProtocol.REQUEST).apply {
                replyTo = reply
                data = Bundle().apply {
                    putString("requestId", id)
                    putInt("apiVersion", ExtensionWasmProtocol.API_VERSION)
                    putString("capability", ExtensionWasmProtocol.CAPABILITY)
                    putByteArray("wasm", snapshot.module)
                    putInt("a", a)
                    putInt("b", b)
                }
            }
            requireNotNull(service).send(packet)
            val received = results.poll(7, TimeUnit.SECONDS)
                ?: throw IllegalStateException("隔离算法超时或执行进程退出")
            require(received.getString("requestId") == id) { "Wasm 响应标识不匹配" }
            val status = received.getString("status")
            require(status == "OK") { "Wasm 执行失败：" + (status ?: "无结果") }
            val uid = received.getInt("sandboxUid", -1)
            val pid = received.getInt("sandboxPid", -1)
            require(uid > 0 && uid != Process.myUid() && pid > 0 &&
                pid != Process.myPid() && !received.getBoolean("internetGranted", true)) {
                "Wasm 沙箱隔离或权限校验失败"
            }
            return ExtensionWasmResult(received.getInt("value"), pid, uid)
        } finally {
            if (bound) context.unbindService(connection)
            receiverThread.quitSafely()
        }
    }
}
