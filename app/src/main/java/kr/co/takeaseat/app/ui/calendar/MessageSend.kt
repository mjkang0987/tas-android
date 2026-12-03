package kr.co.takeaseat.app.ui.calendar

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri

// 예약 안내 보내기 — 서버는 보내지 않는다. 사장님 폰의 문자·카카오톡을 열어 글을 넘긴다(웹 ReservationMessageLayer 의 안드로이드 쪽).

/** 글을 클립보드에 넣는다 */
internal fun copyMessage(context: Context, text: String) {
    val clipboard = context.getSystemService(ClipboardManager::class.java)
    clipboard.setPrimaryClip(ClipData.newPlainText("예약 안내", text))
}

/** 문자 앱을 번호·본문을 채워 연다. 번호가 없으면 받는 사람 없이 연다. 문자 앱이 없으면 false */
internal fun openSmsApp(context: Context, tel: String, body: String): Boolean {
    val intent = Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:" + tel.filter { it.isDigit() || it == '+' }))
        .putExtra("sms_body", body)
    return try {
        context.startActivity(intent)
        true
    } catch (_: ActivityNotFoundException) {
        false
    }
}

enum class KakaoShareResult { Kakao, Chooser, Failed }

/**
 * 카카오톡에 글을 넘긴다(키 없이 — Kakao SDK 를 쓰지 않는다). 카카오톡이 없으면 시스템 공유 창.
 * startActivity 는 패키지 가시성(<queries>)과 상관없이 동작해 따로 설치 여부를 묻지 않는다.
 */
internal fun shareToKakao(context: Context, body: String): KakaoShareResult {
    val send = Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, body)
    try {
        context.startActivity(Intent(send).setPackage(KAKAO_TALK_PACKAGE))
        return KakaoShareResult.Kakao
    } catch (_: ActivityNotFoundException) {
        // 카카오톡이 없다 — 공유 창으로
    }
    return try {
        context.startActivity(Intent.createChooser(send, "보낼 곳 고르기"))
        KakaoShareResult.Chooser
    } catch (_: ActivityNotFoundException) {
        KakaoShareResult.Failed
    }
}

private const val KAKAO_TALK_PACKAGE = "com.kakao.talk"
