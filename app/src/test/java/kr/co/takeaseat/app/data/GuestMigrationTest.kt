package kr.co.takeaseat.app.data

import kotlinx.coroutines.Dispatchers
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
    private val guestData = LocalDbSnapshot(
        customers = listOf(Customer(1, "김손님", "01012345678")),
        assignees = listOf(Assignee(1, "원장"), Assignee(2, "실장")),
        storeName = "게스트가게",
    )
    private var guest = guestData
    private var refreshed = 0
    private var me = { """{"agreedTermsVersion":"2026-06-16","currentTermsVersion":"2026-06-16"}""" }
    private val m = GuestMigration(
        call = { path, method, body ->
            if (path == "api/account/me") me() // 동의 확인은 따로 — calls 에는 이관 호출만
            else { calls += "$method $path" to body; replies["$method $path"]?.invoke() ?: "{}" }
        },
        guest = { guest },
        clearGuest = { guest = emptyLocalDbSnapshot() },
        onDone = { refreshed++ },
        dispatcher = Dispatchers.Unconfined,
    )
    private val sameNames = """{"assignees":[{"id":1,"name":"원장"},{"id":2,"name":"실장"},{"id":5,"name":"원장"},{"id":6,"name":"실장"}]}"""

    private fun conflict(): Nothing = throw ApiError.Server(409, "이미 설정된 매장입니다.")

    /** 이미 데이터가 있는 매장 — 처음엔 409, 확인 뒤엔 새 담당자 5·6. */
    private fun existingStore() {
        var confirmed = false
        replies["POST api/migrate-local"] = { if (!confirmed) { confirmed = true; conflict() } else """{"ok":true,"status":"merged","newAssigneeLegacyIds":[5,6]}""" }
        replies["GET api/assignees"] = { sameNames }
    }

    @Test fun `빈 매장이면 한 번에 만들고 게스트 데이터를 지운다`() {
        m.start("owner", "계정가게")
        assertEquals("POST api/migrate-local", calls.single().first)
        assertTrue(calls[0].second!!.contains("\"confirm\":false") && calls[0].second!!.contains("\"shopName\":\"게스트가게\""))
        assertEquals(emptyLocalDbSnapshot(), guest)
        assertEquals(1, refreshed)
        assertEquals(MigrationPhase.Idle, m.phase.value)
    }

    @Test fun `직원이거나 온보딩 전 게스트면 보내지 않는다`() {
        m.start("staff", "계정가게")
        guest = emptyLocalDbSnapshot()
        m.start("owner", "계정가게")
        assertEquals(emptyList<Pair<String, String?>>(), calls)
    }

    @Test fun `네트워크 오류면 게스트 데이터를 남기고 조용히 넘어간다`() {
        replies["POST api/migrate-local"] = { throw ApiError.Transport(java.io.IOException()) }
        m.start("owner", "계정가게")
        assertEquals(guestData, guest)
        assertEquals(MigrationPhase.Idle, m.phase.value)
    }

    @Test fun `이미 데이터가 있는데 합칠 레코드가 없으면 묻지 않고 정리`() {
        guest = emptyLocalDbSnapshot().copy(onboarded = true, storeName = "이름만")
        replies["POST api/migrate-local"] = { conflict() }
        m.start("owner", "계정가게")
        assertEquals(MigrationPhase.Idle, m.phase.value)
        assertEquals(1, refreshed)
    }

    @Test fun `이미 데이터가 있으면 묻고, 병합하면 같은 이름 담당자를 묻고, 고른 쌍만 합친다`() {
        existingStore()
        m.start("owner", "계정가게")
        assertEquals(MigrationPhase.Confirm("계정가게", 2, 1, 0), m.phase.value)

        m.merge()
        m.merge() // 두 번 눌러도 한 번
        assertEquals(1, calls.count { it.second?.contains("\"confirm\":true") == true })
        assertEquals(emptyLocalDbSnapshot(), guest) // 묻기 전에 지운다
        val ask = m.phase.value as MigrationPhase.AssigneeMerge
        assertEquals(listOf(5 to 1, 6 to 2), ask.pairs.map { it.newAssignee.id to it.existing.id })

        m.discard() // 이관 뒤엔 삭제가 듣지 않는다
        m.toggle(6) // 실장은 따로 유지
        m.completeAssigneeMerge()
        assertEquals(listOf("POST api/assignees/merge"), calls.drop(3).map { it.first })
        assertEquals("""{"sourceId":5,"targetId":1}""", calls[3].second)
        assertEquals(MigrationPhase.Idle, m.phase.value)
        assertEquals(1, refreshed)
    }

    @Test fun `담당자 병합이 실패하면 다시 시도는 남은 쌍만`() {
        existingStore()
        var merges = 0
        replies["POST api/assignees/merge"] = { if (++merges == 2) throw ApiError.Transport(java.io.IOException()) else "{}" }
        m.start("owner", "계정가게")
        m.merge()
        m.completeAssigneeMerge()
        assertEquals(MigrationPhase.Error("담당자 병합에 실패했습니다. 잠시 후 다시 시도해 주세요.", migrated = true), m.phase.value)
        m.retry()
        assertEquals(listOf(6), (m.phase.value as MigrationPhase.AssigneeMerge).pairs.map { it.newAssignee.id })
    }

    @Test fun `병합 자체가 실패하면 게스트 데이터는 그대로, 다시 시도는 확인창으로`() {
        replies["POST api/migrate-local"] = { if (calls.size == 1) conflict() else throw ApiError.Server(500, null) }
        m.start("owner", "계정가게")
        m.merge()
        assertEquals(guestData, guest)
        assertTrue(!(m.phase.value as MigrationPhase.Error).migrated)
        m.retry()
        assertTrue(m.phase.value is MigrationPhase.Confirm)
        m.discard()
        assertEquals(emptyLocalDbSnapshot(), guest)
    }

    @Test fun `로그아웃하면 묻던 창을 닫고, 들어간 이관은 게스트 데이터를 정리한다`() {
        val gate = kotlinx.coroutines.CompletableDeferred<Unit>()
        replies["POST api/migrate-local"] = { kotlinx.coroutines.runBlocking { gate.await() }; "{}" }
        Thread { m.start("owner", "계정가게") }.start()
        while (calls.isEmpty()) Thread.sleep(5)
        m.reset()
        gate.complete(Unit)
        Thread.sleep(100)
        assertEquals(emptyLocalDbSnapshot(), guest) // 서버엔 들어갔다 — 다시 올리지 않게
        assertEquals(0, refreshed) // 지난 계정 매장을 다시 받지 않는다
    }

    @Test fun `200 인데 JSON 이 아니면(공용 와이파이 로그인 페이지) 죽지 않고 게스트 데이터를 남긴다`() {
        replies["POST api/migrate-local"] = { "<html>login</html>" }
        m.start("owner", "계정가게")
        assertEquals(guestData, guest)
        assertEquals(MigrationPhase.Idle, m.phase.value)
    }

    @Test fun `병합 확인을 닫으면 화면이 다시 만들어져도 다시 묻지 않는다`() {
        replies["POST api/migrate-local"] = { conflict() }
        m.start("owner", "계정가게")
        m.dismiss()
        m.start("owner", "계정가게")
        assertEquals(1, calls.size)
        assertEquals(guestData, guest)
    }

    @Test fun `처리위탁 동의가 최신이 아니면 이관하지 않고 동의부터, 동의하면 서버에 적고 이관`() {
        me = { """{"agreedTermsVersion":null,"currentTermsVersion":"2026-06-16"}""" }
        m.start("owner", "계정가게")
        assertEquals(MigrationPhase.Consent(), m.phase.value)
        assertEquals(emptyList<Pair<String, String?>>(), calls) // 손님 데이터는 아직 안 올라감
        m.agree()
        assertEquals(listOf("POST api/consent", "POST api/migrate-local"), calls.map { it.first })
        assertEquals(emptyLocalDbSnapshot(), guest)
    }

    @Test fun `동의 기록이 실패하면 이관하지 않고 다시 묻는다`() {
        me = { """{"agreedTermsVersion":"2025-01-01","currentTermsVersion":"2026-06-16"}""" }
        replies["POST api/consent"] = { throw ApiError.Transport(java.io.IOException()) }
        m.start("owner", "계정가게")
        m.agree()
        assertEquals(MigrationPhase.Consent(error = "동의 처리 중 오류가 발생했습니다. 다시 시도해 주세요."), m.phase.value)
        assertEquals(listOf("POST api/consent"), calls.map { it.first })
    }

    @Test fun `동의하지 않으면 이관하지 않고 게스트 데이터를 그대로`() {
        me = { """{"currentTermsVersion":"2026-06-16"}""" }
        m.start("owner", "계정가게")
        m.decline()
        m.start("owner", "계정가게")
        assertEquals(emptyList<Pair<String, String?>>(), calls)
        assertEquals(guestData, guest)
        assertEquals(MigrationPhase.Idle, m.phase.value)
    }

    @Test fun `이관 본문에 안내 문구 틀도 싣는다`() {
        guest = guestData.copy(messageTemplates = mapOf("confirm" to "확정"))
        m.start("owner", "계정가게")
        assertTrue(calls[0].second!!.contains("\"messageTemplates\":{\"confirm\":\"확정\"}"))
    }

    @Test fun `이전 요청 본문에 게스트 안내 알림 설정을 싣는다`() {
        val alerts = kr.co.takeaseat.app.domain.NoticeAlerts(
            eve = kr.co.takeaseat.app.domain.NoticeAlert(false, "19:30"), morning = kr.co.takeaseat.app.domain.NoticeAlert(true, "08:10"),
        )
        guest = kr.co.takeaseat.app.domain.withNoticeAlerts(guestData, alerts)
        m.start("owner", "계정가게")
        assertTrue(calls[0].second!!.contains("\"noticeAlerts\":{\"eve\":{\"enabled\":false,\"time\":\"19:30\"},\"morning\":{\"enabled\":true,\"time\":\"08:10\"}}"))
    }

    @Test fun `안내 알림을 안 고친 게스트는 noticeAlerts 키를 보내지 않는다`() {
        m.start("owner", "계정가게")
        assertTrue("noticeAlerts" !in calls[0].second!!) // 웹 게스트와 같다: 서버는 매장 값을 그대로 둔다
    }

    @Test fun `이관 요청이 401이면 게스트 데이터를 지우지 않는다`() {
        replies["POST api/migrate-local"] = { throw ApiError.Unauthorized } // 내보낸 계정: 세션이 로그아웃한다
        m.start("owner", "계정가게")
        assertEquals(guestData, guest) // 다음 로그인에 다시 보낸다
        assertEquals(0, refreshed)
        assertEquals(MigrationPhase.Idle, m.phase.value)
    }
}
