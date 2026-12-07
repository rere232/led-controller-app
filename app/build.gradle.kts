import java.time.Duration

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "fr.ledlibre"
    compileSdk = 35

    defaultConfig {
        applicationId = "fr.ledlibre"
        minSdk = 26
        targetSdk = 35
        versionCode = 1
        versionName = "1.0"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
    }
    testOptions {
        // Robolectric : vrai SQLite et ressources Android dans les tests JVM.
        unitTests.isIncludeAndroidResources = true
    }
    sourceSets {
        // Schémas Room exportés, lus par MigrationTestHelper (Robolectric ne lit que les assets de la variante,
        // pas ceux du source set de test). Debug uniquement : la release n'embarque pas ces fichiers.
        getByName("debug").assets.srcDirs(files("$projectDir/schemas"))
    }
}

ksp {
    // Schémas Room versionnés dans git, pour écrire les migrations des prochains lots.
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material3.window.size)
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.kotlinx.serialization.core)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.glance.material3)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.room.testing)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}

// Fournit le manifest fusionné de chaque variante aux tests unitaires (ManifestPermissionsTest),
// pour qu'un test échoue si une dépendance ajoute INTERNET ou ACCESS_NETWORK_STATE.
androidComponents {
    onVariants { variant ->
        val manifest = variant.artifacts.get(com.android.build.api.artifact.SingleArtifact.MERGED_MANIFEST)
        val testTask = "test${variant.name.replaceFirstChar { it.uppercase() }}UnitTest"
        tasks.matching { it.name == testTask }.configureEach {
            val test = this as Test
            test.inputs.file(manifest).withPropertyName("mergedManifest")
            test.doFirst { test.systemProperty("ledlibre.mergedManifest", manifest.get().asFile.absolutePath) }
        }
    }
}

// Le schéma Room d'une nouvelle version est écrit par KSP : il doit exister avant la fusion
// des assets debug, où MigrationTestHelper le lit.
tasks.matching { it.name == "mergeDebugAssets" }.configureEach { dependsOn("kspDebugKotlin") }

// Un test bloqué (interblocage, attente sans fin) fait échouer le build au lieu de le figer.
tasks.withType<Test>().configureEach { timeout.set(Duration.ofMinutes(10)) }
