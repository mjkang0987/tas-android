package kr.co.takeaseat.app.domain

// 웹 `utils/terms.ts` · `features/services/default-services.ts` · `pages/onboarding/index.tsx`(게스트 저장) 이식.

/** 웹 CURRENT_TERMS_VERSION — 약관을 고치면 웹과 같이 올린다(게스트에게 다시 동의를 받는다). */
const val CURRENT_TERMS_VERSION = "2026-06-16"

/** 웹 DEFAULT_SERVICES — 업종별 추천 서비스. 없는 업종은 빈 목록. */
val DEFAULT_SERVICES: Map<String, List<ServiceItem>> = mapOf(
    "hair" to listOf(
        ServiceItem("커트", 30, "커트", 20000), ServiceItem("일반펌", 120, "펌", 80000), ServiceItem("볼륨매직", 120, "펌", 130000),
        ServiceItem("전체염색", 90, "염색", 80000), ServiceItem("부분염색", 45, "염색", 40000), ServiceItem("두피/모발 클리닉", 60, "클리닉", 80000),
    ),
    "nail" to listOf(
        ServiceItem("손 젤", 60, "젤네일", 40000), ServiceItem("발 젤", 60, "젤네일", 50000), ServiceItem("젤 제거", 20, "젤네일", 13000),
        ServiceItem("손 케어", 30, "케어", 17000), ServiceItem("발 케어", 30, "케어", 22000), ServiceItem("네일아트", 30, "아트", 70000),
    ),
    "waxing" to listOf(
        ServiceItem("브라질리언", 30, "바디왁싱", 50000), ServiceItem("반다리", 20, "바디왁싱", 30000), ServiceItem("전체다리", 40, "바디왁싱", 50000),
        ServiceItem("겨드랑이", 15, "바디왁싱", 25000), ServiceItem("눈썹", 10, "페이스왁싱", 15000), ServiceItem("코", 10, "페이스왁싱", 10000),
        ServiceItem("인중", 10, "페이스왁싱", 10000),
    ),
    "lash" to listOf(
        ServiceItem("클래식", 90, "속눈썹 연장", 50000), ServiceItem("볼륨", 120, "속눈썹 연장", 90000), ServiceItem("내추럴", 90, "속눈썹 연장", 45000),
        ServiceItem("속눈썹 펌", 60, "속눈썹 펌", 40000), ServiceItem("전체 리무브", 20, "리무브", 15000), ServiceItem("부분 리무브", 10, "리무브", 10000),
    ),
    "skin" to listOf(
        ServiceItem("기본 피부 관리", 60, "기본 관리", 70000), ServiceItem("수분 관리", 60, "기본 관리", 60000), ServiceItem("리프팅", 90, "스페셜 관리", 100000),
        ServiceItem("미백/화이트닝", 90, "스페셜 관리", 80000), ServiceItem("딥 클렌징", 30, "클렌징", 60000), ServiceItem("풀 케어 패키지", 120, "패키지", 150000),
    ),
)

/** 웹 SHOP_CATEGORY_COLOR_MAP — 업종별 분류 색. */
val SHOP_CATEGORY_COLOR_MAP: Map<String, Map<String, String>> = mapOf(
    "hair" to mapOf("커트" to "#2D7FF9", "펌" to "#E53935", "염색" to "#FB8C00", "클리닉" to "#00A896"),
    "nail" to mapOf("젤네일" to "#E85D75", "케어" to "#00A896", "아트" to "#7E57C2"),
    "waxing" to mapOf("바디왁싱" to "#FB8C00", "페이스왁싱" to "#E85D75"),
    "lash" to mapOf("속눈썹 연장" to "#7E57C2", "속눈썹 펌" to "#2D7FF9", "리무브" to "#6D6F78"),
    "skin" to mapOf("기본 관리" to "#00A896", "스페셜 관리" to "#E85D75", "클렌징" to "#2D7FF9", "패키지" to "#FB8C00"),
)

/** 웹 handleStep1Next — 고른 업종의 추천 서비스를 이름이 겹치지 않게 합친다. */
fun onboardingServices(types: List<String>): List<ServiceItem> =
    types.flatMap { DEFAULT_SERVICES[it].orEmpty() }.distinctBy { it.name }

fun onboardingCategoryColors(types: List<String>): Map<String, String> =
    types.fold(emptyMap()) { acc, t -> acc + SHOP_CATEGORY_COLOR_MAP[t].orEmpty() }

/** 웹 handleStep1Next 검사 — 이름 먼저, 그다음 업종. */
fun onboardingStep1Error(name: String, types: List<String>): String? = when {
    name.isBlank() -> "샵 이름을 입력해 주세요."
    types.isEmpty() -> "업종을 선택해 주세요."
    else -> null
}

/** 웹 OnboardingStep2 handleAddService — 맞으면 늘어난 목록, 틀리면 오류 문구. */
fun addOnboardingService(services: List<ServiceItem>, category: String, newCategory: Boolean, name: String, duration: String, price: String): Pair<List<ServiceItem>, String?> {
    val c = category.trim()
    val n = name.trim()
    return when {
        c.isEmpty() -> services to (if (newCategory) "새 카테고리명을 입력해 주세요." else "카테고리를 선택해 주세요.")
        n.isEmpty() -> services to "서비스명을 입력해 주세요."
        services.any { it.name == n } -> services to "\"$n\" 서비스는 이미 있습니다."
        else -> services + ServiceItem(n, duration.toIntOrNull() ?: 0, c, price.toIntOrNull() ?: 0) to null
    }
}

/** 웹 OnboardingStep3 — 첫 담당자 '원장'(id 1), 색은 웹 getAssigneeColor. */
fun onboardingDefaultAssignees(): List<Assignee> = listOf(Assignee(id = 1, name = "원장").let { it.copy(color = assigneeColor(it)) })

/** 웹 handleAddAssignee — 이름 공백·중복 검사, 새 번호는 가장 큰 번호 + 1. */
fun addOnboardingAssignee(assignees: List<Assignee>, name: String): Pair<List<Assignee>, String?> {
    val n = name.trim()
    return when {
        n.isEmpty() -> assignees to "담당자 이름을 입력해 주세요."
        assignees.any { it.name == n } -> assignees to "\"$n\" 담당자는 이미 있습니다."
        else -> {
            val id = (assignees.maxOfOrNull { it.id } ?: 0) + 1
            assignees + Assignee(id = id, name = n).let { it.copy(color = assigneeColor(it)) } to null
        }
    }
}

/** 웹 게스트 handleComplete — 이름·업종('기타' 빼고)·서비스·분류 색·담당자를 넣고 onboarded. */
fun completeGuestOnboarding(snapshot: LocalDbSnapshot, name: String, types: List<String>, services: List<ServiceItem>, assignees: List<Assignee>): LocalDbSnapshot {
    val real = types.filter { it != "etc" }
    return snapshot.copy(
        storeName = name.trim().ifEmpty { snapshot.storeName },
        shopType = real.joinToString(",").ifEmpty { null },
        services = services,
        categoryBaseColors = onboardingCategoryColors(real),
        assignees = assignees.map { it.copy(schedule = createDefaultSchedule(), status = "재직", phone = "", note = "") },
        onboarded = true,
    )
}

/**
 * 웹 _app: onboarded=false 인 게스트만 온보딩으로 보낸다. 이 앱은 예전에 온보딩 없이 빈 매장으로 시작했기 때문에
 * onboarded=false 인데 쓰던 데이터가 있는 게스트가 있다. 그런 게스트는 온보딩을 다시 시키지 않는다(완료하면 서비스·담당자를 덮어쓴다).
 */
fun guestNeedsOnboarding(s: LocalDbSnapshot): Boolean =
    !s.onboarded && s.customers.isEmpty() && s.reservations.isEmpty() && s.services.isEmpty() && s.assignees.isEmpty() && s.storeName.isNullOrBlank()
