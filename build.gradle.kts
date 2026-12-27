plugins {
    id("com.gtnewhorizons.retrofuturagradle") version "2.0.6"
}

group = "org.teamrtg"
version = "9.1.0-0.6.2-beach-plains-boost-0.1"

base {
    archivesName.set("RTGP-SkyRailway-1.12.2")
}

minecraft {
    mcVersion = "1.12.2"
    username = "Developer"
}

repositories {
    mavenCentral()
}

dependencies {
    // 编译期依赖，CI 会下到 libs/（见 .github/workflows/build.yml）
    compileOnly(rfg.deobf(files("libs/BiomesOPlenty-1.12.2-7.0.1.2445-universal.jar")))
    compileOnly(files("libs/cavebiomesapi-1.1.6.jar"))
}

java {
    // 产物必须是 Java 8 字节码。不指定 vendor —— JDK 8 由 CI 装好并把路径告诉 Gradle。
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(8))
    }
}

tasks.withType<JavaCompile> {
    options.encoding = "UTF-8"
    options.isFork = true
    options.forkOptions.jvmArgs = listOf("-Xmx4G")
}

tasks.withType<Jar> {
    manifest {
        attributes(
            "Implementation-Vendor" to "Team-RTG",
            "Implementation-Title" to "RTGP-SkyRailway",
            "Implementation-Version" to project.version,
            "FMLAT" to "rtg_at.cfg"
        )
    }
}

// Access Transformer 接线（Groovy，避免 Kotlin 脚本对 RFG 内部类型的编译期依赖）
apply(from = "gradle/at.gradle")
