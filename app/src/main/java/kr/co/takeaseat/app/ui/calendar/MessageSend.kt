package kr.co.takeaseat.app.ui.calendar

import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import kr.co.takeaseat.app.domain.NoticeVia
import kr.co.takeaseat.app.ui.components.ToastState
import kr.co.takeaseat.app.ui.components.ToastType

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

/**
 * 보내기 창·전날 안내 목록 공통: [via](copy·sms·kakao)로 글을 넘기고 결과를 토스트로 알린다. 실제로 쓴 길을 돌려준다(문자 앱이 없거나 카카오톡·공유 창이 안 열려 복사하면 copy).
 * 버튼을 누른 기록일 뿐 실제로 갔는지는 모른다. "보냈어요" 라고 단정하지 않는다.
 */
internal fun sendMessage(context: Context, toast: ToastState, via: String, tel: String, text: String, noticeLabel: String): String {
    val marked = " $noticeLabel 보냄 표시를 남겼어요."
    fun copied(message: String): String {
        copyMessage(context, text)
        toast.show(message + marked, if (via == NoticeVia.COPY) ToastType.Success else ToastType.Info)
        return NoticeVia.COPY
    }
    return when (via) {
        NoticeVia.SMS -> if (openSmsApp(context, tel, text)) {
            toast.show((if (tel.isNotEmpty()) "문자 앱을 열었어요." else "문자 앱을 열었어요. 받는 사람을 골라 주세요.") + marked, ToastType.Info)
            NoticeVia.SMS
        } else {
            copied("문자 앱이 없어 복사했어요. 붙여 넣어 주세요.")
        }
        NoticeVia.KAKAO -> when (shareToKakao(context, text)) {
            KakaoShareResult.Kakao -> NoticeVia.KAKAO.also { toast.show("카카오톡을 열었어요. 손님을 골라 주세요.$marked", ToastType.Info) }
            KakaoShareResult.Chooser -> NoticeVia.KAKAO.also { toast.show("카카오톡이 없어 공유 창을 열었어요.$marked", ToastType.Info) }
            KakaoShareResult.Failed -> copied("복사했어요. 카카오톡에 붙여 넣어 주세요.")
        }
        else -> copied("복사했어요.")
    }
}

private const val KAKAO_TALK_PACKAGE = "com.kakao.talk"
