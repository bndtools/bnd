import groovy.lang.GroovySystem
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmCompilerOptions
import org.jetbrains.kotlin.gradle.dsl.KotlinVersion
import org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask

import java.util.*

plugins {
	groovy
	`java-gradle-plugin`
	id("org.jetbrains.kotlin.jvm")
	id("org.jetbrains.kotlin.plugin.sam.with.receiver")
	id("com.gradle.plugin-publish")
	id("dev.hargrave.addmavendescriptor")
	signing
	jacoco
}

samWithReceiver {
	annotation(HasImplicitReceiver::class.qualifiedName!!)
}

// JaCoCo test coverage is opt-in: -Pjacoco
val jacocoEnabled = providers.gradleProperty("jacoco")
	.map { it.isEmpty() || it.toBoolean() }
	.getOrElse(false)

interface Injected {
	@get:Inject val fs: FileSystemOperations
}

// From gradle.properties
val bnd_group = providers.gradleProperty("bnd_group").get()
val bnd_version = providers.gradleProperty("bnd_version").get()
val bnd_distrepo = providers.gradleProperty("bnd_distrepo").get()

group = bnd_group
version = bnd_version

val groovyVersion = GroovySystem.getVersion()
val groovyMajor = groovyVersion.substringBefore('.')
	.toIntOrNull() ?: 0
val isGroovy4 = groovyMajor >= 4
val spockVersion = if (isGroovy4) "2.3-groovy-4.0" else "2.3-groovy-3.0"

val javaVersion = JavaVersion.VERSION_17 // Bnd target language level
val kotlinVersion = KotlinVersion.KOTLIN_2_0 // Supported in Gradle 8

java {
	sourceCompatibility = javaVersion
	targetCompatibility = javaVersion
	withJavadocJar()
	withSourcesJar()
}

val maven_repo_local = if (rootProject.extra.has("maven_repo_local")) {
	rootProject.extra["maven_repo_local"] as String?
} else {
	null
}
repositories {
	mavenLocal {
		maven_repo_local?.let {
			url = uri(it)
		}
		metadataSources {
			mavenPom()
			artifact()
		}
	}
	mavenCentral()
}

// SourceSet for Kotlin DSL code so that it can be built after the main SourceSet
val dsl = sourceSets.create("dsl")
sourceSets {
	dsl.apply {
		compileClasspath += main.get().output
		runtimeClasspath += main.get().output
	}
	test {
		compileClasspath += dsl.output
		runtimeClasspath += dsl.output
	}
}

configurations {
	named(dsl.compileOnlyConfigurationName) {
		extendsFrom(compileOnly.get())
	}
	named(dsl.implementationConfigurationName) {
		extendsFrom(implementation.get())
	}
	named(dsl.runtimeOnlyConfigurationName) {
		extendsFrom(runtimeOnly.get())
	}
}

// Dependencies
dependencies {
	add(dsl.compileOnlyConfigurationName, gradleKotlinDsl())
	implementation("biz.aQute.bnd:biz.aQute.bnd.util:${version}")
	implementation("biz.aQute.bnd:biz.aQute.bndlib:${version}")
	implementation("biz.aQute.bnd:biz.aQute.repository:${version}")
	implementation("biz.aQute.bnd:biz.aQute.resolve:${version}")
	runtimeOnly("biz.aQute.bnd:biz.aQute.bnd.embedded-repo:${version}")
	// keep in sync with cnf/junit.bnd e.g. 'junit.jupiter.version'
	testImplementation(enforcedPlatform("org.junit:junit-bom:5.14.2"))
	testImplementation("org.junit.jupiter:junit-jupiter")
	testRuntimeOnly("org.junit.platform:junit-platform-launcher")
	testImplementation("org.spockframework:spock-core:${spockVersion}")
}

// Gradle plugin descriptions
gradlePlugin {
	website.set("https://github.com/bndtools/bnd")
	vcsUrl.set("https://github.com/bndtools/bnd.git")
	plugins {
		create("Bnd") {
			id = "biz.aQute.bnd"
			implementationClass = "aQute.bnd.gradle.BndPlugin"
			displayName = "Bnd Gradle Plugin for Bnd Workspace Projects"
			description = "Gradle Plugin for developing OSGi bundles with Bnd using the Bnd Workspace build. Bnd is the premiere tool for creating OSGi bundles. This Gradle plugin is from the team that develops Bnd and is used by the Bnd team to build Bnd itself. See https://github.com/bndtools/bnd/blob/${version}/gradle-plugins/README.md for information on using in a Bnd Workspace build."
			tags.set(listOf("osgi", "bnd"))
		}
		create("BndBuilder") {
			id = "biz.aQute.bnd.builder"
			implementationClass = "aQute.bnd.gradle.BndBuilderPlugin"
			displayName = "Bnd Gradle Plugin for Gradle Projects"
			description = "Gradle Plugin for developing OSGi bundles with Bnd in a typical Gradle build. Bnd is the premiere tool for creating OSGi bundles. This Gradle plugin is from the team that develops Bnd. See https://github.com/bndtools/bnd/blob/${version}/gradle-plugins/README.md for information on using in a typical Gradle build."
			tags.set(listOf("osgi", "bnd"))
		}
		create("BndWorkspace") {
			id = "biz.aQute.bnd.workspace"
			implementationClass = "aQute.bnd.gradle.BndWorkspacePlugin"
			displayName = "Bnd Gradle Plugin for the Bnd Workspace"
			description = "Gradle Plugin for developing OSGi bundles with Bnd using the Bnd Workspace build. Bnd is the premiere tool for creating OSGi bundles. This Gradle plugin is from the team that develops Bnd and is used by the Bnd team to build Bnd itself. See https://github.com/bndtools/bnd/blob/${version}/gradle-plugins/README.md for information on using on a Bnd Workspace."
			tags.set(listOf("osgi", "bnd"))
		}
	}
}

publishing {
	repositories {
		maven {
			name = "Dist"
			url = uri(rootProject.layout.projectDirectory).resolve(bnd_distrepo)
		}
		if (System.getenv("CANONICAL").toBoolean()) {
			val releaseType = if (version.toString().endsWith("SNAPSHOT")) "snapshot" else "release"
			maven {
				name = "JFrog"
				url = uri("https://bndtools.jfrog.io/bndtools/libs-${releaseType}-local/")
				credentials {
					username = System.getenv("JFROG_USERNAME") ?: ""
					password = System.getenv("JFROG_PASSWORD") ?: ""
				}
			}
		}
	}
	publications {
		// Main plugin publication
		create<MavenPublication>("pluginMaven") {
			pom {
				name.set(artifactId)
				description.set("The Bnd Gradle plugins.")
			}
		}
		// Configure pom metadata
		withType<MavenPublication> {
			pom {
				url.set("https://bnd.bndtools.org/")
				organization {
					name.set("Bndtools")
					url.set("https://bndtools.org/")
				}
				licenses {
					license {
						name.set("(Apache-2.0 OR EPL-2.0)")
						url.set("https://opensource.org/licenses/Apache-2.0,https://opensource.org/licenses/EPL-2.0")
						distribution.set("repo")
						comments.set("This program and the accompanying materials are made available under the terms of the Apache License, Version 2.0, or the Eclipse Public License 2.0.")
					}
				}
				scm {
					url.set("https://github.com/bndtools/bnd")
					connection.set("scm:git:https://github.com/bndtools/bnd.git")
					developerConnection.set("scm:git:git@github.com:bndtools/bnd.git")
					tag.set(version.toString())
				}
				developers {
					developer {
						id.set("bjhargrave")
						name.set("BJ Hargrave")
						email.set("bj@hargrave.dev")
						url.set("https://github.com/bjhargrave")
						organization.set("IBM")
						organizationUrl.set("https://developer.ibm.com")
						roles.set(setOf("developer"))
						timezone.set("America/New_York")
					}
				}
			}
		}
	}
}

// Signing configuration
signing {
	// Only sign if GPG_KEY_ID environment variable is present
	val gpgKeyId: String? = System.getenv("GPG_KEY_ID")
	
	isRequired = gpgKeyId != null
	
	if (isRequired) {
		// Use GPG command since key is imported into GPG keyring by ci-build.sh
		// The passphrase is handled by gpg-agent which was configured in ci-build.sh
		useGpgCmd()
		sign(publishing.publications)
	}
}

// Java compiler options
tasks.withType<JavaCompile>() {
	options.compilerArgs.add("-Xlint:deprecation")
	options.compilerArgs.add("-Xlint:unchecked")
}

tasks.withType<KotlinCompilationTask<KotlinJvmCompilerOptions>>().configureEach {
	compilerOptions {
		jvmTarget = JvmTarget.fromTarget(javaVersion.toString())
		apiVersion = kotlinVersion
		languageVersion = kotlinVersion
	}
}

// Disable gradle module metadata
tasks.withType<GenerateModuleMetadata>().configureEach {
	enabled = false
}

// Reproducible jars
tasks.withType<AbstractArchiveTask>().configureEach {
	isPreserveFileTimestamps = false
	isReproducibleFileOrder = true
}

// Reproducible javadoc
tasks.withType<Javadoc>().configureEach {
	options {
		this as StandardJavadocDocletOptions // unsafe cast
		isNoTimestamp = true
	}
}

tasks.pluginUnderTestMetadata {
	// Include dsl SourceSet
	pluginClasspath.from(dsl.output)
}

tasks.jar {
	// Include dsl SourceSet
	from(dsl.output)
}

tasks.named<Jar>("sourcesJar") {
	// Include dsl SourceSet
	from(dsl.allSource)
}

val testresourcesOutput = layout.buildDirectory.dir("testresources")

// Configure test
tasks.test {
	useJUnitPlatform()
	reports {
		junitXml.apply {
			isOutputPerTestCase = true
			mergeReruns.set(true)
		}
	}
	testLogging {
		setExceptionFormat("full")
		info {
			events("STANDARD_OUT", "STANDARD_ERROR", "STARTED", "FAILED", "PASSED", "SKIPPED")
		}
	}
	val testresourcesSource = layout.projectDirectory.dir("testresources")
	inputs.files(testresourcesSource).withPathSensitivity(PathSensitivity.RELATIVE).withPropertyName("testresources")
	systemProperty("bnd_version", bnd_version)
	systemProperty("org.gradle.warning.mode", gradle.startParameter.warningMode.name.lowercase(Locale.ROOT))
	maven_repo_local?.let {
		systemProperty("maven.repo.local", it)
	}
	val injected = objects.newInstance<Injected>()
	doFirst {
		// copy test resources into build dir
		injected.fs.delete {
			delete(testresourcesOutput)
		}
		injected.fs.copy {
			from(testresourcesSource)
			into(testresourcesOutput)
		}
	}
}

tasks.named<Delete>("cleanTest") {
	delete(testresourcesOutput)
}

jacoco {
	toolVersion = "0.8.16"
}

// The plugins under test run in the Gradle daemons started by TestKit, so these need the agent too
val testKitJacocoExec = layout.buildDirectory.file("jacoco/testkit.exec")
val testKitDir = File(gradle.gradleUserHomeDir, "testkit") // outside build so distributions and dependencies are cached across runs
val testKitJacocoDir = File(gradle.gradleUserHomeDir, "testkit-jacoco")

val mavenMirrorInitScript = """
	def mirrorUrl = System.getenv("BND_MAVEN_CENTRAL")
	if (mirrorUrl) {
		def rewrite = { RepositoryHandler repos ->
			repos.configureEach { ArtifactRepository repo ->
				if (repo instanceof MavenArtifactRepository) {
					def url = repo.url?.toString()
					if (url != null && (url.startsWith("https://repo.maven.apache.org/maven2") || url.startsWith("https://repo1.maven.org/maven2"))) {
						repo.setUrl(mirrorUrl)
					}
				}
			}
		}
		gradle.beforeSettings { Settings settings ->
			rewrite(settings.buildscript.repositories)
			rewrite(settings.pluginManagement.repositories)
			rewrite(settings.dependencyResolutionManagement.repositories)
		}
		gradle.allprojects { Project p ->
			rewrite(p.buildscript.repositories)
			rewrite(p.repositories)
		}
	}
""".trimIndent() + "\n"

fun configureTestKitInitScript(kitDir: File) {
	val initScript = kitDir.resolve("init.d/maven-mirror.gradle")
	if (!System.getenv("BND_MAVEN_CENTRAL").isNullOrBlank()) {
		initScript.parentFile.mkdirs()
		initScript.writeText(mavenMirrorInitScript)
	} else {
		initScript.delete()
	}
}

tasks.test {
	extensions.configure<JacocoTaskExtension> {
		isEnabled = jacocoEnabled
	}
	val plainKitDir = testKitDir
	doFirst {
		plainKitDir.mkdirs()
		configureTestKitInitScript(plainKitDir)
		systemProperty("bnd.testkit.dir", plainKitDir.absolutePath)
	}
	if (jacocoEnabled) {
		val execFile = testKitJacocoExec.get().asFile
		val kitDir = testKitJacocoDir
		val jacocoExtension = extensions.getByType<JacocoTaskExtension>()
		doFirst {
			kitDir.mkdirs()
			configureTestKitInitScript(kitDir)
			execFile.delete()
			// Reuse the agent of the test task, but write to a separate file
			val agent = jacocoExtension.asJvmArg.replace('\\', '/').replace(Regex("destfile=[^,]*"), "destfile=" + execFile.invariantSeparatorsPath)
			kitDir.resolve("gradle.properties").writeText("org.gradle.jvmargs=-Xmx1g $agent\n")
			systemProperty("bnd.testkit.jacoco.dir", kitDir.absolutePath)
		}
	}
}

tasks.jacocoTestReport {
	enabled = jacocoEnabled
	executionData(testKitJacocoExec)
	reports {
		xml.required = true
		html.required = true
	}
}

if (jacocoEnabled) {
	tasks.test {
		finalizedBy(tasks.jacocoTestReport)
	}
}

tasks.withType<ValidatePlugins>().configureEach {
	failOnWarning.set(true)
	enableStricterValidation.set(true)
}
