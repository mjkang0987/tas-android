package kr.co.takeaseat.app.data

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.Executors
import kotlin.concurrent.thread
import org.junit.Assert.assertEquals
import org.junit.Test

class BackgroundWriterTest {
    /** 맡긴 일을 손으로 돌리는 줄 — 쓰기 스레드가 바쁜 동안을 흉내 낸다. */
    private class ManualLine : Executor {
        val queue = ArrayDeque<Runnable>()
        override fun execute(command: Runnable) { queue += command }
        fun drain() { while (queue.isNotEmpty()) queue.removeFirst().run() }
    }

    @Test fun `밀린 쓰기는 마지막 값만 한 번 쓴다`() {
        val line = ManualLine()
        val written = mutableListOf<Int>()
        val writer = BackgroundWriter<Int>({ written += it }, line)
        writer.post(1); writer.post(2); writer.post(3)
        line.drain()
        assertEquals(listOf(3), written)
        writer.post(4)
        line.drain()
        assertEquals(listOf(3, 4), written)
    }

    @Test fun `지우기 전에 밀린 쓰기는 버리고, 지우기는 쓰기 뒤에 온다 - 지운 파일을 되살리지 않게`() {
        val line = Executors.newSingleThreadExecutor()
        val busy = CountDownLatch(1)
        line.execute { busy.await() } // 쓰기 줄이 바쁜 동안
        val written = java.util.Collections.synchronizedList(mutableListOf<String>())
        val writer = BackgroundWriter<String>({ written += it }, line)
        writer.post("old") // 밀린다
        thread { Thread.sleep(100); busy.countDown() }
        writer.discardThen { written += "delete" } // 줄이 풀릴 때까지 기다린다
        assertEquals(listOf("delete"), written.toList())
        line.shutdown()
    }
}
