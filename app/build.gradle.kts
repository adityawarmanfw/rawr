import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Identify the checked-out source in both CI and local debug builds.
val debugCommit = providers.exec {
    workingDir(rootProject.projectDir)
    commandLine("git", "rev-parse", "--short=8", "HEAD")
}.standardOutput.asText.map { it.trim() }
val debugVersionName = debugCommit.map { "debug-$it" }

// The native asset is the canonical input; package it without a second tracked copy.
abstract class FilmAssetsTask : DefaultTask() {
    @get:InputFile abstract val sourceFile: RegularFileProperty
    @get:OutputDirectory abstract val outputDirectory: DirectoryProperty

    @TaskAction fun copyAsset() {
        val target = outputDirectory.file("spektrafilm/SpektraHanatos2025Spectra.f32").get().asFile
        target.parentFile.mkdirs()
        sourceFile.get().asFile.copyTo(target, overwrite = true)
    }
}
val filmAssets = tasks.register<FilmAssetsTask>("generateFilmAssets") {
    sourceFile.set(rootProject.layout.projectDirectory.file("native/spektrafilm/assets/SpektraHanatos2025Spectra.f32"))
    outputDirectory.set(layout.buildDirectory.dir("generated/filmAssets"))
}
// The UI language template (assets/i18n/template.json) is generated from the UI sources at build
// time: every plain string literal that reads as UI text, with an empty value. An exported language file starts
// from it, so texts added later show up for translators with no change here.
abstract class I18nTemplateTask : DefaultTask() {
    @get:InputFiles abstract val sourceDirectories: ConfigurableFileCollection
    @get:OutputDirectory abstract val outputDirectory: DirectoryProperty

    private class Lexer(val src: String) {
        val out = ArrayList<String>()
        private val n = src.length

        /** Code from [start]; with [toBrace] stops after the `}` that closes a `${` template. */
        fun code(start: Int, toBrace: Boolean): Int {
            var i = start
            var depth = 0
            while (i < n) {
                val c = src[i]
                when {
                    src.startsWith("//", i) -> i = src.indexOf('\n', i).let { if (it < 0) n else it }
                    src.startsWith("/*", i) -> i = src.indexOf("*/", i + 2).let { if (it < 0) n else it + 2 }
                    c == '\'' -> {
                        var j = i + 1
                        j += if (j < n && src[j] == '\\') 2 else 1
                        while (j < n && src[j] != '\'') j++
                        i = j + 1
                    }
                    src.startsWith("\"\"\"", i) -> i = chain(i + 3, raw = true)
                    c == '"' -> i = chain(i + 1, raw = false)
                    c == '{' -> { depth++; i++ }
                    c == '}' -> {
                        if (toBrace && depth == 0) return i + 1
                        depth--
                        i++
                    }
                    else -> i++
                }
            }
            return i
        }

        /** A literal and its `+ "..."` continuations, joined into the one text the UI shows. */
        private fun chain(start: Int, raw: Boolean): Int {
            var (i, text) = string(start, raw)
            while (true) {
                var j = i
                while (j < n && src[j].isWhitespace()) j++
                if (j >= n || src[j] != '+') break
                var k = j + 1
                while (k < n && src[k].isWhitespace()) k++
                if (!src.startsWith("\"", k) || src.startsWith("\"\"\"", k)) break
                val (end, next) = string(k + 1, raw = false)
                i = end
                text = if (text == null || next == null) null else text + next
            }
            text?.let(out::add)
            return i
        }

        /** Returns the end index and the text, or null for a string template. */
        private fun string(start: Int, raw: Boolean): Pair<Int, String?> {
            val text = StringBuilder()
            var template = false
            var i = start
            while (i < n) {
                val c = src[i]
                if (raw && src.startsWith("\"\"\"", i)) {
                    var j = i + 3
                    while (j < n && src[j] == '"') j++
                    text.append(src, i, j - 3)
                    return j to text.toString().takeUnless { template }
                }
                if (!raw && c == '\\' && i + 1 < n) {
                    val e = src[i + 1]
                    if (e == 'u' && i + 5 < n) {
                        text.append(src.substring(i + 2, i + 6).toInt(16).toChar())
                        i += 6
                    } else {
                        text.append(when (e) { 'n' -> '\n'; 't' -> '\t'; else -> e })
                        i += 2
                    }
                    continue
                }
                if (!raw && c == '"') return i + 1 to text.toString().takeUnless { template }
                if (c == '$' && i + 1 < n && src[i + 1] == '{') {
                    template = true
                    i = code(i + 2, toBrace = true)
                    continue
                }
                if (c == '$' && i + 1 < n && (src[i + 1].isLetter() || src[i + 1] == '_')) {
                    template = true
                    i++
                    while (i < n && (src[i].isLetterOrDigit() || src[i] == '_')) i++
                    continue
                }
                text.append(c)
                i++
            }
            return i to null
        }
    }

    private val identifier = Regex("[a-z0-9_.:/\\-]+")
    private val word = Regex("[A-Za-z0-9_]+")
    private val letters = Regex("[A-Za-z]{2}")
    private val format = Regex("%[-0-9.]*[dfsx]")
    private val skippedPrefixes = listOf("com.", "android.", "org.", "http", "image/", "application/", "/", "#",
        "Rounded.", "Outlined.", "Filled.", "AutoMirrored.", "precision ", "uniform")

    private fun isUiText(s: String): Boolean =
        s.length >= 2 && letters.containsMatchIn(s) && !identifier.matches(s) &&
            !(word.matches(s) && ('_' in s || (s[0].isLowerCase() && s.any { it.isUpperCase() }))) &&
            skippedPrefixes.none { s.startsWith(it) } && !format.containsMatchIn(s) &&
            !('\n' in s && ('{' in s || ';' in s))

    private fun quote(s: String): String {
        val b = StringBuilder("\"")
        for (c in s) {
            when {
                c == '"' -> b.append("\\\"")
                c == '\\' -> b.append("\\\\")
                c == '\n' -> b.append("\\n")
                c == '\t' -> b.append("\\t")
                c < ' ' -> b.append(String.format("\\u%04x", c.code))
                else -> b.append(c)
            }
        }
        return b.append('"').toString()
    }

    @TaskAction fun generate() {
        val keys = sortedSetOf<String>()
        sourceDirectories.files.sortedBy { it.path }.forEach { dir ->
            dir.walkTopDown().filter { it.isFile && it.extension == "kt" }.sortedBy { it.path }.forEach { file ->
                val lexer = Lexer(file.readText())
                lexer.code(0, toBrace = false)
                lexer.out.filterTo(keys, ::isUiText)
            }
        }
        val target = outputDirectory.file("i18n/template.json").get().asFile
        target.parentFile.mkdirs()
        target.writeText(
            keys.joinToString(",\n", prefix = "{\n\"@note\": \"Generated from the UI sources. Do not edit.\",\n", postfix = "\n}\n") {
                quote(it) + ": \"\""
            }
        )
    }
}
val i18nTemplate = tasks.register<I18nTemplateTask>("generateI18nTemplate") {
    sourceDirectories.from(
        layout.projectDirectory.dir("src/main/kotlin/com/rawr/camera/settings"),
        layout.projectDirectory.dir("src/main/kotlin/com/rawr/camera/ui"),
        layout.projectDirectory.dir("src/main/kotlin/com/rawr/camera/model"),
        layout.projectDirectory.dir("src/main/kotlin/com/rawr/camera/i18n")
    )
    outputDirectory.set(layout.buildDirectory.dir("generated/i18nTemplate"))
}
androidComponents {
    onVariants(selector().withBuildType("debug")) { variant ->
        variant.outputs.forEach { it.versionName.set(debugVersionName) }
    }
    onVariants { variant ->
        variant.sources.assets?.addGeneratedSourceDirectory(filmAssets, FilmAssetsTask::outputDirectory)
        variant.sources.assets?.addGeneratedSourceDirectory(i18nTemplate, I18nTemplateTask::outputDirectory)
    }
}

android {
    namespace = "com.rawr.camera"
    compileSdk = 36
    buildToolsVersion = "36.0.0"

    defaultConfig {
        applicationId = "com.rawr.camera"
        minSdk = 33
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk { abiFilters += "arm64-v8a" }
        targetSdk = 36
        versionCode = 29
        versionName = "0.5.2"
    }

    ndkVersion = "29.0.14206865"

    externalNativeBuild {
        cmake {
            path = file("src/main/cpp/CMakeLists.txt")
            version = "3.31.6"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    testOptions { unitTests.isIncludeAndroidResources = true }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    sourceSets {
        // Register Kotlin directories in the Android source model used by AGP and IDEs.
        getByName("main").java.srcDir("src/main/kotlin")
        getByName("debug").java.srcDir("src/debug/kotlin")
        getByName("test").java.srcDir("src/test/kotlin")
        getByName("test").java.srcDir("src/uiTest/kotlin")
        getByName("androidTest").java.srcDirs("src/androidTest/kotlin", "src/uiTest/kotlin")
        // Preview/test fixtures belong in debug builds, never in the release APK. Release unit
        // tests compile the same sources directly because they do not inherit the debug variant.
        getByName("debug").java.srcDir("src/fixtures/kotlin")
        getByName("testRelease").java.srcDir("src/fixtures/kotlin")
        maybeCreate("testBenchmark").java.srcDir("src/fixtures/kotlin")
    }

    // Lowest precedence: the git-ignored signing/release.properties (keystore path relative to the repo root).
    val localSigning = Properties().apply {
        rootProject.file("signing/release.properties").takeIf { it.isFile }?.reader()?.use { load(it) }
    }
    val releaseSigning = listOf("STORE_FILE", "STORE_PASSWORD", "KEY_ALIAS", "KEY_PASSWORD").associateWith { key ->
        providers.gradleProperty("rawr.signing.$key").orElse(providers.environmentVariable("RAWR_SIGNING_$key")).orNull
            ?: localSigning.getProperty("rawr.signing.$key")
    }
    require(releaseSigning.values.all { it == null } || releaseSigning.values.all { !it.isNullOrBlank() }) {
        "Provide all four RAWR_SIGNING_* values, or none for an unsigned release."
    }
    if (releaseSigning.values.all { it != null }) {
        signingConfigs.create("release") {
            storeFile = rootProject.file(requireNotNull(releaseSigning["STORE_FILE"]))
            storePassword = releaseSigning["STORE_PASSWORD"]
            keyAlias = releaseSigning["KEY_ALIAS"]
            keyPassword = releaseSigning["KEY_PASSWORD"]
        }
    }

    // Optional shared debug key (CI keeps it as a GitHub secret). Without it a debug build is signed with the
    // machine's own generated debug key, so a debug APK from another machine, or from a fresh CI runner, has a
    // different signature and cannot update an earlier install. Same lookup as release; partial configuration fails.
    val localDebugSigning = Properties().apply {
        rootProject.file("signing/debug.properties").takeIf { it.isFile }?.reader()?.use { load(it) }
    }
    val debugSigning = listOf("STORE_FILE", "STORE_PASSWORD", "KEY_ALIAS", "KEY_PASSWORD").associateWith { key ->
        providers.gradleProperty("rawr.debugSigning.$key").orElse(providers.environmentVariable("RAWR_DEBUG_SIGNING_$key")).orNull
            ?: localDebugSigning.getProperty("rawr.debugSigning.$key")
    }
    require(debugSigning.values.all { it == null } || debugSigning.values.all { !it.isNullOrBlank() }) {
        "Provide all four RAWR_DEBUG_SIGNING_* values, or none to use the machine's own debug key."
    }
    if (debugSigning.values.all { it != null }) {
        signingConfigs.getByName("debug") {
            storeFile = rootProject.file(requireNotNull(debugSigning["STORE_FILE"]))
            storePassword = debugSigning["STORE_PASSWORD"]
            keyAlias = debugSigning["KEY_ALIAS"]
            keyPassword = debugSigning["KEY_PASSWORD"]
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            resValue("string", "app_name", "Rawr Debug")
            // Native EXIF Software tag; must match BuildConfig.VERSION_NAME.
            externalNativeBuild { cmake { arguments += "-DRAWR_VERSION_NAME=${debugVersionName.get()}" } }
        }
        release {
            externalNativeBuild { cmake { arguments += "-DRAWR_VERSION_NAME=${defaultConfig.versionName}" } }
            isDebuggable = false
            isMinifyEnabled = true
            isShrinkResources = true
            ndk.debugSymbolLevel = "SYMBOL_TABLE"
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.findByName("release")
        }
        create("benchmark") {
            initWith(getByName("release"))
            applicationIdSuffix = ".benchmark"
            resValue("string", "app_name", "Rawr Benchmark")
            signingConfig = signingConfigs.getByName("debug")
            matchingFallbacks += "release"
        }
    }

    packaging {
        // Keep dependency license metadata in the APK (Apache-2.0 requires the
        // license and notices be redistributed). pickFirsts keeps one copy to
        // avoid duplicate-resource merge failures, rather than dropping them.
        resources.pickFirsts += "/META-INF/{AL2.0,LGPL2.1}"
        // libadrenotools locates its hook .so files through ApplicationInfo.nativeLibraryDir.
        // They must be extracted there rather than loaded directly from the APK.
        jniLibs.useLegacyPackaging = true
    }
    // Film lookup tables are opened with AAssetManager.openFd and must remain uncompressed.
    androidResources { noCompress += "f32" }

    lint {
        abortOnError = true
        warningsAsErrors = true
        checkReleaseBuilds = true
        // This app intentionally supports arm64 phones; dependency upgrades are reviewed separately.
        disable += setOf("ChromeOsAbiSupport", "GradleDependency")
    }
}

kotlin {
    jvmToolchain(17)
    compilerOptions {
        jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
        allWarningsAsErrors.set(true)
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.05.01"))
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.core:core-ktx:1.16.0")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.0")
    implementation("androidx.datastore:datastore-preferences:1.2.1")
    implementation("androidx.media3:media3-muxer:1.10.0")
    implementation("sh.calvin.reorderable:reorderable:3.0.0")

    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation(kotlin("test"))
    testImplementation("org.robolectric:robolectric:4.14.1")
    testImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation(platform("androidx.compose:compose-bom:2025.05.01"))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test:runner:1.6.2")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    // Exercise portable capture/renderer recipes on the JVM rather than Android stub methods.
    testImplementation("org.json:json:20260719")
    testImplementation("org.jetbrains.kotlinx:kotlinx-coroutines-test:1.10.2")
}

// Keep Java compilation as strict as Kotlin compilation. There are currently no Java sources,
// but this protects future Android/application adapters from introducing unchecked warnings.
tasks.withType<org.gradle.api.tasks.compile.JavaCompile>().configureEach {
    // AGP's generated BuildConfig starts with a file-level documentation comment,
    // which javac 23+ reports as dangling. Keep user Java strict while excluding that
    // generated-source-only diagnostic only on compilers that recognize the lint key.
    val allLint = if (JavaVersion.current().isCompatibleWith(JavaVersion.VERSION_23)) {
        "-Xlint:all,-dangling-doc-comments"
    } else {
        "-Xlint:all"
    }
    options.compilerArgs.addAll(listOf(allLint, "-Werror"))
}

// AgxPresetSyncTest reads the native AgX preset table; rerun it when the header changes.
tasks.withType<Test>().configureEach {
    inputs.file(rootProject.file("native/tonemap_engine/include/tonemap/Agx.h"))
        .withPropertyName("agxPresetHeader").withPathSensitivity(PathSensitivity.RELATIVE)
}

// Kotlin LSP's Android importer reads generated source providers and javac arguments.
// Its prepare task currently misses BuildConfig and nested test preparation (upstream #253).
// Wire the producers into that task only during language-server import; ordinary Gradle
// builds retain their task graph, and the editor keeps both main and test source sets.
if (providers.systemProperty("com.jetbrains.ls.imports.gradle").orNull == "true") {
    tasks.matching { it.name == "prepareKotlinIdeaImport" }.configureEach {
        dependsOn(tasks.matching {
            (it.name.startsWith("generate") && it.name.endsWith("BuildConfig")) ||
                it.name.startsWith("javaPreCompile") ||
                (it.name.startsWith("process") && it.name.endsWith("Resources"))
        })
    }
}
