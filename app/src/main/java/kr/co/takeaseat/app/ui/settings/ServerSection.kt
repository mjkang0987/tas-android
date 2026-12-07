package kr.co.takeaseat.app.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlinx.serialization.KSerializer
import kr.co.takeaseat.app.data.ApiError
import kr.co.takeaseat.app.data.GuestStore
import kr.co.takeaseat.app.data.ServerStore
import kr.co.takeaseat.app.ui.components.ToastState
import kr.co.takeaseat.app.ui.components.ToastType

/**
 * 스냅샷에 없는 계정 전용 설정 화면(회원권·쿠폰 등)의 서버 데이터 — 열 때 받고, 바꾼 뒤 다시 받는다(웹 fetchData).
 * 보내는 중엔 다른 요청을 막는다(연타로 두 번 처리 방지, 웹 useSingleFlight).
 */
class ServerSection<T>(
    private val store: ServerStore,
    private val path: String,
    private val serializer: KSerializer<T>,
    private val loadError: String,
    private val toast: ToastState,
    private val scope: CoroutineScope,
    initial: T,
) {
    var data by mutableStateOf(initial); private set
    var loading by mutableStateOf(true); private set
    var busy by mutableStateOf(false); private set

    suspend fun fetch() {
        try {
            data = GuestStore.json.decodeFromString(serializer, store.request(path, "GET"))
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            toast.show(loadError, ToastType.Error)
        } finally {
            loading = false
        }
    }

    // shortcut: 화면 범위에서 돌아 보내는 중 화면을 떠나면 요청은 끝나도 성공 토스트가 안 뜬다, 문제 되면 앱 범위 토스트로 옮긴다
    /** 보내고 성공하면 [onOk](응답 본문) 뒤 다시 받기. 실패 문구(서버 `{error}` 가 있으면 그것)는 [onError], 없으면 [fallback] 토스트. */
    fun send(path: String, method: String, body: String, fallback: String = "처리에 실패했습니다.", onError: ((String) -> Unit)? = null, onOk: (String) -> Unit) {
        if (busy) return
        busy = true
        scope.launch {
            try {
                onOk(store.request(path, method, body))
                fetch()
            } catch (e: Exception) {
                if (e is CancellationException) throw e
                val msg = (e as? ApiError.Server)?.serverMessage ?: fallback
                // 웹: 서버가 거절한 것만 칸 아래에, 네트워크 실패는 토스트
                if (onError != null && e !is ApiError.Transport) onError(msg) else toast.show(msg, ToastType.Error)
            } finally {
                busy = false
            }
        }
    }
}

@Composable
fun <T> rememberServerSection(store: ServerStore, path: String, serializer: KSerializer<T>, loadError: String, toast: ToastState, initial: T): ServerSection<T> {
    val scope = rememberCoroutineScope()
    val section = remember(store, path) { ServerSection(store, path, serializer, loadError, toast, scope, initial) }
    LaunchedEffect(section) { section.fetch() }
    return section
}
