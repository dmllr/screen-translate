import org.gradle.api.DefaultTask
import org.gradle.api.GradleException
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.OutputFile
import org.gradle.api.tasks.TaskAction
import org.gradle.work.DisableCachingByDefault
import java.io.File
import java.io.IOException

class AppVersionException(message: String, cause: Throwable? = null) : GradleException(message, cause)

/**
 * The app's version, kept in `<repo>/VERSION` as `MAJOR=`, `MINOR=`, `REVISION=`, `BUILD=` and `RELEASE=`
 * lines (owner, 2026-12-05). BUILD counts the builds that package the app and ends the
 * versionName; RELEASE counts the release builds and is Android's versionCode.
 */
data class AppVersion(val major: Int, val minor: Int, val revision: Int, val build: Int, val release: Int) {
    val name: String get() = "$major.$minor.$revision.$build"
    val versionCode: Int get() = release

    companion object {
        private const val BUILD = "BUILD"
        private const val RELEASE = "RELEASE"
        private val KEYS = listOf("MAJOR", "MINOR", "REVISION", BUILD, RELEASE)
        private val ENTRY = Regex("""^\s*([A-Za-z_]+)\s*=\s*(.*?)\s*$""")
        private val NUMBER = Regex("""\d{1,9}""")

        fun parse(text: String, source: String = "VERSION"): AppVersion {
            val values = text.lines().mapNotNull { ENTRY.find(it)?.destructured }
                .filter { (key, _) -> key in KEYS }
                .associate { (key, value) ->
                    if (!NUMBER.matches(value)) throw AppVersionException("$source: $key is \"$value\", not a number")
                    key to value.toInt()
                }
            val missing = KEYS - values.keys
            if (missing.isNotEmpty()) throw AppVersionException("$source lacks $missing")
            val build = values.getValue(BUILD)
            if (build < 1) throw AppVersionException("$source: BUILD is $build; builds are counted from 1")
            val release = values.getValue(RELEASE)
            if (release < 1) throw AppVersionException("$source: RELEASE is $release; Android's versionCode must be at least 1")
            return AppVersion(values.getValue("MAJOR"), values.getValue("MINOR"), values.getValue("REVISION"), build, release)
        }

        fun read(file: File): AppVersion {
            if (!file.isFile) throw AppVersionException("Missing ${file.path}")
            val text = try {
                file.readText()
            } catch (e: IOException) {
                throw AppVersionException("Cannot read ${file.path}", e)
            }
            return parse(text, file.path)
        }

        /** Raises the numbers [bump] names by one in [file], leaving its other lines as they are. */
        fun bump(file: File, bump: VersionBump): AppVersion {
            val current = read(file)
            if (bump == VersionBump.NONE) return current
            val bumped = current.copy(
                build = current.build + 1,
                release = if (bump == VersionBump.BUILD_AND_RELEASE) current.release + 1 else current.release,
            )
            try {
                val text = file.readText()
                    .replaceNumber(BUILD, bumped.build)
                    .replaceNumber(RELEASE, bumped.release)
                file.writeText(text)
            } catch (e: IOException) {
                throw AppVersionException("Cannot write ${file.path}", e)
            }
            return bumped
        }

        private fun String.replaceNumber(key: String, value: Int): String =
            Regex("""(?m)^(\s*$key\s*=\s*)\d+""").replace(this) { "${it.groupValues[1]}$value" }
    }
}

enum class VersionBump { NONE, BUILD, BUILD_AND_RELEASE }

/**
 * BUILD goes up on every build that packages the app (assemble, install, bundle, build), by hand or
 * from the IDE; RELEASE goes up too when that build packages the release variant, which the
 * aggregates (assemble, bundle, build) also do. Tests, checks and the tools leave both: the app's
 * unit tests read the merged manifest, so a new version on each of them would run them all again
 * every time. CI (`CI=true`) and `-Pscreentranslate.noVersionBump=true` never change them.
 */
object VersionBumpPolicy {
    private val PACKAGING = Regex("""^(assemble|install|bundle|build)(?!.*(UnitTest|AndroidTest)$)""")
    private val RELEASE_PACKAGING = Regex("""^(assemble|bundle|build|(assemble|install|bundle)Release)$""")

    fun bump(ci: String?, noBump: String?, tasks: List<String>): VersionBump {
        if (ci?.toBoolean() == true || noBump?.toBoolean() == true) return VersionBump.NONE
        val names = tasks.map { it.substringAfterLast(':') }
        return when {
            names.any { RELEASE_PACKAGING.matches(it) } -> VersionBump.BUILD_AND_RELEASE
            names.any { PACKAGING.containsMatchIn(it) } -> VersionBump.BUILD
            else -> VersionBump.NONE
        }
    }
}

/** Raises the version numbers [bump] names; either way [versionFile] is what the app's version is read from. */
@DisableCachingByDefault(because = "Changes the version file in the repository on every packaging build")
abstract class BumpVersion : DefaultTask() {
    @get:OutputFile
    abstract val versionFile: RegularFileProperty

    @get:Input
    abstract val bump: Property<VersionBump>

    init {
        outputs.upToDateWhen { false }
    }

    @TaskAction
    fun run() {
        val version = AppVersion.bump(versionFile.get().asFile, bump.get())
        val raised = when (bump.get()) {
            VersionBump.NONE -> ""
            VersionBump.BUILD -> " (BUILD raised)"
            VersionBump.BUILD_AND_RELEASE -> " (BUILD and RELEASE raised)"
        }
        logger.lifecycle("Screen Translate ${version.name}, versionCode ${version.versionCode}$raised")
    }
}
