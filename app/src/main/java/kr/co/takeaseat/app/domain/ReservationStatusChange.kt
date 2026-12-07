package kr.co.takeaseat.app.domain

import java.time.Instant

// 웹 `store/calendarStore.ts` cancelReservation·restoreReservation(게스트 경로) 이식 — 스냅샷을 받아 바뀐 스냅샷을 돌려준다.

/**
 * 상세 하단 버튼 — 웹 ReservationDetailFooterActions 보기 모드(차례도 웹과 같다):
 * 결제완료/결제수단 변경 · 예약완료(결제했고 아직 완료 전) · 취소·노쇼(미결제) · 변경.
 * 삭제는 웹도 게스트엔 없다(owner·manager 만). 삭제(익명)된 고객의 예약은 결제·변경을 막는다(웹과 같다).
 */
enum class DetailAction { Pay, Complete, Cancel, Noshow, Edit, Restore, Delete, Approve, Reject }

/**
 * [canDelete] — 웹 canDelete: 계정의 사장·매니저만([canDeleteReservation]).
 * [canDecideBooking] — 확정·거절은 온라인 예약(계정 매장)만, 서버 book-requests 로 한다. 웹: 신청 예약에는 확정·거절만(삭제 없음).
 */
fun detailActions(reservation: Reservation, customerDeleted: Boolean = false, canDelete: Boolean = false, canDecideBooking: Boolean = false): List<DetailAction> = when (reservation.status) {
    ReservationStatus.REQUESTED -> if (canDecideBooking) listOf(DetailAction.Approve, DetailAction.Reject) else emptyList()
    ReservationStatus.CANCELLED, ReservationStatus.NOSHOW -> listOfNotNull(DetailAction.Restore, DetailAction.Delete.takeIf { canDelete })
    else -> buildList {
        val paid = hasCompletedPayment(reservation)
        if (!customerDeleted) add(DetailAction.Pay)
        if (paid && reservation.status != ReservationStatus.COMPLETED) add(DetailAction.Complete)
        if (!paid) addAll(listOf(DetailAction.Cancel, DetailAction.Noshow))
        if (!customerDeleted) add(DetailAction.Edit)
        if (canDelete) add(DetailAction.Delete)
    }
}

/** 웹 ReservationDetail canDelete — 서버도 매니저 이상만 받는다(`requireRole(session, 'manager')`). 게스트·직원은 없다. */
fun canDeleteReservation(role: String?): Boolean = role == "owner" || role == "manager"

/** 같은 번호의 같은 예약인지 — 손님·날짜·시작 시각. 번호는 서버가 바꾸거나 다른 기기가 먼저 쓸 수 있다. */
fun Reservation.sameBooking(other: Reservation): Boolean =
    customerId == other.customerId && date == other.date && startTime == other.startTime

/**
 * 웹 deleteReservation — 예약을 영구 삭제하고 결제에 쓴 적립금을 돌려준다(취소와 같은 계산).
 * 계정은 서버 DELETE 가 환급을 다시 계산해 돌려주고, [kr.co.takeaseat.app.data.ServerStore] 가 이 줄을 서버 줄로 바꾼다.
 */
fun deleteReservation(snapshot: LocalDbSnapshot, reservationId: Int, now: Instant = Instant.now()): LocalDbSnapshot {
    val before = snapshot.reservations.firstOrNull { it.id == reservationId } ?: return snapshot
    val refund = pointRefundOnCancel(before)
    return snapshot.copy(
        reservations = snapshot.reservations.filterNot { it.id == reservationId },
        history = snapshot.history.filterNot { it.reservationId == reservationId }, // 서버도 함께 지운다(cascade)
        customers = if (refund == 0) snapshot.customers else snapshot.customers.map { c ->
            if (c.id != before.customerId || c.deleted == true) c else refundPoints(c, refund, reservationId, now)
        },
    )
}

private fun historyEntry(before: Reservation, after: Reservation, now: Instant) =
    ReservationHistoryEntry(reservationId = before.id, before = before, after = after, timestamp = now.toString())

/**
 * 취소([ReservationStatus.CANCELLED]) 또는 노쇼. 취소면 결제를 비우고(웹 PATCH 와 같은 결과 — 남기면 되돌린 뒤 다시 취소할 때 또 돌려준다)
 * 결제에 쓴 적립금을 돌려준다(그 결제로 준 적립은 회수). 이력 한 줄을 남긴다.
 */
fun changeReservationStatus(snapshot: LocalDbSnapshot, reservationId: Int, status: String, now: Instant = Instant.now()): LocalDbSnapshot {
    val before = snapshot.reservations.firstOrNull { it.id == reservationId } ?: return snapshot
    val after = if (status == ReservationStatus.CANCELLED && before.status != ReservationStatus.CANCELLED) {
        before.copy(status = status, paymentEntries = emptyList(), paymentCompleted = false, paymentMethod = null, pointEarned = 0)
    } else {
        before.copy(status = status)
    }
    val refund = if (status == ReservationStatus.CANCELLED) pointRefundOnCancel(before) else 0
    return snapshot.copy(
        reservations = snapshot.reservations.map { if (it.id == reservationId) after else it },
        history = snapshot.history + historyEntry(before, after, now),
        customers = if (refund == 0) snapshot.customers else snapshot.customers.map { c ->
            if (c.id != before.customerId || c.deleted == true) c else refundPoints(c, refund, reservationId, now)
        },
    )
}

/** 웹 restoreReservation — 취소·노쇼를 진행으로 되돌린다(결제는 취소 때 비웠으니 그대로 빈 채). */
fun restoreReservation(snapshot: LocalDbSnapshot, reservationId: Int, now: Instant = Instant.now()): LocalDbSnapshot {
    val before = snapshot.reservations.firstOrNull { it.id == reservationId } ?: return snapshot
    val after = before.copy(status = ReservationStatus.ACTIVE)
    return snapshot.copy(
        reservations = snapshot.reservations.map { if (it.id == reservationId) after else it },
        history = snapshot.history + historyEntry(before, after, now),
    )
}

// 웹 refundPointsOnCancel + appendPointHistories: 잔액은 0 아래로 안 내려가고, 이력 잔액은 (이전 잔액 + 변화)
private fun refundPoints(customer: Customer, delta: Int, reservationId: Int, now: Instant): Customer {
    val balance = (customer.points ?: 0) + delta
    val entry = PointHistoryEntry(
        id = pointHistoryId(now, 0),
        type = "payment_adjust",
        delta = delta,
        balance = balance,
        description = if (delta > 0) "예약 취소 — 결제에 쓴 적립금 반환" else "예약 취소 — 결제 적립금 회수",
        createdAt = now.toString(),
        relatedReservationId = reservationId,
    )
    return customer.copy(points = maxOf(balance, 0), pointHistories = customer.pointHistories.orEmpty() + entry)
}
