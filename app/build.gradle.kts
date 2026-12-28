import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.Properties
import java.util.zip.ZipFile
import javax.inject.Inject
import org.gradle.process.ExecOperations

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
}

// Machine-specific settings (never committed): see IMPLEMENTATION.md, "OpenStreetMap login".
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) f.inputStream().use { load(it) }
}
fun localProp(name: String, default: String = ""): String =
    (localProps.getProperty(name) ?: providers.gradleProperty(name).orNull ?: default).trim()

// The repository whose releases the app checks for a newer version of itself: "owner/name".
// Only -Pupdate.github=… sets it, as the workflow that publishes the APK on GitHub does. It is
// deliberately not read from local.properties, which the bundle for the Play Store is built
// with as well: that one must not look for updates. See IMPLEMENTATION.md, "Update check".
val updateRepo = providers.gradleProperty("update.github").orNull.orEmpty().trim()
if (updateRepo.isNotEmpty() && !Regex("[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+").matches(updateRepo)) {
    throw GradleException("update.github must be owner/name, as in tbo47/stillthere: '$updateRepo'")
}

android {
    namespace = "io.github.tbo47.stillthere"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "io.github.tbo47.stillthere"
        minSdk = 35
        targetSdk = 37
        versionCode = 5
        versionName = "0.5"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // OAuth2 client id registered at https://www.openstreetmap.org/oauth2/applications
        // (redirect URI: stillthere://oauth, scopes: read_prefs write_api).
        buildConfigField("String", "OSM_CLIENT_ID", "\"${localProp("osm.oauth.clientId")}\"")
        // "live" = openstreetmap.org, "dev" = master.apis.dev.openstreetmap.org (sandbox).
        buildConfigField("String", "OSM_SERVER", "\"${localProp("osm.server", "live")}\"")
        // Empty: this build does not check for updates.
        buildConfigField("String", "UPDATE_REPO", "\"$updateRepo\"")
    }

    // The key of a release built outside Android Studio (GitHub Actions, a terminal): see
    // IMPLEMENTATION.md, "Releases on GitHub". Without signing.storeFile the release is unsigned.
    val keystore = localProp("signing.storeFile")
    signingConfigs {
        if (keystore.isNotEmpty()) {
            create("release") {
                storeFile = rootProject.file(keystore)
                storePassword = localProp("signing.storePassword")
                keyAlias = localProp("signing.keyAlias")
                // A PKCS12 keystore has one password for the store and its keys.
                keyPassword = localProp("signing.keyPassword").ifEmpty { localProp("signing.storePassword") }
            }
        }
    }

    // The update check is in every debug build, where it sleeps unless update.github is given,
    // so that Android Studio and the unit tests see its code. A release has it only with
    // update.github; any other gets empty stand-ins and contains nothing of it.
    sourceSets {
        getByName("debug") { kotlin.directories.add("src/updateCheck/java") }
        getByName("release") {
            kotlin.directories.add(if (updateRepo.isEmpty()) "src/noUpdateCheck/java" else "src/updateCheck/java")
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release")
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.core)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.browser)
    implementation(libs.androidx.camera.camera2)
    implementation(libs.androidx.camera.lifecycle)
    implementation(libs.androidx.camera.view)
    implementation(libs.zxing.core)
    implementation(libs.mlkit.genai.prompt)
    implementation(libs.mlkit.genai.schema)
    ksp(libs.mlkit.genai.schema.compiler)
    implementation(libs.mlkit.text.recognition)
    implementation(libs.maplibre)
    implementation(libs.okhttp)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.okhttp.mockwebserver)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}

// ---- Brand data: name-suggestion-index ----------------------------------------------------------
//
// The two brand files of the app (nsi.jsonl, regions.jsonl) are not in the repository: every
// build asks GitHub for the current name-suggestion-index and converts it when it has changed.
// The rules, and how to build from a fixed copy instead, are in IMPLEMENTATION.md, "Name
// suggestions".

/**
 * Keeps [target] equal to what [url] serves. It runs in every build, but the file is only
 * downloaded when the server has something else than last time (ETag / If-None-Match), so an
 * unchanged file costs one short request. When the server cannot be reached, the copy of an
 * earlier build is used.
 */
abstract class FetchLatest : DefaultTask() {
    @get:Input
    abstract val url: Property<String>

    @get:Internal
    abstract val offline: Property<Boolean>

    @get:OutputFile
    abstract val target: RegularFileProperty

    init {
        outputs.upToDateWhen { false }
    }

    @TaskAction
    fun fetch() {
        val file = target.get().asFile
        val tag = File(file.path + ".etag")
        val part = File(file.path + ".part")
        if (offline.get()) {
            if (!file.exists()) throw GradleException("${file.name} has never been downloaded, and Gradle is in offline mode.")
            logger.lifecycle("Offline mode: using ${file.name} as an earlier build downloaded it.")
            return
        }
        try {
            val connection = URI(url.get()).toURL().openConnection() as HttpURLConnection
            try {
                connection.connectTimeout = 10_000
                connection.readTimeout = 30_000
                connection.setRequestProperty("User-Agent", "nsi-asset-builder")
                if (file.exists() && tag.exists()) connection.setRequestProperty("If-None-Match", tag.readText().trim())
                when (val status = connection.responseCode) {
                    HttpURLConnection.HTTP_NOT_MODIFIED -> logger.info("${file.name} has not changed.")
                    HttpURLConnection.HTTP_OK -> {
                        file.parentFile.mkdirs()
                        connection.inputStream.use { Files.copy(it, part.toPath(), StandardCopyOption.REPLACE_EXISTING) }
                        verify(part)
                        Files.move(part.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
                        tag.writeText(connection.getHeaderField("ETag").orEmpty())
                        logger.lifecycle("Downloaded ${file.name} (${file.length() / 1024} KiB) from ${url.get()}")
                    }
                    else -> throw IOException("HTTP $status")
                }
            } finally {
                connection.disconnect()
            }
        } catch (e: IOException) {
            part.delete()
            if (!file.exists()) throw GradleException("Could not download ${url.get()}, and there is no earlier copy: $e", e)
            logger.warn("Could not check ${url.get()} for a newer version ($e): using ${file.name} as an earlier build downloaded it.")
        }
    }

    /** A download that was cut short must not replace a good file: it would stay until the server changes. */
    private fun verify(file: File) {
        if (target.get().asFile.extension == "zip") {
            ZipFile(file).use { if (it.size() == 0) throw IOException("the archive is empty") }
        } else if (!file.readText().trimEnd().endsWith("}")) {
            throw IOException("the file is incomplete")
        }
    }
}

/** Runs tools/build_nsi.py, which writes nsi.jsonl and regions.jsonl into [outputDir]. */
abstract class GenerateNsi @Inject constructor(private val execOperations: ExecOperations) : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val script: RegularFileProperty

    /** name-suggestion-index: the zip of a branch, or the folder of a checkout. */
    @get:Input
    abstract val source: Property<String>

    /** What [source] consists of, so that Gradle sees when it changes. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val sourceFiles: ConfigurableFileCollection

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val borders: RegularFileProperty

    @get:Input
    abstract val python: Property<String>

    @get:OutputDirectory
    abstract val outputDir: DirectoryProperty

    @TaskAction
    fun generate() {
        val command = listOf(
            python.get(), script.get().asFile.path,
            "--nsi", source.get(),
            "--borders", borders.get().asFile.path,
            "--out", outputDir.get().asFile.path,
        )
        val result = try {
            execOperations.exec {
                commandLine(command)
                isIgnoreExitValue = true
            }
        } catch (e: Exception) {
            throw GradleException(
                "Could not start '${python.get()}'. The brand data is converted by a Python 3 script: " +
                    "install Python 3, or set nsi.python=/path/to/python3 in local.properties.", e,
            )
        }
        if (result.exitValue != 0) {
            throw GradleException(
                "tools/build_nsi.py could not convert ${source.get()} (its message is above). To build from an " +
                    "older copy of name-suggestion-index meanwhile, set nsi.source in local.properties: see " +
                    "IMPLEMENTATION.md, \"Name suggestions\".",
            )
        }
    }
}

val nsiCache = rootProject.layout.projectDirectory.dir("tools/cache")

val fetchNsi = tasks.register<FetchLatest>("fetchNsi") {
    description = "Downloads the current name-suggestion-index from GitHub when it has changed."
    url.set("https://github.com/osmlab/name-suggestion-index/archive/refs/heads/main.zip")
    target.set(nsiCache.file("name-suggestion-index-main.zip"))
    offline.set(gradle.startParameter.isOffline)
}

val fetchBorders = tasks.register<FetchLatest>("fetchBorders") {
    description = "Downloads the country borders that name-suggestion-index's location codes refer to."
    url.set("https://raw.githubusercontent.com/rapideditor/country-coder/main/src/data/borders.json")
    target.set(nsiCache.file("borders.json"))
    offline.set(gradle.startParameter.isOffline)
}

val generateNsi = tasks.register<GenerateNsi>("generateNsi") {
    description = "Converts name-suggestion-index into the two brand files the app bundles."
    script.set(rootProject.layout.projectDirectory.file("tools/build_nsi.py"))
    borders.set(fetchBorders.flatMap { it.target })
    python.set(localProp("nsi.python", "python3"))
    // nsi.source = a zip or a checkout to build from instead of the current state on GitHub.
    val fixed = localProp("nsi.source")
    if (fixed.isEmpty()) {
        source.set(fetchNsi.flatMap { it.target }.map { it.asFile.path })
        sourceFiles.from(fetchNsi.flatMap { it.target })
    } else {
        val path = rootProject.file(fixed.replaceFirst(Regex("^~"), System.getProperty("user.home")))
        if (!path.exists()) throw GradleException("nsi.source: $path does not exist.")
        source.set(path.path)
        sourceFiles.from(
            if (path.isDirectory) fileTree(path) { include("data/**", "features/**", "config/matchGroups.json", "package.json") }
            else path,
        )
    }
}

androidComponents {
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(generateNsi, GenerateNsi::outputDir)
    }
}

// NsiTest reads the two generated files.
tasks.withType<Test>().configureEach {
    val assets = generateNsi.flatMap { it.outputDir }
    inputs.dir(assets).withPropertyName("nsiAssets").withPathSensitivity(PathSensitivity.RELATIVE)
    jvmArgumentProviders.add(CommandLineArgumentProvider { listOf("-Dnsi.assets=${assets.get().asFile.path}") })
}
