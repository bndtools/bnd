val localrepo: String? = System.getProperty("maven.repo.local")
localrepo?.let {
	var rootGradle: Gradle = gradle
	while (rootGradle.parent != null) {
		rootGradle = rootGradle.parent!!
	}
	extra.set("maven_repo_local", rootGradle.startParameter.currentDir.resolve(it).normalize().absolutePath)
}

tasks.register("clean") {
	val taskName = name
	dependsOn(subprojects.map { it.tasks.named(taskName) })
}

tasks.register("testClasses") {
	val taskName = name
	dependsOn(subprojects.map { it.tasks.named(taskName) })
}

tasks.register("build") {
	val taskName = name
	dependsOn(subprojects.map { it.tasks.named(taskName) })
}

tasks.register("publish") {
	val taskName = name
	dependsOn(subprojects.map { it.tasks.named(taskName) })
}
