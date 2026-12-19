package aQute.bnd.gradle

import aQute.bnd.version.MavenVersion
import org.gradle.api.JavaVersion
import org.gradle.testkit.runner.GradleRunner

import java.time.Instant
import java.time.ZoneId
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import java.util.zip.ZipEntry

class TestHelper {
	private final static TimeZone DEFAULT_TIME_ZONE = TimeZone.getDefault();
	private final static ZoneId UTC_ZONE_ID = ZoneId.of("UTC");

	private TestHelper() { }

	public static GradleRunner getGradleRunner() {
		return runner(gradleVersion())
	}

	public static GradleRunner getGradleRunner(String version) {
		String defaultversion = gradleVersion()
		if (MavenVersion.parseMavenString(defaultversion).compareTo(MavenVersion.parseMavenString(version)) > 0) {
			return runner(defaultversion)
		}
		return runner(version)
	}

	// Gradle < 8.1 does not support Java agents in TestKit daemons together with the configuration cache
	public static GradleRunner getGradleRunnerWithoutAgent() {
		return runner(gradleVersion(), false)
	}

	private static GradleRunner runner(String version, boolean agent = true) {
		GradleRunner runner = GradleRunner.create()
		String testKitDir = agent ? System.getProperty("bnd.testkit.jacoco.dir") : null
		if (testKitDir == null) {
			testKitDir = System.getProperty("bnd.testkit.dir")
		}
		if (testKitDir != null) {
			// Gradle user home of the TestKit daemons (with JaCoCo agent when coverage is enabled)
			runner = runner.withTestKitDir(new File(testKitDir))
		}
		if (System.getProperty("org.gradle.warning.mode") == "fail") {
			// if "fail" we use the build gradle version
			return runner
		}
		return runner.withGradleVersion(version)
	}

	private static String gradleVersion() {
		if (JavaVersion.current().isCompatibleWith(JavaVersion.VERSION_25)) {
			return "9.1.0"
		}
		if (JavaVersion.current().isCompatibleWith(JavaVersion.VERSION_24)) {
			return "8.14"
		}
		if (JavaVersion.current().isCompatibleWith(JavaVersion.VERSION_21) ||
			JavaVersion.current().isCompatibleWith(JavaVersion.VERSION_22) ||
			JavaVersion.current().isCompatibleWith(JavaVersion.VERSION_23)) {
			return "8.10.1"
		}
		if (JavaVersion.current().isCompatibleWith(JavaVersion.VERSION_20)) {
			return "8.1.1"
		}
		return "8.0"
	}

	public static String formatTime(ZipEntry entry) {
		long entryTime = entry.getTime()
		long offsetTime = entryTime + DEFAULT_TIME_ZONE.getOffset(entryTime)
		ZonedDateTime timestamp = ZonedDateTime.ofInstant(Instant.ofEpochMilli(offsetTime), UTC_ZONE_ID)
		return DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(timestamp)
	}
}
