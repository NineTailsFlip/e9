// Thunderbird for Android's mail server autodiscovery (Apache-2.0), copied as it is — see NOTICE.
// Given an e-mail address, it finds the IMAP and SMTP servers the way Thunderbird does: the
// provider's own autoconfig, Mozilla's ISPDB, and the domain's MX record.
plugins {
    id("com.android.library")
    kotlin("android")
}

android {
    namespace = "app.k9mail.autodiscovery"
    compileSdk = 34

    defaultConfig {
        minSdk = 34
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

dependencies {
    api("com.squareup.okhttp3:okhttp:4.12.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("org.minidns:minidns-hla:1.0.5")
}

android {
    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}

dependencies {
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.13")
}

tasks.withType<Test> {
    jvmArgs("--add-opens=java.base/java.lang=ALL-UNNAMED", "--add-opens=java.base/java.util=ALL-UNNAMED", "--add-opens=java.base/java.io=ALL-UNNAMED")
}
