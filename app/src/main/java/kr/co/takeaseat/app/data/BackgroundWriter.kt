package kr.co.takeaseat.app.data

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicReference

/**
 * 스냅샷 파일 쓰기를 메인 스레드 밖 한 줄(스레드 하나)에서 한다. 밀린 쓰기는 마지막 값만 쓴다.
 * 고객·예약이 많으면 JSON 을 만들어 쓰는 데 오래 걸려(고객 3천·예약 1.5만에서 메인 스레드 107~140ms) 저장할 때마다 화면이 멈췄다.
 */
internal class BackgroundWriter<T : Any>(
    private val write: (T) -> Unit,
    private val executor: Executor = Executors.newSingleThreadExecutor { Thread(it, "tas-store-writer").apply { isDaemon = true } },
) {
    private val pending = AtomicReference<T?>(null)

    fun post(value: T) {
        // 이미 밀린 쓰기가 있으면 그 차례에 이 값을 쓴다
        if (pending.getAndSet(value) == null) executor.execute { pending.getAndSet(null)?.let(write) }
    }

    /** 밀린 쓰기를 마칠 때까지 기다린다 — 앱이 뒤로 갈 때(그 뒤로는 언제 끝날지 모른다). */
    fun flush() = runInLine {}

    /** 밀린 쓰기는 버리고 [action] 을 쓰기 차례에 맞춰 한다 — 지운 파일을 밀린 쓰기가 되살리지 않게. 끝날 때까지 기다린다. */
    fun discardThen(action: () -> Unit) {
        pending.set(null)
        runInLine(action)
    }

    private fun runInLine(action: () -> Unit) {
        val done = CountDownLatch(1)
        executor.execute { try { action() } finally { done.countDown() } }
        done.await()
    }
}
