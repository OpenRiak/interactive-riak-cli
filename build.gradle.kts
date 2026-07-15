/*
 * -------------------------------------------------------------------
 *
 * Copyright (c) 2025-2026 Workday, Inc.
 *
 * This file is provided to you under the Apache License,
 * Version 2.0 (the "License"); you may not use this file
 * except in compliance with the License.  You may obtain
 * a copy of the License at
 *
 *   http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing,
 * software distributed under the License is distributed on an
 * "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
 * KIND, either express or implied.  See the License for the
 * specific language governing permissions and limitations
 * under the License.
 *
 * -------------------------------------------------------------------
 */

import java.text.SimpleDateFormat
import java.util.*
import java.io.File
import java.util.Properties

plugins {
    `java-library`
    `application`
    id("com.github.johnrengelman.shadow") version "8.1.1"
}

// Riak client configuration - use findProperty with defaults for safety
val riakClientType = project.findProperty("riak.client.type") as String? ?: "openriak"

// OpenRiak Java client, built from source (default)
val riakClientOpenRiakRepository = project.findProperty("riak.client.openriak.repository") as String?
    ?: "https://github.com/OpenRiak/riak-java-client.git"
val riakClientOpenRiakRef = project.findProperty("riak.client.openriak.ref") as String? ?: "main"
val riakClientOpenRiakPath = project.findProperty("riak.client.openriak.path") as String? ?: "../riak-java-client"
val riakClientNettyVersion = project.findProperty("riak.client.netty.version") as String? ?: "4.2.16.Final"

// Clone and build the source-based OpenRiak client if it is not already present.
val downloadRiakClient by tasks.registering {
    group = "build setup"
    description = "Clone and build the OpenRiak riak-java-client if not present"

    onlyIf { riakClientType == "openriak" }

    doLast {
        val clientDir = file(riakClientOpenRiakPath)
        if (!clientDir.exists()) {
            println("riak-java-client not found. Cloning from $riakClientOpenRiakRepository ($riakClientOpenRiakRef)...")
            clientDir.parentFile.mkdirs()
            exec {
                workingDir = clientDir.parentFile
                commandLine(
                    "git", "clone", "--branch", riakClientOpenRiakRef,
                    riakClientOpenRiakRepository, clientDir.name
                )
            }
            exec {
                workingDir = clientDir
                commandLine("git", "submodule", "update", "--init", "--recursive")
            }
        }

        val builtJar = fileTree("${clientDir.absolutePath}/build/libs") {
            include("riak-client*.jar")
            exclude("*-sources.jar", "*-javadoc.jar")
        }.files.firstOrNull()

        if (builtJar == null) {
            println("Building riak-java-client at ${clientDir.absolutePath}...")
            exec {
                workingDir = clientDir
                commandLine("./gradlew", "build")
            }
        } else {
            println("riak-java-client already built: ${builtJar.absolutePath}")
        }
    }
}

group = "org.openriak.riak"
version = "1.0.0"

repositories {
    // Local Maven repository has highest priority
    mavenLocal()
    
    // Maven Central for the CLI's own dependencies (MCP SDK, Netty, Jackson, etc.)
    mavenCentral()
}

java {
    toolchain.languageVersion.set(JavaLanguageVersion.of(21))
    withSourcesJar()
}

// Print client configuration during build
println("=== Riak Client Build Configuration ===")
println("Client Type: $riakClientType")

dependencies {
    // Configure Riak client dependency based on type
    when (riakClientType) {
        "openriak" -> {
            // OpenRiak Java client, built from source (default)
            val builtJars = fileTree("${riakClientOpenRiakPath}/build/libs") {
                include("riak-client*.jar")
                exclude("*-sources.jar", "*-javadoc.jar")
            }
            implementation(files(builtJars))
            println("Source: OpenRiak riak-java-client built from source")
            println("Repository: $riakClientOpenRiakRepository ($riakClientOpenRiakRef)")
            println("Path: $riakClientOpenRiakPath")
        }
        "custom" -> {
            // Custom JAR path - will be configured in gradle.properties
            val customJarPath: String? = project.findProperty("riak.client.custom.jar.path") as String?
            if (customJarPath.isNullOrEmpty()) {
                throw GradleException(
                    "riak.client.type=custom requires riak.client.custom.jar.path to point to a Riak client JAR"
                )
            }
            implementation(files(customJarPath))
            println("Dependency: files('$customJarPath')")
            
            // Additional custom dependencies if specified
            val customDeps: String? = project.findProperty("riak.client.custom.dependencies") as String?
            customDeps?.split(",")?.forEach { dep ->
                if (dep.trim().isNotEmpty()) {
                    implementation(dep.trim())
                    println("Additional Dependency: ${dep.trim()}")
                }
            }
        }
        else -> {
            throw GradleException("Unknown riak client type: $riakClientType. Supported values: openriak, custom")
        }
    }
    
    println("=========================================")
    println("")
    
    // Common dependencies needed by all client types
    implementation(platform("io.modelcontextprotocol.sdk:mcp-bom:1.1.0"))
    implementation("io.modelcontextprotocol.sdk:mcp")
    implementation("org.slf4j:slf4j-api:1.7.36")
    implementation("com.fasterxml.jackson.core:jackson-databind:2.17.2")
    implementation("com.fasterxml.jackson.datatype:jackson-datatype-joda:2.17.2")
    implementation(platform("io.netty:netty-bom:$riakClientNettyVersion"))
    implementation("io.netty:netty-all")
    implementation("io.netty:netty-codec")
    implementation("io.netty:netty-transport")
    implementation("io.netty:netty-buffer")
    implementation("io.netty:netty-common")
    implementation("com.google.protobuf:protobuf-java:3.25.4")
    implementation("org.erlang.otp:jinterface:1.6.1")
    implementation("commons-codec:commons-codec:1.17.1")
    implementation("javax.xml.bind:jaxb-api:2.3.1")
    implementation("javax.activation:javax.activation-api:1.2.0")
    implementation("joda-time:joda-time:2.10.14")
    
    // Test dependencies
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.mockito:mockito-core:5.7.0")
}

application {
    mainClass.set("org.openriak.riak.client.cli.InteractiveRiakCLI")
}

tasks.test {
    useJUnit()
    testLogging {
        events("passed", "skipped", "failed")
    }
}

tasks.withType<JavaCompile> {
    // Ensure the source-based client is present/built before compiling.
    if (riakClientType == "openriak") {
        dependsOn(downloadRiakClient)
    }
    options.compilerArgs.add("-Xlint:deprecation")
    options.compilerArgs.add("-Xlint:unchecked")
}

tasks.withType<Jar> {
    manifest {
        attributes(
            "Built-By" to System.getProperty("user.name"),
            "Build-Timestamp" to SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss").format(Date()),
            "Gradle-Version" to "Gradle ${gradle.gradleVersion}",
            "Build-Jdk" to "${System.getProperty("java.version")} (${System.getProperty("java.vendor")} ${System.getProperty("java.vm.version")})",
            "Build-OS" to "${System.getProperty("os.name")} ${System.getProperty("os.arch")} ${System.getProperty("os.version")}",
            "Implementation-Vendor" to "OpenRiak Community",
            "Implementation-Version" to project.version
        )
    }
}

// Shadow plugin configuration for creating fat JAR
tasks.shadowJar {
    archiveBaseName.set("riak-cli")
    archiveClassifier.set("fat")
    archiveVersion.set("")
    
    manifest {
        attributes(
            "Main-Class" to "org.openriak.riak.client.cli.InteractiveRiakCLI"
        )
    }
    
    // Exclude signature files to avoid conflicts
    exclude("META-INF/*.SF")
    exclude("META-INF/*.DSA")
    exclude("META-INF/*.RSA")
}

// Make shadowJar the default jar task
tasks.named("jar") {
    dependsOn("shadowJar")
}

// Task to run the CLI
tasks.register<JavaExec>("runCli") {
    group = "application"
    description = "Run the Riak CLI in interactive mode"
    mainClass.set("org.openriak.riak.client.cli.InteractiveRiakCLI")
    classpath = sourceSets["main"].runtimeClasspath
}

// Task to run the CLI with custom arguments
tasks.register<JavaExec>("runCliWithArgs") {
    group = "application"
    description = "Run the Riak CLI with custom arguments"
    mainClass.set("org.openriak.riak.client.cli.InteractiveRiakCLI")
    classpath = sourceSets["main"].runtimeClasspath
    
    // Example: ./gradlew runCliWithArgs --args="--port 11017"
    if (project.hasProperty("cliArgs")) {
        args(project.property("cliArgs").toString().split("\\s+"))
    }
}

// Task to show current client configuration
tasks.register("showClientConfig") {
    group = "help"
    description = "Show current Riak client configuration"
    
    doLast {
        println("=== Riak Client Configuration ===")
        println("Client Type: $riakClientType")
        when (riakClientType) {
            "openriak" -> {
                println("Repository: $riakClientOpenRiakRepository")
                println("Ref: $riakClientOpenRiakRef")
                println("Path: $riakClientOpenRiakPath")
                println("Source: Built from source")
            }
            "custom" -> {
                val customJarPath = project.findProperty("riak.client.custom.jar.path")
                val customDeps = project.findProperty("riak.client.custom.dependencies")
                println("JAR Path: ${customJarPath ?: "Not configured"}")
                println("Dependencies: ${customDeps ?: "None"}")
            }
        }
        println("=====================================")
    }
}

// Convenience tasks for switching clients
tasks.register("useOpenRiakClient") {
    group = "client switching"
    description = "Switch to OpenRiak Riak client built from source (updates gradle.properties)"

    doLast {
        val propsFile = file("gradle.properties")
        val props = Properties()
        if (propsFile.exists()) {
            propsFile.inputStream().use { props.load(it) }
        }
        props.setProperty("riak.client.type", "openriak")
        propsFile.outputStream().use { props.store(it, "Updated by useOpenRiakClient task") }
        println("Switched to OpenRiak Riak client. Restart Gradle daemon or re-run build.")
    }
}
