package kr.co.takeaseat.app.data

import kotlinx.coroutines.runBlocking
import kr.co.takeaseat.app.domain.Assignee
import kr.co.takeaseat.app.domain.Customer
import kr.co.takeaseat.app.domain.LocalDbSnapshot
import kr.co.takeaseat.app.domain.emptyLocalDbSnapshot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 웹 `_app` 이관 + `GuestMigrationLayer` 흐름 — 서버 대신 부른 줄을 적는다. */
class GuestMigrationTest {
    private val calls = mutableListOf<Pair<String, String?>>()
    private val replies = mutableMapOf<String, () -> String>()
    private var guest: LocalDbSnapshot = LocalDbSnapshot(
        customers = listOf(Customer(1, "김손님", "01012345678")),
        assignees = listOf(Assignee(1, "원장"), Assignee(2, "실장")),
        storeName = "게스트가게",
    )
    private var refreshed = 0
    private val m = GuestMigration(
        call = { path, method, body -> calls += "$method $path" to body; replies["$method $path"]?.invoke() ?: "{}" },
        guest = { guest },
        clearGuest = { guest = emptyLocalDbSnapshot() },
        storeName = { "계정가게" },
        onDone = { refreshed++ },
    )

    private fun conflict(): Nothing = throw ApiError.Server(409, "이미 설정된 매장입니다.")

    @Test fun `빈 매장이면 한 번에 만들고 게스트 데이터를 지운다`() = runBlocking {
        m.start("owner")
        assertEquals("POST api/migrate-local", calls.single().first)
        assertTrue(calls[0].second!!.contains("\"confirm\":false") && calls[0].second!!.contains("\"shopName\":\"게스트가게\""))
        assertEquals(emptyLocalDbSnapshot(), guest)
        assertEquals(1, refreshed)
        assertEquals(MigrationPhase.Idle, m.phase.value)
    }

    @Test fun `직원이거나 온보딩 전 게스트면 보내지 않는다`() = runBlocking {
        m.start("staff")
        guest = emptyLocalDbSnapshot()
        m.start("owner")
        assertEquals(emptyList<Pair<String, String?>>(), calls)
    }

    @Test fun `네트워크 오류면 게스트 데이터를 남기고 조용히 넘어간다`() = runBlocking {
        replies["POST api/migrate-local"] = { throw ApiError.Transport(java.io.IOException()) }
        val before = guest
        m.start("owner")
        assertEquals(before, guest)
        assertEquals(MigrationPhase.Idle, m.phase.value)
    }

    @Test fun `이미 데이터가 있는데 합칠 레코드가 없으면 묻지 않고 정리`() = runBlocking {
        guest = emptyLocalDbSnapshot().copy(onboarded = true, storeName = "이름만")
        replies["POST api/migrate-local"] = { conflict() }
        m.start("owner")
        assertEquals(MigrationPhase.Idle, m.phase.value)
        assertEquals(1, refreshed)
    }

    @Test fun `이미 데이터가 있으면 묻고, 병합하면 같은 이름 담당자를 묻고, 고른 쌍만 합친다`() = runBlocking {
        var confirmed = false
        replies["POST api/migrate-local"] = { if (!confirmed) { confirmed = true; conflict() } else """{"ok":true,"status":"merged","newAssigneeLegacyIds":[5,6]}""" }
        replies["GET api/assignees"] = { """{"assignees":[{"id":1,"name":"원장"},{"id":2,"name":"실장"},{"id":5,"name":"원장"},{"id":6,"name":"실장"}]}""" }
        m.start("owner")
        assertEquals(MigrationPhase.Confirm("계정가게", 2, 1, 0), m.phase.value)

        m.merge()
        assertTrue(calls[1].second!!.contains("\"confirm\":true"))
        assertEquals(emptyLocalDbSnapshot(), guest) // 묻기 전에 지운다
        val ask = m.phase.value as MigrationPhase.AssigneeMerge
        assertEquals(listOf(5 to 1, 6 to 2), ask.pairs.map { it.newAssignee.id to it.existing.id })

        m.toggle(6) // 실장은 따로 유지
        m.completeAssigneeMerge()
        assertEquals(listOf("POST api/assignees/merge"), calls.drop(3).map { it.first })
        assertEquals("""{"sourceId":5,"targetId":1}""", calls[3].second)
        assertEquals(MigrationPhase.Idle, m.phase.value)
        assertEquals(1, refreshed)
    }

    @Test fun `담당자 병합이 실패하면 다시 시도는 남은 쌍만`() = runBlocking {
        replies["POST api/migrate-local"] = { """{"newAssigneeLegacyIds":[5,6]}""" }
        replies["GET api/assignees"] = { """{"assignees":[{"id":1,"name":"원장"},{"id":2,"name":"실장"},{"id":5,"name":"원장"},{"id":6,"name":"실장"}]}""" }
        var merges = 0
        replies["POST api/assignees/merge"] = { if (++merges == 2) throw ApiError.Transport(java.io.IOException()) else "{}" }
        m.merge()
        m.completeAssigneeMerge()
        assertEquals(MigrationPhase.Error("담당자 병합에 실패했습니다. 잠시 후 다시 시도해 주세요.", migrated = true), m.phase.value)
        m.retry()
        assertEquals(listOf(6), (m.phase.value as MigrationPhase.AssigneeMerge).pairs.map { it.newAssignee.id })
    }

    @Test fun `병합 자체가 실패하면 게스트 데이터는 그대로, 다시 시도는 확인창으로`() = runBlocking {
        replies["POST api/migrate-local"] = { throw ApiError.Server(500, null) }
        val before = guest
        m.merge()
        assertEquals(before, guest)
        assertTrue((m.phase.value as MigrationPhase.Error).migrated.not())
        m.retry()
        assertTrue(m.phase.value is MigrationPhase.Confirm)
        m.discard()
        assertEquals(emptyLocalDbSnapshot(), guest)
    }
}
