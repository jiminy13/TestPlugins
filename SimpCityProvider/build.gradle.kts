import org.jetbrains.kotlin.gradle.tasks.KotlinCompile

android {
    buildFeatures {
        buildConfig = true
    }
}

tasks.withType<KotlinCompile> {
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_1_8)
    }
}

cloudstream {
    language = "en"
    description = "SimpCity provider using BuildConfig cookies"
    authors = listOf("jiminy13")
    status = 1
    tvTypes = listOf("Others")
}
