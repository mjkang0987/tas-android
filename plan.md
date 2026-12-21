# plan.md — tas-android

> takeaseat(TAS) 안드로이드 클라이언트의 작업 소스오브트루스. 구조·현재 상태는 `README.md`, 규약은 `CLAUDE.md`.
> 백엔드·웹: `mjkang0987/tas`(로컬 `../hair_reservations`). iOS: `mjkang0987/tas-ios`(로컬 `../tas-ios`).
>
> _상태_ ⬜ 예정 · 🟡 진행 · ✅ 완료

---

## ✅ 완료(PR) · 스토어 글·데이터 보안 답안 다시 쓰기 (`claude/store-listing-update-30c028`, 문서만, 2026-12-18 요청)
- 왜: 프로덕션 첫 출시 준비. `store/listing.md` 가 "데이터는 이 기기에만, 웹 계정과 연결 안 됨"이라 적혀 있었는데 지금은 게스트 + 카카오·구글 로그인(웹 서버, 웹과 같은 데이터)이다.
- 한 것: `store/listing.md` 간단한·자세한 설명과 출시 노트를 지금 기능에 맞게(게스트·로그인·웹과 같이 쓰기, 타사 이름 뺌). `store/data-safety.md` 새로: 코드 근거를 붙인 데이터 흐름 조사, Play 데이터 보안 답안, 확인 필요, 웹 개인정보처리방침과의 어긋남.
- iOS 쪽 App Store 글·개인정보 라벨·심사 메모는 tas-ios `store/app-store-listing.md`(별도 PR).
- 콘솔 입력 없음, 앱 버전 그대로.

## ✅ 완료(PR) · 서버 모드 받는 중·실패 상태 (`claude/fix-load-states`, v0.21.1, 2026-12-17 PM 요청)
- 왜: 전체 점검에서 서버 모드가 받는 중이거나 받기 실패일 때 0·빈 화면·숨김을 보이는 곳을 찾았다. 웹 #369·#370 과 같은 규칙으로 맞춘다.
  받는 중은 0.3초 뒤 '불러오는 중...'(기존 `LoadingText`), 실패면 오류 + 네이티브 '다시 시도', 게스트는 그대로.
- 원인: `rememberServerQuery` 가 실패를 삼키고 null 을 돌려 받는 중과 실패가 같았다(매출은 실패하면 계속 돌았다).
  `rememberCustomerReservations` 는 처음 받기가 실패하면 받은 달 것만 돌려 노쇼·예약 내역·병합 수가 모자란 채로 보였다.
  주소록 건수는 받기 전·실패면 `orEmpty()` 로 '예약(0)'·'최근 서비스 -'. 연 보기는 받기 전·실패면 빈 칸. 예약 목록은 안 받은 달을 '예약이 없습니다.'로.
  예약 상세 '변경 이력 (n)' 은 받기 전·실패면 숨겨졌다.
- 고친 것: `Load`(Loading/Failed/Ready)와 다시 시도를 돌려주는 `ServerQuery`. 다시 받다 실패하면 전에 받은 값을 둔다(웹 resolveServerValue).
  고객 상세(노쇼·예약 내역·비슷한 고객), 병합 창, 주소록(펼친 행·건수 배지는 자리만 두고 숨김, 검색칸 아래 상태), 매출(+내려받기 토스트),
  연 보기(격자 위 상태), 예약 목록(`rememberMonthLoad`, 처음 받기 실패면 다시 받기도), 변경 이력, 담당자 삭제 예약 수.
- 새 컴포넌트(사용자 승인): `ui/components/LoadError.kt`, 웹 LoadError 이식. 위험색 문구 + 기존 `ActionButton`(DangerSoft) '다시 시도', 낭독기에 알림.
- 단위 테스트(`CustomerReservationsLoadingTest`): 받기 전 Loading · 첫 실패 Failed(전엔 받은 달 1건) · 다시 받다 실패면 전 값 · map · 목록의 달 판정 3개. 전체 334개 통과.
- 리뷰에서 고친 것: 일·주 보기에선 목록 달을 받지 않기. 다시 시도는 실패한 조회만(매출이 받은 쪽까지 다시 받았다), 목록 달 다시 시도의 전체 다시 받기는 처음 받기가 실패했을 때(차례 0)만.
- 검증(새 AVD TasLoadStates, Pixel 6 · android-37.2, 포트 5642, 실제 탭): PM 로컬 tas main(654f2a7, takeaseat_perf) + 로그인 프록시 :3110 앞에
  내 프록시 :3141 을 두고 경로별로 500·지연. 사장님 계정, DB 쓰기 없음(병합 창은 취소, 고객 수정은 취소).
  - 연 보기 `summary?year` 실패: 칸 비우고 '달별 예약을 불러오지 못했어요 + 다시 시도' → 다시 시도로 달별 건수·매출.
  - 월 보기 3월(`from=2026-03-01` 실패): 목록 머리 건수 없이 '예약을 불러오지 못했어요 + 다시 시도'(전엔 '예약이 없습니다.') → 불러오는 중 → 33건 · 960,000원.
  - 주소록 `customers/summary` 지연·실패: 검색칸 아래 불러오는 중 → 오류, 행은 (0) 배지 없이 같은 높이 → 다시 시도로 배지.
  - `customerId=` 실패: 펼친 행 '예약 내역을 불러오지 못했어요', 고객 상세 노쇼·예약 내역(제목 수 없음), 비슷한 고객 행마다, 병합 창 두 카드 → 다시 시도로 '예약 내역 (10)'·'10건'·마지막 방문 카드.
  - 예약 상세 `?id=` 실패: 변경 이력 자리에 오류 + 다시 시도.
  - 매출 `priorVisitsBefore` 지연·실패: 불러오는 중 → 오류(전엔 계속 돌았다), 내려받기는 오류 토스트, 다시 시도는 실패한 요청만 다시 → 총 매출.
  - 스크린샷 side-session-notes `android-load-states-shots`.
- 남은 것: 게스트 화면은 손으로 못 봄(새 데이터로 켜면 앱 약관 동의가 먼저라 동의를 누르지 않았다. 게스트 경로는 바꾸지 않았고 단위 테스트로 본다) · 0.3초 지연은 기기가 느려 화면으로는 못 셌다(단위 테스트) · 실기기.

## ✅ 완료(PR #74) · 게스트 알림 설정 이전 + 401 이면 로그아웃 (`claude/guest-alerts-401`, v0.21.0, 2026-12-17 PM 요청)
- 왜: plan 에 남은 것 두 가지. (1) 웹 #366 이 게스트 이전 `POST /api/migrate-local` 에 `noticeAlerts` 를 싣게 바뀌었다(서버는 매장 `noticeAlertsJson` 이 NULL 일 때만 채움).
  (2) 서버는 요청마다 DB 멤버십을 읽어 내보낸 직원·탈퇴한 사용자 토큰에 401 을 준다. iOS 와 같이 맞춘다(iOS 세션이 동시에 같은 작업).
- 원인 1: `GuestMigration.send` 본문에 `noticeAlerts` 가 없었다(10단계 때 "웹처럼 안 옮김"으로 둔 것).
- 원인 2: 쓰는 중 401 → `signOut` 연결은 있었지만 말없이 로그인 화면이었고, `onUnauthorized` 가 상태를 안 봐 로그인 화면에서 남은 토큰을 실은 코드 교환 401 도 다시 정리했다.
  시작 때 401(`loadSession`)은 토큰만 지우고 `onSignedOut` 을 안 불러 계정 캐시 파일(`account-db.json`)과 계정 알람이 다음 sync 까지 남았다.
  알림 수신기(화면 없음)의 401 은 Main 으로 넘긴 뒤 정리해, 그 사이 이전 매장 캐시로 안내 알림을 띄울 틈이 있었다.
- 고친 것:
  - 이전: 게스트 스냅샷 `noticeAlerts` 를 그대로 싣는다(웹과 같다, 안 고쳤으면 키 없음). 로그인 뒤 `ServerStore.refresh(force)` → 새 스냅샷 → `ReminderScheduler.sync` 서명(`notice@시각`)이 바뀌어 서버 값으로 알람을 다시 건다.
  - 401: `ApiClient` 가 실은 토큰을 `onUnauthorized(sent)` 로 넘긴다(토큰 없이 보낸 요청은 안 부름). `SessionStore.claimExpiry` 가 받은 스레드에서 바로 판단해 토큰을 지운다.
    로그인 화면(SignedOut)·게스트·이미 지움·다른 계정 토큰은 뺀다, 여러 요청이 한꺼번에 401 이어도 하나만. 그 뒤 Main 에서 `signOut`(계정 캐시 지움·이관 창 닫음·알람 다시·안내 알림 거둠) + 로그인 화면 오류 상자에 문구.
  - 시작 때 401·화면 없는 알림 수신기 401 도 같은 정리를 하되 문구 없이(iOS 와 같다). 로그인 직후 확인(`fromSignIn`) 401 은 전처럼 "로그인이 필요합니다.".
  - `ServerStore` 는 401 을 오류 토스트·첫 로드 실패로 띄우지 않는다(세션이 이유와 함께 처리), `loadFailed` 는 이미 로그아웃했으면 문구를 덮지 않는다.
  - 게스트 데이터: 건드리지 않는다. 이관 중 401 이면 `ApiError.Server` 가 아니라 `clearGuest` 안 불림, 다음 로그인에 다시.
- **문구(iOS 와 맞춤): "로그인이 만료됐어요. 다시 로그인해 주세요."** 웹에는 비슷한 문구가 없다(401 이면 말없이 /login). 앱은 로그인 화면 오류 상자(웹 StyledLoginError 자리, 기존 '불러오지 못함' 문구와 같은 자리)에 보인다: 로그인 화면엔 토스트 자리가 없다.
- 영향 파일: `data/ApiClient.kt`·`SessionStore.kt`·`ServerStore.kt`·`GuestMigration.kt`, 테스트 `GuestMigrationTest`·`UnauthorizedTest`(새), `app/build.gradle.kts`.
- 단위 테스트(처음 7개): 이전_요청_본문에_게스트_안내_알림_설정을_싣는다 · 안내_알림을_안_고친_게스트는_noticeAlerts_키를_보내지_않는다 ·
  401이면_여러_요청이_한꺼번에_받아도_로그아웃은_한_번(실제 `ApiClient` + 로컬 HTTP 서버) · 로그인_요청의_401은_로그아웃하지_않는다 · 시작_확인과_화면_없는_알림_수신기(Loading)의_401은_맡는다 ·
  다른_계정으로_바꾼_뒤_늦게_온_옛_토큰의_401은_지금_계정을_내보내지_않는다 · 만료_문구는_iOS_와_같다.
- 리뷰 1회: 알림 수신기(Loading) 401 이 로그아웃되지 않는 회귀 → 받은 스레드에서 토큰을 지우는 `claimExpiry` 로.
- 리뷰 2회: 쓰기 요청이 401 이고 로그아웃(clear)이 먼저 돌면 실패 뒤 지난 계정 스냅샷·캐시(`account-db.json`)를 다시 쓰던 것(원래 있던 틈, 401 처리로 매번 생김) → `ServerStore.call` 이 실패여도 epoch 가 바뀌었으면 `Abandoned`.
  시작 확인 중 다른 요청의 401 로 토큰이 지워졌으면 `loadSession` 이 SignedIn 으로 두지 않음.
- 리뷰 3회: 버그 없음. Guest 상태 테스트가 토큰이 달라 늘 false 이던 것을 같은 토큰으로, 새로 넣은 주석의 긴 하이픈 정리.
- iOS(tas-ios #108)와 맞춤: 문구·자리(로그인 화면 오류) 같고, 시작 확인 401 은 문구 없이(정리는 한다).
- 단위 테스트 9개 추가(전체 330): 위 7개 + 쓰기가_401이고_그사이_로그아웃했으면_지난_계정_스냅샷·캐시를_다시_쓰지_않는다(고침 없이 실패 확인) + 이관_요청이_401이면_게스트_데이터를_지우지_않는다.
- 검증(새 AVD TasAuth401, Pixel 6 · android-37.2, 포트 5630, 실제 탭):
  - 게스트: 설정 > 안내 메시지에서 전날 끔, 당일 아침 21:45 → 게스트 파일·알람(아침 21:45, 전날 취소).
  - 401 실서버(PM 로컬 tas main 0.79.3 :3012 + 로그인 프록시 :3100, 직원 계정 pmtest401staff): 로그인 → PM 이 준 한 줄로 로컬 `takeaseat_perf` 멤버십 삭제 → 다음 달로 넘김 →
    로그인 화면 "로그인이 만료됐어요. 다시 로그인해 주세요." · 토큰·`account-db.json` 지워짐. 멤버십은 PM 이 준 줄로 되돌림(DB 다른 쓰기 없음). 화면 녹화.
  - 시작 때 401(남은 목 서버 토큰으로 :3100 앱 켜기): 문구 없이 로그인 화면, `account-db.json` 지워짐.
  - 401 앞단 프록시(:3121 이 Bearer 요청에 401, 같은 직원 계정): 다음 달로 넘겨 달 예약 요청 1건이 401 → 바로 로그인 화면 "로그인이 만료됐어요. 다시 로그인해 주세요." ·
    토큰·`account-db.json` 지워짐 · 게스트 파일 그대로(예약 12건·알림 설정) · 알람이 계정 것(81줄)에서 게스트 것으로 다시(아침 21:45) · 앱 죽음 없음. 화면 녹화.
  - 이관(사장님 계정이 필요해 비밀값 없는 목 서버 :3122, 웹 서버 규칙 흉내 "NULL 일 때만 채움"):
    매장 값 NULL → 본문 `noticeAlerts={eve:{enabled:false,18:00},morning:{enabled:true,21:45}}` · 로그인 뒤 서버 모드 설정 화면이 같은 값 · 알람 아침 21:45.
    매장에 이미 값(전날 19:10·아침 07:20) → 게스트 값(전날 끔)은 무시되고 알람이 서버 값 19:10·07:20 으로.
  - 계정 로그아웃 뒤 알람은 하루 채우기 알람만 남음. 스크린샷 side-session-notes `android-guest-alerts-401-shots`.
- 남은 것: 실제 tas 서버로 이관은 못 봄(PM 계정은 직원이라 이관 대상이 아니다. 이관은 사장님만, 웹과 같다) ·
  409(이미 매장 있음) 확인 창 중 401 · 실기기.

## ✅ 완료(PR) · 작은 버그 묶음: 큰 글씨에서 카톡 버튼 잘림 (`claude/fix-kakao-btn-overlap-8962a2`, v0.20.1, 2026-12-16 PM 요청)
- 증상: 시스템 글자를 키우면 안내 보내기 시트의 "카카오톡으로 보내기" 버튼 글자가 잘린다. 360dp 폭은 1.3배에서 겨우 들어가고 1.5배에서 "카카오톡으로"까지만 보였다(더 좁은 폰은 1.3배에서도 잘림).
- 원인: 공통 `DetailSheet` 아래 버튼 줄이 `Row`. 넘치면 마지막 버튼이 좁아지고, 버튼 글자는 한 줄 고정이라 잘렸다.
- 고침: 그 줄을 `FlowRow`(오른쪽 정렬·간격 6 그대로)로. 안 들어가는 버튼은 통째로 다음 줄로, 글자 크기는 그대로. 들어갈 때는 전과 같다. 같은 시트를 쓰는 버튼 줄 16곳이 함께 고쳐진다(모두 `ActionButton`·`if` 뿐, `weight` 없음. 매출 상세의 요약 글 세로 가운데 맞춤도 그대로).
- 검증(새 AVD TasFix_Phone, 360dp, 게스트, 실제 탭) 3회: 1.3배는 한 줄 그대로 · 1.5배·2.0배는 카톡이 다음 줄에 다 보이고 눌러서 공유 창, 문자는 문자 앱 초안 · 매출 상세 시트 아래 줄 · 단위 테스트 통과.
- **겹침 안내는 웹과 같음(저장 시), 변경 없음.** 웹 `useReservationCreateForm.ts`·`ReservationDetail.tsx` 도 저장을 누를 때만 검사해 시간 칸 아래 "{이름} 예약(HH:MM~HH:MM)과 시간이 겹칩니다." 를 띄우고 저장을 막는다. 안드로이드도 같은 문구·자리·저장 막음.
- 범위 밖으로 본 것: 1.5배 이상에서 달력 머리 날짜("2026 / 12 /")도 잘린다(손대지 않음).

## ✅ 완료(PR) · 큰 글자 캘린더 날짜 잘림 + 고객 상세 숫자 깜빡임 (`claude/fix-header-date-customer-flash-30940b`, v0.20.2, 2026-12-16 PM 요청)
- 왜: Play 내부 테스트(0.20.1) 검증 중 PM이 찾았다. (1) 글자 1.5배·360dp에서 캘린더 맨 위 날짜가 '2026 / 12 /'까지만 보였다. (2) iOS(tas-ios #106)·웹에 있던 고객 상세 '(0)'·'(1)' 깜빡임이 안드로이드에도 있는지.
- 원인 1: 날짜 칸이 한 줄 고정(`maxLines = 1`) + `TextAutoSize`(최소 SmallFont). 1.3배는 글자가 작아지고, 1.5배부터는 최소 크기로도 안 들어가 잘렸다.
- 고친 것 1(`CalendarHeader.kt` `HeadingRow`): 날짜가 한 줄에 다 들어가면 그대로(오늘·‹ ›·날짜·+ 예약), 모자라면 버튼 줄 아래에 날짜만 온 폭 한 줄로 내린다. 글자는 줄이지 않는다.
  " / " 는 붙여 두고 " - " 에서만 줄이 바뀐다. 웹은 날짜 칸 안에서 두 줄로 접히는데, 안드로이드는 '2026 / 12 /'·'16'처럼 쪼개지지 않게 배치를 바꿨다.
  달라진 점: 1.0배에서도 해가 걸친 주('2026 / 12 - 2027 / 1')는 전엔 글자를 줄여 한 줄이었고 이제 날짜가 아래 줄로 내려간다.
- 원인 2(서버 모드에서 확인함): `rememberCustomerReservations` 가 `?customerId=` 응답 전엔 받아 둔 달 예약만 돌려줬다. 고객2900(12-15 예약)은 '예약 내역 (1)' → '(10)', 고객1629는 '(1)' → '(10)'. 노쇼 수·병합 창 예약 수·비슷한 고객 줄·고객 탭 펼친 행도 같은 값이었다.
- 고친 것 2: 서버 모드에서 처음 받기 전엔 그 고객 값이 null → 예약 내역·노쇼·병합 창 '예약'·비슷한 고객 줄·펼친 행에 "불러오는 중..."(매출 화면과 같은 글). 처음 받기가 실패하면 예전처럼 받은 달 것만(계속 돌지 않게), 받아 둔 목록은 실패로 지우지 않는다. 게스트는 그대로.
- 영향 파일: `ui/calendar/CalendarHeader.kt`, `ui/ServerQueries.kt`, `ui/customers/CustomerDetailSheet.kt`·`CustomerMergeSheet.kt`·`CustomersScreen.kt`, `app/build.gradle.kts`.
- 검증: 단위 테스트·디버그 빌드. 새 에뮬레이터(Small_Phone 720x1280 @320, 포트 5620) 실제 탭 — 게스트로 글자 1.0·1.3·1.5·2.0배 × 일·3일·주·월·년, 해가 걸친 주·3일(1.0·2.0배) 전후.
  로컬 서버(PM 프록시 :3100 → tas main dev, `takeaseat_perf`, default-store owner)에서 고객 상세 열기를 화면 녹화로 전후 비교, 펼친 행, 비슷한 고객 줄, 병합 창(병합은 누르지 않음). 데이터는 바꾸지 않았다(수정·병합 모두 취소).
  스크린샷 side-session-notes `android-header-date-customer-flash-shots`.
- **범위 추가(PM, 사용자 승인): 받는 중 표시 0.3초 늦추기.** 받기 전 처음 0.3초는 노쇼 값·예약 내역 목록·병합 창 '예약'·비슷한 고객 줄을 같은 높이로 비워 두고(제목은 '예약 내역', 숫자 없음),
  0.3초가 지나도 못 받았을 때만 '불러오는 중...'. 받으면 바로 값. `ServerQueries.kt` `delayedLoading`(Flow)·`rememberDelayedLoading`(화면) 하나를 네 곳이 같이 쓴다. `LoadingText` 는 alpha 0 + 낭독 지움으로 자리만 둔다.
- 단위 테스트(`CustomerReservationsLoadingTest`, 7개, `runTest` 가상 시간): 서버모드_받기전엔_받아둔달로_세지않고_null · 서버모드_받은뒤엔_전기간 · 서버모드_처음받기_실패면_받아둔달로 · 게스트는_스냅샷에서_바로 ·
  로딩_0점3초_전에_받으면_표시안함 · 로딩_0점3초_지나도_못받으면_표시 · 로딩_받으면_바로_숨김. 전체 321개 통과.
- 0.3초 검증: 빠른 응답(:3100 직접)은 비었다가 바로 '(10)', '불러오는 중' 안 보임. 느린 응답(호스트 프록시 :3101, `customerId=` 3초 지연)은 비움 → 0.3초 뒤 '불러오는 중...'.
  느린 녹화 중 로컬 서버(:3100)가 내려가 그 요청은 실패했고, 실패 때처럼 받은 달 값 '(1)'로 바뀌었다(계속 돌지 않음).
- 남은 것: 병합 창의 고치기 전 상태는 따로 녹화하지 않았다(같은 함수라 상세와 같은 원인) · 실기기 안 봄.

## ✅ 완료(PR) · 전날 안내 알림(안내 10단계) + 당일 아침 알림(12단계) (`claude/android-eve-alert`, v0.20.0, 2026-12-15 PM 요청)
- 왜: 무료 예약 안내 기획(tas `plan.md` 안 2·위험 5·7·결정 3·4) 10단계. 웹 9단계(tas #363 v0.78.0)가 전날 목록·배너·설정을 넣었다. 안드로이드는 기기 알림으로 띄운다.
- 기준(웹 읽기만): `features/messages/remindList.ts`(규칙·테스트), `NoticeListLayer.tsx`(목록), `MessageTemplateSection.tsx` `NoticeAlertsCard`(설정), `RemindBanner.tsx`·`NotificationCenter.tsx`(배너·종), `server/api/store.ts`(`noticeAlerts`).
- 규칙(웹 그대로 이식, `domain/RemindList.kt` 새 순수 파일):
  - 설정 `{eve:{enabled,time:"HH:mm"}, morning:{…}}`, 칸마다 틀리면 처음 값(켜짐 18:00 / 09:00). 서버 `GET/PATCH /api/store` `noticeAlerts`(PATCH 는 두 칸 통째), 게스트는 스냅샷 `noticeAlerts`(웹 게스트와 같은 키, 이관은 v0.21.0 부터 웹 #366 처럼 같이 보냄).
  - 대상: 그 날 `active`, 전화번호 숫자 있음, 네이버 아님, 지운 고객 아님, 시간순(보낸 것도 남는다). 진행 "N건 중 M건 보냄"(remind 표시 수). 알림 조건: 켜짐·설정 시각 이후·안 보낸 것 있음.
- 설정: 설정 > 안내 메시지 맨 위 "안내 알림" 카드(웹 카드와 같은 두 줄: 체크박스 + 시각 + 도움말). 시각은 기존 `TimeField`(시스템 시간 고르기), 체크박스는 기존 설정 화면과 같은 머티리얼 Checkbox 줄. 누른 결과 토스트(웹 문구).
  기기 알림이 꺼져 있으면 카드 안에 "알림이 꺼져 있어요 [기기 설정 열기]"(앱 알림 설정 화면). 돌아오면 다시 확인.
- 목록 화면 `ui/calendar/NoticeListSheet.kt`(새): 웹 `NoticeListLayer` 를 기존 `DetailSheet` 로. 앱에 하나(`ReservationMessageLayer` 옆), 날짜를 받는다(12단계 오늘). 열 때 그 날 달을 `ensureDates`.
  줄: 시간·손님·서비스, "보냄 ✓ 12/15 18:42 [보냄 취소]"(확인 창 `ConfirmSheet` → DELETE) 또는 "확정 안내도 안 보냄", 오른쪽 [문자][카톡]. 맨 위 "N건 중 M건 보냄" + 문자 한도·스팸 한 줄.
  보내기는 보내기 창의 문자·카톡 처리(토스트 문구·복사 대체·보냄 표시)를 `MessageSend.kt` 의 함수로 빼서 둘이 같이 쓴다(복붙하지 않게). 보낸 뒤 다음 줄 첫 버튼으로 포커스.
- 알림: `ReminderScheduler` 에 매일 설정 시각 한 번 정확한 알람(별도 액션, 서명에 시각 포함 → 설정·데이터 바뀌면 다시 걸고, 끄면 취소). 울릴 때 계정 매장은 서버에서 내일 예약을 다시 받아(못 받으면 캐시) 세고, 0건·모두 보냄이면 안 띄움.
  알림 채널은 "전날 안내 알림" 따로(기기 설정에서 이것만 끌 수 있게). 누르면 앱이 그 날 목록을 연다. 첫 알림 글에 "설정에서 끌 수 있어요". 울린 뒤 다음 날 것을 건다.
  재부팅·업데이트·시각 변경은 기존 `ReminderRestoreReceiver` → `sync(force)` 가 같이 건다. 로그아웃 때 `sync(force)` 로 지금 매장(게스트) 기준으로 다시 건다.
  권한 요청: 기존 첫 실행 한 번(`permissionAsked`) 그대로, 예약 알림을 꺼 둔 사람도 전날 알림이 기본 켜짐이라 묻는다.
- 배너·종(4번 판단): 웹과 같게 넣는다. 앱에도 달력 머리 알림 종 시트가 있어 구조가 같다. 달력 위 한 줄 "내일 예약 N건, 안내 보내기 ›"(설정 시각 이후, 안 보낸 것 있을 때, ✕ 는 그날 안 뜸, 처음 한 번 "설정에서 끌 수 있어요"),
  종 시트 '전체'에 "전날 안내" 칸(숫자·점엔 안 넣음). 기기 알림을 놓쳐도 앱을 열면 보인다.
- 영향 파일: `domain/RemindList.kt`(새)·`Models.kt`, `data/ServerStore.kt`·`SessionStore.kt`, `notify/ReminderScheduler.kt`, `MainActivity.kt`, `ui/calendar/NoticeListSheet.kt`(새)·`MessageSend.kt`·`ReservationMessageSheet.kt`·`CalendarScreen.kt`·`NotificationCenter.kt`, `ui/settings/MessageTemplateScreen.kt`, 테스트, `app/build.gradle.kts`.
- **범위 추가(2026-12-15 PM, 사용자 승인): 12단계 당일 아침 알림도 이 PR.** 설정 `morning` 시각에 매일 한 번 알람(전날과 같은 길, `NoticeAlertSlot`).
  대상: 오늘 `remindTargets` 중 전날 안내(remind) 안 보냈고 아직 시작 전인 예약(`morningPending`). 0건이면 안 띄움. 알림 "오늘 예약 중 안내 안 한 N건", 누르면 같은 목록을 오늘 날짜로.
  문구 종류는 일단 remind(웹 12단계 PR 이 나오면 PM 이 규칙·종류를 전해 준다). 채널은 "손님 안내 알림" 하나(`notice_alert`). 배너·종은 전날만(웹 9단계 그대로).
- 완료 기준: 단위 테스트(규칙·설정 읽기·다음 알람 시각)·빌드, 에뮬레이터에서 설정 저장(게스트·로컬 서버 `takeaseat_perf`), 시각을 가까이 바꿔 알림이 실제로 뜨고 누르면 목록, 문자·카톡·보냄 취소, 리뷰·검증 3회, PR(머지는 PM).
- **12단계 웹 규칙 반영(tas #365, PM 전달)**: 대상 `morningTargets` = 오늘 `remindTargets` 중 시작 시각 > 지금 'HH:MM'(10:00 예약은 09:59까지). N = 그중 remind 안 보낸 수.
  문구 "오늘 예약 중 안내 안 한 N건, 안내 보내기 ›"(기기 알림은 › 뺌). 오늘 목록은 시작 전 예약만 + "오늘 예약이라 글의 '내일'은 '오늘'로 바꿔 채워요."
  글은 remind 틀에서 예약 날짜가 오늘이면 값 채우기 전 '내일'→'오늘'(`remindTextForDay`), 예약 상세 보내기 창의 전날 안내도 같다. 보냄 기록은 remind 그대로.
  달력 위 아침 배너(닫음은 전날 것과 따로)·알림 종 '당일 아침 안내' 칸을 '전날 안내' 위에(웹과 같다).
- 결과: 단위 테스트 314개·디버그 빌드 통과. 리뷰·검증 3회에서 고친 것: 게스트 파일의 설정을 JSON 그대로(틀린 값이 매장 전체를 지우지 않게) · 배너·종 줄 48dp · 줄 key · 로그아웃 때 떠 있는 알림 거두기 ·
  세는 사이 로그아웃이면 안 띄움 · 게스트 로그아웃 때 알람 다시 맞추기(전엔 지운 예약 알람이 남았다)·빈 게스트엔 안내 알람 없음 · 계정 매장 첫 로드 실패면 안내 알람 없음.
- 에뮬레이터 실제 탭(Small_Phone, 게스트 + 로컬 `next dev` tas main 0.78.0 + `takeaseat_perf`, 서명 code 딥링크 로그인): 첫 실행 권한 묻기, 꺼짐 줄·기기 설정 열기, 켜기·시각 토스트,
  서버 PATCH(DB 확인), 전날·아침 알람이 실제로 울림(계정은 울릴 때 서버에서 그 날 예약을 다시 받음), 누르면 그 날 목록, 문자(초안까지, 보내진 않음)·카톡 공유 → 보냄 POST·DB, 보냄 취소 확인 창 → DELETE,
  배너(✕ 그날 안 뜸)·종 두 칸, 아침 0건이면 안 뜸, 오늘 목록은 시작 전만·글 '오늘', 로그아웃·첫 로드 실패 때 알람 없음. DB 는 되돌림(설정 NULL, 보냄 표시 0건).
  스크린샷 side-session-notes `android-eve-alert-shots`.
- 남은 것(확인 못 함·알고 둔 것): 실제 기기 Doze(23:5x 시각이 자정을 넘기면 그날 건너뜀, 네트워크 8초) · 알람이 세는 고객은 캐시(새 고객 예약은 다음 동기화 뒤) · 화면 회전 때 목록 닫힘(보내기 창과 같다) ·
  예약 상세 보내기 창의 '오늘' 바꿈은 단위 테스트만(기기에서 안 눌러 봄) · 알림이 여러 개면 시스템이 TAS 알림을 묶어, 묶음 줄을 누르면 목록이 아니라 앱만 열린다(펼쳐서 누르면 목록) · 카카오톡 앱이 없어 공유 창 경로만.

## ✅ 완료(PR) · 안내 보냄 표시(noticeSent) (`claude/android-notice-sent`, v0.19.0, 2026-12-15 PM 요청)
- 왜: 무료 예약 안내 계획 8단계. 웹 0.77.0(tas #361)이 보내기 창 버튼 누른 기록을 `Reservation.noticeSentJson` 에 남기고 상세에 보인다. 두 앱도 같은 API로 기록·표시. 9단계 이후 '아직 안 보낸 손님' 거르기에 쓰인다.
- 계약(웹 `features/messages/noticeSent.ts`·`server/api/reservations-notice.ts`, 읽기만): 예약 `noticeSent?: {confirm|change|cancel|remind: {at, via: sms|kakao|copy}}`, 없으면 키 없음.
  `POST /api/reservations/notice {id, kind, via}` · `DELETE {id, kind}` → `{noticeSent}`(남은 전체, 없으면 null). 예약 PUT 은 이 칸을 쓰지 않는다.
- 규칙:
  - 모델: `Reservation.noticeSent: Map<String, NoticeSentEntry>?`(키·via 모두 문자열) — 앱이 모르는 종류·길도 그대로 남는다(5단계 원칙).
  - 기록: 보내기 창 복사(copy)·문자(sms, 문자 앱이 없어 복사하면 copy)·카카오톡(kakao, 실패해 복사하면 copy). 토스트에 "… {확정 안내} 보냄 표시를 남겼어요." 를 붙인다.
    서버: `TasStore.setNoticeSent` → 보내기 잠금 안에서 POST/DELETE, 응답값으로 그 예약 `noticeSent` 를 바꾼다(확인 상태·화면 둘 다). 실패는 "보냄 표시를 저장하지 못했어요. 다시 시도해 주세요." 토스트만, 보내기는 막지 않는다.
    게스트: 기기 시각으로 스냅샷에 바로 쓴다(웹 게스트와 같은 모양, migrate-local 이 옮긴다).
  - 상세: 웹 `noticeLines` 이식. 기록된 종류는 모두, 기록이 없어도 다가오는 활성·비네이버 예약은 확정·전날 안내 "아직 안 보냄". '손님에게 안내 보내기' 버튼 아래. 줄이 좁으면 '보냄 취소'가 다음 줄로.
  - 되돌리기: '보냄 취소' → 확인 창(기존 `ConfirmSheet`) "보냄 표시를 지울까요?" → DELETE → "… 보냄 표시를 지웠어요." / 실패 토스트.
  - 날짜·시간을 바꿔도 표시는 남는다(수정은 `copy()` 라 그대로). 예약 diff 비교에서 `noticeSent` 는 빼서 예약 PUT 이 나가지 않게.
- 영향 파일: `domain/Models.kt`, `domain/NoticeSent.kt`(새, 순수 함수), `data/TasStore.kt`·`ServerStore.kt`, `ui/calendar/ReservationMessageSheet.kt`·`ReservationDetailView.kt`·`ReservationDetailSheet.kt`, 테스트, `app/build.gradle.kts`.
- 완료 기준: 단위 테스트·빌드, 에뮬레이터(게스트 + 로컬 서버) 기록·표시·되돌리기, 다크·글씨 1.3/2.0배, 코드리뷰·검증 3회, PR(머지는 PM).
- 단위 테스트 304개·디버그 빌드 통과. 리뷰 3회에서 고친 것: 저장 전 새 예약(음수 번호)은 먼저 보내 서버 번호로(다시 쓰이는 임시 번호는 누른 뒤 처음 저장된 것만) · 로그아웃 뒤엔 보내지 않기 · 목록 TalkBack 멈춤 빼기.
- 에뮬레이터 실제 탭(Small_Phone 360dp, 로컬 `next dev` tas main 0.77.0 + `takeaseat_perf`, 서명 code 딥링크 로그인): 복사·문자·카카오톡 → DB copy/sms/kakao, 재시작 뒤 서버 값,
  보냄 취소 DELETE, 시간 10:00→19:00 변경은 PUT 한 번·표시 유지, 다크·1.3/2.0배(2.0에서 보냄 취소 다음 줄), 게스트 기록·재시작 유지·되돌리기, 완료·취소 예약 빈 줄 없음.
  DB 는 되돌림(표시 0건, 시간·이력 원래대로). 스크린샷 side-session-notes `android-notice-sent-shots`.
- 웹과 다르게 둔 것: 표시는 서버 응답 뒤에 바뀐다(웹은 먼저 바꾸고 실패면 되돌림) · 카카오톡이 없어 공유 창이 열리면 무엇을 골랐는지 몰라 kakao 로 남긴다.
- 남은 것: 저장 실패 때 "…남겼어요." 토스트 뒤에 실패 토스트가 따로 뜬다(웹과 같다).

## ✅ 완료(PR) · 안내 문구 '전날 안내'(remind) (`claude/android-message-remind`, v0.18.0, 2026-12-14 PM 요청)
- 왜: 무료 예약 안내 계획 6단계. 웹 0.75.0(tas #357)이 '전날 안내'(remind) 종류를 더했다. 두 앱 설정·보내기 창에 같은 종류.
- 규칙(웹 `features/messages/template.ts` 그대로): `MessageKind.REMIND("remind", "전날 안내")` 맨 끝, 기본 문구 웹과 글자까지 같다. 값 빈 줄 빼기는 다른 종류와 같다.
  자동 제안 없음(`offerReservationMessage` 에서 REMIND 는 그냥 돌아간다, 자동으로 고르는 곳은 확정·변경·취소만 돌려준다). 보내기 창 종류 탭에서 고를 때만.
- 설정 > 안내 메시지는 `MessageKind.entries` 를 도는 기존 카드라 카드가 하나 는다. 고치기·되돌리기·서버 PATCH·게스트 저장은 같은 함수.
- 모르는 키 보존(v0.15.1) 테스트는 이제 아는 키가 된 remind 대신 `thanks` 로 바꿨다.
- 보내기 창 탭 4칸: 360dp 기본·1.3·1.5배 글씨는 한 줄로 맞고, 2배에선 잘려서 `SegmentedTabs(wrap = true)` 로 띄어쓰기에서 두 줄로 내린다(보내기 창만, 다른 탭은 그대로).
- 영향 파일: `domain/MessageTemplate.kt`·`Models.kt`(주석), `ui/calendar/ReservationMessageSheet.kt`·`CalendarHeader.kt`, `ui/settings/MessageTemplateScreen.kt`(주석), 테스트, `app/build.gradle.kts`.
- 완료 기준: 단위 테스트·빌드, 에뮬레이터에서 설정 고쳐 저장 → 보내기 창 반영, 되돌리기, 게스트 저장, 서버 저장 실제 탭, 코드리뷰·검증 3회, PR(머지는 PM).
- 단위 테스트 290개·디버그 빌드 통과. 코드리뷰 3회(별도 리뷰 지적: 두 줄일 때 칸 높이 어긋남 → `IntrinsicSize.Min` 으로 맞춤).
- 에뮬레이터 실제 탭(Small_Phone 360dp): 게스트 저장 → 앱 다시 켠 뒤 보내기 창 반영 → 되돌리기(게스트 파일 `{}`).
  로컬 `next dev`(tas main 0.75.0, `takeaseat_perf`) 로그인 뒤 저장 `PATCH /api/store` → DB `remind` 들어감 → 보내기 창 반영 → 되돌리기 뒤 DB `null`(원래 값).
- 남은 것(별건): 글씨 1.3배 이상에서 보내기 창 '카카오톡으로 보내기' 버튼 글자 잘림(이번 변경 전부터).

## ✅ 완료(PR) · 예약을 달 단위로 불러오기 (`claude/android-month-load`, v0.17.0, 2026-12-14 PM 요청)
- 왜: 웹 '달 단위 불러오기' 기획(tas `plan.md`) 10단계. 앱은 `ServerStore.load()` 가 무파라미터 `GET /api/reservations` 로 예약 전부+이력 전부를 받았다.
  11단계(서버 전체 응답 제거)가 "앱 어디에도 무파라미터 호출이 없다"를 전제로 한다. 이식 기준은 웹 9단계(tas #355 `calendarStore.ts`).
- 서버(tas main, 운영 배포, 변경 없음): `GET /api/reservations?from=&to=`(이력 없음) · `?id=`(예약+이력, 없으면 404) · `?customerId=`,
  `GET /api/reservations/summary?year=[&assigneeId=]` · `?priorVisitsBefore=&to=&mode=[&assigneeId=]` · `?assigneeReservationCount=`,
  `GET /api/customers/summary`(고객별 건수·최근 시술). `GET /api/customers` 의 `firstVisitDate` 는 서버가 예약으로 계산한다.
- 규칙(웹과 같다):
  - 서버 모드 스냅샷의 예약은 받은 달만. 받은 달은 그 달 예약을 서버 값으로 통째로 갈아끼우고, 아직 못 보낸 변경은 그 위에 다시(지금 `ServerStore` 방식).
  - 달력: 보이는 달(일·월=그 달, 주·3일=걸친 달, 월·연 아래 목록의 달) ±1 + 오늘 달. 받은 달은 다시 안 받는다. 이어진 달은 한 요청.
    앱만 더하는 것: 오늘~7일 뒤가 걸친 달도 늘 받는다(예약 알림이 7일 창을 스냅샷에서 고른다 — `ReminderScheduler` 는 그대로).
  - 재조회(앱 복귀·동기화 뒤·병합 뒤·요청 처리 뒤): 받은 달을 비우고 보이는 달만.
  - 새 예약 저장·예약 날짜 수정은 그 날의 달을 먼저 받은 뒤 겹침 검사. 못 받으면 저장하지 않고 "그 날 예약을 불러오지 못했습니다…"(웹 문구).
  - 맵에 없는 예약을 열면(알림·적립금 이력·요청) `?id=` 로 날짜를 알아 그 달을 받은 뒤 연다. 상세의 변경 이력은 열 때 `?id=` 로.
  - 고객 상세·펼친 고객 행·병합 창: `?customerId=` 로 받아 받은 달 값으로 덮어 보인다. 고객 목록 건수·최근 시술: `/api/customers/summary`.
  - 매출: `?from=&to=` + `priorVisitsBefore`(신규/재방문), 화면 안에서만 들고 있다. 연 보기 달별 건수·매출: `summary?year=`. 담당자 삭제 확인 건수: 서버 건수.
  - 서비스 수정의 '예정 예약 반영': 서버 모드는 `from=오늘` 로 받아 같은 함수로 계산해 일괄 PUT(웹 8단계와 같다).
  - "신규" 배지 첫 방문일: 서버 값과 받은 달로 센 값 중 이른 것. 예약을 바꿀 때 첫 방문일을 고객 PUT 으로 써 넣던 것은 뺀다(서버가 계산).
  - 서버 조회 결과는 쓰기가 서버에 들어간 뒤·재조회 뒤 다시 받는다(`ServerStore.version`).
  - 게스트는 그대로 전체(기기 파일). 서버 스냅샷은 계정 캐시 파일에만 쓰고 게스트 파일로 가는 길이 없다 — 테스트로 고정.
- 영향 파일: `data/ServerStore.kt`·`TasStore.kt`, `domain/MonthLoad.kt`(새, 순수 함수), `ui/ServerQueries.kt`(새, 서버 조회를 화면에 묶는 remember 함수 — 그림 부품 아님),
  `ui/DetailStack.kt`, `ui/calendar/CalendarScreen.kt`·`YearView.kt`·`ReservationCreateSheet.kt`·`ReservationDetailSheet.kt`, `ui/customers/CustomersScreen.kt`·`CustomerDetailSheet.kt`·`CustomerMergeSheet.kt`,
  `ui/revenue/RevenueScreen.kt`, `ui/settings/AssigneeManageScreen.kt`·`ServiceManageScreen.kt`·`PointManageScreen.kt`, `domain/Revenue.kt`, `app/build.gradle.kts`, 테스트.
- 완료 기준: 무파라미터 호출 grep 0, 단위 테스트·빌드, 에뮬레이터 + 로컬 웹 서버(`takeaseat_perf`)로 달 넘기기·주 경계·다른 달 겹침·고객 상세·매출·게스트 실제 탭, 첫 로드 요청 수·크기 전후, 코드리뷰·검증 3회, PR(머지는 PM).
- 단위 테스트 289개·디버그 빌드 통과.
- 측정(로컬 `next dev`, `takeaseat_perf` default-store 예약 30,074건·고객 3,020명, 데워진 뒤 중앙값):
  예약 첫 로드 전 `GET /api/reservations` 9,856,167B(gzip 291KB)·약 1.1초 → 후 `?from=2026-11-01&to=2027-01-31`(1,555건) 419,968B(gzip 14KB)·약 0.18초.
  첫 로드 요청 수는 전후 5개 그대로(11~1월이 이어져 한 요청). 고객 목록 1.73MB 는 그대로.
- 에뮬레이터 실제 탭(Small_Phone + 로컬 서버, 로그는 서버 로그로 확인): 첫 로드에 무파라미터 호출 없음 · 월 보기 1→2→3월은 안 받은 2·3월만, 돌아가면 0 ·
  주 11/29~12/5 경계 두 달 모두 보임(10월만 더 받음) · 11월 예약을 6월로 옮기면 6월을 먼저 받고 "…과 시간이 겹칩니다" · 상세 열 때 `?id=` ·
  앱 복귀 재조회는 보이는 달만 한 요청 · 고객 목록 `/api/customers/summary`, 펼침 `?customerId=`(받은 달 밖 6·9월 완료 보임) ·
  매출 `?from=&to=` + `priorVisitsBefore`(DB 합계와 같음) · 연 보기 `summary?year=`(DB 와 같음) · 게스트는 서버 호출 0, 게스트 파일에 서버 데이터 없음. DB 쓰기 없음.
  스크린샷: side-session-notes `android-month-load-shots`.
- 리뷰 3회에서 고친 것: 재조회가 못 보낸 변경의 달을 빼먹음 · 서비스 저장 실패 뒤 반영 · 임시 번호 충돌(음수로) · 받은 달인데 없는 예약 · 매출·연 보기 모자란 숫자(불러오는 중) ·
  재조회에 열린 상세 닫힘 · 새 예약 저장 응답 전 한 수정·취소가 서버 번호로 바뀌며 버려지던 것(남은 변경을 번호 바꿔 적용, 그 사이 지운 뒤 다시 만든 예약은 옛 서버 번호를 물려받지 않게) · 임시 번호로 서버 조회.
- 남은 것(웹과 같거나 드묾): 겹침 검사와 달 받기 사이 좁은 틈 · 오프라인으로 시작하면 생성·날짜 수정 불가 · 달 받기 실패 토스트 반복 ·
  이력 조회 실패는 빈 이력 · 매출 조회 실패는 다음 차례까지 불러오는 중 · 가장 이른 예약을 취소해도 '신규' 판정은 다음 재조회까지 서버 첫 방문일 ·
  삭제와 단건 조회가 겹치면 지운 예약이 다시 보일 수 있음 · 연 보기 진입 때 요약 요청이 두 번 갈 때가 있음(작은 응답) ·
  새 예약 상세를 열어 둔 채 저장 응답이 오면 상세가 닫힘(전에도 닫혔다, 회귀 아님).

## ✅ 완료(PR) · 캘린더 위 네이버 예약 '지금 동기화' 버튼 + 머리 줄 아이콘 24dp (`claude/android-naver-sync`, v0.16.0, 2026-12-14 PM 요청)
- 왜: 앱엔 네이버 동기화가 없어 앱만 쓰면 네이버 예약이 안 들어온다(웹은 로그인·정시 자동 + 설정 '지금 동기화'). iOS 도 같은 작업을 따로 한다.
- 자리(사용자 결정 12-14): 캘린더 머리 알림 종 왼쪽. 네이버(Gmail) 연동한 매장의 오너에게만 보인다. 게스트·멤버는 상태도 안 부른다. 웹엔 머리에 없는 버튼이다(사용자가 정한 예외).
- 서버(tas main, 변경 없음, 둘 다 오너만·Bearer): `GET /api/gmail/status` → `{connected, email}`, `POST /api/naver-booking-sync` → `{error?, synced[], cancelled[], skipped[], errors[]}`.
- 연결 상태는 캘린더에 들어올 때(로그인 직후 첫 화면 포함) 한 번 받아 `ServerStore` 에 둔다. 못 받으면 다음에 들어올 때 다시, 로그아웃하면 지운다. 동기화가 `gmail_not_connected` 면 버튼을 숨긴다.
- 누르면 버튼 자리에 도는 표시 → 결과 토스트. 도는 중 표시는 `ServerStore.naverSyncing` 이라 회전·탭 이동으로 화면이 다시 만들어져도 두 번 보내지 않는다(서버는 겹쳐 돌면 번호가 부딪친다).
  바뀐 게 있으면 매장 잠금 안에서 다시 받은 뒤 알린다. 결과는 `notices`(성공)·`errors`(실패) 로 보내 화면이 다시 만들어져도 토스트가 남는다. 로그아웃하면 그 전 결과는 버린다.
  문구: "새 예약 N건·취소 N건 받았어요." / "새 예약이 없어요." / "Gmail 연동이 만료됐어요. 웹 설정에서 다시 연결해 주세요." / 끊김 / 메일 일부 못 읽음 / 네트워크·서버 실패.
- 머리 줄 아이콘(PM 12-14, 사용자 "종 같은 버튼 이미지가 작다"): 종·돋보기·동기화·‹ ›·넓은 화면 메뉴 펼치기 그림을 `TasSizes.HeaderIcon`(24) 하나로. 누르는 자리 48 그대로.
  날짜 옆 펼침 화살표(16)·탭바·'+ 예약' 알약은 그대로. 고객·설정·매출 머리(폰)엔 아이콘 버튼이 없어 바뀐 게 없다.
- 종 배지·점(PM 12-14, 사용자 "알림 개수 배지 크기도 조정"): 숫자 배지 원 18·글자 11 굵게, 넓어지면 알약. '곧 시작' 점 8 → 10. 종 전용(다른 곳에서 안 씀).
  상한은 웹(`NotificationCenter.tsx` `count > 9 ? '9+'`)과 같게 9+ 로 두었다. PM 확인(12-14): 9+ 그대로, 99+ 는 브리프 실수. 20 까지 허용됐지만 18 도 이미 종 오른쪽 어깨를 덮어 18 로 두었다.
- 부품: 종·돋보기·동기화가 같은 겉모양이라 `HeaderIconButton`(CalendarHeader.kt) 하나로 모았다. 동기화 버튼은 그 위에 도는 표시만 더한 얇은 래퍼.
  넓은 화면 한 줄 기준 `ONE_ROW_MIN` 600 → 640(동기화 버튼 48 몫).
- 영향 파일: `domain/NaverSync.kt`(새), `data/ServerStore.kt`, `ui/calendar/CalendarHeader.kt`·`CalendarScreen.kt`·`CustomerSearch.kt`·`NotificationCenter.kt`, `ui/nav/AsideMenu.kt`, `ui/theme/TasTokens.kt`, `app/build.gradle.kts`, 테스트.
- 검증: 코드리뷰 3회(독립 에이전트) · 단위 테스트(결과 → 문구, 노출 조건, 한 번만 묻기, 다시 받기, 중복 누름, 로그아웃 뒤 결과 버림, 네트워크 실패) ·
  에뮬레이터 Small_Phone + 목 서버(로컬, 운영 호출 없음) 실제 탭: 오너 버튼 보임 → 누름 → 도는 표시·두 번 눌러도 POST 한 번 → "새 예약 1건·취소 1건 받았어요" → 다시 받아 14:00 예약 생김 ·
  "새 예약이 없어요" · 만료 · 서버 500 · 끊김 → 버튼 사라짐 · 멤버(staff) 버튼 없고 상태 호출도 없음 · 게스트 버튼 없음 · 24dp 전후·어두운 화면·넓은 화면.
  스크린샷: side-session-notes `android-naver-sync-shots`.
- 못 본 것: 진짜 서버·Gmail 로 동기화(운영 호출 금지라 목 응답만), TalkBack 낭독, 회전 중 동기화(코드·리뷰로만).
  '전' 캡처는 에뮬레이터 화면 밀도가 '후'와 다르다(중간에 밀도를 기본값으로 되돌렸다).
- 남은 것: 같은 계정으로 로그아웃·재로그인을 동기화 도중에 하면 서버에서 두 번 돌 수 있다(드묾). 동기화가 30초(앱 읽기 제한)를 넘기면 네트워크 오류로 보이지만 서버는 끝까지 한다.

## ✅ 완료(PR) · 안내 문구 틀: 앱이 모르는 종류 보존 (`claude/android-template-keep-unknown`, v0.15.1, 2026-12-11 PM 요청)
- '예약 안내 무료 유지' 기획 5단계. 6단계에서 웹에 새 종류 `remind`(전날 안내)가 생기기 전에 배포해야 한다.
  서버 `PATCH /api/store {messageTemplates}` 는 통째로 덮어써서, 옛 앱이 아는 종류만 남겨 보내면 웹에서 고친 `remind` 가 지워졌다.
- `saveMessageTemplate` 이 모르는 키를 값 그대로 남기고, 아는 종류(확정·변경·취소)만 `parseMessageTemplates` 로 정리해 합친다. 화면·보내기 창은 그대로 아는 종류만.
- 서버에서 받을 때(`ServerStore`)·캐시·게스트 파일·게스트 이관은 원래 맵을 그대로 다뤄 따로 고칠 곳이 없었다(리뷰로 확인).
- 검증: 단위 테스트(모르는 키 보존·기본 문구면 빠짐·PATCH 본문에 실림) 전체 통과, 코드리뷰 3회, 에뮬레이터 Small_Phone(5600) 게스트:
  저장 파일에 `remind` 를 넣고 확정 문구 저장 → 둘 다 남음, 기본 문구로 되돌리기 → `remind` 만 남음. 스크린샷: side-session-notes `android-template-keep-unknown-shots`.
- 못 본 것: 로그인 상태 실서버 왕복(단위 테스트로 PATCH 본문만 확인).
- 남은 위험(원래 있던 것): 모르는 키의 값이 문자열이 아니면(객체·null) 서버 응답 해석이 통째로 실패한다. 앱이 읽은 뒤 웹에서 고친 문구는 앱 저장이 덮는다(맵 통째 덮어쓰기).

## ✅ 완료(PR) · 새 예약 저장 직후 '안내 보내기' 제안 (`claude/android-create-confirm-offer`, v0.15.0, 2026-12-10 PM 요청)
- '예약 안내 무료 유지' 기획(tas PR #338 plan.md) 3단계. 웹 #346(v0.70.0)과 같은 규칙: 새 예약을 저장하면 "예약을 저장했어요 [안내 보내기]" 토스트(8초), 버튼은 확정 문구가 채워진 보내기 창.
- 판정 `domain/MessageTemplate.kt` `shouldOfferConfirmOnCreate` — 번호 없음·지난 날짜(오늘 기준, 저장한 때의 오늘)·네이버 예약·확정 전 상태·지운 고객은 권하지 않는다.
- 저장 확정 `TasStore.addReservation(transform, onSaved)` — 게스트는 바로, 계정은 POST 가 성공한 뒤 서버 번호로(`ServerStore.drain`·`push(saved=)`, 한 묶음의 새 예약이 서버 번호에 밀려 비켜 가도 제 번호로).
  POST 실패면, 또 뒤 단계 실패 뒤 다시 받기까지 실패하면 권하지 않는다. 서버에서 아직 못 받은 상태(오프라인 시작)에서 만든 예약은 나중에 보내져도 권하지 않는다(웹은 그 자리 POST 가 실패).
- `offerReservationMessage` 에 문구 인자와 '그 사이 취소됐으면 확정·변경 안내를 안 권함'(웹과 같다)을 더했다. 새 창·새 설정 없음.
- 검증: 코드리뷰 3회(독립 에이전트) · 단위 테스트(판정·서버 번호·실패·묶음 충돌·받기 전) · 에뮬레이터 Okche_Test(5590) 게스트 실제 탭:
  새 고객 저장 → 토스트 → 확정 글 창 · 번호 없는 고객(시험용으로 넣음) 저장 → 토스트 없음 · 어제 날짜 저장 → 토스트 없음(어제 칸에 저장됨) ·
  기존 고객 내일·오늘 저장 → 토스트 → 창. 스크린샷: side-session-notes `android-create-offer-shots`.
- 못 본 것: 로그인 상태 실기기(테스트 로그인 code 를 만들 서버 비밀값 읽기가 권한에서 막힘 — 단위 테스트로만), TalkBack 낭독.
  한 번은 저장 뒤 캡처에 토스트가 없었다(호스트 부하로 메인 스레드 2.6초 멈춘 때). 같은 조건 재현에선 떴다 — 캡처가 8초를 놓친 것으로 보지만 확증은 없다.
- 남은 것(원래 있던 것): 계정에서 새 예약 POST 를 기다리는 사이 그 예약을 상세에서 고치면, 고친 변경이 화면 번호로 적혀 서버 번호로 바뀐 뒤 사라진다(웹은 번호를 옮긴다).
  POST 를 기다리는 사이 화면 회전으로 액티비티가 다시 만들어지면 토스트가 옛 상태에 들어가 안 보일 수 있다.

## ✅ 완료(PR) · 계정: SNS 연동·멤버 관리·별명 수정 (`claude/android-account-features`, 2026-12-08 PM 요청)
- 서버(tas main, 운영 배포됨)는 세 기능 모두 Bearer 를 받는다: `/api/account/linked·unlink·link·link-confirm`, `/api/user/nickname`, `/api/members`, `/api/invites`. 서버 변경 없음.
- 화면 구성은 웹·iOS 와 같다: 설정 메뉴에 'SNS 연동'·'멤버 관리'(오너만, `settingsMenu` 차례: 담당자 관리 뒤 · 계정 관리 앞), 별명 수정은 계정 관리 '사용 상태' 카드 안.
- SNS 연결: verifier(32바이트 base64url) → `POST /api/account/link {provider, app:android, challenge}` → 받은 주소를 Custom Tabs 로 →
  `tasandroid://auth/callback?link_result=…`(실패 `error=link_failed·link_expired`) → `POST /api/account/link-confirm {result, verifier}`. 409 는 '이미 다른 계정에 연결된 SNS입니다.'(웹 병합 창은 앱에 없음, iOS 와 같다).
  콜백은 로그인과 같은 `AuthRedirectActivity` → `SessionStore.handleCallback` 이 받는다.
- 멤버: 초대코드 생성(역할) · 사용 가능한 코드(코드·링크 복사, 취소) · 현재 멤버(역할 변경·제거) · 사용/만료된 코드. 취소·제거는 확인 창.
- 별명: 2~20자, 409 면 추천 별명 칩. 저장하면 `SessionStore.profile` 을 바로 바꿔 설정 머리·왼쪽 메뉴도 바뀐다.
- 영향 파일: `domain/Account.kt`(새), `data/SessionStore.kt`, `ui/settings/AccountScreen.kt`·`SnsLinkingScreen.kt`(새)·`MemberManageScreen.kt`(새)·`SettingsScreen.kt`, `ui/nav/AsideMenu.kt`·`TabIcon.kt`, `MainActivity.kt`, 테스트.
- SNS 결과(성공·실패)가 오면 오너는 SNS 화면으로 데려간다 — 앱이 새로 열려 캘린더에 떨어져도 결과가 보이게. 회전으로 화면이 다시 만들어질 때는 진행 중 연결을 거두지 않는다.
- 검증: 코드리뷰 3회 + 에뮬레이터(로컬 서버·로컬 DB) 실제 탭 3회. 별명(2자 미만·409 추천 칩·저장·머리 이름), SNS(마지막 하나 안내·연결·해제·409·만료·뒤로 취소·지난 결과·회전·앱 새로 열림),
  멤버(생성·복사됨·취소·역할 변경·제거·사용/만료 카드·매니저 계정엔 메뉴 없음·넓은 화면 왼쪽 메뉴). 전체 단위 테스트 248개 통과.
- 못 본 것: 실제 Google·Kakao·Naver 로그인 창(서명한 결과값을 딥링크로 넣어 확인), 클립보드에 들어간 글자, TalkBack 낭독.
- 남은 것: 브라우저에 가 있는 사이 앱 프로세스가 죽으면 verifier 를 잃어 '다시 시도' 안내만(iOS 와 같은 지름길). 별명 저장 중 회전하면 저장은 될 수 있어도 화면은 수정 칸에 남는다.

## ✅ 완료(PR) · 느린 곳 측정·개선 (`perf/customer-search-lazy`·`perf/main-thread-io`, 2026-12-08 PM 요청)
- 게스트 데이터 고객 3천·예약 1.5만, release 빌드, 에뮬레이터 `gfxinfo framestats`·측정 로그로 전후를 쟀다.
- 고침: 고객검색 창·예약 추가 고객 자동완성을 LazyColumn 으로(열 때 UI 프레임 0.2~1.1s → 0.02~0.15s), 검색은 거른 뒤 정렬,
  저장 파일·계정 캐시 쓰기와 알림 다시 맞추기를 메인 스레드 밖으로(저장마다 메인 25~40ms → 0~1ms).
- 안 고침: 앱 시작 DB 읽기(메인 61~94ms, 구조 변경 필요), 고객 탭 이름 정렬(5ms, CollationKey 는 차이 없음), 캘린더 보기 전환(15~59ms).
- `DetailSheet(scrollable = false)` — 본문이 LazyColumn 일 때. 아래 여백 24 는 목록 contentPadding 으로.

## 🟡 진행 · 웹 대비 빠진 화면·기능 점검 (`claude/android-web-gap` 외, 2026-12-07 PM 요청)

### 요구
- 웹(`hair_reservations`) 메뉴·화면·주요 동작을 목록으로 만들고 안드로이드에 있는지 표시. iOS(웹에 맞춰 둔 상태)도 참고.
- 서버 수정 없이 되는 빠진 것은 작은 PR 단위로 채운다. SNS 연동·멤버(직원) 관리·닉네임 수정은 서버가 Bearer 를 받게 고친 뒤(tas-ios-missing3 세션)라 표에만.
- 의도한 차이: 네이티브 날짜·시간 선택기, 매출 내려받기는 CSV(웹은 xlsx), 네이버 예약 연동 안 함.

### 비교표 (G = 게스트에서도, 계정 = 서버 API 전용. 코드로 확인)
| 기능 | 웹 | iOS | 안드로이드 | 비고 |
|---|---|---|---|---|
| 캘린더 일·3일·주·월·년, 담당자 필터 | ✅ | ✅ | ✅ | G |
| 예약 생성·상세·변경(변경점 확인)·이력 | ✅ | ✅ | ✅ | G |
| 상태 완료·취소·노쇼·되돌리기 | ✅ | ✅ | ✅ | G |
| **예약 삭제** | ✅ | ✅ | 🟡 PR | 웹은 사장·매니저만(게스트·직원 불가). iOS 는 모두에게 보임(웹과 다름) |
| 결제(여러 수단)·적립금 사용·적립 | ✅ | ✅ | ✅ | G |
| 결제에서 쿠폰 적용·회원권 차감 | ✅ | ❌ | ❌ | 계정 |
| 안내 보내기(복사·문자·카카오톡)·안내 메시지 틀 | ✅ | ❌ | ✅ | G |
| **온라인 예약 신청 확정·거절**(상세·알림 종 요청 탭) | ✅ | ✅ | 🟡 PR | 계정, 온라인 예약 켰을 때 |
| 알림 종: 곧 시작 | ✅ | ✅ | ✅ | G |
| 알림 종: 혜택 만료 탭 | ✅ | ❌ | ❌ | 계정 |
| 머리 고객 검색(돋보기) | ✅ | ✅ | 🟡 PR | G |
| 타임라인 끌어서 예약 옮기기 | ✅ | ❌ | ❌ | G |
| 고객 목록·검색(초성)·태그·적립금 충전·고객 추가·상세·수정 | ✅ | ✅ | ✅ | G |
| **고객 합치기**(수정 중 비슷한 고객 → "같은 고객인가요?" 창) | ✅ | ✅ | 🟡 PR | 계정만(게스트 없음). 저장 때 "이미 등록된 번호" 확인 창은 그대로(사용자 결정 12-07) |
| **네이버 마스킹 고객 자동 병합 추천** | ✅ | ✅ | 🟡 PR | 계정. 한 건씩, 건너뛰기는 서버 `/api/customer-merge-skip`(사용자 12-07) |
| 고객 삭제·합치기 되돌리기·목록 여러 명 합치기 | ✅ | ❌ | ❌ | 계정·사장 |
| 고객·예약 상세 보유 쿠폰·회원권 | ✅ | ❌ | ❌ | 계정 |
| 매출(지표·차트·일별) | ✅ | ✅ | ✅ | G |
| **매출 내려받기** | ✅ xlsx | ✅ CSV | 🟡 PR CSV | G |
| 적립금 관리(내역·수동 적립·설정) | ✅ | ✅ | ✅ | G |
| **회원권 관리**(상품·발급·취소·수동 차감·복원) | ✅ | ✅ | 🟡 PR | 계정 |
| **쿠폰 관리**(상품·보관·발급·취소) | ✅ | ✅ | 🟡 PR | 계정. 쿠폰 수동 사용·되돌리기는 iOS 도 없음 |
| 매장 관리: 이름·업종·영업시간·휴무·적립금 켜기 | ✅ | ✅ | ✅ | G |
| **매장 관리: 회원권·쿠폰·온라인 예약 켜기** | ✅ | ✅ | 🟡 PR | 계정 |
| 매장명 다국어 자동 번역 | ✅ | ❌ | ❌ | 계정 |
| **고객 예약 설정** | ✅ | ✅ | 🟡 PR | 계정, 온라인 예약 켰을 때 |
| **공지사항 관리** | ✅ | ✅ | 🟡 PR | 계정, 온라인 예약 켰을 때 |
| 서비스·담당자 관리 | ✅ | ✅ | ✅ | G |
| 멤버(직원) 관리·초대 | ✅ | ❌ | ❌ | 계정·사장. ⏸ 서버 Bearer 대기 |
| SNS 연동 | ✅ | ❌ | ❌ | 계정·사장. ⏸ 서버 Bearer 대기. 서버 tas #329 에서 PKCE 로 바뀜: 앱이 verifier → `POST /api/account/link {provider, app, challenge=base64url(sha256(verifier))}` → 받은 주소를 웹 로그인 창으로 → 콜백 `…://auth/callback?link_result=…`(실패 `error=link_failed·link_expired`) → `POST /api/account/link-confirm {result, verifier}`(Bearer) 200 연결·409 다른 계정에 연결됨. 자세히는 hair_reservations plan.md 맨 위 |
| 닉네임 수정 | ✅ | ❌ | ❌ | 계정. ⏸ 서버 Bearer 대기 |
| 매장 바꾸기(여러 매장) | ✅ | ❌ | ❌ | 서버 수정 필요(`user/stores` 쿠키 전용) |
| 네이버 예약 연동(연결·해제) | ✅ | - | - | 웹 설정에서. 앱은 캘린더 머리 '지금 동기화'만(v0.16.0, 2026-12-14) |
| 계정 관리: 정보·로그아웃·탈퇴 | ✅ | ✅ | ✅ | 계정 |
| 로그인(구글·카카오·네이버·초대 코드)·게스트 시작 | ✅ | ✅ | ✅ | |
| **게스트 약관 동의 화면** | ✅ | ✅ | 🟡 PR | G |
| **게스트 온보딩**(매장 첫 설정) | ✅ | ✅ | 🟡 PR | G. 담당자 색 고르기는 온보딩에 없음(담당자 관리에서) |
| 계정 새 매장 온보딩 | ✅ | ❌ | ❌ | 계정 |
| 이관과 무관한 계정 동의 화면 | ✅ | 🟨 | 🟨 | 둘 다 이관 전에만 묻는다 |
| 게스트 → 계정 이관(+담당자 합치기) | ✅ | ✅ | ✅ | |
| 고객센터 | ✅ 화면 | 🟨 웹 링크 | 🟨 웹 링크 | |
| 사용 안내·약관 링크·어두운 화면·설정 허브 | ✅ | ✅ | ✅ | |
| 앱만: 예약 알림 / 지각 알림 | - | ✅ / ❌ | ✅ / ✅ | |

### 채울 순서 (서버 수정 없음, iOS 에 있는 것부터. 작은 PR 하나씩)
1. 예약 삭제(사장·매니저만, 웹 권한) — `DELETE /api/reservations`
2. 온라인 예약 신청 확정·거절 — 상세 + 알림 종 요청 탭, `GET/POST /api/book-requests`
3. 고객 합치기(계정만) + 네이버 마스킹 자동 병합 추천 — `POST /api/customers/merge`, `GET·POST /api/customer-merge-skip`
4. 매출 내려받기(CSV, iOS 와 같은 열)
5. 머리 고객 검색 돋보기
6. 매장 관리 회원권·쿠폰·온라인 예약 켜기 + 회원권 관리 + 쿠폰 관리
7. 고객 예약 설정 + 공지사항 관리
8. 게스트 약관 동의·게스트 온보딩
### PR·합치는 순서 (브랜치는 모두 `claude/android-*`)
- `web-gap`(1 삭제 + 이 표) → `booking-requests`(2, web-gap 포함) → `header-search`(5, booking-requests 포함)
- `revenue-export`(4, 따로)
- `store-features`(6) → `booking-settings`(7, web-gap·store-features 포함)
- `guest-onboarding`(8, 따로)
- `customer-merge`(3, 따로)
- 다섯 갈래를 한데 합친 빌드에서 충돌 없음, 단위 테스트·assembleDebug 통과 확인.
- 이식 안 한 것: 고객 예약 설정의 온라인 예약 취소 사유, 다국어 번역(웹 전용).
- 서버 Bearer 대기: 멤버 관리·SNS 연동·닉네임 수정. 두 앱 다 없는 웹 전용(결제 쿠폰·회원권, 고객 삭제 등)은 이번 범위 밖, 따로 정할 것.

---


## ✅ 완료(PR) · 태블릿 웹 PC 맞춤 (`claude/tablet-web-align-742e75`, v0.13.0)

### 요구 (2026-12-04, PM — iPad #83~#85 와 같은 기준)
- 넓은 화면(640dp 초과, 웹 641px)만. 폰(아래 탭바)은 그대로.
1. 목록 폭: 고객 명단·설정 메뉴·설정 하위(매장·적립금·안내 메시지·서비스·담당자·계정)·매출 본문을 가로 최대 880dp 가운데(웹 `address.tsx`·`settings.tsx` `max-width: 880px; margin: 0 auto`, iOS #83 과 같은 화면). 헤더는 전체 폭 그대로(웹 Header 와 같음). 캘린더는 전체 폭.
2. 왼쪽 메뉴(`AsideMenu`)를 iOS `WebAside`(#84·#85) 와 같게:
   - 메뉴 안쪽 좌우 10(inset) + 줄 안 8 → 글자 시작선 18 하나. 하위만 20 들임. 보라 칸이 양옆에서 뜬다. 구분선도 같은 좌우 10 안.
   - 매장명(11, 60%) · 별명/게스트(12 600) · 이메일(11, 70%). 로그인이면 그 아래 구분선.
   - 아래에 구분선 · 고객센터(웹 /inquiry, 70%) · 사용 안내(70%) · 로그아웃(70%). 로그아웃은 설정 탭과 같은 동작(게스트 = 확인 창, 계정 = 바로).
   - 하위 항목 고르지 않으면 80%. 큰 항목 36 · 하위 32 · 간격 2 · 구분선 위아래 8(이미 웹 값).
   - 멤버(staff)는 고객 명단·계정 관리만(이미 있음).
3. 보라 채움 버튼 글자: 이미 모드와 상관없는 흰색(`TasColors.White`) — 고칠 것 없음, 캡처로 확인.
4. 머리 왼쪽 메뉴 버튼 누르는 자리 44 → 48.

### 구현
- `ui/components/ScreenHeader.kt` 에 `Modifier.readableWidth()`(가운데 최대 880) — 8개 화면의 헤더 아래 본문 한 줄씩.
- 게스트 로그아웃 확인 창을 `SettingsScreen` 에서 `GuestLogoutConfirm` 으로 빼 왼쪽 메뉴와 같이 쓴다. 사용 안내는 기존 `GuideSheet`.
- 새 컴포넌트 없음(기존 확인 창 묶음을 꺼내 함께 쓰는 것뿐).

### 영향 파일
`ui/nav/AsideMenu.kt`·`TabIcon.kt`, `MainActivity.kt`, `ui/components/ScreenHeader.kt`, `ui/settings/SettingsScreen.kt`, 목록 화면 8개, `app/build.gradle.kts`(버전).

### 리뷰·검증 (2026-12-04, 3회)
- 1회(직접): 웹 `Aside.styles.ts` 와 대조 — 줄 글자 굵기 모두 500(Medium), 하위 80%·아래 묶음 70%·매장명 60%.
- 2회(별도 리뷰): 목록 양옆 빈 곳이 스크롤 안 됨 → Column 은 `verticalScroll` 뒤에 `readableWidth()`, LazyColumn 은 `BoxWithConstraints` + 양옆 `contentPadding`(`readablePadding`). 로그아웃 확인 창을 꺼낸 뒤 남은 안 쓰는 값 지움. 웹·iPad 처럼 맨 아래 약관 링크 더함.
- 3회(직접): 주석 정리, `readablePadding` 단위 테스트(`ReadableWidthTest`).
- 새 AVD `TAS_Tablet_Align`(Pixel Tablet 1280×800dp, 5600 포트, 다 쓰고 끔) 가로·세로 전/후, 폰은 같은 기기 `wm size 1080x2400`·420dpi. 캡처 `~/Desktop/TAS캡처/안드로이드-태블릿/`.
  - 세로: 로그아웃·약관까지 스크롤 없이 들어옴. 가로(높이 약 750dp)는 아래 묶음이 스크롤로 — 웹도 같은 높이면 스크롤.
  - 고객 명단 가운데 880, 설정 메뉴 가운데 880, 보라 칸이 양옆 10 여백으로 뜸, 사용 안내 시트·게스트 로그아웃 확인 창 열림(취소). 폰은 아래 탭 그대로, '+ 고객' 흰 글자.
- 못 본 것: 매출·매장·서비스·담당자·적립금·안내 메시지·계정 관리 화면의 880 은 화면으로 안 봄(같은 한 줄 변경). 로그인 계정·멤버(staff) 계정의 왼쪽 메뉴(코드 변경 없음, 화면 확인 안 함). 어두운 화면. TalkBack 읽기 순서. 고객센터·약관 링크 실제 열림. 600~640dp 기기(웹 기준 641 그대로라 아래 탭).

---

## 🟡 진행 · 로그인(계정 매장) — 21단계

### 요구 (2026-12-03, 사용자 "만들자")
- 웹·iOS 계정으로 쓰는 매장이 안드로이드에서 자기 데이터를 보게 한다. iOS 구현을 그대로 옮긴다.
- 기준: iOS `SessionStore`·`LoginView`·`WebAuthSession`·`APIClient`·`TASService`·`AppConfig`, 서버 `mobile-auth/complete.ts`·`exchange.ts`·`auth/api-session.ts`.

### 흐름 (iOS 와 같음)
웹 `/login?callbackUrl=/api/mobile-auth/complete?nonce=…&mobile=1` 을 Custom Tabs 로 연다 → 소셜 로그인 →
서버가 `…://auth/callback?code=` 로 돌려보냄 → 앱이 `POST /api/mobile-auth/exchange {code, nonce}` → Bearer accessToken(30일) 보관 →
`GET /api/store` 로 세션 확정(401 이면 토큰 버리고 로그인 화면).

### 서버에 필요한 것 (PM 보고 2026-12-03)
- `complete.ts` 가 `tasios://auth/callback` 고정이다. 안드로이드용: `complete?nonce=…&app=android` 면 `tasandroid://auth/callback`(A안).
  대안 B: 앱이 `tasios` 스킴을 등록(서버 수정 없음). → PM 결정 A안, tas #324 에 들어가 main 머지·운영 배포(2026-12-03).

### 단계 (단계별 PR, 순서대로 머지)
- ① 로그인·세션 (`claude/android-login`, v0.9.0) — `AppConfig`(서버 주소: gradle `tasApiBaseUrl`, 기본 운영) · `ApiClient`(HttpURLConnection + kotlinx.serialization, 새 의존성 없음) ·
  `TokenStore`(Android Keystore AES-GCM 로 암호화해 SharedPreferences 에, EncryptedSharedPreferences 는 지원 중단이라 안 씀) ·
  `SessionStore`(loading·signedOut·guest·signedIn, 로그인 시작 nonce 는 프로세스가 죽어도 남게 저장) · 로그인 화면(웹 `/login` 카드) · 딥링크 `tasandroid://auth/callback` ·
  Custom Tabs(`androidx.browser`). 만료: iOS 처럼 시작 때 401 이면 로그인 화면, 더해서 쓰는 중 401 도 로그인 화면으로(v0.21.0 부터 이유 문구·계정 캐시·알람 정리).
  **출시 빌드에서는 로그인 화면을 숨긴다(`LOGIN_ENABLED`)** — ②~④ 가 다 들어가야 계정 매장이 쓸 수 있고, Play 는 앱 안 계정 삭제(④)를 요구한다. ④ 에서 켠다. → ④ 에서 켰다.
- ② 서버 데이터 읽기·쓰기 — 화면이 쓰는 `GuestStore`(snapshot + update)를 저장소 인터페이스로 빼고 서버 구현을 붙인다. 쓰기 28곳은 iOS `TASService` 처럼 동작별 메서드로.
- ③ 게스트 → 계정 이관 — `/api/migrate-local`, 동의 버전 확인 뒤, 409 면 병합 확인, 같은 이름 담당자 병합 확인(iOS 와 같음).
- ④ 계정 관리·탈퇴 — 설정에 계정 관리(사용 상태·별명·이메일·로그아웃·회원탈퇴), `GET /api/account/me`·`DELETE /api/account/delete`(tas #324). `LOGIN_ENABLED` 켬.

### ② 서버 데이터 읽기·쓰기 (`claude/android-server-data`, v0.10.0) — 설계
- PM: 화면은 웹과 똑같이, 게스트 화면을 그대로 쓰고 데이터 원천만 바꾼다.
- 웹도 같은 방식: 한 스토어가 화면 상태를 먼저 바꾸고(낙관적), 로그인 상태면 동작마다 서버를 부른다. 서버는 적립금·이력을 다시 계산하지 않고 클라이언트가 보낸 값을 저장한다(웹 클라이언트가 계산). 안드로이드 게스트 변환 함수가 웹 계산을 이미 이식했으니 그대로 쓴다.
- `TasStore`(snapshot + update(변환)) 인터페이스. `GuestStore`(파일)와 `ServerStore` 가 구현. 화면은 `TasStore` 만 본다(타입만 바꿈).
- `ServerStore.update`: 변환을 화면에 바로 반영 → 바뀌기 전·뒤를 비교해 서버 호출(차례대로 한 줄 큐):
  - 서비스·카테고리 색 → `PUT /api/services`(전체) · 담당자 삭제 → `DELETE /api/assignees`, 추가·변경 → `PUT /api/assignees`(전체)
  - 새 고객 → `POST /api/customers`(서버가 번호를 바꾸면 고쳐 씀) · 새 예약 → `POST /api/reservations`(같음)
  - 예약 상태만 취소·노쇼·되돌림 → `PATCH`(취소면 서버가 적립금을 돌려줌 → 그 고객은 다시 받음) · 그 밖 예약 변경 → `PUT {prev, updated}` (담당자 삭제로 미지정된 것은 서버가 이미 함)
  - 고객 변경(메모 태그·적립금·첫 방문일·이름) → `PUT /api/customers`
  - 매장 이름·업종·적립금 사용·안내 문구 → `PATCH /api/store` · 영업시간·휴무·적립 정책 → `PUT /api/store`(전체)
  - 서버가 가진 상태(`base`)와 그 위에 아직 못 보낸 변경(ops)을 적용한 것의 차이를 보낸다. 실패하면 토스트 + 그 변경만 버리고(웹처럼 되돌림) 서버에서 다시 받는다.
  - 서버가 번호를 바꾸면 그 번호로 고쳐 쓰고, 그 번호를 아직 안 보낸 다른 새 항목이 쓰고 있으면 그것을 빈 번호로 비켜 둔다.
- 시작·로그인 때 `GET` 5개(services·assignees·store·reservations·customers)로 스냅샷을 만든다. 마지막 스냅샷은 파일 캐시에 둬 예약 알림(백그라운드)과 다음 실행 첫 화면에 쓴다. 로그아웃하면 지운다.
- 지각 알림 기준(`lateAlertMinutes`)은 서버에 없다 → 계정일 때 기기에만 둔다.
- 설정 로그아웃: 계정이면 웹처럼 확인 없이 로그아웃 → 로그인 화면, 게스트 안내 줄은 게스트만.
- 범위 밖(웹에는 있음, 다음 단계 후보): 예약 삭제(매니저 이상), 온라인 예약 요청 승인·거절, 쿠폰·회원권, 고객 삭제·병합. 직원(staff) 계정이 매장 설정을 바꾸면 서버가 403 → 토스트 후 되돌림(웹은 메뉴를 숨김).

### ② 기능검증 (2026-12-03, 로컬 `hair_reservations` main + 로컬 DB `tas_android_login` + 테스트 계정, 에뮬레이터 Small_Phone)
- 확인: 로그인 → GET 5개로 캘린더·상세·설정이 서버 데이터(매장 이름·적립 정책 5%·적립금 메뉴) · 결제 → `PUT reservations` + `PUT customers`(적립 1,000·이력 1줄) ·
  예약완료 → `PUT`(completed, 이력) · 새 고객으로 예약 추가 → `POST customers` → `POST reservations` · 취소 → `PATCH` + 첫 방문일 `PUT customers` ·
  되돌리기 → `PATCH`(active) · 서버를 끄고 되돌리기 → '네트워크 오류' 토스트, 화면은 취소 그대로(되돌림) · 앱으로 돌아오면 다시 받음(서버에서 바꾼 담당자 근무일 반영) ·
  안내 문구 저장 → `PATCH store` · 설정 로그아웃 → 확인 없이 로그인 화면, 캐시 파일 삭제.
- 검증 중 고친 것: 첫 방문일을 서버에 안 적음(웹은 예약이 바뀔 때마다 적는다) · 오프라인 실패 때 저장 안 된 변경이 화면에 남음(웹처럼 되돌림).
- 단위 테스트(`ServerStoreTest`): 동작별 API 대응(취소 PATCH·환급 줄 교체·되돌리기·서버 번호 바뀜·결제·담당자 삭제·서비스 이름 일괄·안내 문구·지각 알림 기준·첫 방문일·오프라인 되돌림).
- 환경: 이 시간 호스트 부하(load average 100~900, 다른 프로젝트 빌드·시뮬레이터)로 에뮬레이터에 시스템 ANR(런처 포함)이 났다 — 앱 CPU 는 쉬는 상태로 확인, 앱 문제 아님.
- 못 본 것: 직원(staff) 계정 403, 서비스·담당자·영업시간 화면에서의 저장(단위 테스트로만), 서버가 번호를 바꾸는 경우(단위 테스트로만).

### ② 리뷰 반영 (2026-12-03)
- 처음 받기가 실패하면 빈 매장을 진짜처럼 띄워 다음 전체 저장(PUT)이 서버 데이터를 지울 수 있었다 → 캐시나 서버에서 받은 뒤에만 화면을 열고 보낸다. 캐시도 없이 실패하면 로그인 화면에 이유(토큰은 남김).
- 로그아웃 뒤 보내던 결과가 지난 계정 데이터를 되살릴 수 있었다 → 로그아웃마다 세대 번호를 올리고 그 전에 시작한 호출 결과는 버린다.
- 서버가 준 번호가 아직 안 보낸 다른 새 고객과 겹치면 두 고객이 섞였다 → 그 고객을 빈 번호로 비켜 둔다.
- 실패한 변경 뒤에 쌓인 변경이 사라졌다 · 받는 동안 바꾼 것이 덮였다 · 줄 서 있던 저장이 옛 고객 값을 보냈다 → 서버 상태 위에 못 보낸 변경을 다시 적용하는 방식으로 바꿈.
- 남긴 것(shortcut 주석): 매장 이름·업종을 비우는 변경은 안 보냄(지금 화면에 길 없음), 서버가 번호를 바꾼 순간 열려 있던 상세 창은 옛 번호.
- 기능검증 3회차: 로그인 → GET 5개 · 노쇼 → `PATCH` + `PUT customers`(서버 DB 에 noshow 확인) · 오프라인 고객 추가 → 토스트 + 목록에서 사라짐 · 온라인 고객 추가 → `POST customers` 201 · 로그아웃 → 캐시 삭제.
- 못 본 것: 캐시 없는 첫 받기 실패(로그인 교환과 같은 서버라 따로 끊기 어려움 — 코드·단위 테스트로만).

### ③ 게스트 → 계정 이관 (`claude/android-guest-migration`, ② 위, v0.11.0) — 설계
- 웹 `_app` + `GuestMigrationLayer` 를 그대로: 로그인 직후 사장님이고 게스트가 온보딩을 마쳤으면(onboarded) `POST /api/migrate-local`(confirm:false).
  - 200(빈 매장) → 게스트 데이터를 지우고 계정 매장을 다시 받는다. 403(직원)·네트워크 → 조용히, 게스트 데이터는 남기고 다음 실행에 다시.
  - 409(이미 데이터) → 합칠 레코드(고객·예약·서비스·담당자)가 없으면 묻지 않고 정리. 있으면 '로컬 데이터 병합' 확인창(웹 문구, 담당자·고객·예약 수, 삭제/병합).
  - 병합 → confirm:true → 담당자 목록을 받아 새 담당자 중 기존과 이름이 같은 쌍 → '담당자 병합'(쌍마다 병합/따로 유지, 완료) → `POST /api/assignees/merge`.
  - 실패 → '오류' 창(게스트 데이터 삭제 / 다시 시도).
- 웹과 다른 점(iOS 와 같음): 이관이 성공하면 담당자 병합을 묻기 전에 게스트 데이터를 지운다(묻는 사이 앱이 꺼져도 두 번 올라가지 않게).
  그래서 담당자 병합 실패의 오류 창은 '게스트 데이터 삭제' 대신 '닫기', 다시 시도는 남은 쌍만(이미 합친 쌍을 두 번 보내지 않게).
- **처리위탁 동의 먼저**(PM 결정 2026-12-03, 서버 tas #327): 이관 전에 `GET /api/account/me` 의 `agreedTermsVersion` 과 `currentTermsVersion` 이 다르면
  웹 `ConsentDpaLayer` 와 같은 '추가 동의 필요' 창(문구·(필수) 체크·'보기'=웹 `/dpa`). 동의하면 `POST /api/consent`(Bearer) 뒤 이관,
  '동의 안 함'(닫기·뒤로 포함)이면 웹처럼 로그아웃 — 이관하지 않고 게스트 데이터는 그대로('게스트로 사용하기'로 이어 쓴다).
- 이관 본문에 안내 문구 틀(`messageTemplates`)도 싣는다(#327 에서 웹이 같이 바뀜, 서버는 매장이 고친 종류를 덮지 않는다).
- 로그인하면 게스트 시작 표시(KEY_GUEST)를 지운다(웹 clearGuestEntryResolved) — 이관 뒤 로그아웃하면 빈 게스트가 아니라 로그인 화면.

### ③ 리뷰·검증 (2026-12-03, 리뷰 3회 + 기능검증, 로컬 서버·로컬 DB·테스트 계정, 에뮬레이터 Small_Phone)
- 리뷰 1회차: 화면 회전·로그아웃으로 보내던 요청이 끊기면 서버엔 들어갔는데 게스트 데이터가 남아 두 번 올라갈 수 있었다 → 이관을 앱 범위 싱글턴에서(로그아웃은 세대 번호로 창만 닫고, 들어간 이관은 게스트 데이터 정리) ·
  병합 두 번 누름·병합 뒤 삭제 → 창별로만 받음 · 담당자 목록 받기에서 취소를 삼킴 → 서버 오류만 · 병합/따로 유지를 라디오 묶음, 진행·오류 문구 낭독.
- 리뷰 2회차: 200 인데 JSON 이 아니면(공용 와이파이 로그인 페이지) 앱이 죽음 → 모든 실패를 잡음 · 처음 받기 실패로 로그인 화면에 가면 이관 창이 다음 로그인(다른 계정)에 남음 → loadFailed 도 로그아웃 정리.
- 게스트가 데이터를 두고 로그인할 길이 없었다(①에서 로그인이 없어 뺀 안내) → 웹처럼 게스트 로그아웃 확인에 'SNS 계정 연동하기'(로그인 켠 빌드만), 로그인 화면에서 '게스트로 사용하기'면 데이터 그대로 돌아옴.
- 기능검증: 게스트(예시 데이터 담당자 2·고객 6·예약 12) → 'SNS 계정 연동하기' → 로그인 → `migrate-local` 409 → '로컬 데이터 병합'(안드로이드 테스트 매장, 수) →
  병합 → 200 → 담당자 목록 → '담당자 병합'(지수 + 지수(게스트)) → 화면 회전해도 창 유지 → 완료 → `assignees/merge` → 서버 담당자 지수 하나·민호 추가·고객 3→9, 게스트 데이터 비움, 캘린더에 옮긴 예약 ·
  '게스트로 사용하기'로 돌아오면 게스트 데이터 그대로 · 다시 로그인 → 409 → 삭제 → 서버 변화 없음, 게스트 데이터 비움.
- 동의 기능검증(로컬 서버를 tas #327 브랜치로): 테스트 계정 동의 버전 2026-01-01 → 로그인 → `me` 만 부르고 '추가 동의 필요'(이관 호출 없음) ·
  체크 전 '동의하고 계속'은 아무것도 안 보냄 · '동의 안 함' → 로그인 화면, 게스트 데이터 그대로, 이관 호출 없음 ·
  다시 로그인 → 체크 → 동의하고 계속 → `POST consent` 200 → `migrate-local` 409 → 병합 확인 · 서버 동의 버전 2026-06-16.
- 못 본 것: 빈 매장(200) 경로(단위 테스트로만 — 테스트 계정 매장에 이미 데이터), 직원 403(단위 테스트로만), '보기'로 연 `/dpa`(웹 로그인 쿠키가 있어야 보임), TalkBack 낭독.
  웹 동의 창엔 닫기(X)가 없는데 앱 확인창 틀(`DetailSheet`)엔 늘 있다 — 누르면 '동의 안 함'과 같다.

### ④ 계정 관리·탈퇴 (`claude/android-account`, ③ 위, v0.12.0) — 설계
- `SessionStore.profile` — `GET /api/account/me` 의 별명·이메일. 로그인 직후·계정 관리 화면을 열 때 받는다. 받는 사이 토큰이 바뀌면 버리고, 로그아웃·`loadFailed` 에서 비운다.
- `SessionStore.deleteAccount()` — `DELETE /api/account/delete` 뒤 로그아웃(오너면 서버가 매장째 지운다). 앱 범위에서 돌고 진행·오류를 `deletion` 에 둬 화면 회전에도 이어진다.
  오류 문구는 웹 AccountDeleteModal 과 같다(서버 `{error}` → 없으면 '탈퇴 처리에 실패했습니다.', 연결 실패 '네트워크 오류가 발생했습니다.'). 401 은 문구 없이 로그인 화면.
- 계정 관리 화면(`ui/settings/AccountScreen`) — 웹 `/mypage` 로그인 회원: PageHero(MY PAGE·로그인 회원), '사용 상태'(세션 상태·별명·이메일·권한), '로그인 계정'(로그아웃·회원탈퇴).
  회원탈퇴 확인창은 웹 문구 그대로(오너/멤버 문구 다름), '탈퇴'를 그대로 써야 누를 수 있다.
- 설정 머리 카드·넓은 화면 왼쪽 메뉴에 별명·이메일(웹 `/menu`·Aside), 메뉴 마지막에 '계정 관리', 약관 줄에 '개인정보 처리위탁'(로그인만).
- 멤버(staff)는 웹 `isSettingsMenuVisible` 처럼 계정 관리만 — 메뉴에서 숨기고, 다른 길(안내 메시지 시트의 문구 수정)로 와도 하위 화면 대신 메뉴. 권한을 못 읽은 토큰은 멤버로 보지 않는다.
- 출시 빌드 `LOGIN_ENABLED` true. 문제가 생기면 release 만 false 로 되돌리면 로그인 화면이 다시 숨는다.
- 웹과 다른 점(서버 사정): 별명 수정(`PATCH /api/user/nickname`)과 연결된 SNS(`GET /api/account/linked`)는 서버가 쿠키 세션만 받아 앱이 부를 수 없다 — iOS 처럼 별명은 읽기만, SNS 줄은 뺐다.
  게스트의 계정 관리(웹은 게스트에게도 GuestNotice·게스트 저장 데이터 카드로 보인다)는 iOS 처럼 뺐다.

### ④ 리뷰·검증 (2026-12-03, 리뷰 3회 + 기능검증, 로컬 서버(tas #327)·로컬 DB·테스트 계정, 에뮬레이터 Small_Phone)
- 리뷰 1회차: 탈퇴 요청이 화면 범위 코루틴이라 회전하면 끊기고 '처리 중...'에서 멈춤 → 세션 범위로 옮기고 상태를 세션에 · 멤버가 안내 메시지 시트의 '문구 수정'으로 매장 설정 화면에 들어감 → 설정 화면에서 막음 ·
  멤버 판정이 두 군데 달랐음 → `isStaff` 하나로 · 왼쪽 메뉴 계정 줄 48dp.
- 리뷰 2회차: 멤버가 막힌 화면에서 뒤로 가기가 한 번 헛돎 → 보여 주는 화면 기준으로 · 토큰에 권한이 없으면 오너를 멤버로 봄(기본값 staff) → 기본값 빈 값, 멤버로 안 봄 ·
  탈퇴 중 다른 이유로 로그아웃되면 결과가 다음 세션에 남음 → 시작한 토큰이 그대로일 때만 반영.
- 리뷰 3회차: 처음 받기 실패(loadFailed)가 탈퇴 상태를 비우지 않아 다음 세션에서 '처리 중...'으로 남을 수 있음 → 비움 · 토큰에 권한이 없으면 오너에게 멤버 경고 문구 → `account/me` 의 권한으로 보완 ·
  게스트 안내 줄에 iOS 문구 '로그인하면 데이터를 계정으로 옮길 수 있어요.' 되살림(출시 빌드에도 로그인이 생겼다).
- 기능검증: 오너(u_android) — 설정 머리에 별명·이메일, 계정 관리 줄, 계정 화면(권한 오너), 탈퇴 창의 오너 경고, '탈퇴'를 넣기 전 버튼은 흐리고 눌러도 요청 없음(서버 로그 0) ·
  멤버(u_android_del, 로컬 DB 에 만든 st_android 직원) — 메뉴에 계정 관리·처리위탁 링크만, 계정 화면 이메일 '-'·권한 멤버 ·
  같은 멤버 토큰(Bearer)으로 `account/me` 200 → `DELETE account/delete` 200 → 멤버 행만 지워지고 오너·매장은 남음.
- 못 본 것: 앱에서 '탈퇴'를 입력하고 눌러 로그인 화면으로 돌아가는 마지막 단계. 호스트 부하(load 500대)로 에뮬레이터가 멈췄다가 꺼졌다(한글은 `adb input text` 로 못 넣어 클립보드로 넣던 중).
  탈퇴 성공 뒤 `signOut()` 은 로그아웃 버튼과 같은 길이고, 오류 문구는 단위 테스트로 본다.
- 남긴 것: 서버가 500 에 주는 영어 문구('Failed to delete account')를 그대로 띄운다 — 웹과 같다. `ActionButton` 은 원래 30dp 높이(웹 크기)라 터치 영역이 48dp 보다 작다 — 다른 화면과 같이 따로 정리.

### 새로 만드는 부품 (이유)
- 계정 관리 화면(`ui/settings/AccountScreen`): 웹 `/mypage` 에 해당하는 화면이 앱에 없다. 카드는 매장 관리 `StoreCard`(여백 인자 추가), 버튼은 `ActionButton`(웹 로그아웃 버튼의 반전 색·아이콘 추가), 확인창은 `DetailSheet`·`TasTextField`·`FieldError` 를 쓴다.
- 게스트 이관 창(`ui/login/GuestMigrationLayer`): 웹 `GuestMigrationLayer` 에 해당하는 화면이 앱에 없다. 기존 `DetailSheet`(가운데 확인창)·`ActionButton` 으로만 짰다.
- 로그인 화면: 웹 `/login` 에 해당하는 화면이 앱에 없다. 입력칸·보조 버튼은 기존 부품을 쓰고, 소셜 버튼(웹 색 그대로)만 화면 안 private 으로 둔다.

### 확인할 것
- 로컬 `hair_reservations`(로컬 Postgres·테스트 계정)로: 코드 교환·nonce 불일치 401·만료 토큰 401→로그인 화면·로그아웃.
  소셜 로그인 자체는 로컬 키가 없으면 앱이 저장한 nonce 로 테스트 code 를 만들어 딥링크로 넣는다(iOS #324 확인 방식).

### ① 기능검증 (2026-12-03, 로컬 `hair_reservations` main(#324 포함) worktree + 로컬 전용 DB `tas_android_login` + 테스트 계정, 에뮬레이터 Small_Phone)
- 확인: 로그인 화면(웹과 같은 모양, 어두운 화면) · 카카오 → Custom Tabs 로 `/login?callbackUrl=…nonce…&app=android` · 브라우저 닫으면 오류 없이 취소 ·
  앱이 저장한 nonce 로 만든 테스트 code → 교환 200 → 매장 이름 · 앱 다시 열면 Keystore 토큰으로 복원 · 로그아웃하면 토큰 삭제 ·
  nonce 불일치 401 → 실패 문구 · `error=no_store` 문구 · 서버가 토큰을 거부(401) → 토큰 지우고 로그인 화면 ·
  서버 `complete?app=android` 302 → Chrome → 앱(no_session 문구) · 게스트로 사용하기 → 다시 열어도 게스트 · 출시 빌드 `LOGIN_ENABLED=false`.
- 검증 중 고친 것: 인터넷 권한 없음(앱이 서버를 처음 부름) · `/api/store` 매장 이름 키는 `storeName` · 디버그 예시 데이터가 '게스트 쓰던 기기'로 보여 로그인 화면이 안 뜸 ·
  초대코드 칸에 한글 자판이 떠 한글이 들어감(영문 자판 + 영문·숫자만) · 키보드가 버튼을 가림(imePadding).
- 코드리뷰(독립 에이전트) 뒤 고친 것: 200 인데 JSON 이 아닌 응답(공용 와이파이 로그인 페이지)·본문 읽다 끊김·Keystore 오류로 앱이 죽음 → 모두 잡아 로그인 화면 ·
  launcher 의 singleTask 가 로그인 중 Custom Tab 을 지움 → 콜백만 받는 `AuthRedirectActivity`(화면 없음, AppAuth 방식)로 넘기고 singleTask 제거 ·
  깨진 %인코딩 콜백으로 앱이 죽음 · 다른 앱이 `?error=아무 글` 로 로그인 화면에 글을 띄움 → 로그인 시작 전 콜백은 버리고 모르는 사유는 고정 문구 ·
  최근 앱에서 다시 열면 첫 콜백을 또 처리 · 시작 때 빈 화면 → 로딩 표시('불러오는 중') · 시작 때 네트워크 오류면 이유 문구(토큰은 남겨 다음에 다시) · 프로세스 종료 뒤 돌아온 교환 중 버튼 막음.
- 2·3회차 확인: 이상한 콜백 두 개에 앱이 살아 있고 문구 없음 · 브라우저에 있는 동안 앱 프로세스를 죽여도 콜백으로 로그인되고 Custom Tab 이 닫힘 · 서버를 끄고 열면 로딩 → '네트워크 오류' · 단위 테스트.
- main #44(게스트 로그아웃) 병합 뒤: 게스트 로그아웃하면 웹처럼 로그인 화면으로(다시 열어도 로그인 화면). 출시 빌드는 로그인을 숨겨 빈 게스트 그대로.
- 남은 한계: 로그인 중 홈 화면 아이콘으로 돌아오면 런처의 작업 초기화로 Custom Tab 이 빠진다(에뮬레이터 확인, launchMode 와 무관). nonce 는 남아 있어 그 브라우저에서 마저 로그인하면 들어온다.
- 못 본 것: 실제 소셜 로그인(로컬에 OAuth 키 없음, 운영 계정 금지). 로컬 dev 서버의 `/login` 은 에뮬레이터(10.0.2.2)에서 빈 화면 — Next dev 가 다른 호스트의 개발 리소스를 막는 것으로 보이며 운영과 무관(확인 안 함).

## ✅ 완료 · 설정에 게스트 로그아웃·고객센터·사용 안내 (`claude/settings-guest-logout`, v0.8.0)

### 요구 (2026-12-03, 사용자 "앱 게스트로 쓰는데 로그아웃이 어디 있냐")
- 웹 `/menu`·iOS(#79·#80)에는 있는데 안드로이드 설정에만 없는 줄을 넣는다. 계정 관리·회원탈퇴는 로그인 기능이 생길 때.

### 구현
- 설정 메뉴 둘째 묶음(웹 `/menu` 차례): 고객센터 · 사용 안내 · 로그아웃(꺾쇠 없음). 묶음 아래 안내 줄 "게스트 데이터는 이 기기에만 저장돼요. 로그아웃하면 모두 삭제됩니다."(iOS 끝 문장 "로그인하면 계정으로 옮길 수 있어요"는 앱에 로그인이 없어 뺌).
- 로그아웃: 웹 `AsideGuestLogout` 문구의 확인 창(기존 `ConfirmSheet` 를 settings 패키지에서 같이 쓰게 `internal`). 확인하면 `GuestStore.reset()`(빈 매장으로 다시 쓰고 `.broken` 백업도 지움) · 떠 있는 알림 지우기 · 캘린더 탭으로 · 토스트. 예약 알람은 데이터가 바뀌면 `ReminderScheduler.sync` 가 이미 정리한다. 웹 확인 창의 'SNS 계정 연동' 안내는 앱에 로그인이 없어 뺀다(iOS 와 같음).
- 고객센터: 웹 `/inquiry` 를 브라우저로 연다(iOS 와 같음, 게스트도 쓸 수 있는 문의 폼).
- 사용 안내: 웹 `MAIN_TOUR_STEPS` 6단계를 `DetailSheet` 한 장 목록으로(iOS `GuideView`). 앱에 없는 기능 문구(빈 칸 눌러 등록·멤버·네이버·쿠폰/회원권·예약 검색·예약 요청)는 뺀다.
- 아이콘은 웹 `AsideMenuIcon` inquiry·guide, `AuthActionIcon` logout 경로 그대로.

### 남긴 것
- 넓은 화면 왼쪽 메뉴(웹 `Aside` 아래 고객센터·사용 안내·로그아웃)는 이번 범위 밖.
---

## ✅ 완료 · 예약 안내 메시지 (`claude/notice-message`, v0.7.0)

### 요구 (2026-12-03, PM. 웹 `hair_reservations` `claude/reservation-notice-message` 와 같은 기능, iOS 는 이번에 빼요)
- TAS 는 무료라 서버가 문자·알림톡을 보내지 않는다. 사장님이 글을 복사하거나 자기 폰 문자·카카오톡으로 보낸다.
- 문구 틀 3종(예약 확정·변경·취소). 설정 > 안내 메시지에서 고치고, 기본 문구로 되돌리기(확인 창). 값: {고객명} {날짜} {시간} {서비스} {담당자} {매장명} {예약 조회 링크}. 기기(게스트 스냅샷 `messageTemplates`)에 저장, 웹 게스트와 같은 모양.
- 예약 상세 '손님에게 안내 보내기' → 시트: 종류 고르기, 값이 채워진 글(고칠 수 있음), 복사하기·문자 보내기·카카오톡으로 보내기. 결과는 토스트.
  - 문자: `ACTION_SENDTO smsto:번호` + `sms_body`. 번호 없으면 받는 사람 없이 열고 안내.
  - 카카오톡: `ACTION_SEND` text 를 `com.kakao.talk` 에. 없으면 시스템 공유 창. Kakao SDK 안 씀.
- 취소·변경(날짜·시간·담당자·서비스) 직후 토스트 '안내 보내기' 버튼으로 권한다(강요 없음). 노쇼·완료·결제는 권하지 않는다. 확정은 온라인 예약(로그인) 전용이라 앱엔 아직 없다.

### 구현
- `domain/MessageTemplate.kt`: 웹 `features/messages/template.ts` 이식(기본 문구, 채우기: 값이 다 빈 줄은 뺌, 정리, 날짜 표기, 상태 변경 → 종류). 테스트 `MessageTemplateTest`.
- `LocalDbSnapshot.messageTemplates`.
- 토스트에 동작 버튼 하나(웹 ToastContainer 와 같은 8초, 누를 수 있게).
- 화면 2개(PM 승인 뒤): 설정 안내 메시지 화면, 안내 보내기 시트(`DetailSheet`).

### 영향 파일
- `domain/MessageTemplate.kt`(새), `domain/Models.kt`, `ui/components/TasToast.kt`, `ui/calendar/ReservationDetailSheet.kt`·`ReservationDetailView.kt`, `ui/settings/SettingsScreen.kt`, `ui/nav/AsideMenu.kt`·`TabIcon.kt`, `MainActivity.kt`.
- 새 부품(PM 승인): `TasTextArea`(FormControls, TasTextField 와 같은 테두리·라벨), `MessageTemplateScreen`, `ReservationMessageSheet`(+`MessageSend.kt` 복사·문자·카카오톡). `SegmentedTabs` 는 보기 탭에서 꺼내 같이 쓴다.

### 리뷰에서 고친 것
- TalkBack 을 켜면 버튼 달린 알림은 저절로 닫지 않는다(머티리얼 스낵바와 같다, ✕ 로 닫음). 알림을 읽을 때 '안내 보내기 버튼이 있어요'까지 읽는다.
- 문자 앱·공유 창에 다녀오는 동안 알림 시간을 세지 않는다. 앱이 멈춘 뒤 시작한 타이머는 돌아왔을 때 처음부터(그렇지 않으면 '공유 창을 열었어요'가 돌아오자마자 사라졌다). 상세 창(Dialog)의 생명주기는 멈추지 않아 액티비티 것을 쓴다.
- 문구 틀: 값 버튼은 커서 자리(처음엔 끝)에 넣고 칸으로 초점. 흐린 버튼은 '사용 중지됨'으로 읽힘. 1000자 넘는 붙여 넣기는 넘는 부분만 자른다(이모지 반쪽 없이).
- (2회차) 넘는 글자는 방금 넣은 글에서만 뺀다(있던 글 끝을 지우지 않음). 돌아와 다시 센 알림 시간을 기록해 다른 창으로 옮겨 그려도 바로 사라지지 않는다. TalkBack 켜고 끄기를 따라간다. 빈 문구 저장 시 칸으로 초점.
- '문구 틀 바꾸기' 링크 누르는 자리 48, 종류 고르기 묶음 이름 '안내 종류'.
- 안내 시트는 화면을 다시 만들면(회전·다크 모드) 닫힌다. 되살리면 되살아난 상세 창 뒤에 깔려 가려졌다. 상세는 남아 한 번 더 누르면 된다.

### 확인 (Small_Phone 에뮬레이터 5600, 카카오톡 없음)
- 상세 '손님에게 안내 보내기' → 시트(확정 문구, 담당자·매장명 채움). 복사하기 토스트, 문자 보내기 → Google 메시지에 번호·본문 채워 열림, 카카오톡으로 보내기 → 카카오톡이 없어 시스템 공유 창으로 넘어가고 돌아오면 '카카오톡이 없어 공유 창을 열었어요.'.
- 취소 → '예약을 취소했어요 · 안내 보내기' → 취소 문구 시트. 변경(서비스 바꿈) → '예약을 바꿨어요' → 변경 문구 시트. '문구 틀 바꾸기' → 설정 안내 메시지.
- 설정: 값 넣기(끝에) → 저장 토스트 → 기본 문구로 되돌리기 확인 창 → 되돌림, 저장 파일 `messageTemplates` 비워짐. 다크 모드 전환 뒤 상세 그대로·시트 다시 열림.
- 단위 테스트 `MessageTemplateTest` 통과.
- 확인 못 함: 실제 카카오톡 설치 기기(카카오톡이 바로 열리는지), 삼성 메시지 등 제조사 문자 앱의 `sms_body`, TalkBack 실제 낭독.

### 결정 필요
- 예약 추가 직후에도 확정 안내를 권할지(웹도 지금은 안 권함).
- 넓은 화면으로 회전하면 상세 창도 닫히는 것(이번 변경 전부터, 레이아웃이 바뀌며 새로 그림).
- 앱 전체 작은 버튼(ActionButton 30·토스트 ✕ 32)이 48 보다 작다. 웹 크기를 따른 것이라 앱 전체로 정할 일.

---

## ✅ 완료 · 태블릿 점검 (`claude/tablet-check`, v0.6.5)

### 요구 (2026-12-03, 세 플랫폼 태블릿 동시 점검)
- 큰 태블릿(Pixel Tablet 1280×800dp) 가로·세로를 처음으로 본다. 웹(`hair_reservations`)과 같은 폭 화면에 맞추고, 명백히 깨진 것만 고친다.

### 고친 것
- 넓은 화면 가운데 창(`DetailSheet`, 예약 추가·상세·고객 상세·설정 창 전부)이 키보드를 피하지 않아 아래 입력칸·저장 버튼이 키보드 밑에 들어갔다(가로·세로 둘 다). 키보드 위 남은 자리의 가운데로 올리고 높이도 그만큼 줄인다(웹은 브라우저가 화면을 줄여 같은 결과). 바텀시트(좁은 화면)는 그대로.
- 매출 요약 카드가 늘 2열이었다. 웹 `RevenueKpiGrid` 처럼 창 폭 1080 초과 5열, 640 초과 3열, 그 이하 2열. 금액은 웹처럼 좁으면 줄내림(한 줄 고정을 뺌).
- 주 보기: 넓은 화면은 겹침 수 비율로 칸을 나누는데, 세로 태블릿에서 한 날에 겹침이 몰리면 다른 날 칸이 55dp 로 줄어 머리줄 "11.29 일"이 잘렸다. 나눈 한 칸이 64 보다 좁으면 좁은 화면처럼 64 × 겹침 수 + 가로 스크롤 + 이름만 카드.

- (사용자 요청 "가로모드일때 예약내역 PC처럼 우측으로", 안드로이드·iOS 둘 다) 넓은 화면(641dp 이상, 왼쪽 메뉴가 나오는 폭) 월·연 보기는 고른 날·달 예약 목록이 달력 오른쪽 기둥(웹 `ReservationListSection` 641px 이상: 폭 30%, 200~280, 왼쪽 선, 제 안에서 스크롤). 달력 줄은 남은 높이를 같은 높이로 나눠 채운다(웹 grid-auto-rows: 1fr, `FillRows`·`fillRowHeights`). 높이가 모자라면 달력만 스크롤. 폰은 그대로(달력 아래 목록).
- Play 태블릿 스크린샷 6장 `store/tablet-screenshots/`(2560×1440, 16:9). 휴대전화 6장과 같은 화면, 매출은 30일 그래프와 신규 고객이 있는 예시.

### 확인
- Pixel Tablet 에뮬레이터 가로·세로: 캘린더 일·3일·주·월·년, 예약 상세·추가, 고객 명단·상세(수정), 매출, 설정(매장·서비스·담당자·알림). 회전해도 입력 중인 예약 추가·고객 수정·메모 태그 그대로.
- 폰 크기(720×1280)로 바꿔 KPI 2열·주 가로 스크롤·바텀시트·월 아래 목록 그대로 확인. 글씨 1.3배 매출 확인. 단위 테스트(줄 높이 `FillRowHeightsTest` 추가) 통과.

### 결정 필요
- 웹 데스크톱 월 칸은 격자선, 고른 칸 옅은 바탕, 그날 이름 전부(모바일은 1명 또는 건수)다. 안드로이드 넓은 화면은 아직 모바일 칸 그대로(간격 3·좌우 12, 건수). 칸이 커진 만큼 웹 데스크톱 칸으로 옮길지 정해야 한다.

### 그대로 둔 것 (웹과 같음)
- 목록·설정 화면이 넓은 폭을 꽉 채운다. 웹 데스크톱도 최대 폭이 없다.
- 매출 추이 x축 마지막 날짜 끝 글자가 둥근 모서리에 살짝 잘린다. 웹도 같은 구조(스테이지 border-radius + overflow).
- 안드로이드에는 따로 '게스트 시작' 화면이 없다(바로 게스트 캘린더).

---

## ✅ 완료 · 세 플랫폼 공통 UX 세 가지 (`claude/ux-three-fixes`, v0.6.4)

### 요구 (2026-12-03, 스토어 캡처 검토에서 나옴. 웹·iOS 도 같은 기준으로 동시에 고침)
- A. 고객 상세 예약 내역이 오래된 순이라 최근 방문을 보려면 '더 보기'를 여러 번 눌러야 했다.
- B. 매출 화면 담당자 줄 첫 칩과 보기 탭이 둘 다 "전체"라 헷갈린다.
- C. 일·3일·주 타임라인 긴 카드의 글씨가 카드 세로 가운데에 떠서 시간 눈금과 안 맞아 보인다.

### 구현
- A. `domain/CustomerDetail.kt` `customerReservationsNewestFirst` (날짜 내림차순, 같은 날은 시작 시각 내림차순). 5건씩 더 보기는 그대로. 네이버 예약 링크는 `lastOrNull` → `firstOrNull` 로 바꿔 '가장 최근 예약'의 뜻을 유지. 노쇼 수·적립금 이력의 예약 찾기는 순서와 무관.
- B. `RevenueScreen.kt` 담당자 줄 첫 칩 "전체" → "담당자 전체". 보기 탭 "전체"는 그대로.
- C. 원인: `ReservationCard` 내용 Column 이 `Arrangement.Center`. `Top` 으로. 일·3일·주가 같은 카드를 써서 한 곳만 고침.

### 확인
- 단위 테스트 `CustomerDetailTest` 에 정렬 테스트 추가. 리뷰 3회 결함 없음.
- 에뮬레이터(Small_Phone): 일·3일·주 카드 내용 위 정렬, 매출 "담당자 전체", 고객 상세 최신 순과 더 보기(다음 5건이 더 오래된 것) 확인.
- 알아 둘 것: 최신 순이라 앞으로 올 예약이 지난 방문보다 위에 온다(날짜 내림차순 그대로).

---

## 🟡 진행 — Play 내부 테스트 (`claude/release-signing` #38 v0.6.3 · `claude/play-auto-upload` 자동 업로드)

### 요구 (지시자 2026-12-02 "안드로이드도 테스트진행하자", "업로드해서", "머지하면 자동 업로드")
- iOS TestFlight처럼 Play 내부 테스트로 기기에 깔아 보기. main 머지 때 자동으로 올리기.

### 구현
- 출시 서명(#38): 저장소 밖 `keystore.properties`(git 제외)가 있을 때만 release 서명. 업로드 키 `~/tas-release.jks`(별칭 tas)는 사용자가 만들고 비밀번호도 사용자만 앎. Play 앱 서명 사용. minify 안 켬(kotlinx.serialization 규칙 확인 필요).
- 첫 AAB 0.6.3(versionCode 1)은 2026-12-02 사용자가 콘솔에서 직접 올림.
- 자동 업로드 `.github/workflows/play.yml`: main push 커밋 메시지에 `[play]`가 있거나 수동 실행 때만. 비밀값으로 키·keystore.properties를 만들고 `bundleRelease -PversionCode=실행번호+1` → 내부 테스트(completed). iOS `[tf]`와 같은 방식.
  - `versionCode`는 `-PversionCode`가 없으면 1(로컬 빌드).
  - 필요한 비밀값: `PLAY_KEYSTORE_BASE64`·`PLAY_KEYSTORE_PASSWORD`(저장소·키 비밀번호 같음)·`PLAY_SERVICE_ACCOUNT_JSON`.

- 스토어 등록정보(`claude/play-listing`): `store/listing.md`(이름·설명 한국어), 스크린샷 6장(`store/screenshots/`, 가짜 데이터·데모 상태바), 그래픽 이미지 `store/feature-graphic.png`.

### 남은 것 (사용자)
- 서비스 계정(sweepea-billing)에 TAS 앱 권한('앱을 테스트 트랙으로 출시'). 2026-12-02 기준 API가 "caller does not have permission".
- 위 비밀값 3개 넣기. 그 뒤 `[play]` 머지로 첫 자동 업로드 확인.

---

## ✅ 완료 — 폴드 접고 펴도 화면 상태 그대로 (`claude/fold-keep-state`, v0.6.2)

### 요구 (지시자 2026-10-28 "응 네추천대로 해줘")
- 폭이 640dp(`WIDE_MIN`)를 넘나들면(폴드 접기·펴기) 캘린더 날짜·보기·열린 상세, 매출 기간·보기·차트 상세, 고객 검색어 등 화면 안 상태가 처음으로 돌아간다. 18-1 '접고 펴도 그대로'와 어긋남.

### 원인
- `MainActivity.TasApp` 이 좁을 때(`if (!wide)` 탭바 위)와 넓을 때(왼쪽 메뉴 옆 카드 안) 화면 `screen()` 을 **다른 자리**에서 부른다. Compose 는 부르는 자리가 다르면 다른 화면으로 보고 새로 만들어, `rememberSaveable` 값이 버려진다. 18-2(왼쪽 메뉴)에서 자리가 둘로 갈린 회귀로 보인다.

### 구현
- 화면을 부르는 자리를 하나로: `Column { Row(weight 1) { [넓고 폈을 때 AsideMenu] Box(weight 1){ screen() } } ; [좁을 때 MobileTabBar] }`. 넓을 때만 Row 바탕·내비게이션 바 여백·카드 모양을 Modifier 로 켠다. 새 컴포넌트 없음(`movableContentOf` 는 자리가 둘인 구조가 남아 안 씀).
- 영향 파일: `MainActivity.kt`, `plan.md`, `app/build.gradle.kts`(0.6.2).
- 넓은 화면 카드 바탕(Surface)은 메뉴를 폈을 때만 Box 가 칠한다(닫힘은 Row, 좁음은 Column 이 같은 색 — 겹쳐 칠하지 않게).

### 확인
- 고치기 전 재현: 폴드 에뮬레이터에서 월별·11월로 바꾼 뒤 `wm size 884x2208` → 일별·오늘로 돌아감.
- 고친 뒤 폴드 에뮬레이터 접힘↔펼침: 캘린더 월별·날짜, 열린 예약 상세(넓으면 가운데 창 ↔ 좁으면 아래 시트), 매출 7일·담당자·매출 일별목록, 매출 그래프 차트 상세(열린 채), 고객 검색어(키보드 열린 채) 모두 그대로. 메뉴 닫힌 넓은 화면, 어두운 화면(메뉴 폄·닫힘) 그대로.
- 휴대폰(720×1280) 화면·탭바 그대로. 단위 테스트 142개 통과. 리뷰 3회 — 1회차 겹쳐 칠하기 정리, 2·3회차 결함 없음(3회차 plan 문구 3곳 정리).
- 회귀 테스트 없음: 이 저장소에 androidTest(Compose UI 테스트) 설정이 없다. 화면 구조를 다시 둘로 가르면 같은 문제가 난다(MainActivity 주석에 이유를 적어 둠).
- 이 단계 밖(그대로 둠): 월 보기 아래 목록은 화면 **높이**로 lazy/일반 목록을 바꿔(`MonthView.kt` compact) 접고 펼 때 목록 스크롤만 처음으로 갈 수 있다. 날짜·보기·상세는 그대로.

---

## ✅ 완료 — 20단계: iOS 에만 있던 게스트 기능 따라잡기 (지시자 2026-10-27 "iOS에만 있는 6개 전부 안드로이드에 맞춰줘", "디자인은 웹 기준")

한 기능 = 한 브랜치·한 PR. 생김새는 웹 정의를 이식하고, 웹에 없는 기능(20-4)은 웹 시각 언어 + iOS 동작을 따른다.

| # | 기능 | 웹 | iOS | 상태 |
|---|------|----|-----|------|
| 20-1 | 고객 명단 검색어 하이라이트 | `search-highlight.ts`·`HighlightMatch` | `SearchHighlight.swift` | ✅ v0.3.0 |
| 20-2 | 고객 합치기 | 게스트는 숨김(tas #303) | `CustomerMergePicker` | ⏭ 안 함 — 웹 게스트처럼 숨김 유지, iOS 도 숨김(tas-ios #67) |
| 20-3 | 넓은 화면 매출 차트(추이·담당자별) | `RevenueChartGrid`(데스크톱) | `RevenueView` extraCharts | ✅ v0.4.0 |
| 20-4 | 예약 등록하며 결제완료 | 없음 | `ReservationCreateView` 결제 칸 | ✅ v0.6.0 |
| 20-5 | 캘린더 담당자 필터 | 헤더 둘째 줄 '전체보기' 선택(`Header.tsx` StyledAssigneeFilter — 전체·미지정·담당자·휴직자 묶음) | `CalendarView` 필터 바 | ✅ v0.5.0 |
| 20-6 | 고객 상세 방문 통계·첫 방문 | 없음 | (삭제, tas-ios #67) | ⏭ 안 함 — 지시자 2026-10-27 "특별히 추가 안해도" |

### 20-4 예약 등록하며 결제완료 (`claude/android-create-paid`, v0.6.0) — ✅
- 웹 예약 추가(`ReservationCreate`)엔 없고 iOS(`ReservationCreateView` paymentSection)에만 있다 — 웹에 없는 기능이라 생김새는 웹 결제 칸(`ReservationPaymentSection` 의 '적립 적용' 체크 행·고르는 칸)을 따른다.
- 예약 추가 시트 맨 아래(요청사항 다음)에 위 1px 선 · '결제완료로 등록' 체크 · 켜면 '결제수단'(기본 카드, 웹 PAYMENT_METHOD_OPTIONS 에서 '적립금' 뺀 9종 — 잔액 확인이 필요해 상세 결제에서) · 안내 한 줄.
  안내: 적립 예정액이 있으면(서비스 적립을 켠 매장·받은 돈 수단) '결제 n원 · 적립률 r% → m원 적립', 없으면(적립 안 켬·0%·할인) 'n원으로 결제완료 처리됩니다.'(iOS 문구, iOS 는 '원로'라 조사만 고침). 가격 0원이면 '가격을 입력해야 결제완료로 등록할 수 있습니다.'
- 저장: 예약을 만든 뒤 기존 결제 저장(`applyPayment`)을 그대로 — 한 줄(고른 수단, 가격 전액), 적립은 웹 결제 규칙(서비스 적립을 켠 매장만, 받은 돈 × 적립률 — 할인 등은 0). 새 예약이라 변경 이력은 남기지 않는다.
  iOS 는 할인으로 결제해도 적립했는데, 웹 결제 규칙을 따른다(차이로 기록).
- 가격 0원에 결제완료를 켜면 저장 막기('결제할 금액이 없습니다. 가격을 입력하거나 결제완료를 꺼 주세요.'), 고르는 칸 밖 수단(적립금 등)도 막기.
- 테스트: 등록+결제(줄·결제완료·적립·고객 잔액·이력 없음), 할인 결제 적립 0, 적립 끈 매장, 0원·목록 밖 수단 막기, 새 고객 적립, 네이버 예약금 수단.
- 검증 3회차(리뷰는 따로 띄운 QA): 1회차 — 적립 0이면 안내에 적립 문구 없음, 목록 밖 수단 막기, 0원 문구 보강, 조사 '원으로'. 2회차 — 0원 안내 미리, 소수 적립률 표기. 3회차 — 웹 적립 규칙 직접 대조(대상 수단·버림·켜는 조건 같음), 오류 땐 안내 숨김, 안내 낭독(liveRegion).
  에뮬레이터(휴대폰): 등록+카드 결제 → 결제완료·900원 적립·고객 잔액·변경 이력 없음 확인(데이터 원복), 어두운 화면, 할인·0원 안내.

### 20-5 캘린더 담당자 필터 (`claude/android-calendar-assignee-filter`, v0.5.0) — ✅
- 웹 `layout/Header.tsx` StyledToolRow(헤더 둘째 줄): 왼쪽 담당자 고르기(`StyledAssigneeFilter` — 알약, 32 높이, 12 글자, 최소 폭 128·좁으면 96, 오른쪽 12 화살표)
  · 오른쪽 알림 종(· 고객 검색 — 안드로이드엔 헤더 검색이 없어 해당 없음). 넓은 화면(641 이상)은 한 줄에 이어 붙는다.
  → 안드로이드 좁은 화면: 1줄 '오늘 · ‹ › · 날짜 · ＋예약', 2줄 '담당자 고르기 …… 종'(종을 1줄에서 2줄로 옮긴다 — 웹과 같게). 넓은 화면: 한 줄에 날짜 뒤 '담당자 고르기 · 종'.
  안드로이드 보완: 헤더가 600dp(글자 배율만큼 늘림) 보다 좁으면(폴드에 왼쪽 메뉴를 편 약 470dp — 날짜가 잘렸다) 넓은 화면도 2줄. 담당자 칸은 최대 200dp(말줄임).
- 고르는 목록(웹 option·optgroup): 전체보기 · 미지정(회색 점) · 재직 담당자(색 점) · '휴직자' 묶음 · '퇴직자' 묶음. 고른 줄은 연보라 바탕 + 굵게. 기존 `TasSelect` 에 알약 모양만 더해 재사용.
- 거르기(웹 Calendar·Timeline·Month·Year·ReservationListSection): 전체 = 모두, 미지정(0) = 담당자 없음(null·0), 그 밖 = 그 담당자.
  일·3일·주 타임라인, 월 칸·아래 목록, 연 달별 건수·합계·아래 목록에 모두. 목록 제목 뒤 ' · 이름'(웹 modalTitle). 알림 종(곧 시작)·신규 배지(첫 방문)는 거르지 않는다(웹과 같다).
- 고른 값은 화면 상태(rememberSaveable) — 새로 열면 전체보기(웹도). 탭을 옮겼다 오면 전체보기로(날짜·보기와 같은 기존 동작, 웹은 세션 동안 유지).
  고른 담당자가 지워지면 전체보기로 거른다(웹은 칸만 '전체보기'고 화면이 비는 버그).
- 웹 버그로 본 것(웹에서 따로): '미지정'일 때 웹은 카드는 담당자 없는 예약을 보이는데 합계(getDailyRevenue·getMonthlyRevenue 의 matchAssignee)는 0으로 빼서 0원 — 안드로이드는 카드와 같은 기준.
- 테스트: 거르기 판정(전체·미지정 null/0·담당자·지운 담당자) 유닛 5.
- 검증 3회차(리뷰는 따로 띄운 QA): 1회차 — 지운 담당자 선택 빈 화면, 담당자 칸 최대 200, 주석. 2회차 — 한 줄 기준 520→600dp, 펼침 상태를 헤더로(폭 바뀔 때 닫힘). 3회차 — 글자 배율 반영, 칸 이름·목록 제목 한 곳.
  에뮬레이터: 휴대폰 일·월·연·미지정, 어두운·글자 1.3배, 알림 종, 다른 화면 고르는 칸 / 폴드 메뉴 폄(2줄)·접음(1줄)·922dp·글자 1.5배·펼친 채 폭 바꾸기.

### 20-3 넓은 화면 매출 차트 (`claude/android-revenue-charts`, v0.4.0) — ✅ (신규 컴포넌트 지시자 승인 2026-10-27)
- 웹 `RevenueChartGrid` 는 641px 이상에서만 보인다(640 이하 `display: none` — 휴대폰은 요약 카드·일별 목록만). 안드로이드도 640dp 초과(펼친 폴드·태블릿)에서만.
  위치: 요약 카드(KPI) 아래, 일별 목록 위. 보기 '전체'·'매출 그래프'에서(웹 revenueViewTab all/chart, '매출 그래프' 칩도 넓은 화면만).
- 후속(v0.6.1, 웹 tas v0.66.3 과 함께): 어두운 화면 추이 막대가 고정 채움 `BrandFill`(#6526D9)이라 바탕 대비 2.3:1 → 글자색 `Brand`(어두운 화면 #A57BFF, 5.6:1·차트 보라 바탕 위 4.4:1). 밝은 화면은 같은 색 그대로. iOS 는 이미 AccentColor(어두운 #A57BFF)라 해당 없음. 같이: 빈 도넛 고정 #E5E7EB → `LightGray`(어두운 #3A3A3C, 웹 --light-gray-color).
- 카드 6장(웹 순서·문구 그대로, 2열 → 900dp 이하 1열):
  ① 기간별 매출 추이(막대 + 0·절반·최대 눈금, 눌러 그날 상세) ② 결제수단 비중(도넛 + 범례 7종, 결제완료 기준)
  ③ 예약비중(도넛, 전화·방문·네이버·온라인) ④ 담당자별 매출(전체비율 띠 + 막대) ⑤ 담당자별 취소율(상위 5) ⑥ 고객별 노쇼율(상위 5, 이름 → 고객 상세)
- 계산(`domain/RevenueCharts.kt`, 웹 `getRevenueInsights`·`getOperationInsights`·`revenueChartUtils` 이식): 날짜별 합계(충전 포함·담당자 필터 땐 뺌),
  결제수단별(받은 돈 7종만), 채널별, 담당자별, 담당자 취소율·고객 노쇼율(반올림 %, 웹 정렬). 색 `PAYMENT_METHOD_COLORS`·`CHANNEL_COLORS` 그대로.
- 누르면 상세: 기존 `RevenueMetricSheet` 를 제목·요약을 받는 꼴로 넓혀 재사용(웹도 같은 `RevenueMetricModal`).
- 신규 컴포넌트: `RevenueChartGrid`(웹 같은 이름 이식, 카드·도넛·막대는 이 파일 안 private) — 안드로이드에 차트 그리는 화면이 없다. 지시자 승인 후 작성.
- ~~남은 문제(이 단계 밖)~~ → v0.6.2 에서 고침(`claude/fold-keep-state`): 폭이 640dp 를 넘나들면(폴드 접고 펴기) 매출 화면 기간·보기·열린 상세가 처음으로 — `MainActivity` 가 좁을 때·넓을 때 화면을 다른 자리에서 그려 저장 키가 달라서(18-1 '그대로'와 어긋남). 차트 상세도 이제 640dp 를 넘나들어도 열린 채 남는다(v0.6.2 에서 확인).
- 웹과 다르게 둔 것: 좁은 화면에서 '매출 그래프'가 골라져 있으면 웹은 요약 카드만(차트는 CSS 로 숨김), 안드로이드는 '전체'(요약 + 일별 목록)로 보인다. 막대 툴팁(마우스 hover 전용)은 안 옮김 — 낭독은 막대마다 '날짜 금액'. 긴 기간이면 막대가 6dp 까지 좁아 누르기 어렵다(웹도 같다, 같은 날 상세는 일별 목록에서도).
- 테스트: 계산 유닛(웹 revenue 테스트 경우 + 충전·담당자 필터·0원 기간 빈 상태).
- 검증 3회차(리뷰는 따로 띄운 QA):
  1회차 — 막대 최소 높이 순서, 비율 반올림(나누기 먼저), 동점 정렬(날짜순), 노쇼 행 낭독, remember, 빈 상태 여백, Y축 글자 위치 고침.
  2회차 — 2열 같은 높이에서 FlowRow 범례 줄이 빠지던 것(IntrinsicSize·고정 높이 둘 다) → SubcomposeLayout 최소 높이, 차트 상세 저장.
  3회차 — 큰 금액·큰 글자 Y축 잘림, RTL 배치, 카드 제목 heading.
  에뮬레이터: 폴드 1열·2열(922dp)·접힘, 밝은/어두운, 담당자 9명, 회전 유지, 글자 1.3배, 휴대폰 회귀.

### 20-1 검색어 하이라이트 (`claude/android-search-highlight`)
- `domain/CustomerList.kt` 에 `findMatchRange` — 웹 `findMatchRange` 이식(일반 부분일치 먼저 → 초성 부분일치, 대소문자 무시는 선택). Kotlin 문자열도 UTF-16 이라 웹과 같은 인덱스.
- 고객 명단 이름에 걸린 구간만 `WarningBgSoft`(웹 `--warning-bg-soft`, 글자색 그대로). 웹 `AddressCustomerSummary` 처럼 `caseInsensitive`·trim 한 검색어.
  웹 mark 의 모서리 2px 는 Compose 글자 배경에 줄 수 없어 뺀다.
- 웹 헤더 검색 레이어(`HeaderSearchLayer`)의 하이라이트는 안드로이드에 헤더 검색이 없어 해당 없음.
- 테스트: 웹 `search-highlight.test.ts` 경우 그대로 `CustomerListTest` 에.
- 검증: 유닛 통과 · 에뮬레이터(폰) 초성 'ㄱㅁ' → 김민지 '김민' · 'KIM' → Joakim Lee 'kim'(대소문자 무시, 잠깐 넣은 시험 고객은 원복) · 어두운 화면(웹과 같은 16% 노랑).

---

## ✅ 완료 — 19단계: 알림 종 (`claude/android-notification-bell`, v0.2.0)

### 요구 (지시자 2026-10-27 "알림 벨도 그대로 진행해줘", iOS 와 같이)
- 웹 헤더 알림 종(`NotificationCenter`) 중 게스트에서 쓸 수 있는 칸 = **곧 시작하는 예약** 하나. 예약 요청·네이버·쿠폰/회원권 만료는 로그인 때.

### 구현
- `domain/Upcoming.kt` — 웹 `features/notifications/upcoming.ts` 이식(1시간 안 이른 순 · 그 뒤 오늘 다음 예약 하나 · '20분 후' 표기 · 종 표시). 테스트 `UpcomingTest`(웹 테스트와 같은 경우).
- `ui/calendar/NotificationCenter.kt` — 종(32 투명 버튼, 빨간 숫자/보라 점, 낭독 '알림, 곧 시작하는 예약 있음') · 알림 시트(공용 `DetailSheet`, 회색 띠 칸 제목, 연한 파랑 줄 = 태그·시각·고객·서비스 / 담당자).
  칸이 하나라 종류 탭 없음(웹 `tabs.length > 2`). 줄을 누르면 시트를 닫고 그 예약 상세.
- 헤더 '+ 예약' 왼쪽에 종. 캘린더의 1분 시계를 분 경계에 맞춰 '오늘'·'곧 시작'을 같이 다시 센다.
- 토큰: `NotificationUnreadBg`(--notification-unread-bg), `LabelTone.Purple`(--brand-color-*). 어두운 화면 점은 밝아지는 `Brand`(진한 brand-fill 은 바탕에 묻힌다 — iOS 와 같은 판단).

### 검증
- 유닛 통과 · 에뮬레이터(게스트 오늘 3건 20·45·150분 후) — 종 보라 점, 시트 두 줄(1시간 밖은 빠짐), 줄 → 예약 상세, 어두운 화면, 낭독 이름.

---

## ✅ 완료 — 18단계: 폴드·듀오(접는 화면·넓은 화면) (`claude/android-wide-layout`, #29 묶음으로 main 반영 v0.1.0 — 18-3 경첩만 ⬜)

### 요구 (지시자 2026-10-26 "폴드랑 듀오도 진행해야 할 것 같은데" · "배포 끝나면 폴드랑 듀오 진행해줘")
- 웹은 641px 이상이면 아래 탭바 대신 왼쪽 메뉴(Aside, 200px 어두운 바탕) + 헤더 왼쪽 메뉴 버튼. 펼친 폴드(약 673dp)·태블릿이 이 폭.

### 18-1 접고 펴도 그대로 — ✅ (v0.6.2 에서 회귀 고침)
- ⚠️ 18-2(왼쪽 메뉴)에서 화면을 그리는 자리가 둘로 갈려 깨졌던 것을 v0.6.2 에서 다시 맞춤(`claude/fold-keep-state`).
- 접힘↔펼침(화면 크기 바뀜) 때 탭·날짜·보기·열린 상세가 그대로(rememberSaveable·DetailStack). 상세는 넓으면 가운데 창, 좁으면 아래 시트로 바뀐다.
  확인: 폴드 에뮬레이터(7.6" 1768×2208, 세로 경첩)에서 상세를 연 채 `wm size 884x2208`(접힌 폭) ↔ 원래대로.

### 18-2 넓은 화면 = 웹 데스크톱 배치 — ✅
- 640dp 초과면 `AsideMenu`(웹 `layout/Aside.tsx` 이식 — 로고·매장명·게스트 / 예약관리 일·3일·주·월·년 / 예약추가·고객추가 / 설정: 매출·매장·적립금·서비스·담당자·고객 명단 + 앱 전용 '알림·약관')
  + 헤더 맨 왼쪽 메뉴 버튼(웹 StyledAsideToggle, 펼침/접힘). 펴면 본문이 둥근 카드(위·오른쪽·아래 6). 펴 둔 상태는 다시 켜도 그대로(웹 aside-visible).
- 넓은 화면에선 웹처럼 보기 탭·'+ 예약'·'+ 고객'을 감추고 메뉴가 대신한다. 640dp 이하는 지금 그대로(아래 탭바).
- 메뉴 → 화면 요청은 알림 예약 열기와 같은 방식(`CalendarCommand`·`addRequested`). 아이콘은 `TabIconKind` 에 웹 AsideMenuIcon 그대로 더함(설정 메뉴 아이콘도 이걸 씀).
- 메뉴 색 `AsideBg`(#1C1C1E, 어두운 화면 #111113 — 바탕과 구분)·`AsideText` 등. 상태 표시줄 자리는 늘 바탕색(어두운 메뉴 위 밝은 화면 아이콘이 안 보여서).
- 확인: 폴드 에뮬레이터 밝은/어두운 — 메뉴 펴기·접기, 주별·매출·고객추가(창 열림)·고객 명단 / 폰(720×1280) 그대로 / 단위 테스트 통과.
- 신규 컴포넌트: `AsideMenu`·`AsideToggleButton`(웹 Aside·헤더 토글 이식) — 사후 보고.

### 18-3 경첩(듀오 두 화면·폴드 반쯤 접힘) — ⬜ 확인 못 함
- 이 에뮬레이터는 경첩을 앱에 알려주지 않는다(device_state DEFAULT 만). 경첩 위치를 피하는 배치(창·카드가 경첩에 걸치지 않게)는
  androidx.window 가 필요하고 실제 기기 없이 확인할 수 없어 보류. 웹에도 없는 동작이라 지시자 결정 필요.

---

## ✅ 완료 — 17단계: 어두운 화면(시스템 테마 따라) (`claude/android-dark-mode`, #29 묶음으로 main 반영 v0.1.0)

### 요구 (지시자 2026-10-24 "테마를 맞춰서 지원해야지"·"시스템 테마 따라가면 좋을 듯", 2026-10-26 "웹이랑 안드로이드 다크모드")
- 세 플랫폼 같은 값 — 웹 `prefers-color-scheme: dark`(tas #310)·iOS `Theme.swift`(v0.21.0)와 같은 어두운 값. 글자 7:1(배지)·4.5:1(글자색), 배지 바탕이 카드와 구분.

### 구현
- `TasTokens.kt` — `TasColors` 를 밝은/어두운 두 벌(`LightPalette`·`DarkPalette`, `TasPalette`)로. `TasColors` 는 지금 테마의 벌을 돌려주는 컴포저블 속성이라 화면 코드는 그대로.
  `TasTheme` 이 `isSystemInDarkTheme()` 로 고르고 머티리얼 색도 두 벌. 창 배경(`values-night/themes.xml`)·시스템 바 아이콘(`SystemBarStyle.auto`)도 따라간다.
- 두 뜻이던 색을 나눔(웹과 같게): 바탕 `Surface`, 흰 글자를 얹는 채움 `BrandFill`·`BlueFill`·`DangerFill`·`NaverFill`, 검정 바탕 `InverseBg/Text`. `White`·`Brand` 는 흰 글자·글자색 전용.
- 그리기(`drawBehind`) 안에서 테마 색 — `Modifier.drawBehindThemed { colors -> }`. 취소·노쇼 빗금도 어두운 화면에선 흰 빗금.
- 상태 배지 어두운 표 `RESERVATION_STATUS_BADGE_STYLES_DARK`, 라벨 배지(`LabelTone`)·알림 바탕도 테마 따라. 서비스 칩은 `tintText`/`tintFill`(iOS 와 같은 55% 섞기).
- 화면에 직접 적힌 색(카드 글자 #0f172a·네이버 예약금 상자·변경 이력 카드 등)을 토큰으로.

### 검증
- 단위: 어두운 배지(글자 7:1·카드와 1.3:1) · 어두운 글자색 토큰 16개(#1C1C1E·#2C2C2E 위 4.5:1) · 채움 위 흰 글자(두 벌) 추가, 전체 통과.
- 에뮬레이터 어두운 화면: 일·월 캘린더(예약 카드·배지·칩), 예약 상세, 고객 명단, 매출, 설정, 시작 화면 / 밝은 화면 그대로.

### 다음
- 폴드·듀오(접는 화면·큰 화면) 대응 — 지시자 2026-10-26.

---

## ✅ 완료 — 15-2단계: 손님 지각 알림 (`claude/android-late-alert`, #29 묶음으로 main 반영 v0.1.0)

### 요구 (지시자 2026-10-22)
- "예약시간 지나서 손님 안 올 때" 알림. **기준은 매장에서 설정**(폰마다가 아니라 매장 설정 — 그 매장의 모든 폰이 같은 기준).
- 웹에 없는 앱 기능. 서버 푸시(온라인 예약 요청·네이버 예약·회원권/쿠폰 기간)는 15-3 이후.

### 구현
- `StoreSettings.lateAlertMinutes`(0 = 끔, 없으면 15) — 게스트 스냅샷의 매장 설정에 둔다. 웹·서버엔 아직 없어 로그인 이관 땐 빠진다(서버 단계에서 같은 이름으로).
- `domain/Reminder.kt` — 지각 알림: 시작 + 기준분, 진행 중이고 **결제 안 된** 예약만(결제했으면 손님이 온 것). 시작 전 알림과 같은 틀(종류 `ReminderKind`).
- 알람은 종류별로 따로(지각은 액션 `REMINDER_LATE`), 알림도 종류를 태그로 — 같은 예약의 두 알림이 서로 덮지 않는다. 울릴 때 다시 확인(그새 완료·노쇼·결제면 안 띄움).
- 매장 관리에 '지각 알림' 카드 — 끔 · 5 · 10 · 15 · 20 · 30분 후, 고르면 바로 저장.

### 검증
- 단위 테스트(시각·내용·제외·기본값·두 종류 함께). 에뮬레이터: 13분 전 시작 예약을 넣자 15:25:00 정확한 알람(`REMINDER_LATE`) →
  15:25:00 정각 "손님이 아직 안 오셨나요? / 15:10 김민지 · 남성커트 — 예약 15분 지남", 누름 → 상세(노쇼 버튼). DB 백업으로 복구(cmp 일치).

---

## ✅ 완료 — 16단계: 앱 아이콘 (`claude/android-app-icon`, #29 묶음으로 main 반영 v0.1.0)

### 요구 (지시자 2026-10-22 — "앱 아이콘도 만들어줘 웹이랑 iOS 확인해서")
- 웹(`public/favicon/android-chrome-512x512.png`, PWA)과 iOS(`AppIcon.appiconset`) 모두 **보라 그라데이션 + 흰 안락의자**. 같은 그림으로.

### 구현
- 적응형 아이콘(minSdk 26 이라 이것만): 앞면 = 웹 `public/logo/logo.svg` 의 의자 path 그대로(벡터), 보이는 72dp 의 약 60%(웹 아이콘 비율),
  바탕 = 웹 아이콘의 대각선 그라데이션 `#7C4EE7 → #5A1FBE`(웹 png 에서 뽑아 양끝으로 늘림), 모노크롬(테마 아이콘) = 같은 의자.
- iOS 는 위→아래 그라데이션(`#8B5CE8 → #5A2DAA` 근처)이라 조금 다르다 — 안드로이드는 웹을 따른다(CLAUDE.md).

- Play 스토어 등록용 512px PNG: `store/play-icon-512.png` — 같은 그라데이션·의자 크기로 `store/play-icon-512.svg` 에서 뽑았다
  (앱에 들어가지 않는다. 그림을 바꾸면 svg 를 고치고 다시 뽑는다).

### 검증
- 에뮬레이터 앱 서랍에서 확인(원형 마스크 안 의자). 알림의 큰 아이콘도 이 아이콘으로 바뀐다.

### 리뷰 3회 · 기능검증 (2026-10-22)
- 1회: 같은 내용인 `ic_launcher_round` 를 뺌(minSdk 26 — 런처가 직접 둥글게 자른다) · Play 스토어용 512px 아이콘을 같은 벡터에서 뽑아 `store/` 에.
- 2회: README 에 아이콘 위치(res·store) 추가. 3회: 지적 없음.
- 기능: 둥근 아이콘을 뺀 뒤에도 홈 화면·앱 서랍 아이콘 정상.

---

## ✅ 완료 — 15-1단계: 예약 알림(기기 알림) (`claude/android-reminder`, #29 묶음으로 main 반영 v0.1.0)

### 요구 (지시자 2026-10-22 — "푸시알림" → "둘 다": 기기 알림 먼저, 서버 푸시는 로그인과 함께)
- 예약 시각 N분 전에 휴대폰 알림. **웹·iOS 에 없는 기능**이라 화면은 지시자 결정대로:
  - 설정 메뉴에 '예약 알림' 줄 — 끔 · 10분 · 30분 · 1시간 전 중 고름(네이티브 선택 상자 `TasSelect`), 기본 30분.
  - **정확한 시각**(지시자 선택) — `USE_EXACT_ALARM`(API 33+) · `SCHEDULE_EXACT_ALARM`(31~32). 못 쓰면 대략 알림으로 물러선다.
    Play 심사에서 '캘린더 앱' 용도 설명이 필요하다(반려 위험 — 지시자 확인함).

### 구현
- `domain/Reminder.kt` — 알릴 예약 고르기(진행 중 예약만: 취소·노쇼·완료·확정대기 제외), 울릴 시각, 제목·내용. 7일 안 · 최대 100건(기기 알람 수 제한).
- `notify/` — 알림 채널, 예약 알람 맞추기(`ReminderScheduler.sync`: 데이터가 바뀔 때마다 다시 맞춤), 울릴 때 다시 확인 후 알림(`ReminderReceiver`),
  재부팅·시각 변경 때 다시 맞춤(`ReminderRestoreReceiver`).
- 알림을 누르면 앱이 열리고 그 예약 상세가 뜬다.
- 알림 권한(Android 13+): 처음 실행 때 한 번 묻고, 설정에서 알림을 켤 때 권한이 없으면 다시 묻는다.
- 아이콘은 웹 종 아이콘(`NaverSyncNotification` 의 bell path).

### 검증
- 단위 테스트(고르기·시각·제외·한도) · 에뮬레이터에서 가까운 시각 예약으로 실제 알림 · 알림 눌러 상세 · 설정 바꾸면 다시 맞춤.
- 결과(2026-10-22): 처음 실행에 권한 질문 → 허용. 32분 뒤 예약을 넣자 14:15:00 정확한 알람(`exactAllowReason=policy_permission`) →
  14:15:00 정각 "예약 30분 전 / 14:45 김민지 · 남성커트". 알림 누름 → 앱이 열리며 그 예약 상세. 설정 '끔' → 알람 취소(`alarm_cancelled`),
  예약 삭제(백업 복구) → 알람 취소(`pi_cancelled`). DB 는 백업으로 복구(cmp 일치), 알림 설정도 30분으로 되돌림.
- 남은 것: 알림 큰 아이콘이 안드로이드 기본 로봇 — 앱 아이콘(런처)이 아직 없다(별건).

### 리뷰 3회 · 기능검증 (2026-10-22)
- 1회: 7일 밖 예약은 앱을 안 열면 영영 안 걸림 → 하루 한 번 채우는 대략 알람 · 최근 앱에서 다시 열면 알림 인텐트로 상세가 또 열림 →
  `FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY` 무시 · 데이터가 바뀔 때마다 100번 다시 걸기 → 맞출 알람이 같으면 건너뜀 · '예약 알림' 두 번 읽힘.
- 2회: 건너뛰기 때문에 강제 중지(알람 삭제) 뒤 다시 열어도 안 걸림 → 프로세스 첫 sync 는 늘 다시 건다(강제 중지 0 → 다시 열기 1 확인).
- 3회: README 반영.

### 다음 — 15-2: 서버 푸시(계획만)
- 로그인 · tas 서버에 기기 토큰 저장/발송 API · Firebase(FCM) 프로젝트 · 발송 이벤트(새 예약 요청·네이버 예약 등)를 정한 뒤 진행.

---

## ✅ 완료 — 14-3단계: 캘린더 연 보기 (`claude/android-calendar-year`, #29 묶음으로 main 반영 v0.1.0)

### 요구 (지시자 2026-10-22 — "안드로이드 계속 진행해줘")
- 웹 모바일 연 보기 `Year.tsx` + 달 목록(`ReservationListSection` 의 month 필터).

### 구현
- `domain/CalendarView.kt` — `Year`(‹ › 해 단위, 제목 "2026"), `reservationsByMonth`(그 해 열두 달을 한 번에, 달마다 날짜·시작 순).
- `ui/calendar/YearView.kt` — 4 × 3 달 칸(옅은 회색·둥글기 5·간격 5): 달 숫자(이번 달 옅게·고른 달 꽉 차게) · 건수/매출 · '자세히'(그 달 월 보기).
  숫자·건수는 아래 목록만 바꾸고, 화면 전환은 '자세히'만(웹 규칙).
- 월 보기와 같이 쓰도록 뺐다: `DateCircle`(웹 Num), `CalendarGridWithList`(낮은 화면이면 한 스크롤), `ReservationListSection`(새 파일 —
  날짜 목록은 ＋, 달 목록은 날짜별 "2026-10-20 (1)" 알약 제목, 알약은 위에 붙는다).
- 년 탭 → 오늘의 해 + 목록 이번 달. 해를 옮겨도 목록 달은 그대로(웹 filterWithinTarget). '자세히' → 그 달, 목록은 오늘이 그 달이면 오늘, 아니면 1일.

### 웹과 다르게 한 것
- 달 숫자 읽기 "10월 예약 목록 보기, 이번 달"(웹은 숫자만 "10"). 건수 버튼은 매출까지 읽는다.
- 알약 제목은 반투명+흐림 대신 흰 띠(흐림이 없어 붙었을 때 카드가 비친다).

### 검증
- 단위 테스트(해 이동·제목·달 목록) · 에뮬레이터에서 웹 375px 와 비교.

### 리뷰 3회 · 기능검증 (2026-10-22)
- 1회: 날짜 알약 제목이 글자 없는 상자에 머리글이 붙어 머리글 이동에서 날짜가 안 읽힘 → 합쳐서 읽기 · 열두 달을 한 번에 나누기.
- 2회: 깨진 날짜("2026-1")에서 substring 이 죽음 → 두 자리 달만 받는다 + 테스트.
- 3회: 테스트 읽기 쉽게.
- 기능: 년 탭 → 올해·이번 달 목록 · 달 숫자/건수 → 목록 전환 · 알약 위에 붙기 · '자세히' → 그 달 월 보기(목록 1일) · 가로 화면.

---

## ✅ 완료 — 14-2단계: 캘린더 월 보기 (`claude/android-calendar-month`, #29 묶음으로 main 반영 v0.1.0)

### 요구 (지시자 2026-10-22 — "안드로이드 계속 진행해줘")
- 웹 모바일 월 보기: `Days`(요일 줄) + `MonthWrap`·`Month`·`Num`·`ReservationList`(칸) + `ReservationListSection`(아래 목록).

### 구현
- `domain/CalendarView.kt` — `Month`(‹ › 는 달 단위, 다음·이전 달 1일), `monthGrid`(1일이 든 주 일요일 ~ 말일이 든 주 토요일), `listDateWithin`(웹 filterWithinTarget).
- `domain/Revenue.kt` `bookedRevenueTotal` — 목록 머리줄 합계(웹 getDailyRevenue 'booked').
- `ui/calendar/MonthView.kt` — 요일 줄(정기휴무 틴트) · 날짜 격자(좌우 12·간격 3·칸 최소 40, 날짜 원 30: 오늘 옅게·고른 날 꽉 차게, 앞뒤 달 "9/27")
  · 칸 내용: 1건이면 이름 줄(담당자 색, 취소·노쇼 빗금+취소선), 2건 이상이면 건수 · 아래 목록(회색 머리줄 "10월 22일 · N건 · 합계 · ＋", 예약 카드).
- 월 탭 → 오늘 + 목록 오늘. 달을 옮기면 목록은 같은 달이면 그대로, 아니면 그 달 1일(웹과 같음 — '오늘'·날짜 선택도).
- 목록 ＋ 는 그날 10:00 으로 예약 추가(`ReservationCreateSheet` 에 `initialDate`·`initialStart`).

### 웹과 다르게 한 것
- 날짜 원 읽기에 "오늘"·휴무를 덧붙인다(웹은 오늘은 색만, 휴무는 칸 안 숨은 글자).

### 검증
- 단위 테스트(격자 5·4·6주, 달 이동, 목록 날짜, 합계) · 에뮬레이터에서 웹 375px 와 비교 · TalkBack 라벨.

### 리뷰 3회 · 기능검증 (2026-10-22)
- 1회: 낮은 화면(가로)에서 격자가 잘리고 목록이 0 이 되던 것 — 격자 밑에 160dp 가 안 남으면 격자·목록을 한 스크롤로
  · 건수 버튼은 날짜 원과 같은 이름·동작이라 낭독기에서 숨김 · `--brand-color-border` 토큰 · 요일 목록 `WEEKDAYS` 재사용
  · 목록 계산 remember · 날짜를 바꾸면 목록 맨 위부터.
- 2회: 앞뒤 달 날짜 "12/31" 이 360dp 칸에서 잘림 — 좌우 여백 8→4(웹은 8) + 그래도 넘치면 글자 축소.
- 3회: README 갱신 · 주석 자리 정리.
- 기능: 월 탭 → 오늘 · 건수/날짜 → 목록 전환 · 이전 달 → 목록 1일 · 이름 줄 → 예약 상세 · 목록 ＋ → 그날 10:00 예약 추가
  · 가로 화면 한 스크롤 · 2027-01 격자(12/27~12/31) · 목록 맨 위로.

---

## ✅ 완료 — 14-1단계: 캘린더 보기 탭 + 3일·주 보기 (`claude/android-calendar-views`, #29 묶음으로 main 반영 v0.1.0)

### 요구 (지시자 2026-10-22 — "안드로이드 계속 진행해줘", 추천 순서 3번 "캘린더 다른 보기")
- 웹 모바일 `MobileViewTabs` 세그먼트 탭. 이번엔 **일·3일·주**만 — 월(14-2)·년(14-3)은 다음 PR 에서 탭과 같이 붙인다.
- 웹 `Calendar.tsx`·`WeekWrap`·`Week.tsx`·`Timeline.tsx`(3일·주) 이식.

### 구현
- `domain/CalendarView.kt` — 보기 종류, 칸 날짜(`getRangeDates`), ‹ › 이동 폭(1·3·7, 주는 그 주 일요일 기준), 머리 제목(`CalendarHeading.setMonth`).
- `DayTimeline` 을 여러 칸으로 일반화: 일 = 한 칸(오프셋 55), 3일·주 = 머리줄 "10.22 목"(24) + 칸(오프셋 25).
  - 3일: 세 칸이 폭을 나눈다. 주: 칸 폭 64 × 그날 최대 겹침 수, 넘치면 가로 스크롤(시간축은 고정), 열 때 오늘 칸을 가운데로.
  - 좁은 칸(3일·주)의 카드는 이름만(신규 배지도 뺀다 — 웹 `forcedDetail === 'name'`).
  - 날짜 머리줄을 누르면 그날 일 보기. 오늘 = 브랜드색 굵게, 다른 달 = 회색. 휴무 칸은 일 보기와 같은 바탕.
- 탭: 일·3일 → 오늘, 주 → 오늘이 든 주. 헤더 ‹ › 읽기 "이전3일·다음주" 등(웹 `A11Y_DIRECTION`).

### 웹과 다르게 한 것
- 웹 제목은 해가 걸친 주에서 "2025 / 2025 / 12 - 2026 / 1" 로 연도를 두 번 쓴다(`fullYear` + `setMonth()` 가 둘 다 연도를 넣음) — 앱은 "2025 / 12 - 2026 / 1".
  웹도 같이 고쳤다(tas `claude/heading-cross-year`). 이 글자는 16sp 로 360dp 에 안 들어가 앱은 그때만 글자를 줄인다(autoSize 12~16sp), 웹은 두 줄로 접힌다.
- 다른 달 날짜 글자: 웹 `--gray-color`(대비 1.4:1) 대신 보조 글자색 `DarkGray2`(4.8:1).

### 검증
- 단위 테스트(칸 날짜·이동·제목) · 에뮬레이터에서 웹 375px 와 나란히 비교 · TalkBack 라벨.

### 리뷰 3회 · 기능검증 (2026-10-22)
- 1회: 넓은 화면(>640dp)은 웹 데스크톱처럼 주를 겹침 수 비율로 나누고 카드를 다 보인다 · 휴무일 머리줄 읽기("10월 19일 보기, 정기휴무")
  · 요일 목록 하나로(`WEEKDAYS`) · 날짜별 예약 한 번에 묶기 · 칸 수 계산 도메인으로(`maxLanes`) + 테스트.
- 2회: 3일·주 칸의 날짜 없는 "정기휴무" 중복 읽기 제거 · 좁아질 때 오늘 칸 다시 가운데 · 칸 수 한 번만 계산.
  보류: 제목 읽기가 범위가 아니라 날짜 하나 — 웹도 같다(입력 값).
- 3회: README 구조·상태 갱신 · 경계 테스트(토요일 주 시작, 3일 뒤로, 3일 제목).
- 기능: 탭 전환 · 3일 ‹ › · 주 넘기기(해 걸침 제목 자동 축소) · 머리줄 → 일 보기 · 카드 → 예약 상세 · 가로 화면(640dp)·넓은 화면(731dp)
  · 정기휴무(월) 바탕·읽기 — DB 백업 후 잠시 바꿨다가 복구(cmp 일치).

---

## ✅ 완료 — 13-4단계: 설정 — 적립금 관리 (`claude/android-settings-point`, #29 묶음으로 main 반영 v0.1.0)

### 요구 (지시자 2026-10-22 — "안드로이드 계속 진행해줘")
- 매장 관리에서 '적립금 시스템 사용'을 켜면 설정 메뉴에 '적립금 관리'(웹 `/settings/point`, PointManageSection).

### 웹에서 가져오는 것 (기준 tas v0.64.10)
- 소개(POINT) · 위에 붙는 줄: 탭(내역·적립·설정, 고른 것 옅은 파랑) + '전체 잔액 n원'.
- 내역: '현재 적립금 보유 고객 전체 내역'(n명) — 잔액 있는 고객(잔액 큰 순) 카드: 이름(→ 고객 상세)·연락처(→ 전화)·잔액(파랑),
  이력(최근부터: 종류 · ±금액 / 설명 · 잔액 · 시각, 예약에 묶인 것은 누르면 예약 상세).
- 적립: '고객 적립금 조정' · 검색(이름·연락처) · 고객 카드(이름·연락처·잔액 + 금액 칸 · 적립 · 차감). 이력 '수동 적립'·'수동 차감'.
- 설정: '적립 방식' 카드(수정 → 취소·저장, 바뀐 게 없으면 저장 안 눌림) — 서비스 금액 % 적립(켜면 % 칸, 100 넘으면 100) · 충전하는 방식.
  충전을 켜면 '충전 기준' 카드: 기준금액 + 추가금 · 삭제(하나 남으면 0 으로) · '추가 적립 n%' · '기준 추가'(누르면 바로 수정 모드).

### 웹과 다르게 둘 것 / 웹 버그
- 웹 차감은 잔액을 0 아래로 내리지 않으면서 이력엔 친 금액을 그대로 적어 잔액이 '-2,000원'처럼 남았다 → 실제로 뺀 만큼만 적는다(0 이면 아무것도 안 함).
  웹도 따로 고친다. 잔액이 Int 를 넘는 적립은 받지 않는다(충전과 같은 막기).

### 영향 파일
- `domain/PointManage.kt`(신규 — 수동 적립·차감, 검색, 정책 검사) + 테스트, `ui/settings/PointManageScreen.kt`(신규), `SettingsScreen.kt`(메뉴 줄 — 적립금 시스템을 켰을 때만).

### 검증 (2026-10-22)
- 단위 3(목록·검색, 수동 적립·차감(실제로 뺀 만큼, Int 넘침 막기), 정책 칸). 전체 101 통과.
- 에뮬레이터(적립금 시스템 켠 시험 데이터): 메뉴에 '적립금 관리'(켰을 때만), 내역(잔액 고객·이력), 적립 5,000 → 이력 '수동 적립',
  9,000 차감(잔액 5,000) → 잔액 0·이력 -5,000(웹은 -9,000·잔액 -4,000 으로 적는다), 설정 수정 → 충전하는 방식 켬 → 충전 기준 카드 →
  100,000 + 10,000 저장. 확인 뒤 데이터 되돌림.
- 고친 것: 탭과 '전체 잔액'을 한 줄에 억지로 넣으니 금액이 '171,850 / 원'으로 꺾임 → 웹처럼 640 이하는 잔액이 다음 줄 오른쪽 끝.
- 못 한 것: TalkBack.
- 리뷰 3회(2026-10-22): 1회차 — 웹 설정의 삭제·차감 버튼은 옅은 빨강 바탕(--danger-bg)인데 흰 바탕이었다 → ActionTone.DangerSoft 를 만들어
  매장 휴업일 삭제·담당자 삭제/영구 삭제·적립 차감·충전 기준 삭제에(예약 상세 취소·노쇼는 웹도 흰 바탕이라 그대로). 2·3회차 지적 없음.
- 기능검증 추가: 적립 탭 연락처 검색('4567'), 내역의 '결제 적립'(예약에 묶인 이력) → 예약 상세가 위로. 시험 데이터 되돌림.

## ✅ 완료 — 13-3단계: 설정 — 담당자 관리 (`claude/android-settings-assignee`, #29 묶음으로 main 반영 v0.1.0)

### 요구 (지시자 2026-10-22 — "안드로이드 계속 진행해줘")
- 설정 메뉴 '{담당자} 관리' = 웹 `/settings/assignee`(AssigneeManageSection, 게스트 모바일).

### 웹에서 가져오는 것 (기준 tas v0.64.10)
- 소개(ASSIGNEE) · 재직자 / 휴직자 / 퇴직자 묶음(제목 16 굵게, 없으면 '등록된 데이터가 없습니다').
- 카드: 담당자 색 테두리(44)·왼쪽 막대 4·10 둥글게·색 옅은 바탕, 색 점 + 이름 + 상태 배지(재직 초록·휴직 노랑·퇴직 회색) + '수정'.
  보기: 값 있는 것만 연락처·메모·English·日本語·中文 / 근무 요약(같은 시간끼리 묶음: '월~금 10:00~20:00 · 토 휴무').
  휴직·퇴직은 근무 대신 점선 안내. 수정(파란 테두리): 이름·상태·연락처·메모·색·다국어 이름·요일별 근무(근무/휴무 + 시작~종료).
  **고치는 즉시 저장**(웹과 같다 — 저장 버튼 없이 '완료'). 상태를 퇴직으로 / '삭제' = 퇴직 확인창. 퇴직자만 '영구 삭제'(예약 n건은 미지정으로).
- 아래 '{담당자} 추가' → 이름·상태·연락처·색·메모 + 취소/추가(이름 비면 아무것도 안 함). 새 번호 = 가장 큰 번호 + 1.
- 계산은 웹 `calendarStoreAssigneeHelpers.ts`·`features/assignees/model.ts`(summarizeSchedule·splitAssigneesByStatus) 이식.

### 웹과 다르게 둘 것
- 색: 웹은 브라우저 색 고르기. 안드로이드엔 없어 서비스 카테고리처럼 메모 태그 8색 중에서.

### 영향 파일
- `domain/AssigneeManage.kt`(신규) + 테스트, `ui/settings/AssigneeManageScreen.kt`(신규), `SettingsScreen.kt`(메뉴 줄), `StoreManageScreen.kt`(시간 칸을 같이 쓰게).

### 검증 (2026-10-22)
- 단위 5(추가 번호·색·기본 근무, 고치기·요일 범위, 영구 삭제 → 예약 미지정, 다국어 이름, 근무 요약·상태별 나누기). 전체 98 통과.
- 에뮬레이터: 메뉴 '담당자 관리' → 재직·휴직·퇴직 묶음(카드 색 막대·상태 배지·근무 요약 '월~금 10:00~20:00 · 토~일 휴무'·퇴직 점선 안내),
  수정(파란 테두리, 요일별 근무 — 휴무 칸 회색), 토 근무 켜기 → 바로 저장, 상태 휴직 → 휴직자로 옮겨감, 퇴직 고름 → 확인창 → 퇴직,
  영구 삭제 → '예약 7건은 미지정으로' 확인창 → 삭제·예약 미지정, 추가(번호 = 가장 큰 번호 + 1, 그 번호 기본 색, 평일 근무). 확인 뒤 데이터 되돌림.
- 고친 것: 보기 머리에서 '수정'이 가운데로 밀림(이름·빈칸이 폭을 나눠 가짐) → 이름 + 배지를 한 묶음으로.
- 못 한 것: TalkBack, 한글 이름 입력(에뮬레이터 adb 입력 영문·숫자만).
- 리뷰 3회(2026-10-22): 1회차 — 수정 머리 한 줄에 버튼이 많아(퇴직자는 삭제·완료·영구 삭제) 이름 칸이 360dp 에서 약 50dp,
  320dp 에선 거의 사라짐 → 웹 모바일처럼 이름 칸이 왼쪽 폭을 다 쓰고 상태 고르기는 다음 줄(320dp 에서 약 90dp). 2·3회차 지적 없음.
- 기능검증 추가: 요일 시작 시간 고르기(월 09:00) 바로 저장, 수정 중 회전해도 수정 모드 유지. 시험 데이터 되돌림.

## ✅ 완료 — 13-2단계: 설정 — 매장 관리 (`claude/android-settings-store`, #29 묶음으로 main 반영 v0.1.0)

### 요구 (지시자 2026-10-22 — "안드로이드 계속 진행", 설정 나머지 화면)
- 설정 메뉴 '매장 관리' = 웹 `/settings/store`(StoreManageSection, 게스트 모바일).

### 웹에서 가져오는 것 (기준 tas v0.64.10)
- 소개(STORE, "영업시간과 휴업일을 설정합니다.") + 카드 5개(1px 옅은 회색·8 둥글게·그림자 sm, 안 10 8, 제목 16 굵게, 오른쪽 '수정' → '취소'·'저장'):
  - 매장 정보: 이름(16 굵게) + 업종 배지(이모지·이름) / 수정: 매장 이름(비면 '매장 이름을 입력해 주세요.')·업종(분류별 목록, '선택 안 함').
  - 영업시간: 오픈·마감(시간 고르기, 수정 중에만, 바뀐 게 없으면 저장 비활성).
  - 정기 휴무: 설명 + 월~일 7칸(고르면 브랜드 색 채움, 수정 중에만) / 없으면 '정기 휴무 없음'.
  - 휴업일: 수정 중 날짜 + '추가'(비면 '휴업일을 선택해 주세요.', 있으면 '이미 등록된 휴업일입니다.'), 목록 '2026년 10월 22일 (목)' + '삭제'.
  - 기능 사용: '적립금 시스템 사용' 체크(바로 저장) + 게스트 안내(회원권·쿠폰·고객 예약은 로그인 후).
- 저장마다 알림('매장 정보가 저장되었습니다.' 등). 업종 목록은 웹 SHOP_INDUSTRIES 를 옮겨 표시어(담당자·서비스) 판정과 한 출처로.

### 웹과 다르게 둘 것
- 매장명 다국어 칸은 고객 예약 서비스를 켠 매장만 보인다 — 게스트는 켤 수 없어 넣지 않는다.

### 영향 파일
- `domain/StoreManage.kt`(신규 — 업종 목록·검사·휴업일 추가·날짜 표시) + 테스트, `domain/Labels.kt`(업종 → 분류를 목록에서).
- `ui/settings/StoreManageScreen.kt`(신규), `ui/settings/SettingsScreen.kt`(메뉴 줄).

### 검증 (2026-10-22)
- 단위 3(업종·표시어 한 출처, 매장 정보 검사, 휴업일 추가·날짜 표시). 전체 93 통과.
- 에뮬레이터: 메뉴 '매장 관리' → 카드 5개(웹과 같은 배치). 업종(분류 머리글 + 이모지) 헤어샵 저장 → 배지·알림, 영업시간 시간 고르기 09:00 저장,
  정기 휴무 월 저장, 휴업일 빈 추가 → '휴업일을 선택해 주세요.', 오늘 추가 → 목록, 같은 날 → '이미 등록된 휴업일입니다.', 저장,
  적립금 시스템 켜기 → 알림. 캘린더: 9시부터, 오늘(휴업일) 붉은 배경. 확인 뒤 원래 데이터로 되돌림.
- 고친 것: 휴업일 오류를 줄 안에 두니 '추가'가 오류 쪽으로 내려앉음 → 웹처럼 줄 아래로.
- 웹과 같게 둔 것: 바뀐 게 없을 때 '저장'은 눌리지 않지만 모양은 같다(웹도 disabled 모양이 없다). 마감이 오픈보다 일러도 검사 없음(웹 같음).
- 못 한 것: TalkBack, 한글 매장 이름 입력(에뮬레이터 adb 입력 영문만).
- 리뷰 3회(2026-10-22): 1회차 — 고르는 칸(TasSelect)이 비활성일 때 웹 :disabled 처럼 회색(영업시간 칸이 보기 모드에서도 고칠 수 있어 보였다).
  2·3회차 지적 없음(웹은 usePointSystem 을 메뉴 노출에만 쓴다 — 적립금 관리 메뉴는 13-3).
- 기능검증 추가: 정기 휴무 수정 중 화 고르고 회전 → 고른 값 유지, 취소 → 원래대로(저장값 그대로).

## ✅ 완료 — 13-1a: 앱 안 알림(토스트) — 웹 모양 + 종류 아이콘 (`claude/android-toast`, #29 묶음으로 main 반영 v0.1.0)

### 요구 (지시자 2026-10-21 — "앱 아이콘 말고 직관적인 거 없나" → "맞춰서 넣으면 될 것 같은데")
- 서비스 저장 알림이 안드로이드 기본 Toast 라 왼쪽에 앱 아이콘(아직 없어 로봇)이 나왔다 → 웹 `ui/ToastContainer` 모양의 앱 안 알림으로.
  웹도 같이 종류 아이콘(성공 ✓ · 오류 ! · 안내 i)을 넣는다(tas #305).

### 웹에서 가져오는 것
- 헤더(48) 아래 50 · 가운데 · 화면 폭 − 32 안 · 여러 장은 8 간격으로 쌓임 · 3초 뒤 사라짐 · 같은 문구·종류는 겹쳐 쌓지 않음 · ✕ 닫기.
- 성공 #1a7f3c · 오류 --danger-color · 안내 #1e293b, 흰 글자 13 굵게(500), 8 둥글게, 그림자, 위에서 8 내려오며 나타남(0.18초).
- 낭독: 웹 role=alert 처럼 바로 읽는다(라이브 영역). 초점은 빼앗지 않는다.

### 영향 파일
- `ui/components/TasToast.kt`(신규 — 상태·그리기), `MainActivity.kt`(앱 맨 위에 얹기), `ui/settings/ServiceManageScreen.kt`(기본 Toast → 이것).
- 상세 창(대화상자 창) 위에도 보이게 — 앱 화면에 띄운 팝업은 그 뒤에 열린 창 아래로 깔렸다(저장 알림 직후 시트를 열면 가려짐).
  → 앱 화면과 각 DetailSheet 가 알림 자리를 하나씩 두고 맨 위 창의 것만 그린다(`ToastState.windows`). 옮겨 그려도 3초는 처음 띄운 때부터.

### 검증 (2026-10-21)
- 단위 1(같은 문구·종류 겹침 막기, 닫기). 전체 90 통과.
- 에뮬레이터: 서비스 저장 → 헤더 아래 초록 ✓ 알림(웹과 같은 자리·색), 바로 다른 서비스 수정 창을 열어도 알림이 창 위 같은 자리에 남고 3초 뒤 사라짐.
- 못 한 것: TalkBack 낭독, 오류(!)를 화면으로(같은 그리기 경로 — 웹은 DOM 으로 세 종류 색·아이콘 확인).
- 리뷰 3회(2026-10-21): 1회차 — 알림 ✕ 에 버튼 역할(Role.Button). 2·3회차 지적 없음.
- 기능검증 추가: 삭제 → 안내(i, 짙은 색), 연달아 두 번 저장 → 같은 문구라 한 장만, ✕ 누르면 바로 닫힘. 시험 데이터는 되돌림.

## ✅ 완료 — 13-1단계: 설정 탭 — 메뉴 + 서비스 관리 (`claude/android-settings-service`, #29 묶음으로 main 반영 v0.1.0)

### 요구 (지시자 2026-10-21 — "메뉴 + 서비스 관리", 로그아웃은 "나중에")
- 하단 탭 '설정'의 빈 화면을 웹 `/menu`(모바일 설정)로, 그중 서비스 관리(`/settings/service`)까지.

### 웹에서 가져오는 것 (기준 tas v0.64.10, 게스트 모바일 375 실측)
- 메뉴: 위 카드(매장명 · '게스트' 18 굵게) / 항목 묶음(아이콘 30 상자 + 이름 14 굵게 + ›, 줄 52) / 아래 이용약관·개인정보처리방침.
  게스트 항목은 매장 관리 · (적립금 관리) · {서비스} 관리 · {담당자} 관리 · 계정 관리 / 고객센터 · 사용 안내 · 로그아웃.
- 서비스 관리: 소개(SERVICE) · 카테고리 묶음(이름 11 굵게 · 접기 · '수정' → 이름·대표색 바꾸기) · 항목 줄(서비스 색 칩 · 소요시간 · 가격, 누르면 수정) ·
  '+ {서비스} 추가'(점선). 추가·수정 창: 카테고리(추가만, '+ 새 카테고리')·이름·다국어 이름(English·日本語·中文)·소요시간(분)·가격(원),
  수정은 삭제(확인창) 포함. 검사: 이름 비면 '{서비스}명을 입력해 주세요.', 같은 이름 '"이름" {서비스}는 이미 등록되어 있습니다.', 카테고리.
- 저장하면 오늘 이후 미결제 진행 예약 중 그 서비스를 쓰는 예약의 이름·가격·종료시간을 함께 바꾼다(가격·시간을 손으로 바꾼 예약은 그대로) +
  '예정된 예약 n건에 반영했습니다.' 알림. 계산은 웹 `calendarStoreServiceHelpers.ts` 이식.

### 웹과 다르게 둘 것 / 다음으로
- 아직 없는 화면의 메뉴 줄은 숨긴다(매장·적립금·담당자 관리는 13-2~, 계정 관리·고객센터·사용 안내·로그아웃은 로그인/온보딩 때).
  이용약관·개인정보처리방침은 웹 페이지를 브라우저로 연다.
- 순서 바꾸기(끌기)는 웹도 데스크톱 마우스로만 된다(모바일 터치에서 HTML 끌기 안 됨) → 넣지 않는다.
- 카테고리 대표색: 웹은 브라우저 색 고르기(아무 색). 안드로이드엔 기본 색 고르기가 없어 메모 태그 8색 중에서 고른다.
- 알림은 안드로이드 기본 Toast(낭독기도 읽는다).

### 영향 파일
- `domain/ServiceManage.kt`(신규 — 추가·수정·삭제·카테고리 이름/색·예약 반영·검사) + 테스트.
- `ui/settings/SettingsScreen.kt`(신규 — 메뉴), `ui/settings/ServiceManageScreen.kt`(신규 — 목록·추가/수정 창), `MainActivity.kt`(탭 연결·설정 탭을 누르면 늘 메뉴부터 — 웹 탭이 /menu).
  네 탭이 다 채워져 빈 탭 자리표시(PlaceholderScreen)는 지웠다.

### 검증 (2026-10-21)
- 단위 4(검사·입력 변환·예약 반영(손댄 가격·시간 보존, 지난·취소·결제 예약 제외)·카테고리 이름/색). 전체 89 통과.
- 에뮬레이터: 메뉴(매장명·게스트·서비스 관리·약관 링크), 서비스 목록(웹과 같은 줄·칩·시간·가격), 수정 창 이름 비우고 저장 → '서비스명을 입력해 주세요.',
  취소 → 그대로, 추가(+ 새 카테고리) → 맨 아래 새 묶음, 카테고리 수정(이름 → 123, 보라색 → 칩 색 바뀜), 삭제 확인창 → 삭제(묶음도 사라짐),
  뒤로 → 메뉴, 다른 탭 갔다 설정 → 메뉴.
- 못 한 것: 예약 반영을 화면으로(앞으로의 예약이 시험 데이터에 없다 — 단위 테스트로만), 한글 입력(에뮬레이터 adb 입력은 영문만), TalkBack.
- 웹과 같게 둔 것: 서비스를 지워도 그 카테고리 대표색은 남는다(웹 deleteService 도 색은 안 지운다).
- 리뷰 3회(2026-10-21): 1회차 — 카테고리 수정 오류를 그 칸 바로 아래로(목록 끝에 두면 서비스가 많을 때 화면 밖이라 안 보이고 안 읽혔다),
  안 쓰는 import. 2·3회차 지적 없음.
- 기능검증 추가: 앞으로의 예약 2건(손대지 않은 것·가격/시간 손댄 것)을 넣고 서비스를 수정 → 손대지 않은 예약만 종료시간이 바뀌고
  알림 '예정된 예약 1건에 반영했습니다.', 지난 예약은 그대로. 확인 뒤 원래 데이터로 되돌림. 수정 창을 연 채 회전해도 입력값 유지, 취소하면 저장 안 됨.
- 알게 된 것: 알림(Toast) 왼쪽 아이콘이 안드로이드 기본 로봇 — 앱 아이콘을 아직 안 넣었다(manifest·mipmap 없음).

## ✅ 완료 — 12단계: 예약 상세 고객명 → 고객 상세 + 상세 창 쌓기 (`claude/android-detail-stack`, #29 묶음으로 main 반영 v0.1.0)

### 요구 (지시자 2026-10-21 — "응 추천 순서대로 진행해줘", 1순위)
- 예약 상세의 고객명을 웹처럼 파란 링크로 — 누르면 고객 상세(웹 `ReservationViewSection` StyledCustomerButton, #1967D2, 13).

### 문제와 방법
- 지금은 화면마다 '고객 상세 → 예약 상세' 순서로 고정해 그린다(창은 그린 순서대로 위에 뜬다). 예약 상세에서 고객을 열면 그 아래에 깔린다.
  웹은 고객 상세가 늘 위(z 130 > 120)지만, 안드로이드는 고객 상세에서 다시 예약을 여는 길도 있어 고정 순서로는 둘 다 못 맞춘다.
- → 화면마다 `DetailStack`(연 순서대로 쌓는 목록, 회전에도 남게 글자 "r12"·"c3")과 `DetailSheets`(목록 순서대로 그리기)를 둔다.
  이미 열린 창을 다시 열면 그 위 창들을 닫아 그 창으로 돌아간다(같은 창 두 장 방지).

### 영향 파일
- `ui/DetailStack.kt`(신규 — 상세 창 쌓기·그리기), `calendar/CalendarScreen.kt`·`customers/CustomersScreen.kt`·`revenue/RevenueScreen.kt`(각자 상태 → 스택),
  `calendar/ReservationDetailSheet.kt`·`ReservationDetailView.kt`(고객명 링크) + 단위 테스트(쌓기 규칙).

### 검증 (2026-10-21)
- 단위 1(쌓기 — 새 창은 위, 열린 창을 다시 열면 그 위를 닫음). 전체 85 통과.
- 에뮬레이터: 캘린더 예약 상세 고객명(파란 링크) → 고객 상세가 위 → 고객 상세의 다른 예약 → 그 위 → 뒤로 → 고객 상세에서 처음 예약 다시 누름 →
  고객 창이 닫히고 처음 예약으로 → 뒤로 → 캘린더. 매출 지표 창 → 예약 → 고객명 → 고객 상세가 맨 위, 뒤로 두 번 → 지표 창.
- 리뷰 3회(2026-10-21): 1회차 — 상세 창을 옮긴 뒤 남은 labels·import 정리(캘린더·고객 화면). 2·3회차 지적 없음.
- 기능검증 추가: 고객 탭 이름 → 고객 상세 → 예약 카드 → 예약 상세의 고객명 → 아래 고객 창으로 돌아감 → 뒤로 → 목록.
  고객·예약 두 창을 연 채 회전해도 순서 그대로(예약이 위), 뒤로 두 번에 목록.

## ✅ 완료 — 11-2단계: 매출 지표 상세 (`claude/android-revenue-metric`, #29 묶음으로 main 반영 v0.1.0)

### 요구 (지시자 2026-10-21 — "응 괜찮아 계속 진행해줘")
- 요약 카드 5개를 누르면 웹 `RevenueMetricModal`(모바일 바텀시트).

### 웹에서 가져오는 것 (기준 tas v0.64.9)
- 총 매출·예약 건수·결제완료: 기간 안 집계 대상 예약 목록(날짜·시작·종료 세 줄 카드, 고객명·신규). 결제완료는 받은 돈이 있는 예약만.
- 신규·재방문: 고객 카드(신규 배지·이름·재방문은 'n일전/주전/달전/년전' / 방문일 / 연락처·적립금·최근 방문일·이전 방문) + 설명 한 줄(집계 기준별).
- 아래 줄: 요약('n건 · 금액' / 'n명') + 닫기. 예약 → 예약 상세, 고객 → 고객 상세(창 위로).
- 계산은 웹 RevenueSection 의 metricReservations·newCustomerEntries·returningCustomerEntries·prevVisitByCustomer·isPaidReservationTarget.

### 웹과 다르게 둘 것
- 날짜를 누르면 여는 일별 상세(`RevenueDailyDetailModal`)는 웹도 여는 곳이 없다(`onDayClick` 을 받지만 부르지 않음) → 넣지 않는다.
- 엑셀 내보내기는 다음.

### 영향 파일
- `domain/Revenue.kt`(지표 상세 + 테스트), `ui/revenue/RevenueScreen.kt`(카드 누르기), `ui/revenue/RevenueMetricSheet.kt`(신규 — 웹 RevenueMetricModal).
- `ui/calendar/ReservationInfoCard.kt` — 날짜를 맨 위에 두는 compact 변형.

### 검증 (2026-10-21)
- 단위 3 추가(지표 상세 목록·신규/재방문·이전 방문, 방문 간격, 결제완료 대상). 전체 84 통과.
- 에뮬레이터: 다섯 카드 각각 창 — 예약 건수 11건·신규 7명·재방문 1명(2주전, 이전 방문)·결제완료 2건 · 213,000원(요약 카드와 같다).
  창 안 예약 카드 → 예약 상세가 위로, 고객 카드·이름 → 고객 상세가 위로, 뒤로 가면 지표 창.
- 웹 버그 발견: 방문 간격 28~29일이 '0달전'(30으로 나눠 버림) → 안드로이드는 최소 1달. 웹은 따로 고친다.
- 웹과 같게 둔 것: 적립금·할인으로만 낸 예약도 결제완료 창에 든다(웹 isPaidReservationTarget 은 금액만 본다). 결제완료 금액엔 안 든다.
- 리뷰 3회(2026-10-21): 1회차 — 창 쌓는 순서 주석 정리. 2·3회차 지적 없음.
- 기능검증: 에뮬레이터 게스트 데이터를 웹 미리보기에 그대로 넣고 예약매출 전체·예약완료매출 전체·민호 예약매출 세 경우
  다섯 창의 요약(n건 · 금액 / n명)과 예약 목록(날짜·시간 순)·신규/재방문 고객 순서·간격 배지가 웹과 모두 같다.
  빈 목록('등록된 데이터가 없습니다')·예약완료 설명 문구, 창을 연 채 회전해도 그대로.

## ✅ 완료 — 11-1단계: 매출 탭 — 필터·요약·일별 목록 (`claude/android-revenue`, #29 묶음으로 main 반영 v0.1.0)

### 요구 (지시자 2026-10-21 — "안드로이드 계속 진행해줘")
- 하단 탭 '매출'의 빈 화면을 웹 `/settings/revenue` 모바일로. 고객 탭(10단계)이 끝나 다음 빈 탭.

### 웹에서 가져오는 것 (기준 tas v0.64.9, 모바일 375 실측)
- 헤더 '매출' · 소개(REVENUE, "기간별 매출 현황과 {담당자}별 실적을 확인합니다.").
- 필터: 오늘·7일·30일 / ‹ 시작일 · 종료일 › (누르면 시스템 날짜 선택, 간격 최대 365일) / 담당자 탭(전체 + 담당자, 가로 스크롤) /
  보기(전체·매출 일별목록) · 집계(예약완료매출·예약매출, 기본 예약매출) + (i) 설명. 기본 기간 = 이번 달 1일 ~ 오늘.
- 요약 카드 5개(2열): 총 매출(충전분 있으면 '회원권·충전 n원 포함') · 예약 건수 · 신규 고객 수 · 재방문 고객 수 · 결제완료.
- 일별 목록(최근 날짜부터): 날짜(10월 20일 / 2026년 (화)) · n건 · 합계 · 펼침 — 펼치면 그날 예약 카드 + 적립금 충전 줄. 아래 기간 합계.
- 계산은 웹 `utils/revenue.ts`(resolveRevenue·집계 대상·결제완료)와 `features/sales/model.ts`(충전 = 받은 날 매출, 담당자 고르면 뺌) 이식.

### 웹과 다르게 둘 것 / 다음으로
- 그래프는 웹 모바일(≤640)도 숨긴다 → 없음. 엑셀 내보내기는 다음(파일 저장 필요). 회원권 판매는 서버 전용이라 게스트엔 없음.
- 요약 카드 → 지표 상세 창, 날짜 → 일별 상세 창은 11-2. 예약 카드 → 예약 상세, 충전 줄 고객명 → 고객 상세는 이번에(기존 시트).

### 영향 파일
- `domain/Revenue.kt`(신규) + 테스트 — 기간·집계·충전 합산.
- `ui/revenue/RevenueScreen.kt`(신규), `MainActivity.kt`(매출 탭 연결).
- 헤더·소개(PageHero)가 고객 화면과 같아 공용으로 뺀다 — `ui/components/ScreenHeader.kt`(웹 Header·PageHero 대응).
- `ui/calendar/ReservationInfoCard.kt` — 고객명·신규 변형(날짜 숨김, 이름 → 고객 상세, 낭독기 동작 '고객 정보 보기').

### 검증 (2026-10-21)
- 단위 6(기본·빠른 기간, 기간 이동·오늘 상한, 365일 상한, 매출 = 가격 − 할인·적립금, 집계 대상, 요약·충전·신규/재방문). 전체 81 통과.
- 에뮬레이터: 웹 375 실측 값(줄 간격·칩 모양·카드)과 나란히 비교. 오늘·7일·‹ ›, 담당자(충전 빠짐), 예약완료매출, (i) 설명,
  일별목록(요약 숨김), 날짜 선택, 펼친 날 → 예약 카드(고객명·신규)·충전 줄, 이름·카드·충전 고객명 → 각 상세.
- 같이 고침(지시자 2026-10-21 "버튼들이 세로 중앙이 안맞는 경우가 많은데"): 버튼 글자가 1dp 처졌다 — 한글 글꼴 상자 위 여백 탓.
  배지에 쓰던 `lineBox` 를 공용 버튼(ActionButton·AddPill·오늘)·칩·메모 버튼·변경 이력·결제 알약에. 실측 +1.5~2px → 0~-0.5px(2배 화면).
- 리뷰 3회(2026-10-21): 1회차 — 카드 고객명 누르는 자리 24·변경 이력 한 줄 고정·날짜 숫자 Locale.ROOT·꺾쇠 아이콘 재사용·import 정렬.
  2회차 — 결제수단이 빈('') 충전은 결제완료에서 뺌(웹 `if (sale.method)`, 테스트 추가). 3회차 지적 없음.
- 기능검증: 에뮬레이터 게스트 데이터를 웹 미리보기에 그대로 넣어 같은 기간으로 비교 — 예약매출 전체·민호, 예약완료매출 전체·민호
  네 경우 요약 카드 5개·일별 합계가 웹과 모두 같다. 회전해도 필터·스크롤 유지.
- 못 한 것: TalkBack 낭독, 웹은 합계 줄이 화면 아래에 붙어 있다(여기선 목록 끝).

## ✅ 완료 — 10-5단계: 고객 상세 (`claude/android-customer-detail`, #29 묶음으로 main 반영 v0.1.0)

### 요구 (지시자 2026-10-21 — "응")
- 고객 탭 고객 이름을 누르면 고객 상세(웹 `CustomerDetail`). 게스트라 삭제(사장 전용)·병합·분리·비슷한 고객 병합은 없다(10-4 결정).

### 웹에서 가져오는 것
- 시트 제목 = 고객명, 헤더 오른쪽 '수정'(편집 중엔 '취소'·'저장'). 삭제(익명)된 고객은 보기만.
- 보기: 연락처(누르면 전화) · 적립금 · 노쇼 N회(있으면 빨강 굵게) / 고객 메모 / 적립금 이력 (n) 최근 1건 + 더보기 / 예약 내역 (n) 5건씩 + 더보기.
- 수정: 고객명·연락처 칸, 메모 태그 입력 + 추가 + 색 8개, 태그마다 '삭제'. 저장 때 검사 — 이름 비면 '고객명을 입력해 주세요.',
  연락처 비면 '연락처를 입력해 주세요.'(추가와 달리 수정은 연락처 필수), 같은 태그 '같은 메모 태그가 이미 있습니다.'.
  다른 고객과 번호가 같으면 '이미 등록된 번호입니다' 확인 — 웹의 '같은 분이에요(병합)'은 빼고 '다른 고객으로 저장'·취소만.
- 저장 = 이름 공백 제거, 연락처 숫자만, 메모 태그 통째로.

### 영향 파일
- `domain/CustomerDetail.kt`(신규) — CustomerEditForm·검사·태그 추가·번호 중복·저장·노쇼 수 + 테스트.
- `ui/customers/CustomerDetailSheet.kt`(신규) · `CustomerPointSection.kt`(이력 카드 공용으로) · `CustomersScreen.kt`(이름 누르기).
- `ui/components/DetailSheet.kt` — 헤더 오른쪽 버튼 자리(headerActions).

### 검증 (2026-10-21, 리뷰 3회 + 기능검증)
- 단위(태그·검사·번호 중복·저장·노쇼). 에뮬레이터: 보기 구성(연락처·적립금·노쇼·메모·이력·예약 내역), 같은 태그 오류, 번호 중복 확인창
  (취소 시 수정 계속), 수정 취소 → 원래 값, 이름 저장 → 제목 반영(되돌림), 태그 추가 저장, 예약 내역 5건 + 더보기(예약 8건 넣어 확인 후
  원래 데이터로 되돌림), 전체 이력 → 예약 이력 누르면 이력 창 닫고 예약 상세, 예약 카드 → 예약 상세가 위로.
- 리뷰 1회차 고침: 이름·연락처 오류는 그 칸에, '네이버 예약에서 번호 확인' 링크, 전체 이력에서 예약으로 가면 이력 창 닫기.
- 남겨 둔 것: 수정 중 닫으면 바뀐 값 버림(웹과 같음), 태그 삭제 표시 ✕(웹 '삭제'), 번호 중복에 삭제 고객 포함(웹과 같음).
- 못 한 것: 네이버 예약 링크 실제 열기(테스트 데이터에 주소 없음), TalkBack 낭독.

## ⏭ 건너뜀 — 10-4단계: 고객 병합

- 지시자 2026-10-21 "게스트는 병합 숨김". 웹의 병합은 서버 API(`/api/customers/merge`)라 게스트(로컬)에선 실패했고, 웹도 게스트에선
  선택 체크박스·병합 버튼을 숨기기로 함(tas #303). 안드로이드는 지금 게스트 전용이라 병합을 넣지 않는다 — 로그인 지원 때 다시.

## ✅ 완료 — 10-3단계: 적립금 충전·적립금 이력 (`claude/android-point-recharge`, #29 묶음으로 main 반영 v0.1.0)

### 요구 (지시자 2026-10-20 — "응 진행해줘")
- 고객 탭 펼친 행에서 적립금 충전과 적립금 이력(웹 `AddressCustomerRecharge`). 메모 태그 아래, 예약 묶음 위.

### 웹에서 가져오는 것
- 매장 '충전 사용'(pointSettings.enableRecharge)이 꺼져 있고 이력도 없으면 아무것도 안 그린다. 위 1px 점선, 위 10 · 아래 12.
- 충전: 제목 '적립금 충전' + '현재 잔액 N원' / 금액 고르기(규칙마다 '기준 + 보너스', 맨 끝 '직접입력') · 결제수단(현금·현금+현금영수증·카드·
  네이버페이·지역화폐·지역화폐+현금영수증·상품권, 기본 카드) · 직접입력이면 금액 칸 · '충전'(파랑 30×84).
  적립 = 기준+보너스(직접입력은 친 금액), 받은 돈(paidAmount) = 기준(직접입력은 같은 금액) — 매출에 잡히는 값이라 이력에 남긴다.
  0원이면 아무것도 안 함. 충전 뒤 금액 고르기는 첫 규칙으로, 직접입력 칸은 비움(결제수단은 유지).
- 이력: '적립금 이력 (n)' + 2건 이상이면 '더보기'(파랑) / 가장 최근 1건 카드(종류·±금액 / 설명·잔액·시각). 예약에 묶인 이력은 누르면 그 예약 상세.
  '더보기' = 전체 이력 창.

### 영향 파일
- `domain/Models.kt` PointHistoryEntry 에 paidAmount·paymentMethod(웹과 같은 JSON). `domain/CustomerPoints.kt`(신규) — 이력 종류 이름,
  받은 결제수단 목록, 충전 선택지, rechargePoints + 테스트. 이력 번호 만들기는 결제·취소와 같은 함수로 묶는다.
- `ui/customers/CustomerPointSection.kt`(신규) · `CustomersScreen.kt` 펼친 행.

### 웹과 다르게 둘 것
- 이력 시각: 웹은 저장된 UTC 문자열을 잘라 보여 줘 한국 시간보다 9시간 이르게 나온다 → 안드로이드는 기기 시간대로 보여 준다(웹 버그, 따로 고칠 것).
- 고르는 칸·금액 칸 30 높이(웹 32) — 결제 줄과 같은 칸을 쓴다.

### 검증 (2026-10-20, 리뷰 3회 + 기능검증)
- 단위(선택지·충전·0원·Int 넘는 충전 거부). 에뮬레이터(충전 사용 켠 데이터): 기준 충전 100,000+10,000(받은 돈 100,000·카드), 2번째 규칙
  50,000+3,000, 직접입력 5,000·현금, 충전 뒤 첫 규칙으로·결제수단 유지, 더보기 전체, 예약 이력 → 예약 상세(이력 창 위로).
  충전 사용 끄면 이력만, 이력도 없으면 아무것도 안 보임(원래 데이터로 되돌림).
- 리뷰 1회차 고침: Int 넘침, 규칙 번호로 기억하던 것 → 이름, 제목 낭독. 남겨 둔 것(웹과 같음): 0원 규칙은 눌러도 조용히 무시.
- 같이 고침(9단계 버그): 적립금 6자리 넘으면 금액이 두 줄로 깨지던 것.
- 못 한 것: TalkBack 낭독.

## ✅ 완료 — 10-2단계: 고객 추가 (`claude/android-customer-add`, #29 묶음으로 main 반영 v0.1.0)

### 요구 (지시자 2026-10-20)
- "iOS 처럼 모바일 고객 페이지 진입 시 + 예약 > + 고객 으로 변경" — 고객 탭 헤더 오른쪽에 캘린더와 같은 보라 알약 '+ 고객'.
  웹 모바일도 같은 버튼을 넣었다(tas v0.64.7 #299, 웹 헤더는 돋보기 다음 — 안드로이드는 헤더 검색이 아직 없어 알약만).

### 웹에서 가져오는 것 (`CustomerAddModal.tsx`)
- 시트 '고객 추가': 고객명(이름 입력, 자동 초점) · 연락처(01012345678) · 오류 한 줄 · 취소 / 추가.
- 검사: 이름 비면 '고객명을 입력해 주세요.', 연락처는 비워도 되고 넣으면 01[016789] + 7~8자리 아니면 '올바른 연락처를 입력해 주세요.'
- 저장: 번호 = 지금 가장 큰 번호 + 1(삭제 고객 포함), 적립금 0, 이력 없음. 입력을 고치면 오류는 지운다.

### 영향 파일
- `domain/CustomerAdd.kt`(신규) — validateCustomerAdd·newCustomer·addCustomer + 테스트. 예약 추가(applyCreate)의 새 고객도 newCustomer 로.
- `ui/components/AddPill.kt` — 캘린더 헤더의 '+ 예약' 알약을 공용으로 빼서 '+ 고객'에도 씀(새로 만드는 게 아니라 옮김).
- `ui/customers/CustomerAddSheet.kt`(신규, DetailSheet 재사용) · `CustomersScreen.kt` 헤더.

### 검증 (2026-10-20, 리뷰 3회 + 기능검증)
- 단위(검사 문구·번호 최댓값+1·이름 공백·연락처 하이픈). 에뮬레이터: 빈 이름·잘못된 번호 오류(각 칸에 붙음), 엔터로 다음 칸·추가,
  연락처 없이 추가, 엔터+버튼 동시에 눌러도 한 명만, 캘린더 '+ 예약' 그대로, 예약 추가에서 새 고객(공용 newCustomer)이 생기고 예약에 연결.
- 리뷰 1회차 고침: 두 번 눌러 중복 추가, 오류를 칸에 붙이기(낭독기). 2회차: 웹도 '+ 고객'을 넣은 뒤로 '웹과 다름' 설명 바로잡음.
- 남겨 둔 것(웹과 같음): 검색 중 추가하면 새 고객이 목록에 안 보임, 이름·번호 같은 고객도 추가됨. 헤더 검색(돋보기)은 아직 없음.
- 못 한 것: TalkBack 낭독.

## ✅ 완료 — 10-1단계: 고객 메모 태그 추가·삭제 (`claude/android-memo-tags`, #29 묶음으로 main 반영 v0.1.0)

### 요구 (지시자 2026-10-20 — "응 계속 진행")
- 10단계(메모 태그·고객 추가·적립금 충전·병합·고객 상세)를 조각마다 PR 하나로. 첫 조각 = 고객 탭 펼친 행의 메모 태그 편집.

### 웹에서 가져오는 것 (`AddressCustomerTags.tsx`, `pages/address.tsx` addTag·removeTag)
- 보기: 태그(없으면 '메모 없음') + 오른쪽 버튼 '추가'(태그 없음)/'수정'(28 높이, 1px 옅은 회색 테두리, 4 둥글게, 흰 바탕, 10px 진회색).
- 편집(한 번에 한 고객): 태그마다 ✕ 삭제 → 색 8개(18 동그라미, 고른 색 2px 진회색 테두리) → 입력칸(최대 200, '태그 입력', 자동 초점, 엔터 = 추가) + '추가' + '완료'.
- 추가: 앞뒤 공백 빼고, 비었거나 같은 글자 태그가 있으면 아무것도 안 함(입력도 그대로). 추가되면 입력만 비우고 색은 유지.
- 삭제: 같은 글자 태그 제거.

### 영향 파일
- `domain/CustomerList.kt` — MEMO_TAG_COLORS(색 + 낭독 이름), canAddMemoTag·addMemoTag·removeMemoTag + 테스트.
- `ui/customers/CustomersScreen.kt` — 편집 상태(고객 번호·입력·색)를 화면에 두고 펼친 행 메모 칸을 보기/편집으로.
- `ui/components/FormControls.kt` — TasTextField 에 keyboardActions(엔터 = 추가).

### 웹과 다르게 둘 것(접근성)
- ✕·색 동그라미는 누르는 영역 24 이상(보이는 크기는 웹과 같게). ✕ 는 흐리게(0.7) 하지 않는다 — 흰 글자 대비 유지.
- 색은 낭독 이름(파랑·초록…)과 '선택됨' 상태를 준다.

### 검증 (2026-10-20)
- 단위(메모 태그 추가·공백·중복·삭제). 에뮬레이터: 추가(버튼·소프트 ✓·하드웨어 엔터), 중복은 입력 유지, ✕ 삭제, 색 선택, 긴 태그 말줄임 + ✕.
- 리뷰 1회차 고침: 하드웨어 엔터가 줄바꿈으로 들어감(공통 입력칸 — 칸의 키보드 동작으로), 긴 태그 ✕ 사라짐, 접어도 편집 유지,
  자동 초점 재발동, 키보드가 아래 입력칸을 가림, 영문 태그(VIP) 높이·가운데 어긋남(9단계부터).
- 리뷰 2회차 고침: 키보드가 뜨면 앱 화면을 키보드 위까지로 줄이고 탭바는 키보드 위에 남김(웹 모바일과 같게, 처음엔 숨겼다가 되돌림),
  하드웨어 엔터는 칸의 키보드 동작(완료·다음·검색)으로, 줄바꿈 판단을 순수 함수 + 테스트, 편집 중 고객이 검색에서 빠지면 편집 종료.
- 리뷰 3회차: 문서·PR 설명 보완만.
- 공통 영향(다른 화면도 확인 필요): 앱 전체 키보드 인셋(MainActivity), 모든 TasTextField 의 줄바꿈 제거·엔터 동작.
- 고정 키보드: Gboard 툴바를 하단에 붙이면(가로 툴바) 실제 키보드 인셋이 생긴다 — 이걸로 확인. 아래쪽 고객의 태그 입력칸이 탭바·키보드 위로
  올라와 보이고, 탭바는 키보드 위에, 키보드를 닫으면 제자리. 예약 추가 시트도 바닥 버튼이 키보드 위(뒤 화면 변화는 시트에 가려 안 보임).
- 못 한 것: 전체 높이 키보드(이 에뮬레이터는 글자판이 떠 있는 방식만), TalkBack 낭독.
- 남겨 둔 것: 같은 태그로 거절된 뒤 하드웨어 엔터를 또 누르면 무시됨(드묾), 노랑 색 견본 대비(웹과 같음, 선택은 테두리로 구분).

## ✅ 완료 — 9단계: 고객 탭 — 고객 명단 (`claude/android-customers`, #29 묶음으로 main 반영 v0.1.0)

### 요구 (지시자 2026-10-19 — "진행해줘")
- 하단 '고객' 탭을 웹 `/address`(고객 명단) 모바일처럼. 이번엔 목록·검색·펼치기·예약 카드 → 예약 상세까지.

### 웹에서 가져오는 것 (기준 tas v0.64.6, 모바일 375 실측)
- 헤더(48, "고객 명단" 18 700 #525252, 아래 1px) · PageHero(CUSTOMER 11 700 자간 .18em --blue-color + 설명 16 #737373) · 검색칸(위에 붙음).
- 정렬: 한글로 시작 안 하는 이름 먼저, 그다음 가나다. 삭제(익명) 고객 제외.
- 검색: 이름(대소문자 무시)·초성(ㄱㅁ → 김민…)·연락처(하이픈 무시)·메모 태그(걸린 태그는 접힌 행에 근거로).
- 행(3줄): 이름 14 500 + 연락처 14(누르면 전화) + 오른쪽 삼각형 / 최근 서비스(취소·노쇼 빼고 가장 늦은 예약) / 적립금 + 상태 배지
  예약·취소·완료·노쇼(지난 날짜 진행 예약은 완료로). 펼치면 아래 2px 검정 선, 메모 태그(없으면 '메모 없음'), 예약·완료·취소·노쇼 묶음
  (미래 → 과거) 카드 = 웹 `ReservationInfoCard`(시간 두 줄·날짜·칩·담당자·상태·가격, 담당자 색 왼쪽 막대, 취소·노쇼 빗금).
- 카드 → 캘린더와 같은 예약 상세 시트(결제·변경·취소·이력까지 그대로).

### 웹과 다르게 둔 것
- 카드 가격이 비어 있는 예약: 웹은 0원, 상세는 서비스 가격 합이라 달랐다 → 상세와 같은 값으로.
- 검색칸 30 높이·4 둥글게(웹 32·6) — 결제 줄 칸을 그대로 씀. 헤더 오른쪽 전체 검색(돋보기)은 아직 없음.

### 남은 것(10단계)
- 메모 태그 추가·수정, 고객 추가, 병합(선택 체크), 적립금 충전, 고객명 → 고객 상세.

### 검증 (2026-10-19)
- 단위 65(신규 4: 초성·통계·묶음·정렬·검색). 에뮬레이터: 목록(정렬·최근 서비스·상태 건수), 펼침(메모 없음·예약/완료 묶음 카드),
  카드 → 예약 상세, 연락처 누름 → 전화 앱, "5678" 검색 → 연락처에 든 4명. 처음엔 화살표가 행마다 다른 자리·긴 이름 말줄임 없음 → 고침.
- 리뷰 3회 + 기능검증: 1회차 지적(좁은 폭에서 상태 배지 줄바꿈 없음·빈 연락처도 전화 링크·누르는 영역 24 미만·검색마다 통계 재계산)
  고침. 에뮬레이터: "VIP" → 최유나 + 걸린 태그 칩, 초성 "ㅊㅇ" → 최유나, 고객 탭에서 예약 취소 → 예약(2→1)·취소(0→1)·카드가
  취소 묶음으로, 예약전환으로 되돌림. 단위·lint 통과(lint 경고는 기존과 같은 toUri 권고뿐).
- 못 한 것: TalkBack 실제 낭독.
- 알려진 문제(2단계부터): 글자 200%에서 캘린더 헤더 날짜가 잘림.

---

## ✅ 완료 — 8단계: 예약 변경 이력 (`claude/android-reservation-history`, #29 묶음으로 main 반영 v0.1.0)

### 요구 (지시자 2026-10-19 — "안드로이드 진행")
- 상세 아래 "변경 이력 (N)" → 이력 시트(최근 것부터). 상세 화면 웹 기능 중 남은 마지막 부분.

### 웹에서 가져오는 것 (기준 tas v0.64.6)
- `ReservationViewSection` 이력 버튼(위 구분선, 흰 바탕 12 600, 오른쪽 ›) · `ReservationHistoryLayer`(제목 + 부제목, 뒤 어둡기 0.24,
  카드: 시각 11 + 종류 배지(취소 neutral·노쇼 danger·예약완료 success·예약전환 네이버 초록·변경 info), 종류별 바탕·테두리, 항목명 40 + 예전 → 새 값 11).
- `getHistoryDiffs`: 상태가 바뀐 줄은 상태 한 줄, 아니면 결제상태 · 결제수단(줄 "종류 · 금액") · 칸별 — 옛 예약 경로는 전화예약(웹 #294).
- `formatTimestamp`: 기기 시간대 "yyyy-MM-dd HH:mm".

### 구현
- `domain/ReservationHistory.kt`(historyKind·historyDiffs·formatHistoryTimestamp) + 단위 4. `ReservationHistorySheet.kt`(웹 이력 레이어 이식).
- `DetailSheet` 에 부제목·뒤 어둡기 색, `LabelBadge` 에 Neutral·Danger·Success(대비 7.0·4.65·4.52), 예전→새 값을 `DiffValue` 로 묶어 변경 확인과 공용.

### 검증 (2026-10-19)
- 단위 61. 에뮬레이터: 앞 단계에서 쌓인 이력 9건 — 결제·예약완료·변경(경로·서비스·가격)·예약전환·노쇼 카드 색·배지, 시각, 뒤로가기는 이력만 닫힘.
  처음엔 '결제상태'(네 글자)가 값에 붙고 부제목이 "보여줍/니다"로 끊겨 → 항목명 뒤 간격 10, 부제목 어절 단위 줄바꿈.
- 남은 것: 예약완료 카드(연초록 #E6F4EA) 위 빨강 취소선 글자 4.48:1 — 웹도 같다(색 바꾸면 웹과 함께).

---

## ✅ 완료 — 7단계: 결제(결제완료·결제수단 변경·예약완료) (`claude/android-reservation-payment`, #29 묶음으로 main 반영 v0.1.0)

### 요구 (지시자 2026-10-19 — "계속 진행")
- 상세 하단 결제완료/결제수단 변경 → 결제 종류·금액 줄 → 저장, 결제한 예약은 예약완료.

### 웹에서 가져오는 것 (기준 tas v0.64.5)
- 버튼 차례: 결제완료(미결제, 보라)·결제수단 변경(결제함, 흰) · 예약완료(결제했고 완료 전, 보라) · 취소·노쇼(미결제) · 변경. 삭제 고객은 결제·변경 없음.
- `ReservationDetailPaymentLayer`: 안내 + 보유 적립금 알약, 서비스 금액(네이버 예약금·실결제 알약), 줄마다 결제종류(모바일 한 줄) + 금액 + 삭제,
  결제수단 추가(점선), 적립 적용(매장 서비스 적립을 켰을 때 — 받은 돈 × 적립률 자동, 직접 고치면 그대로).
- `handlePaymentSave` 검사 차례·문구 그대로(종류 안 고른 금액 / 입력 없음 / 네이버 예약금 / 부족·많음(서비스·실결제 금액) / 적립금 부족),
  저장 = 결제완료·줄·적립 + 고객 적립금(쓴 차이 빼고 적립 차이 더함, 0 아래 X) + 적립금 이력('예약 결제 적립금 사용'·'예약 결제 적립'/'조정').
- 예약완료 확인("이 예약을 완료 처리하시겠습니까?", --blue-color) → 완료(결제한 예약만).
- 시트 제목: 보기·변경 = 고객 이름, 나머지는 웹 MODE_LABELS(변경 확인·예약 취소·노쇼 처리·결제 처리·예약 완료) — 6단계에선 놓쳐 같이 맞춤.
- 쿠폰·회원권 칸은 로그인 전용(서버 혜택)이라 없음. 보유 적립금은 웹에선 적립금 설정으로 가는 버튼 — 그 화면이 없어 글자로만.

### 구현
- `domain/ReservationPayment.kt`(PaymentForm·검사·applyPayment·completeReservation) + 단위 6, 하단 버튼 차례 테스트 갱신.
- `ReservationPaymentSection.kt`(웹 결제 레이어 이식), 입력 칸에 compact(30 높이·4 둥글게)·라벨 숨김·비활성 추가(결제 줄).

### 검증 (2026-10-19)
- 단위 57. 에뮬레이터(적립률 5%, 보유 3,000): 결제완료 → 종류 없이 저장 → 오류 문구 → 카드 37,000 + 적립금 3,000 → 적립 자동 1,850 → 저장
  (결제완료·줄 2개, 고객 적립금 3,000 → 1,850, 이력 사용 -3,000·적립 +1,850) → 버튼 결제수단 변경·예약완료·변경 → 예약완료 확인 → 완료.
- 기능 확인 2(네이버 예약금 1만): 예약금 줄 + 나머지 3만 줄·실결제 알약, 예약금 줄 삭제 → 남은 줄 그대로(줄 키), 카드+적립금 5천 → "고객 적립금이 부족합니다.",
  예약금 1만 + 카드 3만 저장(적립 2,000 = 받은 돈 4만 × 5%, 적립금 1,850 → 3,850), 결제수단 변경 → 저장된 줄로 열림, 예약금 8천 → "네이버 예약금은 10,000원입니다."
- 리뷰 1회차: 결제 오류 문구가 화면 밖이면 안 보이던 것 → FieldError(스크롤), 결제 줄 키(줄 지울 때 펼친 목록·초점 옮겨감 방지).
- 못 한 것: TalkBack 실제 낭독.

---

## ✅ 완료 — 6단계: 예약 변경 (`claude/android-reservation-edit`, #29 묶음으로 main 반영 v0.1.0)

### 요구 (지시자 2026-10-19 — "추가로 진행")
- 상세 하단 '변경' → 웹과 같은 폼(서비스·가격·담당자·날짜·시간·예약경로·요청사항) → 바뀐 칸 확인 → 저장.

### 웹에서 가져오는 것 (기준 tas v0.64.4)
- 버튼: 진행 예약이면 변경(미결제는 취소·노쇼 뒤, 결제했으면 변경만). 삭제(익명) 고객의 예약은 변경 없음.
- 폼: 위에 고객 메모 상자(테두리 10 둥글게), 칸은 예약 추가와 같다(웹 `ReservationFormFields`) — 지금 담당자가 휴직·퇴직이면
  "(휴직 · 신규 선택 불가)"로 남기고 안내 문구를 덧붙인다. 검사는 고객 칸 없이 같은 차례, 겹침은 자기 자신 빼고.
- 저장 누르면: 바뀐 게 없으면 보기로, 시작이 지금보다 과거면 "현재 시간보다 과거입니다. 변경하시겠습니까?"(caution), 아니면
  "수정하시겠습니까?" + 바뀐 칸(예전 빨강 취소선 → 새 값 초록). 결제한 예약은 결제 줄이 하나면 그 금액을 새 가격에 맞춘다. 이력 한 줄.

### 구현
- `domain/ReservationEdit.kt`(fromReservation·draftReservation·changedFields·validateEdit·isPastStart·applyEdit) + 단위 6.
  폼은 예약 추가와 같은 `ReservationForm`(CreateForm 에서 이름만 바꿈 — 바꾸기 규칙이 같다).
- 입력 칸 묶음을 `ReservationFormFields.kt` 로 빼 추가·변경이 같이 쓴다(웹도 같은 컴포넌트). 상세 시트는 `ReservationDetailSheet.kt` 로 옮겼다.

### 웹과 다르게 둔 것 / 웹에서 고친 것
- 웹 `buildDraftReservation` 이 예약경로를 빠뜨려 변경해도 저장이 안 됐다 → 웹 PR #294 로 고침, 안드로이드는 처음부터 저장.
- 경로가 없던 옛 예약은 확인 화면에서 빈 값과 비교돼 안 바꿔도 '예약경로 → 전화예약'이 잡혔다 → 없으면 전화예약으로(웹 #294 같이).
- `servicePriceTotal` 이 옛 서비스 이름(남자 일반펌 등)을 못 찾아 0원이었다 → 카탈로그 맵(옛 이름 포함)으로.

### 검증 (2026-10-19)
- 단위 51. 에뮬레이터: 노쇼 → 예약전환 → 변경(서비스 추가로 가격·종료 자동, 예약경로 바꿈) → 확인(바뀐 칸) → 저장(보기로, 데이터·이력 확인),
  변경 중 회전 2번 입력 유지, 예약 추가 화면 회귀 없음. 코드리뷰: 위 웹 버그 2건·옛 이름 가격 0원 발견해 고침.
- 못 한 것: TalkBack 실제 낭독.
- 기능 확인(데이터 넣어서): 결제된 예약은 변경만·가격 바꾸면 카드 줄 금액도 40,000 으로, 퇴직 담당자 "(퇴직 · 신규 선택 불가)" 유지·안내,
  겹침 오류(시작 18:00 → 종료 자동 19:00 → 한지민 예약과 겹침), 과거 날짜 → caution 확인, 안 바꾸고 저장 → 바로 보기(이력 안 늘어남).
  안내 문구가 "퇴/직"처럼 단어 중간에서 줄이 바뀌어 어절 단위로 고침.
- 리뷰 1회차: 가격 없는 예약의 변경 폼 가격이 기본 카탈로그 합이라 상세(매장 카탈로그)와 달랐다 → 매장 카탈로그로. CreateError·CreateField →
  FormError·FormField(추가·변경 공용). 웹: 서버 PUT 이 예약경로를 저장하지 않던 것·변경 이력 경로 비교도 #294 에 같이.

---

## ✅ 완료 — 5단계: 예약 상세 취소·노쇼·예약전환 (`claude/android-reservation-status`, #29 묶음으로 main 반영 v0.1.0)

### 요구 (지시자 2026-10-19 — "안드로이드 계속")
- 상세 시트 하단 버튼 중 결제 없이 되는 것부터: 취소 · 노쇼 · 예약전환. 결제완료·변경·예약완료는 다음 단계.

### 웹에서 가져오는 것 (기준 tas v0.64.3)
- `ReservationDetailFooterActions` 보기 모드: 미결제 진행 → 취소·노쇼(빨강 테두리), 결제했으면 이번엔 버튼 없음, 취소·노쇼 → 예약전환(보라).
  확정대기는 확정·거절(온라인 예약 = 로그인 전용)이라 없음. 삭제는 웹도 게스트엔 안 보인다(owner·manager 만).
- 확인: 취소·노쇼는 같은 시트 본문이 확인으로 바뀐다(`ReservationStaticDiffSection` — 색 문구 14 600 + 회색 상자 서비스·날짜·시간·고객명),
  버튼 취소 / 예약 취소·노쇼 처리(빨강). 예약 전환은 가운데 확인창(`StyledConfirmModal` 폭 min(360, 90%), 12 둥글게).
- `cancelReservation`(게스트): 취소면 결제 비움 + 결제에 쓴 적립금 반환·준 적립 회수(`pointRefundOnCancel`, 적립금 이력), 노쇼는 상태만,
  이력 한 줄, 상세 닫힘. `restoreReservation`: 진행으로 + 이력, 상세는 열어 둠.

### 구현
- `domain/ReservationStatusChange.kt` 순수 함수(detailActions·changeReservationStatus·restoreReservation) + 단위 5.
- `ActionButton` 에 tone(Primary·Danger·DangerOutline), `DetailSheet` 에 centered(확인창)·버튼 줄 오른쪽 정렬을 시트로 옮김.

### 검증 (2026-10-19)
- 단위 43. 에뮬레이터: 취소 예약 → 예약전환 확인창 → 진행(버튼 취소·노쇼로 바뀜) → 노쇼 확인 → 노쇼(시트 닫힘, 빗금) → 다른 예약 취소
  (결제 비움 저장 확인), 이력 저장 확인. 코드리뷰 3회차: 버튼 줄 3벌 중복 → 시트로, 확인 문구 낭독(liveRegion), 적립금 이력 번호 웹 형식.
- 못 한 것: TalkBack 실제 낭독, 결제된 예약 취소의 적립금 반환은 화면으로 못 봄(결제 화면이 없어 데이터가 없다 — 단위 테스트로만).

### 남은 결정
- ~~대비: 노쇼 확인 문구·예약 전환 문구·4단계 가격 글자~~ → 웹과 함께 --warning-color #C5221F(5.8), --blue-color hsl(196,100%,32%)(5.0),
  `TextColorContrastTest` 가 지킨다(지시자 2026-10-19 "다 바꿔줘").
- 메모 태그·담당자 라벨 → 흰 글자 그대로, 흰 글자가 4.5 안 되는 밝은 색만 같은 색을 진하게(`backgroundForWhiteText`, 웹과 같은 값 — 테스트로 맞춤).
  처음엔 흰·검 글자 고르기로 했다가 지시자가 "메모 색 최악" — 검은 글자는 뺐다. 메모 태그는 높이 22·기준선 가운데(lineBox, 한 줄·말줄임),
  DarkGray2 43%·고객명 링크 #1967D2(웹과 함께, "같이 진행해줘"). 에뮬레이터: 메모 태그 8색·담당자 라벨 확인.
- 디버그 예시 데이터(app/src/debug)는 남긴다 — 빼면 새로 깐 앱이 서비스·담당자 없는 빈 매장이라 쓸 수 없다(초기 설정 화면 생길 때 뺀다).

---

## ✅ 완료 — 4단계: 예약 추가 (`claude/android-reservation-create`, #29 묶음으로 main 반영 v0.1.0)

### 요구 (지시자 2026-10-19 — "응 추가", 신규 컴포넌트 승인)
- 헤더 '+ 예약' → 웹 모바일 `ReservationCreate` 시트. 게스트 저장소에 예약(+ 새 고객) 저장.

### 웹에서 가져오는 것 (기준 tas v0.64.2)
- `useReservationCreateForm.ts`: 기본값(오늘·지금 30분 반올림, 끝 = 시작+30, 첫 재직 담당자, 전화예약), 고객 고르면 연락처 채움·
  새 이름 치면 신규로 전환(연락처 비움), 서비스 고르면 끝·가격 다시 계산(가격 손댔으면 가격은 그대로), 시작 바꾸면 끝 다시(끝 손댔으면 그대로),
  검사 순서·문구(validate), 이름+연락처가 같은 기존 고객은 다시 만들지 않음(findExactCustomer), 새 번호 = 최댓값+1(삭제 고객 포함).
- 계산: `buildCatalogMap`·`sumDurationMinutes`·`sumPrice`·`calcEndTime`·`formatDuration`·`findOverlap`·`getAssigneeAvailabilityState`·
  `splitAssigneesByStatus`/`sortAssignees`·`sortCustomersByName`·`roundToHalfHour`.
- 모양: `StyledForm`(간격 10, 라벨 12 600 #525252 → 4 → 입력 36·테두리 #e3e3e3·6 둥글게·13), `ServiceFields`(최대 200 스크롤 목록,
  카테고리 머리글, 선택 요약), `CustomerAutocomplete`(최대 160 추천), 하단 취소·저장(30, 7 둥글게), 헤더 '+ 예약' 알약.

### 신규 컴포넌트 (승인됨)
`ReservationCreateSheet`, `TasTextField`, `TasSelect`, `CustomerAutocomplete`, `ServiceFields`, `ActionButton`.

### 구현
- 폼 상태·바꾸기 규칙·검사·저장 반영은 순수 함수(`domain/ReservationCreate.kt`) — 단위 테스트. 화면은 그걸 부르기만.
- 날짜·시간은 시스템 날짜/시간 선택(웹 네이티브 date/time 자리), 예약경로·담당자는 드롭다운.
- 웹과 다르게 둔 것: 고객 추천 목록은 아래 칸 위에 겹치지 않고 밀어낸다(겹친 목록은 터치가 안 닿을 수 있다) · 23:45 이후 시작은 23:30
  (웹은 "24:00" 이 돼 시간 칸이 빈다) · '검색 결과 없음' 글자는 대비 위해 #737373(웹 #dbdbdb) · 오류가 화면 밖이면 그 자리로 스크롤(웹은 안 함).

### 검증 (2026-10-19)
- 단위 38(신규 10: 시작 반올림·시간 계산·기본값·서비스/시작/끝 연동·고객 고르기/다시 치기·검사 순서·겹침·저장 번호·담당자 정렬).
- 에뮬레이터: '+ 예약' → 시트, 빈 저장 → 고객명 오류, 기존 고객 고르기(연락처 채움) → 서비스 2개 → 겹침 오류(화면 밖 → 스크롤) →
  시간 선택 15:00(끝 자동 16:00) → 저장 → 타임라인·상세에 표시, 새 고객 저장(7번, 연락처 숫자만) · 가격 손대면 그대로 · 회전 2번 후 입력 유지.
- 코드리뷰 1회차: 입력 칸 이름이 낭독 노드와 따로 놀던 것(라벨을 입력 칸 장식 안으로), 같은 오류 재저장 때 스크롤, calcEndTime 이
  콜론 없는 값에 죽던 것(toMinutes 재사용), 날짜·시간 대화상자 코드 3벌 → `SystemDialogEffect`, 셰브론 아이콘 중복.
- 못 한 것: TalkBack 실제 낭독, 실제 화면 키보드(에뮬레이터가 하드웨어 키보드 모드 — 키보드 피하기는 코드만), 큰 글자, Android 8.

### 남은 결정
- ~~선택 서비스 가격 글자 대비~~ → 5단계에서 웹과 함께 바꿈.
- `FieldError`(웹 FieldError 이식)를 승인 목록 밖으로 하나 더 만들었다 — 오류 문구 한 줄이라 따로 둠.

---

## ✅ 완료 — 3단계: 예약 상세(보기) (`claude/android-reservation-detail`, #29 묶음으로 main 반영 v0.1.0)

### 요구 (지시자 2026-10-19 — "일단 쭉 진행", 신규 컴포넌트 승인)
- 일 타임라인의 예약 카드를 누르면 웹 모바일처럼 아래에서 올라오는 상세 레이어. 이번엔 **보기만** — 수정·결제·취소 버튼은 다음.

### 웹에서 가져오는 것 (기준 tas v0.64.1, 모바일 375px 실측)
- `ReservationViewSection.tsx` 행 차례·조건: 상태(진행 외) · 날짜 · 시간 · 서비스(칩) · 가격 · 결제(배지 위 한 줄 + 종류·금액 목록,
  결제완료인데 줄 없으면 '미입력', 네이버 예약금 줄) · 고객명(신규 배지) · 연락처(누르면 전화) · 고객 메모 태그 · 요청사항 · 적립금 ·
  담당자(색 알약) · 예약경로(채널 태그). 회원권·쿠폰은 로그인 전용이라 게스트에선 없다.
- `ModalStyles` 바텀시트: 배경 rgba(15,23,42,.4), 위만 12 둥글게, 테두리 rgba(148,163,184,.22), 최대 높이 90%, 0.26초 올라옴.
  헤더 padding 8/14 · 제목 16 굵게 · 닫기 34 정사각(테두리 #e3e3e3, 6 둥글게). 본문 padding 12/14/24, 표 60 + 나머지, 간격 8/12,
  항목명 13 500 #525252, 값 13.
- `ReservationStatusBadge`(RESERVATION_STATUS_BADGE_STYLES), `ColorTag`/`AssigneeLabel`, `LabelBadge` info soft(채널),
  `features/store-settings/labels.ts`(업종별 '서비스'·'담당자' 표시어).

### 신규 컴포넌트 (승인됨)
`DetailSheet`(웹 ModalStyles StyledOverlay+StyledDetail+Header — 이후 추가·결제 레이어도 쓴다), `ReservationDetailView`
(웹 ReservationViewSection), `StatusBadge`(웹 ReservationStatusBadge), `AssigneeLabel`(웹 동명/ColorTag).

### 검증 (2026-10-19)
- 단위 27(업종 라벨·결제 줄·가격 합·배지 색·CSS 8자리 색·네이버 예약금 줄 조건). 에뮬레이터: 카드 → 시트, 행 표시, 뒤로가기·
  바깥 탭·닫기로 닫힘, 시트 안 탭은 안 닫힘, 가로 화면. 코드리뷰 3회차 반영.
- 배지 상하 여백(지시자 지적): 화면 픽셀로 재서 위/아래 8:8 맞춤(전엔 11:6 — 아래 함정).
- 기능 확인(에뮬레이터, 데이터 넣어서): 완료·취소·노쇼·확정대기 상태, 결제완료/미결제·목록, 고객 메모·요청사항, 네이버 예약(예약금·번호·
  바로가기·안내), 연락처 → 전화 앱(번호만 채움), 바로가기 → 브라우저 → 뒤로가기로 복귀. 연락처·바로가기 실제 누르는 영역 약 43dp.
- 못 한 것: TalkBack 실제 낭독, 큰 글자(200%), Android 8.0/8.1 화면.

### 함정
- **한글 배지 글자가 아래로 처진다**: Noto CJK 글자 상자는 위 1.16em·아래 0.29em 라 상자를 가운데 두면 글자가 1~2dp 낮다.
  `lineBox(줄높이, 글자크기)`는 기준선으로 맞춘다(글자 몸통 가운데 = 기준선 위 0.38em). 한 줄 전용 — 줄바꿈되는 글(메모 태그)엔 쓰지 않는다.
- 시트 바깥 닫기는 `clickable` 이 아니라 손가락 탭만 받는다 — clickable 이면 시트 안 글자가 합쳐지거나(부모일 때) 보이지 않는 화면이
  키보드·낭독기 초점이 된다(형제일 때).
- 웹 1px 테두리는 패딩 바깥에 더해진다 — Modifier.border 는 안쪽에 그리므로 패딩 +1dp.

### 남은 결정 / 다음
- ~~상태 배지·예약경로·네이버 글자 대비 4.5 미만~~ → 웹·iOS 와 함께 바꿈(웹 v0.64.2, 대비 테스트).
- 고객명 → 고객 화면 링크(고객 화면 생길 때), 하단 버튼(수정·결제·취소)은 다음 단계.

---

## ✅ 완료 — 2단계: 게스트 데이터 + 캘린더 일 화면 (`claude/android-calendar-day`, #29 묶음으로 main 반영 v0.1.0)

### 요구 (지시자 2026-10-17 — "게스트 모드 + 캘린더")
- 로그인 없이 기기 안 데이터로 동작(웹 게스트 모드). 메인인 캘린더 **일 화면**부터.
- 이번엔 **보기만**: 날짜 이동 + 시간축 타임라인 + 예약 카드. 예약 추가·상세·드래그는 다음 PR.

### 범위
| 넣는다 | 다음으로 |
|---|---|
| 헤더 1줄: 오늘 · ‹ · › · 날짜(누르면 시스템 날짜 선택) | + 예약, 담당자 필터(전체보기), 고객 검색 |
| 일 타임라인: 시간축(영업시간), 정시선, 예약 카드, 겹침 좌우 나눔, 현재시각 바(오늘이면 그 위치로 스크롤), 휴무 배경 | 3일·주·월·년 탭, 카드 탭 → 상세, 빈 칸 탭 → 추가, 드래그 이동 |
| 게스트 저장소: 웹 `LocalDbSnapshot` 과 같은 모양의 JSON 파일 | 온보딩·약관, 로그인·이관 |

### 웹에서 가져오는 것 (하드코딩 금지 — 웹 정의를 옮긴다, 기준: tas `origin/main` v0.61.0)
- 모델: `features/reservations/model.ts`(Reservation·상태), `features/customers/model.ts`(Customer·`isNewCustomerVisit`),
  `features/assignees/model.ts`(Assignee·`getAssigneeColor`·`buildAssigneeColorMap`), `features/services/model.ts`
  (ServiceItem·`CATEGORY_BASE_COLOR_MAP`·`buildServiceColorMap`·`getServiceColor`·`parseServiceString`),
  `features/store-settings/model.ts`(StoreSettings·`DEFAULT_STORE_SETTINGS`·`normalizeStoreSettings`·`getStoreClosedKind`).
- 배치: `features/reservations/timeline-scale.ts`(단위·시간당 높이·카드 높이·내용 단계), `utils/timelineRange.ts`,
  `components/calendar/views/timelineEntries.ts`(겹침 칸 나누기 — 웹 모바일은 접지 않고 전부 나눈다), `inactiveHatch`.
- 화면: `Timeline.tsx`·`TimelineTitle.tsx`·`TimelineReservationCard.tsx`·`ui/Buttons.tsx` `StyledReserveButton`·
  `ui/ServiceChip.tsx`·`ui/NewCustomerBadge.tsx`·`CalendarDirection.tsx`·`CalendarHeading.tsx`. 수치는 웹 모바일(375px) 실측값.
- 저장 모양: `features/local-db/storage.ts` `LocalDbSnapshot` — 같은 키 이름. 나중 로그인 이관(`/api/migrate-local`)이 이 모양을 받는다.

### 구현
- `domain/` 순수 Kotlin(안드로이드 import 없음) + JVM 단위 테스트: 모델, 색, 배율·범위, 겹침 배치, 휴무 판정.
- `data/GuestStore`: 앱 내부 파일 `local-db.v1.json` 읽기/쓰기(kotlinx.serialization, 모르는 키 무시), `StateFlow<LocalDbSnapshot>`.
  디버그 빌드만 예시 데이터 채우기(예약 추가 화면이 없어 확인 수단이 없다 — 다음 PR에서 뺀다).
- `ui/calendar/`: `CalendarHeader`, `DayTimeline`(시간축 + 본문 한 스크롤), `ReservationCard`, `ServiceChip`, `NewCustomerBadge`.
- 의존성 추가: `kotlinx-serialization-json`(+ 플러그인). 표준 직렬화 — 손 파서보다 짧고 안전하다.

### 신규 컴포넌트 (웹에 있는 것을 옮기는 것뿐)
`CalendarHeader`(웹 CalendarDirection+CalendarHeading), `DayTimeline`(Timeline+TimelineTitle), `ReservationCard`(TimelineReservationCard),
`ServiceChip`(ServiceChipList), `NewCustomerBadge`(동명). 버튼 모양(흰 알약 32dp)은 `PillButton` 하나로 오늘·‹·›가 같이 쓴다.

### 검증 (2026-10-17)
- `./gradlew assembleDebug testDebugUnitTest` 통과(단위 20 — 배율·겹침·색·휴무·첫 방문·스냅샷 읽기/쓰기/복구).
  서비스 색 기대값은 웹 `buildServiceColorMap()` 을 실제로 돌려 받은 값.
- 에뮬레이터(`Small_Phone`, 예시 데이터)에서 웹 모바일(375px)과 나란히 비교: 30분 카드 세 줄·20분 한 줄·10분 이름만,
  겹침 2칸·3칸, 취소/노쇼 빗금, 확정대기 딤+배지, 현재시각 바 + 그 위치로 자동 스크롤(위 여백 72), ‹ › 이동, 날짜 선택(회전해도 유지),
  TalkBack 라벨(카드 한 문장 "16:00~17:00 신규 최유나 여성커트, 취소").
- 코드리뷰에서 고친 것: 기본값 키 누락(웹 모양 깨짐), 카드 이중 낭독, 아이콘 변환 중복, 회전 시 날짜 선택 창 누수, 회전마다 파일 재읽기.

### 함정 (다음 화면에도 해당)
- **한글 줄높이**: Compose 는 대체 글꼴 줄간격을 강제로 켜 `lineHeight` 를 줘도 한글(Noto CJK) 줄이 약 1.45em 아래로 안 준다.
  웹 1.2em 으로 맞춰야 하는 한 줄 글자는 `ui/components/lineBox` 를 쓴다(CSS line-height 처럼 상자만 고정).
- **웹 시간축 라벨 어긋남(웹 버그 의심)**: 웹 `TimelineTitle` 은 라벨 가운데를 `30 + 칸/2` 에 두어 30분 단위 매장에서만 정시선(55)과 맞는다
  (20분 단위면 8px, 60분이면 25px 어긋남). 앱은 단위와 무관하게 정시선에 맞췄다 — 웹 수정은 tas 쪽 별건.
- 32dp 버튼(오늘·‹ ›)은 웹과 같은 크기 — WCAG 2.2 AA(24) 충족, 안드로이드 권장 48 보다는 작다.

---

## ✅ 완료 — 1단계: 프로젝트 골격 + 하단 탭 (`claude/android-skeleton`, #29 묶음으로 main 반영 v0.1.0)

### 요구
- Gradle·Jetpack Compose 프로젝트를 세운다. **디자인은 웹을 그대로 가져온다**(지시자 2026-10-16).
- 하단 탭 4개(캘린더·고객·매출·설정) — 웹 `client/components/layout/MobileTabBar.tsx` 이식. 각 탭은 빈 화면.
- CI: 빌드 + 단위 테스트.
- 기능 화면은 이후 화면 하나씩 별도 PR.

### 결정
| 항목 | 값 | 이유 |
|---|---|---|
| applicationId | `kr.co.takeaseat.app` | iOS 번들 ID와 같게 |
| minSdk / targetSdk / compileSdk | 26 / 36 / 37 | 지시자 선택(26). compileSdk 는 Compose BOM 2026.09(1.12)가 37 이상을 요구 |
| 툴체인 | Gradle 9.8.1 · AGP 9.4.1 · Kotlin 2.4.21 · Compose BOM 2026.09.00 | 2026-10-16 각 저장소 최신 정식 |
| 테마 | **라이트만** | 웹에 다크 모드가 없다(웹을 따른다) |
| 폰트 | 시스템 기본 | 웹도 웹폰트를 싣지 않고 OS 기본 한글 서체를 쓴다(`styles/fontStack.ts`) |

### 웹에서 가져오는 것 (하드코딩 금지 — 웹 정의를 옮긴다)
- 색·크기 토큰: `client/styles/globalStyle.ts` `:root` → `ui/theme/TasTokens.kt`
  (`--brand-color #6526d9`, `--brand-color-bg`, `--dark-gray-color2`, `--glass-bg`, `--white-color-60`, `--shadow-md`,
  `--chip-radius`, `--tiny-font 10px` 등 이번에 쓰는 것만).
- 하단 탭: `MobileTabBar.tsx` — 떠 있는 알약 바(좌우 12dp·아래 safe-area 또는 10dp 여백, 안쪽 2dp, 유리 배경 + 흰 60% 테두리 + 그림자),
  탭은 아이콘 16dp + 라벨 10sp 굵게, 위아래 7dp(터치 높이 44dp 이상), 선택 탭은 브랜드 연보라 알약 + 브랜드색.
- 아이콘: `AsideMenuIcon.tsx`의 SVG path(`calendarManage`·`customers`·`revenue`·`settings`)를 그대로 벡터로.
  선 두께 1.5, 선택 시 1.7(웹과 동일).

### 신규 컴포넌트 (웹에 있는 것을 옮기는 것뿐)
- `TasTheme` — 웹 `:root` 토큰. `MobileTabBar` — 웹 동명 컴포넌트. `TabIcon` — 웹 `AsideMenuIcon` 4종.
  빈 화면은 공용 `PlaceholderScreen` 하나로 4탭이 같이 쓴다.

### 검증
- `./gradlew assembleDebug testDebugUnitTest` · 에뮬레이터(`Small_Phone`)에서 실행해 탭 전환·선택 표시 확인 · TalkBack 라벨.
