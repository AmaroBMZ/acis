import java.util.Properties
import org.gradle.testing.jacoco.tasks.JacocoReport

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

val signingProperties = Properties().apply {
    val propsFile = rootProject.file("keystore.properties")
    if (propsFile.exists()) propsFile.inputStream().use { load(it) }
}
val hasReleaseSigning = listOf("storeFile", "storePassword", "keyAlias", "keyPassword")
    .all { !signingProperties.getProperty(it).isNullOrBlank() }

val debugApiBaseUrl = providers.gradleProperty("ACIS_DEBUG_API_BASE_URL")
    .orElse("http://10.0.2.2:8080/")
    .get()
val releaseApiBaseUrl = providers.gradleProperty("ACIS_RELEASE_API_BASE_URL")
    .orElse("https://v26977nq-8080.brs.devtunnels.ms/")
    .get()

android {
    namespace = "com.proyecto.acis"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.proyecto.acis"
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        create("releaseLocal") {
            if (hasReleaseSigning) {
                storeFile = rootProject.file(signingProperties.getProperty("storeFile"))
                storePassword = signingProperties.getProperty("storePassword")
                keyAlias = signingProperties.getProperty("keyAlias")
                keyPassword = signingProperties.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".pruebas"
            versionNameSuffix = "-pruebas"
            buildConfigField("String", "API_BASE_URL", "\"$debugApiBaseUrl\"")
            enableUnitTestCoverage = true
            enableAndroidTestCoverage = true
        }
        release {
            buildConfigField("String", "API_BASE_URL", "\"$releaseApiBaseUrl\"")
            if (hasReleaseSigning) signingConfig = signingConfigs.getByName("releaseLocal")
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation("com.squareup.retrofit2:retrofit:3.0.0")
    implementation("com.squareup.retrofit2:converter-gson:3.0.0")
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.navigation.compose)
    testImplementation(libs.junit)
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.7.3")
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}

// Report unificado: JaCoCo conserva en reportes distintos los .exec JVM y .ec del dispositivo.
tasks.register<JacocoReport>("jacocoCombinedCoverageReport") {
    group = "verification"
    description = "Genera un reporte JaCoCo unificado con pruebas JVM e instrumentadas ya ejecutadas."
    dependsOn("compileDebugKotlin", "compileDebugJavaWithJavac", "testDebugUnitTest")
    val build = layout.buildDirectory
    executionData.from(
        fileTree(build.dir("outputs/unit_test_code_coverage/debugUnitTest")) { include("*.exec") },
        fileTree(build.dir("outputs/code_coverage/debugAndroidTest/connected")) { include("**/*.ec") },
    )
    classDirectories.from(
        fileTree(build.dir("intermediates/built_in_kotlinc/debug/compileDebugKotlin/classes")),
        fileTree(build.dir("intermediates/javac/debug/compileDebugJavaWithJavac/classes")),
    )
    sourceDirectories.from(files("src/main/java"))
    reports {
        xml.required.set(true)
        html.required.set(true)
        csv.required.set(false)
    }
    doLast { println("JaCoCo combinado: ${build.get().dir("reports/jacoco/jacocoCombinedCoverageReport/html/index.html").asFile}") }
}
