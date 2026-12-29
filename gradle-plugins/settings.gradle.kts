pluginManagement {
	plugins {
		id("org.jetbrains.kotlin.jvm") version("2.4.21")
		id("org.jetbrains.kotlin.plugin.sam.with.receiver") version("2.4.21")
		id("com.gradle.plugin-publish") version("2.1.1")
		id("dev.hargrave.addmavendescriptor") version("1.1.0")
		id("com.gradle.develocity") version("4.6.2")
	}
}

plugins {
	id("com.gradle.develocity")
}

val isCI = System.getenv("CI").toBoolean()
develocity {
	buildScan {
		publishing.onlyIf { isCI }
		if (isCI) {
			termsOfUseUrl = "https://gradle.com/help/legal-terms-of-use"
			termsOfUseAgree = "yes"
		}
	}
}

rootProject.name = "gradle-plugins"
include("biz.aQute.bnd.gradle")
