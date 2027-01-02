import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

android {
    buildFeatures {
        buildConfig = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
}

tasks.withType<KotlinCompile> {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_11)
    }
}

cloudstream {
    language = "en"
    description = "SimpCity provider using BuildConfig cookies"
    authors = listOf("jiminy13")
    status = 1
    tvTypes = listOf("Others")
}
