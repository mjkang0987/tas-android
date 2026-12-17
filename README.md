# tas-android

takeaseat(TAS) 서비스의 안드로이드 클라이언트.

백엔드는 [`mjkang0987/tas`](https://github.com/mjkang0987/tas)이고, 모델·네트워킹은 그 저장소의
`/api/*` 도메인(`client/features/*/model.ts`)을 미러링한다. iOS 클라이언트는
[`mjkang0987/tas-ios`](https://github.com/mjkang0987/tas-ios).

## 상태

- 1단계 — 프로젝트 골격과 하단 탭 4개(캘린더·고객·매출·설정).
- 2단계 — 게스트 데이터(기기 안 JSON) + 캘린더 일 화면.
- 이후 — 예약 추가·상세·수정·결제, 고객, 매출, 설정(매장·서비스·담당자·적립금·안내 메시지, 고객센터·사용 안내·게스트 로그아웃), 캘린더 일·3일·주·월·년 보기, 예약 알림(기기 알림), 손님 안내 보내기(복사·문자·카카오톡).
- 21단계(진행) — 로그인: 웹 소셜 로그인(Custom Tabs) → `tasandroid://auth/callback` → Bearer 토큰 → 게스트와 같은 화면에 계정 매장 데이터(서버 읽기·쓰기) · 로그인하면 게스트 데이터를 계정으로 이관(병합 확인·같은 이름 담당자 병합). 설정의 계정 관리(별명·이메일·권한, 로그아웃·회원탈퇴, 멤버는 계정 관리만). 출시 빌드에도 켬(`LOGIN_ENABLED`). 진행·다음 작업은 `plan.md`.

## 실행

```bash
./gradlew assembleDebug testDebugUnitTest
```

로컬 서버(`hair_reservations`)로 로그인을 볼 때는 에뮬레이터에서 본 내 컴퓨터 주소로 빌드한다.

```bash
./gradlew assembleDebug -PtasApiBaseUrl=http://10.0.2.2:3100
```

Android Studio 내장 JDK(또는 JDK 17+)로 돈다. `compileSdk` 37 플랫폼이 SDK에 있어야 한다.

## 구조

```
app/src/main/java/kr/co/takeaseat/app/
  MainActivity.kt       진입점 · 탭 전환
  domain/               웹 features/*/model.ts 이식(순수 Kotlin) — 모델·색·타임라인 배율/겹침·휴무
  data/TasStore         화면이 읽고 쓰는 매장 데이터 인터페이스(스냅샷 + 변환) — 게스트·계정 공통
  data/GuestStore       게스트 저장소 — 웹 LocalDbSnapshot 과 같은 JSON 파일(local-db.v1.json)
  data/ServerStore      계정 매장 — 바뀌기 전·뒤를 비교해 서버 API 로 보냄(웹 calendarStore 로그인 경로), 캐시 account-db.json
  data/GuestMigration   게스트 → 계정 이관(웹 migrate-local · GuestMigrationLayer, 안내 알림 설정 포함), 앱 범위에서 돌아 화면 회전·로그아웃에도 한 번만
  data/SessionStore     로그인 상태(로딩·로그인 화면·게스트·로그인) · 코드 교환 · 콜백 해석(iOS SessionStore) · 계정 정보(account/me)·회원탈퇴
  data/ApiClient        서버 호출(Bearer, 401 이면 세션이 토큰을 지우고 '로그인이 만료됐어요' 와 함께 로그인 화면) · AppConfig(서버 주소) / TokenStore(Keystore 암호화 토큰)
  ui/login/             로그인 화면(웹 /login)
  ui/customers/         고객 명단·상세·병합 — 서버 모드는 고객별 예약을 받기 전엔 숫자 대신 0.3초 비웠다가 '불러오는 중...'(ui/ServerQueries)
  notify/               예약 알림 — ReminderScheduler(알람 맞추기·알림), 울림·재부팅 리시버. 권한: 알림·정확한 알람·부팅 완료
  ui/theme/             TasTokens(웹 globalStyle.ts :root 이식) · TasTheme(라이트 전용, 웹 줄높이)
  ui/nav/               MobileTabBar(웹 MobileTabBar.tsx 이식) · TabIcon(웹 AsideMenuIcon SVG)
  ui/components/        신규 배지·서비스 칩·lineBox(한글 줄높이)·svgLineIcon · DetailSheet(바텀시트, 아래 버튼 줄은 넘치면 다음 줄로)
  ui/calendar/          CalendarScreen · CalendarHeader(보기 탭 포함, 큰 글씨면 날짜를 다음 줄로) · CalendarTimeline(일·3일·주) · MonthView(월 격자) · YearView(열두 달) · ReservationListSection(고른 날·달 목록) · ReservationCard · NotificationCenter(알림 종·시트) · 머리 네이버 예약 동기화 버튼(오너·Gmail 연동 매장만) · 예약 창들
app/src/debug/          예시 데이터(게스트로 들어온 빈 매장일 때만) · 로컬 서버용 평문 HTTP 허용
app/src/main/res/      앱 아이콘(mipmap-anydpi-v26 적응형 — 앞면 웹 logo.svg 의자, 바탕 웹 아이콘 그라데이션) · 알림 아이콘
store/                 Play 스토어 등록용 512px 아이콘(png) + 원본 svg. 앱 아이콘을 바꾸면 svg 도 고쳐 다시 뽑는다. 휴대전화·태블릿 스크린샷(listing.md)
```

디자인은 웹을 그대로 옮긴다 — 색·크기는 `TasTokens`에 웹 변수 이름을 주석으로 달아 둔다.

## 세 클라이언트의 관계

| | 저장소 | 비고 |
|---|---|---|
| 웹(관리자·예약) | `tas` | 백엔드 + Next.js. API·도메인 모델의 소스오브트루스 |
| iOS | `tas-ios` | SwiftUI. 색·용어·비즈니스 로직은 웹과 일치, 조작 관용구는 네이티브 |
| Android | `tas-android` | 이 저장소 |

`tas-ios`가 자리잡은 규약(웹 정의 이식, 네이티브 골격 유지, 공통 영역 컴포넌트화)을 그대로 따른다.
자세한 것은 `tas-ios/CLAUDE.md` 참고.
