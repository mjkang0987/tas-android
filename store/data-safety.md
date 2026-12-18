# 데이터 보안·개인정보 답안 (Play '데이터 보안' 양식)

콘솔에 넣기 전에 보는 초안이다. 콘솔에는 아직 아무것도 넣지 않았다.
근거는 2026-12-18 기준 코드다(tas-android `main` 4425fe1, tas-ios `main` ec1bda5, 웹 `mjkang0987/tas` `main` 17cf091).
코드에서 확인하지 못한 것은 **확인 필요**로 적었다. App Store 쪽 답안은 `tas-ios/store/app-store-listing.md` 에 있고, 아래 조사 결과를 같이 쓴다.

---

## 1. 앱이 실제로 하는 일 (조사 결과)

### 두 가지 모드

| 모드 | 데이터 위치 | 서버 전송 | 근거 |
|---|---|---|---|
| 게스트 | 기기 앱 내부 저장소의 파일 1개(`filesDir`). 기기 백업 제외(`allowBackup=false`) | 없음 | `app/src/main/java/kr/co/takeaseat/app/data/GuestStore.kt:71`, `app/src/main/AndroidManifest.xml:16` |
| 로그인(카카오·구글) | TAS 서버 DB(웹과 같은 데이터). 앱은 화면용 캐시 파일(`account-db.json`)만 둔다 | 있음 | `data/ServerStore.kt`, `data/SessionStore.kt` |

- 게스트로 쓰다가 로그인하면 동의 창을 거쳐 게스트 데이터를 계정으로 옮긴다(`POST /api/consent` 뒤 `POST /api/migrate-local`). 동의하지 않으면 옮기지 않는다. 근거: `data/GuestMigration.kt:84-110`.
- 게스트도 처음 켤 때 이용약관·개인정보 수집 동의 화면을 거친다. 근거: `ui/login/GuestConsentScreen.kt`.

### 로그인 방식

- 안드로이드: 웹 `/login` 을 Custom Tabs 로 열어 카카오·구글 로그인, `tasandroid://auth/callback` 으로 돌아와 `POST /api/mobile-auth/exchange` 로 앱 토큰을 받는다. 근거: `data/SessionStore.kt:78`, `AndroidManifest.xml`(scheme `tasandroid`).
- 앱 토큰은 안드로이드 Keystore 로 암호화해 둔다. 근거: `data/TokenStore.kt:4-7`.
- 서버가 로그인 제공자에게서 받아 저장하는 것: 제공자 고유 ID, 이메일, 이름(카카오는 닉네임), 프로필 이미지 주소. 근거: 웹 `client/auth.ts:45`(구글 openid email profile), `client/auth.ts:63-65`(카카오), `server/prisma/schema.prisma` `model User`·`model AuthAccount`.
- 앱 화면은 이 중 이름·이메일만 받아 계정 관리에 보인다(`GET /api/account/me`). 근거: `data/SessionStore.kt:36`.

### 로그인 모드에서 서버로 보내는 데이터

| 데이터 | 내용 | API(근거) |
|---|---|---|
| 계정 | 별명 수정, SNS 계정 연결·해제 | `api/user/nickname`, `api/account/link`·`unlink`·`linked` |
| 매장 | 매장명, 업종, 영업시간, 정기휴무·휴업일, 적립금 정책, 안내 문구 틀, 안내 알림 설정, 온라인 예약 설정 | `api/store` |
| 담당자 | 이름, 근무 요일 | `api/assignees` |
| 서비스 | 시술명, 소요 시간, 가격, 분류 | `api/services` |
| 고객 | 이름, 연락처, 메모 태그, 적립금 이력, 회원권, 쿠폰 | `api/customers`, `api/memberships`·`membership-issue`·`membership-use`, `api/coupons`·`coupon-issue`·`coupon-use` |
| 예약 | 날짜·시간, 서비스, 담당자, 요청사항 메모, 가격, 결제완료와 결제수단별 금액, 변경 이력, 안내 보냄 표시 | `api/reservations`, `api/reservations/notice` |
| 매출 | 서버가 예약에서 계산(조회만) | `api/reservations/summary` |
| 함께 쓰기 | 직원 초대, 멤버 역할 | `api/invites`, `api/members` |
| 온라인 예약 | 손님이 웹 예약 페이지에서 남긴 신청의 승인·거절 | `api/book-requests` |
| 공지사항 | 매장 공지 글 | `api/notices` |

API 목록은 `app/src/main/java/kr/co/takeaseat/app` 에서 `"api/` 로 시작하는 경로를 모두 뽑은 것이다. iOS 도 같은 경로를 쓴다(iOS 만 `api/mobile-auth/google`·`api/user/stores` 추가).

### 서버로 보내지 않는 것

- **손님 안내 문자**: 앱이 휴대폰의 문자 앱이나 공유 창을 열 뿐 서버가 보내지 않는다. 서버에는 '보냄' 표시만 남는다. 근거: `ui/calendar/MessageSend.kt:23,40`, 웹 `server/prisma/schema.prisma` `Reservation.noticeSentJson` 주석.
- **예약 알림**: 기기 알람(`AlarmManager`)으로 띄운다. 푸시 서버·기기 토큰이 없다. 근거: `notify/ReminderReceiver.kt`, `AndroidManifest.xml` 권한(`POST_NOTIFICATIONS`, `USE_EXACT_ALARM`, `RECEIVE_BOOT_COMPLETED`).
- **분석·크래시·광고 SDK**: 없다. 의존성은 AndroidX, Compose, kotlinx-serialization, androidx.browser 뿐이다(Firebase·Play 서비스 없음, 광고 ID 권한 없음). 근거: `app/build.gradle.kts` dependencies, `AndroidManifest.xml`.
- **위치·사진·연락처 접근 권한**: 요청하지 않는다. 근거: `AndroidManifest.xml` 권한 목록(인터넷·알림·정확한 알람·부팅 완료뿐).

### 전송 암호화

- 서버 주소 `https://takeaseat.co.kr`(빌드 설정). `targetSdk = 36` 이라 평문 HTTP 는 기본으로 막힌다. 근거: `app/build.gradle.kts`(`TAS_API_BASE_URL`, `targetSdk`).

### 서버 저장 위치

- 웹 개인정보처리방침 제6조: DB Supabase(서울), 호스팅 Vercel(서울). 설정값(`client/.env`)은 읽지 않았으므로 실제 리전은 **확인 필요**.

### 계정 삭제

- 앱 안: 왼쪽 메뉴(또는 설정 탭) > 설정 > **계정 관리** > **회원탈퇴** > '탈퇴' 입력 > 회원탈퇴. 로그인했을 때만 보인다. 근거: `ui/settings/AccountScreen.kt:87,202-245`, `ui/settings/SettingsScreen.kt:119`, `ui/nav/AsideMenu.kt:170`.
- 서버(`DELETE /api/account/delete`): 오너면 매장과 매장의 모든 데이터(고객·예약·담당자 등)를 지운 뒤 사용자 삭제. 멤버면 사용자만 삭제. 근거: 웹 `server/api/account/delete.ts:27-34`.
- 웹에서도 `/mypage` 의 회원탈퇴로 같은 API 를 부른다.
- 게스트: 설정 > 로그아웃 하면 기기 데이터를 지운다. 앱을 지워도 사라진다.
- 고객 한 명 삭제는 행을 지우지 않고 익명 처리한다: 이름을 삭제 표시로 바꾸고 연락처·적립금·첫 방문일을 비우며 회원권·쿠폰을 취소한다. 예약·매출 행(요청사항 메모 포함)은 남는다. 근거: 웹 `server/api/customers.ts:280-292`, `server/prisma/schema.prisma` `Customer.deletedAt` 주석.

---

## 2. Play '데이터 보안' 답안

### 공통 질문

| 질문 | 답 | 근거 |
|---|---|---|
| 필수 사용자 데이터 유형을 수집하거나 공유합니까 | 예(로그인 모드) | 위 표 |
| 수집하는 모든 사용자 데이터가 전송 중에 암호화됩니까 | 예 | HTTPS 만 사용 |
| 사용자가 데이터 삭제를 요청할 수 있는 방법을 제공합니까 | 예. 앱 안 회원탈퇴 + 웹 | 계정 삭제 항목 |
| 계정 생성 방법 | OAuth(카카오·구글) | 로그인 방식 |
| 계정 삭제 URL | 후보: `https://takeaseat.co.kr/mypage`(로그인 뒤 회원탈퇴). **확인 필요**: Play 는 로그인 없이 읽을 수 있는 안내를 요구할 수 있다. 그렇다면 삭제 절차와 문의 메일(takeaseat.cs@gmail.com)을 적은 공개 페이지가 필요하다 | |
| 공유(제3자 제공) | 없음. Supabase·Vercel 같은 처리 위탁은 Play 기준 '공유'가 아니다 | 웹 방침 제5·6조 |

### 데이터 유형별

모든 항목 공통: **공유 안 함 · 전송 중 암호화 · 삭제 요청 가능 · 선택(게스트로 쓰면 수집 안 함)**.
'선택'은 Play 의 "사용자가 이 데이터 수집 여부를 선택할 수 있음"을 고른다는 뜻이다. 게스트 모드가 있어 로그인 없이 모든 기본 기능을 쓸 수 있기 때문이다.

| 범주 > 유형 | 수집 | 무엇 | 목적 | 처리 |
|---|---|---|---|---|
| 개인 정보 > 이름 | 예 | 계정 이름·별명, 매장이 넣은 고객 이름, 담당자 이름 | 앱 기능, 계정 관리 | 처리 후 저장(임시 처리 아님) |
| 개인 정보 > 이메일 주소 | 예 | 로그인 계정 이메일(제공자가 주는 경우) | 계정 관리 | 저장 |
| 개인 정보 > 사용자 ID | 예 | 로그인 제공자 고유 ID, TAS 사용자 ID | 계정 관리 | 저장 |
| 개인 정보 > 전화번호 | 예 | 매장이 넣은 고객 연락처 | 앱 기능 | 저장 |
| 금융 정보 > 구매 내역 | 예(**확인 필요**) | 예약 가격, 결제완료, 결제수단별 금액, 적립금·회원권·쿠폰 사용 | 앱 기능 | 저장 |
| 앱 활동 > 기타 사용자 제작 콘텐츠 | 예 | 고객 메모 태그, 예약 요청사항, 공지사항, 안내 문구 틀 | 앱 기능 | 저장 |

수집하지 않음으로 답할 것: 위치, 건강·피트니스, 메시지(이메일·문자 내용), 사진·동영상, 오디오, 파일·문서, 캘린더, 연락처(기기 주소록), 웹 브라우징, 앱 정보·성능(비정상 종료 로그·진단), 기기 또는 기타 ID.

- **구매 내역**: 앱 사용자 본인의 구매가 아니라 매장이 손님에게 받은 결제 기록이다. Play 정의에 딱 맞는 유형이 없어 가장 가까운 것으로 골랐다. '기타 금융 정보'로 볼지 정해야 한다.
- **고객(손님) 정보**: 앱 사용자가 아닌 사람의 정보지만 앱이 서버로 보내 저장하므로 수집으로 답했다.
- **사진**: 서버는 로그인 제공자의 프로필 이미지 주소를 저장하지만 앱은 받지도 올리지도 않는다(앱의 `/api/account/me` 응답 모델에 없음). 수집 안 함으로 두었다. **확인 필요**.
- **진단**: 서버 오류가 나면 오류 문구를 운영용 Slack 으로 보낸다(웹 `server/notify/slack.ts:49`). 앱이 수집하는 데이터가 아니라 서버 운영 기록이라 넣지 않았다. **확인 필요**.

### 그 밖의 앱 콘텐츠 답

- 광고 포함: 아니요(광고 SDK 없음).
- 대상 연령: 성인 사업자용. 13세 미만 대상 아님(웹 방침 제8조: 만 14세 미만 가입 불가).
- 개인정보처리방침 URL: `https://takeaseat.co.kr/privacy`

---

## 3. 확인 필요

1. 계정 삭제 URL 로 `/mypage`(로그인 필요)가 Play 기준을 통과하는지. 안 되면 공개 안내 페이지가 필요하다.
2. 결제 기록을 '구매 내역'으로 둘지 '기타 금융 정보'로 둘지.
3. 서버 저장 리전(방침은 서울이라고 적음, 설정값은 보지 않음).
4. 서버 로그(IP·접속 기록)를 실제로 3개월 보관하는지. 방침 제4조에 적혀 있지만 코드로 확인하지 못했다.
5. Slack 오류 알림에 고객 정보가 섞일 수 있는지(`err.message` 를 그대로 보낸다).

## 4. 웹 개인정보처리방침과 앱 동작의 어긋남

웹 코드는 고치지 않았다. `client/content/policies/privacy.ts`(v1.0, 2026-06-16) 기준이다.

1. **제2조 1항 "이름·닉네임·이메일·프로필 사진은 수집하지 않음"** 인데 서버는 카카오 닉네임·이메일·프로필 이미지, 구글 이메일·이름·프로필 이미지를 `User` 에 저장하고 앱 계정 관리에 이메일·이름을 보인다(`client/auth.ts:45,63-65`, `server/prisma/schema.prisma` `User.email`·`name`·`image`).
2. **처리 항목·목적에 매장이 직접 넣는 데이터가 없다.** 제1~3조는 로그인 정보와 메일 연동만 다룬다. 고객 이름·연락처·메모 태그·적립금·회원권·쿠폰, 예약·결제 기록, 담당자 이름, 매장 정보가 빠져 있다.
3. **제3조 위탁 범위가 "연동한 메일에 포함된 손님 정보"뿐이다.** 앱·웹에서 직접 입력하거나 온라인 예약 페이지로 받은 손님 정보의 처리 지위(이용자 = 처리자, TAS = 수탁자)가 적혀 있지 않다(매장용 `store-privacy.ts` 는 온라인 예약만 다룸).
4. **제11조의2 게스트 모드가 "브라우저 로컬 저장소"만 말한다.** 앱 게스트는 기기 앱 저장소에 둔다. 또 "회사 서버로 전송되지 않는다"고만 적혀 있어, 로그인할 때 동의를 받고 게스트 데이터를 서버로 옮기는 이관(`/api/migrate-local`)이 빠져 있다.
5. **제11조 쿠키만 적혀 있다.** 앱은 쿠키 대신 앱 토큰을 기기에 저장한다(안드로이드 Keystore, iOS 키체인).
6. **제6조 위탁 목록에 Slack 이 없다**(서버 오류 알림, 매장 알림 `notifySlackForStore`). 위탁으로 볼지는 **확인 필요**.
7. **제6조 로그인 제공자에 네이버가 있다.** 웹 로그인은 맞지만 앱은 카카오·구글만 쓴다. 어긋남이라기보다 앱 설명과 맞출 때 주의할 점이다.
8. **고객 삭제가 익명 처리**(이름·연락처는 비우고 예약·매출 행은 유지)인데 제4·9조는 "지체 없이 파기"만 적는다. 남는 예약의 요청사항 메모·고객 메모 태그가 지워지는지는 **확인 필요**.
