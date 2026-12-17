// Co-authored-by: Claude Opus 5.5 <noreply@anthropic.com>
// Co-authored-by: OpenAI Codex <noreply@openai.com>
import com.ncorti.ktfmt.gradle.tasks.KtfmtBaseTask
import groovy.json.JsonSlurper
import java.io.ByteArrayOutputStream
import java.util.Properties
import javax.inject.Inject
import org.gradle.kotlin.dsl.DependencyHandlerScope
import org.gradle.process.ExecOperations
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

buildscript { configurations.classpath { resolutionStrategy.activateDependencyLocking() } }

plugins {
  alias(libs.plugins.androidApplication)
  alias(libs.plugins.kotlinCompose)
  alias(libs.plugins.ktfmt)
  alias(libs.plugins.sonar)
  alias(libs.plugins.gms)
  id("jacoco")
}

/** The fakes unit and device tests share; compiled with both, and checked by ktfmt (#543). */
val testSupportDir = "src/testSupport/java"

// One JaCoCo version for both the agent AGP attaches to the tests and the jacocoTestReport task,
// which otherwise falls back to Gradle's default and reads data written by a different version.
// Set after evaluation: AGP resets the jacoco extension's toolVersion once the script has run.
val jacocoToolVersion = "0.8.15"

afterEvaluate { jacoco { toolVersion = jacocoToolVersion } }

// The Google Maps API key, from MAPS_API_KEY in local.properties, else from the MAPS_API_KEY
// environment variable (set by the CI from a repository secret). Never commit the key itself.
// The key only accepts builds signed by a registered certificate: if the map stays grey, send your
// debug SHA-1 to get it registered (see "Google Maps API key" in the README).
val mapsApiKeyName = "MAPS_API_KEY"
// The Maps SDK crashes the app when the key is blank, so a missing key falls back to a placeholder
// instead: the app still runs, and the map stays empty.
val mapsApiKey: String =
    rootProject
        .file("local.properties")
        .takeIf { it.exists() }
        ?.let { file -> Properties().apply { file.inputStream().use(::load) } }
        ?.getProperty(mapsApiKeyName)
        ?.takeIf { it.isNotBlank() }
        ?: providers.environmentVariable(mapsApiKeyName).orNull?.takeIf { it.isNotBlank() }
        ?: "MISSING_MAPS_API_KEY"
            .also {
              logger.warn("$mapsApiKeyName is not set, so the map will stay empty. See the README.")
            }

android {
  namespace = "com.github.aroundteam2026.aroundapp"
  compileSdk = 37

  defaultConfig {
    applicationId = "com.github.aroundteam2026.aroundapp"
    minSdk = 28
    targetSdk = 37
    versionCode = 9
    versionName = "0.1.7"

    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    vectorDrawables { useSupportLibrary = true }

    manifestPlaceholders[mapsApiKeyName] = mapsApiKey
  }

  // The CI sets DEBUG_KEYSTORE_FILE to the team's CI keystore, whose SHA-1 is registered on
  // the Maps API key (see the README). Without it, as on developers' machines, debug builds
  // are signed with the machine's own debug keystore, as usual.
  providers.environmentVariable("DEBUG_KEYSTORE_FILE").orNull?.let { keystore ->
    signingConfigs.getByName("debug") { storeFile = file(keystore) }
  }

  buildTypes {
    release {
      isMinifyEnabled = true
      isShrinkResources = true
      proguardFiles(
          getDefaultProguardFile("proguard-android-optimize.txt"),
          "proguard-rules.pro",
      )
    }

    debug {
      enableUnitTestCoverage = true
      enableAndroidTestCoverage = true
    }
  }

  testCoverage { jacocoVersion = jacocoToolVersion }

  buildFeatures { compose = true }

  // Code both unit and device tests use: the fakes they share, which must stay out of what ships
  // (see checkNoFakesInMain), and the registration page-object steps device journeys reuse.
  sourceSets {
    getByName("test").kotlin.directories.add(testSupportDir)
    getByName("androidTest").kotlin.directories.add(testSupportDir)
  }

  compileOptions {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
  }

  packaging { resources { excludes += "/META-INF/{AL2.0,LGPL2.1}" } }

  testOptions {
    unitTests {
      isIncludeAndroidResources = true
      isReturnDefaultValues = true
    }
  }
}

kotlin { compilerOptions { jvmTarget.set(JvmTarget.JVM_17) } }

// Pin every resolved dependency, transitive ones included, so every build resolves the same
// versions. The lock state lives in this module's gradle.lockfile, where SonarCloud looks for it
// (rule S8569). Configurations without lock state, such as the copies Android Studio makes while
// syncing, resolve unlocked, and so would a new build type or flavor: nothing fails to remind you.
// So after changing a version, or adding a build type or flavor, refresh the lockfiles with
// ./gradlew :app:dependencies --write-locks
dependencyLocking { lockAllConfigurations() }

sonar {
  properties {
    property("sonar.projectKey", "AroundTeam2026_AroundApp")
    property("sonar.projectName", "AroundApp")
    property("sonar.organization", "aroundteam2026")
    property("sonar.host.url", "https://sonarcloud.io")
    // Comma-separated paths to the various directories containing the *.xml JUnit report files.
    // Each path may be absolute or relative to the project base directory.
    property(
        "sonar.junit.reportPaths",
        "${project.layout.buildDirectory.get()}/test-results/testDebugUnitTest/",
    )
    // Paths to xml files with Android Lint issues. If the main flavor is changed, this file will
    // have to be changed too.
    property(
        "sonar.androidLint.reportPaths",
        "${project.layout.buildDirectory.get()}/reports/lint-results-debug.xml",
    )
    // Paths to JaCoCo XML coverage report files.
    property(
        "sonar.coverage.jacoco.xmlReportPaths",
        "${project.layout.buildDirectory.get()}/reports/jacoco/jacocoTestReport/jacocoTestReport.xml",
    )
  }
}

// ktfmt reads each source set's srcDirs, not the kotlin.directories added above, so it would skip
// the shared fakes (#543). Its `test` tasks, which ktfmtCheck and ktfmtFormat run, check and
// format them too. `named` fails the build if a later ktfmt renames them, rather than skipping the
// fakes silently; afterEvaluate, as the plugin registers them once the Android source sets exist.
afterEvaluate {
  listOf("ktfmtCheckTest", "ktfmtFormatTest").forEach { task ->
    tasks.named<KtfmtBaseTask>(task) { source(testSupportDir) }
  }
}

// When a library is used both by robolectric and connected tests, use this function
fun DependencyHandlerScope.globalTestImplementation(dep: Any) {
  androidTestImplementation(dep)
  testImplementation(dep)
}

// Espresso's accessibility checks pull in protobuf-lite 3.0.1, which shadows Firestore's
// protobuf-javalite in the test APK and makes Firestore crash with NoSuchMethodError.
configurations
    .matching { it.name.contains("AndroidTest") }
    .configureEach { exclude(group = "com.google.protobuf", module = "protobuf-lite") }

dependencies {
  implementation(libs.androidx.work.runtime.ktx)
  globalTestImplementation(libs.androidx.work.testing)
  val composeBom = platform(libs.compose.bom)
  val firebaseBom = platform(libs.firebase.bom)

  implementation(composeBom)
  implementation(firebaseBom)
  implementation(libs.androidx.credentials)
  implementation(libs.androidx.credentials.play.services)
  implementation(libs.googleid)
  implementation(libs.androidx.core.ktx)
  implementation(libs.androidx.appcompat)
  implementation(libs.material)
  implementation(libs.androidx.lifecycle.runtime.ktx)
  implementation(libs.androidx.lifecycle.runtime.compose)
  implementation(libs.firebase.firestore)
  implementation(libs.firebase.auth)
  // Proof photos (#328). Firebase only registers what the app's own manifest lists, so instrumented
  // tests that use Storage, like the storage.rules tests, need it here too.
  implementation(libs.firebase.storage)
  // Push notifications (#629): the phone's token (#634), then showing them (#637)
  implementation(libs.firebase.messaging)
  implementation(libs.compose.ui)
  implementation(libs.compose.ui.graphics)
  implementation(libs.compose.material3)
  implementation(libs.compose.activity)
  implementation(libs.compose.viewmodel)
  implementation(libs.compose.preview)
  implementation(libs.navigation.compose)
  implementation(libs.maps.compose)
  implementation(libs.play.services.location)
  implementation(libs.kotlinx.coroutines.play.services)

  debugImplementation(libs.compose.tooling)
  debugImplementation(libs.compose.test.manifest)

  testImplementation(libs.junit)
  testImplementation(libs.robolectric)
  testImplementation(libs.kotlinx.coroutines.test)
  testImplementation(libs.mockk)

  androidTestImplementation(firebaseBom)

  // Shared by Robolectric (test/) and instrumented (androidTest/) tests
  globalTestImplementation(composeBom)
  globalTestImplementation(libs.androidx.junit)
  globalTestImplementation(libs.androidx.espresso.core)
  globalTestImplementation(libs.compose.test.junit)
  globalTestImplementation(libs.kaspresso)
  globalTestImplementation(libs.kaspresso.compose)
}

tasks.withType<Test> {
  // Configure Jacoco for each tests
  configure<JacocoTaskExtension> {
    isIncludeNoLocationClasses = true
    excludes = listOf("jdk.internal.*")
  }
}

tasks.register("jacocoTestReport", JacocoReport::class) {
  group = "verification"
  description = "Generates the JaCoCo coverage report from unit and instrumented tests."
  // Reports on the compiled classes and whatever coverage data the tests left behind: the CI's
  // report job runs it without the tests, on the data its other jobs uploaded.
  dependsOn("compileDebugKotlin")
  mustRunAfter("testDebugUnitTest", "connectedDebugAndroidTest")

  reports {
    xml.required = true
    html.required = true
  }

  val fileFilter =
      listOf(
          "**/R.class",
          "**/R$*.class",
          "**/BuildConfig.*",
          "**/Manifest*.*",
          "**/*Test*.*",
          "android/**/*.*",
      )

  // Each tree is rooted at the directory it reads, not at the build directory, so Gradle sees
  // which tasks' outputs the report depends on
  val build = project.layout.buildDirectory
  val debugTree =
      listOf(
              // AGP 9 compiles Kotlin with its built-in compiler, which writes here
              "intermediates/built_in_kotlinc/debug/compileDebugKotlin/classes",
              // Fallback for the AGP 8 layout
              "tmp/kotlin-classes/debug",
          )
          .map { dir -> fileTree(build.dir(dir)) { exclude(fileFilter) } }

  val mainSrc = "${project.layout.projectDirectory}/src/main/java"
  sourceDirectories.setFrom(files(mainSrc))
  classDirectories.setFrom(debugTree)
  executionData.setFrom(
      fileTree(build.dir("outputs/unit_test_code_coverage/debugUnitTest")) {
        include("testDebugUnitTest.exec")
      },
      fileTree(build.dir("outputs/code_coverage/debugAndroidTest/connected")) {
        // Below the device's directory locally; on CI, each shard's is one level deeper
        include("**/coverage.ec")
      },
  )
}

// A fake in a source set that ships ends up in the APK (#418): fakes belong in src/testSupport/java
// or src/test
val checkNoFakesInMain =
    tasks.register("checkNoFakesInMain") {
      group = "verification"
      description =
          "Fails if a source set that ships holds a fake (Fake*.kt), as it would be in the APK."
      // Every source set but the tests': main, and debug, as the released APK is a debug build
      val fakes =
          fileTree("src") {
            include("**/Fake*.kt")
            exclude("test*/**", "androidTest*/**")
          }
      val root = projectDir
      inputs.files(fakes)
      doLast {
        val found = fakes.files.map { it.relativeTo(root).invariantSeparatorsPath }.sorted()
        if (found.isNotEmpty()) {
          throw GradleException(
              "Fakes belong in $testSupportDir (shared with device tests) or src/test, not " +
                  "in a source set that ships, such as src/main or src/debug: " +
                  found.joinToString()
          )
        }
      }
    }

tasks.named("check") { dependsOn(checkNoFakesInMain) }

// The screens get their repositories from the AppContainer (#790), so a tutorial or a test can run
// them on fakes. Only the container, the background classes that run without one, and the
// registrar's provider, which builds on three others, may name another provider in code; comments
// and imports don't count.
val checkProvidersOnlyInContainer =
    tasks.register("checkProvidersOnlyInContainer") {
      group = "verification"
      description =
          "Fails if code outside the AppContainer names one of the app's *Provider objects."
      // Every source set but the tests', as for checkNoFakesInMain
      val sources =
          fileTree("src") {
            include("**/*.kt")
            exclude("test*/**", "androidTest*/**")
          }
      val allowed =
          setOf(
              "FirebaseAppContainer.kt",
              "ProofUploadWorker.kt",
              "AroundMessagingService.kt",
              "NotificationTokenRegistrarProvider.kt",
          )
      val root = projectDir
      inputs.files(sources)
      doLast {
        // Only the app's own providers, in model/: Android's FileProvider and Firebase's
        // GoogleAuthProvider are fine
        val providers =
            sources.files.filter {
              it.name.endsWith("Provider.kt") && "/model/" in it.invariantSeparatorsPath
            }
        val named = Regex("\\b(${providers.joinToString("|") { it.nameWithoutExtension }})\\b")
        val found =
            sources.files
                .filter { it.name !in allowed }
                .flatMap { file ->
                  file.readLines().mapIndexedNotNull { index, line ->
                    val code = line.substringBefore("//").trim()
                    val isComment = code.startsWith("*") || code.startsWith("/*")
                    val isImport = code.startsWith("import ")
                    // A provider may name itself
                    val namesAnother =
                        named.findAll(code).any { it.value != file.nameWithoutExtension }
                    if (!isComment && !isImport && namesAnother) {
                      "${file.relativeTo(root).invariantSeparatorsPath}:${index + 1}"
                    } else null
                  }
                }
        if (found.isNotEmpty()) {
          throw GradleException(
              "Read the repositories from the AppContainer (LocalAppContainer.current in a " +
                  "composable, the container a factory takes), not from a *Provider: " +
                  found.joinToString()
          )
        }
      }
    }

tasks.named("check") { dependsOn(checkProvidersOnlyInContainer) }

/**
 * Forwards the Firebase emulators' ports from every connected device to this machine with `adb
 * reverse`, so device tests reach them on the device's own loopback (`127.0.0.1`).
 *
 * Android 17 blocks an app that targets it from the local network without the
 * `ACCESS_LOCAL_NETWORK` permission, and the emulator's alias for this machine, `10.0.2.2`, counts
 * as local network (#786). Fails if a device refuses the forward, so a test never times out on a
 * Firebase call without saying why.
 */
abstract class ReverseFirebaseEmulatorPorts @Inject constructor(private val exec: ExecOperations) :
    DefaultTask() {
  @get:InputFile abstract val adb: RegularFileProperty

  @get:Input abstract val ports: ListProperty<Int>

  @TaskAction
  fun reverse() {
    val adbPath = adb.get().asFile.absolutePath
    val listing = ByteArrayOutputStream()
    exec.exec {
      commandLine(adbPath, "devices")
      standardOutput = listing
    }
    // "adb devices" prints a header, then one "<serial>\tdevice" line per device that's ready
    val serials =
        listing.toString().lines().map { it.split('\t') }.filter { it.getOrNull(1) == "device" }
    serials.forEach { (serial) ->
      ports.get().forEach { port ->
        exec.exec { commandLine(adbPath, "-s", serial, "reverse", "tcp:$port", "tcp:$port") }
      }
    }
  }
}

// The ports come from firebase.json, which also starts the emulators, so the two never disagree
@Suppress("UNCHECKED_CAST")
val firebaseEmulatorPorts =
    (JsonSlurper().parse(rootProject.file("firebase.json")) as Map<String, Any>)["emulators"]
        .let { it as Map<String, Map<String, Any>> }
        .let { emulators ->
          listOf("auth", "firestore", "storage").map {
            (emulators.getValue(it)["port"] as Number).toInt()
          }
        }

val reverseFirebaseEmulatorPorts =
    tasks.register<ReverseFirebaseEmulatorPorts>("reverseFirebaseEmulatorPorts") {
      group = "verification"
      description =
          "Forwards the Firebase emulators' ports from every connected device (adb reverse)."
      adb.set(androidComponents.sdkComponents.adb)
      ports.set(firebaseEmulatorPorts)
    }

tasks
    .matching { it.name == "connectedDebugAndroidTest" }
    .configureEach { dependsOn(reverseFirebaseEmulatorPorts) }
