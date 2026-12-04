// Build logic shared by the app's build scripts: the app's version (AppVersion.kt).
// Its tests: ./gradlew -p buildSrc test
plugins {
  `kotlin-dsl`
}

dependencies {
  testImplementation(libs.junit)
  testImplementation(kotlin("test-junit"))
}
