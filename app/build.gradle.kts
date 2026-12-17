import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// 출시 서명(Play 업로드 키): 저장소 밖 keystore.properties(storeFile·storePassword·keyAlias·keyPassword)가 있을 때만. 없으면 release는 서명 없이 빌드됨
val keystoreProps = rootProject.file("keystore.properties").takeIf { it.exists() }?.let { f -> Properties().apply { f.inputStream().use { load(it) } } }

android {
    namespace = "kr.co.takeaseat.app"
    compileSdk = 37 // 최신 AndroidX(Compose 1.12)가 37 이상을 요구한다

    defaultConfig {
        applicationId = "kr.co.takeaseat.app" // iOS 번들 ID와 같게
        minSdk = 26
        targetSdk = 36
        versionCode = (findProperty("versionCode") as String?)?.toInt() ?: 1 // CI(play.yml)가 실행 번호로 넣는다
        versionName = "0.21.0"
        // 서버 주소 — 로컬 서버로 볼 때 ./gradlew -PtasApiBaseUrl=http://10.0.2.2:3000 (에뮬레이터에서 본 내 컴퓨터)
        buildConfigField("String", "TAS_API_BASE_URL", "\"${findProperty("tasApiBaseUrl") ?: "https://takeaseat.co.kr"}\"")
    }

    signingConfigs {
        if (keystoreProps != null) create("release") {
            storeFile = file(keystoreProps.getProperty("storeFile"))
            storePassword = keystoreProps.getProperty("storePassword")
            keyAlias = keystoreProps.getProperty("keyAlias")
            keyPassword = keystoreProps.getProperty("keyPassword")
        }
    }

    buildTypes {
        // 로그인 화면 — ②서버 데이터·③이관·④계정 관리·탈퇴까지 들어가 출시 빌드에도 켠다(plan.md 21단계). 문제가 생기면 release 만 false 로 되돌린다
        debug { buildConfigField("boolean", "LOGIN_ENABLED", "true") }
        release {
            buildConfigField("boolean", "LOGIN_ENABLED", "true")
            if (keystoreProps != null) signingConfig = signingConfigs.getByName("release")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.ui.tooling.preview)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.browser)
    debugImplementation(libs.compose.ui.tooling)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
