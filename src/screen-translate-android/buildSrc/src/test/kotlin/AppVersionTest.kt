import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class AppVersionTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun readsTheFiveNumbersInAnyOrderAndSpacing() {
        val version = AppVersion.parse("BUILD = 7\n MINOR=1\nRELEASE= 100\nMAJOR=0\r\nREVISION=3\n")

        assertEquals(AppVersion(major = 0, minor = 1, revision = 3, build = 7, release = 100), version)
        assertEquals("0.1.3.7", version.name)
    }

    @Test
    fun aMissingNumberIsAnError() {
        val error = assertFailsWith<AppVersionException> { AppVersion.parse("MAJOR=0\nMINOR=1\nBUILD=2\nRELEASE=3\n") }

        assertTrue("REVISION" in error.message!!, error.message)
    }

    @Test
    fun aMissingReleaseNumberIsAnError() {
        val error = assertFailsWith<AppVersionException> { AppVersion.parse("MAJOR=0\nMINOR=1\nREVISION=0\nBUILD=2\n") }

        assertTrue("RELEASE" in error.message!!, error.message)
    }

    @Test
    fun aNumberThatIsNoNumberIsAnError() {
        assertFailsWith<AppVersionException> { AppVersion.parse("MAJOR=0\nMINOR=1\nREVISION=x\nBUILD=2\nRELEASE=3\n") }
    }

    @Test
    fun aBuildNumberBelowOneIsAnError() {
        // BUILD counts builds from one, like the versionName's last part.
        assertFailsWith<AppVersionException> { AppVersion.parse("MAJOR=0\nMINOR=1\nREVISION=0\nBUILD=0\nRELEASE=3\n") }
    }

    @Test
    fun aReleaseNumberBelowOneIsAnError() {
        // Android's versionCode is RELEASE, and it must be positive.
        val error = assertFailsWith<AppVersionException> { AppVersion.parse("MAJOR=0\nMINOR=1\nREVISION=0\nBUILD=2\nRELEASE=0\n") }

        assertTrue("RELEASE" in error.message!!, error.message)
    }

    @Test
    fun theVersionCodeIsTheReleaseNumber() {
        assertEquals(100, AppVersion(major = 0, minor = 1, revision = 0, build = 45, release = 100).versionCode)
    }

    @Test
    fun aBuildBumpRaisesOnlyTheBuildNumberAndKeepsTheRestOfTheFile() {
        val file = temporaryFolder.newFile("VERSION")
            .apply { writeText("# the app's version\nMAJOR=0\nMINOR=1\nREVISION=0\nBUILD = 41\nRELEASE=100\n") }

        val bumped = AppVersion.bump(file, VersionBump.BUILD)

        assertEquals(AppVersion(0, 1, 0, build = 42, release = 100), bumped)
        assertEquals("# the app's version\nMAJOR=0\nMINOR=1\nREVISION=0\nBUILD = 42\nRELEASE=100\n", file.readText())
    }

    @Test
    fun aReleaseBumpRaisesTheBuildAndTheReleaseNumbers() {
        val file = temporaryFolder.newFile("VERSION").apply { writeText("MAJOR=0\nMINOR=1\nREVISION=0\nBUILD=41\nRELEASE = 100\n") }

        val bumped = AppVersion.bump(file, VersionBump.BUILD_AND_RELEASE)

        assertEquals(AppVersion(0, 1, 0, build = 42, release = 101), bumped)
        assertEquals("MAJOR=0\nMINOR=1\nREVISION=0\nBUILD=42\nRELEASE = 101\n", file.readText())
    }

    @Test
    fun noBumpLeavesTheFileAsItIs() {
        val text = "MAJOR=0\nMINOR=1\nREVISION=0\nBUILD=41\nRELEASE=100\n"
        val file = temporaryFolder.newFile("VERSION").apply { writeText(text) }

        val version = AppVersion.bump(file, VersionBump.NONE)

        assertEquals(AppVersion(0, 1, 0, build = 41, release = 100), version)
        assertEquals(text, file.readText())
    }

    @Test
    fun aMissingFileIsAnErrorThatNamesIt() {
        val missing = temporaryFolder.root.resolve("VERSION")

        val error = assertFailsWith<AppVersionException> { AppVersion.read(missing) }

        assertTrue(missing.path in error.message!!, error.message)
    }

    @Test
    fun aDebugBuildThatPackagesTheAppBumpsTheBuildNumber() {
        listOf("assembleDebug", ":app:installDebug", "bundleDebug").forEach { task ->
            assertEquals(VersionBump.BUILD, VersionBumpPolicy.bump(ci = null, noBump = null, tasks = listOf(task)), task)
        }
    }

    @Test
    fun aBuildThatPackagesTheReleaseVariantBumpsTheReleaseNumberToo() {
        // The aggregates build every variant, the release one included.
        listOf("assembleRelease", ":app:installRelease", ":app:bundleRelease", "build", ":app:assemble", "bundle").forEach { task ->
            assertEquals(VersionBump.BUILD_AND_RELEASE, VersionBumpPolicy.bump(ci = null, noBump = null, tasks = listOf(task)), task)
        }
        assertEquals(
            VersionBump.BUILD_AND_RELEASE,
            VersionBumpPolicy.bump(ci = null, noBump = null, tasks = listOf("assembleDebug", "assembleRelease")),
        )
    }

    @Test
    fun testsChecksAndToolsDoNotBump() {
        // Their outputs would go stale on every run: app unit tests read the merged manifest.
        listOf(
            "check", ":app:testDebugUnitTest", ":app:testReleaseUnitTest", "assembleReleaseUnitTest", "assembleReleaseAndroidTest",
            "lint", "lintRelease", "recordRoborazziDebug",
        ).forEach { task ->
            assertEquals(VersionBump.NONE, VersionBumpPolicy.bump(ci = null, noBump = null, tasks = listOf(task)), task)
        }
        assertEquals(VersionBump.NONE, VersionBumpPolicy.bump(ci = null, noBump = null, tasks = emptyList()))
    }

    @Test
    fun theBumpIsSkippedOnCiAndWhenAskedNot() {
        listOf(listOf("assembleDebug"), listOf("assembleRelease")).forEach { tasks ->
            assertEquals(false, VersionBumpPolicy.bump(ci = "false", noBump = "false", tasks = tasks) == VersionBump.NONE, "$tasks")
            assertEquals(VersionBump.NONE, VersionBumpPolicy.bump(ci = "true", noBump = null, tasks = tasks), "$tasks")
            assertEquals(VersionBump.NONE, VersionBumpPolicy.bump(ci = null, noBump = "true", tasks = tasks), "$tasks")
        }
    }
}
