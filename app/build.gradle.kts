import java.util.Properties
import org.gradle.testing.jacoco.tasks.JacocoReport
import org.gradle.testing.jacoco.tasks.JacocoCoverageVerification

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
                // El almacén local puede ser JKS o PKCS12 y conserva la misma identidad de firma.
                storeType = if (signingProperties.getProperty("storeFile").endsWith(".jks", ignoreCase = true)) "JKS" else "PKCS12"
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
    testImplementation("org.mockito:mockito-core:5.21.0")
    testImplementation("org.json:json:20250517")
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}

// La cobertura JVM usa únicamente el archivo generado por la ejecución actual de pruebas unitarias.
// Incluye reglas, ViewModels y repositorios. La interfaz Compose y los adaptadores de Android
// se revisan mediante pruebas instrumentadas y recorridos en el dispositivo.
tasks.register<JacocoReport>("jacocoUnitLogicReport") {
    group = "verification"
    description = "Cobertura de la lógica de negocio mediante pruebas JVM, sin datos de dispositivos."
    dependsOn("testDebugUnitTest")
    val build = layout.buildDirectory
    executionData.from(build.file("outputs/unit_test_code_coverage/debugUnitTest/testDebugUnitTest.exec"))
    val patrones = listOf(
        "**/domain/**", "**/ui/FormulariosOrdenes*", "**/ui/*ViewModel*", "**/data/*Repository*",
        "**/data/OfflineSyncCoordinator*", "**/data/Claves*", "**/session/SesionActual*",
    )
    classDirectories.from(fileTree(build.dir("intermediates/built_in_kotlinc/debug/compileDebugKotlin/classes")) {
        include(patrones)
    })
    sourceDirectories.from(files("src/main/java"))
    reports {
        xml.required.set(true)
        html.required.set(true)
        csv.required.set(false)
    }
}

// Reutiliza exactamente las clases y los datos del informe de lógica.
val informeLogica = tasks.named<JacocoReport>("jacocoUnitLogicReport")
tasks.register<JacocoCoverageVerification>("jacocoUnitLogicVerify") {
    group = "verification"
    description = "Comprueba el mínimo de cobertura de lógica indicado en la pauta."
    dependsOn(informeLogica)
    executionData.from(informeLogica.map { it.executionData })
    classDirectories.from(informeLogica.map { it.classDirectories })
    violationRules {
        rule {
            limit { counter = "LINE"; minimum = "0.80".toBigDecimal() }
            limit { counter = "INSTRUCTION"; minimum = "0.80".toBigDecimal() }
        }
    }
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
