import java.math.BigDecimal
import org.gradle.api.tasks.testing.Test
import org.gradle.testing.jacoco.tasks.JacocoCoverageVerification
import org.gradle.testing.jacoco.tasks.JacocoReport

plugins {
    java
    jacoco
    id("com.gradleup.shadow") version "9.3.2"
}

group = "it.patric"
version = (findProperty("pluginVersion") as String?) ?: "1.0.0"

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(21))
    }
}

val defaultCommonLibJar = "../minecraft-common-lib/build/libs/minecraft-common-lib-2.1.0.jar"
val commonLibJarPath = providers.gradleProperty("commonLibJar").orElse(defaultCommonLibJar)
val commonLibJar = file(commonLibJarPath.get())
val defaultInvUiAdapterJar = "../minecraft-common-lib/adapter-invui/build/libs/adapter-invui-2.1.0.jar"
val invUiAdapterJarPath = providers.gradleProperty("invUiAdapterJar").orElse(defaultInvUiAdapterJar)
val invUiAdapterJar = file(invUiAdapterJarPath.get())
val defaultBossbarAdapterJar = "../minecraft-common-lib/adapter-bossbar-paper/build/libs/adapter-bossbar-paper-2.1.0.jar"
val bossbarAdapterJarPath = providers.gradleProperty("bossbarAdapterJar").orElse(defaultBossbarAdapterJar)
val bossbarAdapterJar = file(bossbarAdapterJarPath.get())
val invUiVersion = (findProperty("invUiVersion") as String?) ?: "1.45"

repositories {
    mavenCentral()
    maven("https://repo.papermc.io/repository/maven-public/")
    maven("https://repo.extendedclip.com/content/repositories/placeholderapi/")
    maven("https://repo.xenondevs.xyz/releases")
    maven("https://repo.codemc.io/repository/maven-public/")
    maven("https://nexus.frengor.com/repository/public/")
}

dependencies {
    implementation(files(commonLibJar))
    implementation(files(invUiAdapterJar))
    implementation(files(bossbarAdapterJar))
    implementation("com.zaxxer:HikariCP:6.3.0")
    implementation("com.mysql:mysql-connector-j:9.2.0")
    implementation("org.xerial:sqlite-jdbc:3.49.1.0")
    implementation("xyz.xenondevs.invui:invui-core:$invUiVersion")

    compileOnly("io.papermc.paper:paper-api:1.21.11-R0.1-SNAPSHOT")
    compileOnly("me.clip:placeholderapi:2.12.2")
    compileOnly("com.frengor:ultimateadvancementapi:2.7.2")

    testImplementation(files(commonLibJar))
    testImplementation("io.papermc.paper:paper-api:1.21.11-R0.1-SNAPSHOT")
    testImplementation("me.clip:placeholderapi:2.12.2")
    testImplementation(platform("org.junit:junit-bom:5.12.2"))
    testImplementation("org.junit.jupiter:junit-jupiter")
    testImplementation("org.mockbukkit.mockbukkit:mockbukkit-v1.21:4.106.1")
    testImplementation("org.testcontainers:junit-jupiter:1.20.5")
    testImplementation("org.testcontainers:mysql:1.20.5")
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<JavaCompile>().configureEach {
    options.encoding = "UTF-8"
    options.release.set(21)
}

tasks.processResources {
    filteringCharset = "UTF-8"
    filesMatching("plugin.yml") {
        expand(mapOf("version" to project.version))
    }
}

tasks.test {
    useJUnitPlatform()
}

val testFast by tasks.registering(Test::class) {
    description = "Runs all tests except MySQL-tagged tests."
    group = "verification"
    testClassesDirs = sourceSets["test"].output.classesDirs
    classpath = sourceSets["test"].runtimeClasspath
    useJUnitPlatform {
        excludeTags("mysql")
    }
    shouldRunAfter(tasks.test)
}

val testMysql by tasks.registering(Test::class) {
    description = "Runs only MySQL-tagged tests."
    group = "verification"
    testClassesDirs = sourceSets["test"].output.classesDirs
    classpath = sourceSets["test"].runtimeClasspath
    useJUnitPlatform {
        includeTags("mysql")
    }
}

jacoco {
    toolVersion = "0.8.12"
}

val coverageIncludes = listOf(
    "it/patric/levelexp/core/**",
    "it/patric/levelexp/infrastructure/storage/**",
    "it/patric/levelexp/integration/vanilla/**"
)

val coverageExcludes = listOf(
    "it/patric/levelexp/integration/gui/**",
    "it/patric/levelexp/integration/dialog/**",
    "it/patric/levelexp/bootstrap/**"
)

tasks.named<JacocoReport>("jacocoTestReport") {
    dependsOn(testFast)
    executionData(fileTree(layout.buildDirectory).include("jacoco/testFast.exec"))
    reports {
        xml.required.set(true)
        html.required.set(true)
        csv.required.set(false)
    }
    classDirectories.setFrom(
        files(classDirectories.files.map {
            fileTree(it) {
                include(coverageIncludes)
                exclude(coverageExcludes)
            }
        })
    )
}

tasks.named<JacocoCoverageVerification>("jacocoTestCoverageVerification") {
    dependsOn(testFast)
    executionData(fileTree(layout.buildDirectory).include("jacoco/testFast.exec"))
    classDirectories.setFrom(
        files(classDirectories.files.map {
            fileTree(it) {
                include(coverageIncludes)
                exclude(coverageExcludes)
            }
        })
    )
    violationRules {
        rule {
            limit {
                counter = "LINE"
                value = "COVEREDRATIO"
                minimum = BigDecimal("0.80")
            }
        }
    }
}

tasks.register("qualityGate") {
    description = "Runs balanced quality gate: fast tests + core coverage verification."
    group = "verification"
    dependsOn(testFast, "jacocoTestReport", "jacocoTestCoverageVerification")
}

tasks.jar {
    archiveClassifier.set("plain")
}

tasks.shadowJar {
    archiveClassifier.set("")
    mergeServiceFiles()
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
    from(
        zipTree(commonLibJar).matching {
            exclude("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA")
        }
    )
    from(
        zipTree(invUiAdapterJar).matching {
            exclude("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA")
        }
    )
    from(
        zipTree(bossbarAdapterJar).matching {
            exclude("META-INF/*.SF", "META-INF/*.DSA", "META-INF/*.RSA")
        }
    )
}

tasks.assemble {
    dependsOn(tasks.shadowJar)
}

tasks.register("verifyCommonLibJar") {
    doLast {
        if (!commonLibJar.exists()) {
            throw GradleException(
                "Common-lib jar non trovato: ${commonLibJar.absolutePath}. " +
                    "Passa -PcommonLibJar=/path/minecraft-common-lib-2.1.0.jar"
            )
        }
    }
}

tasks.register("verifyInvUiAdapterJar") {
    doLast {
        if (!invUiAdapterJar.exists()) {
            throw GradleException(
                "Adapter InvUI jar non trovato: ${invUiAdapterJar.absolutePath}. " +
                    "Passa -PinvUiAdapterJar=/path/adapter-invui-2.1.0.jar"
            )
        }
    }
}

tasks.register("verifyBossbarAdapterJar") {
    doLast {
        if (!bossbarAdapterJar.exists()) {
            throw GradleException(
                "Adapter BossBar jar non trovato: ${bossbarAdapterJar.absolutePath}. " +
                    "Passa -PbossbarAdapterJar=/path/adapter-bossbar-paper-2.1.0.jar"
            )
        }
    }
}

tasks.withType<JavaCompile>().configureEach {
    dependsOn("verifyCommonLibJar", "verifyInvUiAdapterJar", "verifyBossbarAdapterJar")
}

val smokeSetup by tasks.registering(Exec::class) {
    description = "Prepares local smoke runtime folders."
    group = "verification"
    commandLine("bash", "scripts/smoke/setup_runtime.sh")
}

val smokeSqlite by tasks.registering(Exec::class) {
    description = "Runs local Paper smoke against SQLite profile."
    group = "verification"
    dependsOn(tasks.shadowJar, smokeSetup)
    commandLine("bash", "scripts/smoke/run_smoke_sqlite.sh")
    isIgnoreExitValue = true
}

val smokeMysql by tasks.registering(Exec::class) {
    description = "Runs local Paper smoke against MySQL Docker profile."
    group = "verification"
    dependsOn(tasks.shadowJar, smokeSetup)
    commandLine("bash", "scripts/smoke/run_smoke_mysql.sh")
    isIgnoreExitValue = true
}

val smokeMultiNode by tasks.registering(Exec::class) {
    description = "Runs local Paper smoke against two MySQL-backed Paper nodes."
    group = "verification"
    dependsOn(tasks.shadowJar, smokeSetup)
    commandLine("bash", "scripts/smoke/run_smoke_mysql_multi_node.sh")
    isIgnoreExitValue = true
}

tasks.register("verifySmokeReports") {
    description = "Validates smoke report artifacts for sqlite/mysql/multi-node latest runs."
    group = "verification"
    dependsOn(smokeSqlite, smokeMysql, smokeMultiNode)
    doLast {
        listOf("sqlite", "mysql", "mysql_multi_node").forEach { scenario ->
            val marker = file(".smoke/reports/latest_${scenario}.txt")
            if (!marker.exists()) {
                throw GradleException("Missing smoke marker for scenario '$scenario': ${marker.absolutePath}")
            }
            val reportDir = file(marker.readText().trim())
            if (!reportDir.exists()) {
                throw GradleException("Smoke report dir does not exist for '$scenario': ${reportDir.absolutePath}")
            }
            val requiredArtifacts = if (scenario == "mysql_multi_node") {
                listOf("report.md", "report.json", "assertions.csv", "node-a.log", "node-b.log")
            } else {
                listOf("report.md", "report.json", "assertions.csv", "server.log")
            }
            requiredArtifacts.forEach { artifact ->
                val target = file("${reportDir.absolutePath}/$artifact")
                if (!target.exists()) {
                    throw GradleException("Missing smoke artifact '$artifact' for '$scenario' in ${reportDir.absolutePath}")
                }
            }
            val reportJson = file("${reportDir.absolutePath}/report.json").readText()
            if (!reportJson.contains("\"status\": \"PASS\"")) {
                throw GradleException("Smoke scenario '$scenario' is not PASS. See ${reportDir.absolutePath}/report.json")
            }
        }
    }
}

tasks.register("preReleaseCheck") {
    description = "Runs full pre-release checks: quality gate, MySQL tests and local smoke reports (incl. multi-node)."
    group = "verification"
    dependsOn("qualityGate", testMysql, "verifySmokeReports")
}

tasks.register("smokeMultiNodeCheck") {
    description = "Runs and validates only multi-node smoke scenario."
    group = "verification"
    dependsOn(smokeMultiNode)
    doLast {
        val marker = file(".smoke/reports/latest_mysql_multi_node.txt")
        if (!marker.exists()) {
            throw GradleException("Missing multi-node smoke marker: ${marker.absolutePath}")
        }
        val reportDir = file(marker.readText().trim())
        if (!reportDir.exists()) {
            throw GradleException("Multi-node smoke report dir not found: ${reportDir.absolutePath}")
        }
        val reportJson = file("${reportDir.absolutePath}/report.json").readText()
        if (!reportJson.contains("\"status\": \"PASS\"")) {
            throw GradleException("Multi-node smoke scenario is not PASS. See ${reportDir.absolutePath}/report.json")
        }
    }
}
