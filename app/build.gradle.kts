// bundle.language.enableSplit and generateLocaleConfig are AGP APIs still marked @Incubating
@file:Suppress("UnstableApiUsage")

plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "com.example.antarakeyboard"
    compileSdk = 37

    defaultConfig {
        applicationId = "com.example.antarakeyboard"
        minSdk = 24
        // Android 17 target behavior changes reviewed: none apply to this app (no network, widgets, reflection…)
        //noinspection EditedTargetSdkVersion
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    splits {
        abi {
            isEnable = false
        }
    }

    buildTypes {
        release {
            // R8 shrinking; serialized classes are kept in proguard-rules.pro
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
    }

    bundle {
        language {
            // In-app language choice needs every translation installed, not only the device's
            enableSplit = false
        }
    }

    androidResources {
        // locales_config.xml from the values-* folders → system "App languages" on Android 13+
        generateLocaleConfig = true
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.material)
    implementation(libs.gson)
    implementation(libs.kotlinx.coroutines.android)
    // Offline word suggestions (SymSpell, MIT)
    implementation(libs.symspellkt)
    // Trial: Android's own emoji picker in the emoji panel (EmojiPickerManager.USE_ANDROID_PICKER)
    implementation(libs.androidx.emoji2.emojipicker)

    testImplementation(libs.junit)
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
}
