package kr.co.takeaseat.app

import android.app.Activity
import android.content.Intent
import android.os.Bundle

/**
 * 로그인 콜백(`tasandroid://auth/callback`)만 받아 MainActivity 로 넘기고 바로 닫는 화면 없는 액티비티(AppAuth 방식).
 * MainActivity 를 singleTask 로 두면 로그인 중 홈 아이콘으로 돌아올 때 위에 떠 있던 Custom Tab 이 지워져 로그인이 끊긴다.
 * CLEAR_TOP: 같은 작업 안의 Custom Tab 을 닫고, SINGLE_TOP: 있던 MainActivity 가 onNewIntent 로 받는다.
 */
class AuthRedirectActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        startActivity(
            Intent(this, MainActivity::class.java)
                .setData(intent.data)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
        )
        finish()
    }
}
