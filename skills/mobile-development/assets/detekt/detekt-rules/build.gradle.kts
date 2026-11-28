plugins {
    alias(libs.plugins.kotlin.jvm)
}

group = "build-logic"

kotlin {
    jvmToolchain(21)
}

dependencies {
    compileOnly(libs.detekt.api)
}
