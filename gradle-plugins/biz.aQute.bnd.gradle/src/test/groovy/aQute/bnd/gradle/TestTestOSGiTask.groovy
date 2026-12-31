package aQute.bnd.gradle

import groovy.xml.XmlSlurper
import spock.lang.Specification

import java.util.jar.Attributes
import java.util.jar.JarFile

import static org.gradle.testkit.runner.TaskOutcome.FAILED
import static org.gradle.testkit.runner.TaskOutcome.SUCCESS

class TestTestOSGiTask extends Specification {

	File buildDir = new File("build")
	File testResources = new File(buildDir, "testresources")
	String bnd_version = System.getProperty("bnd_version")

	def "Bnd TestOSGi Task Basic Test"() {
		given:
		String testProject = "testosgitask1"
		File testProjectDir = new File(testResources, testProject).canonicalFile
		assert testProjectDir.isDirectory()
		File testProjectBuildDir = new File(testProjectDir, "build").canonicalFile
		String taskname = "testosgi"

		when:
		def result = TestHelper.getGradleRunner()
				.withProjectDir(testProjectDir)
				.withArguments("-Pbnd_version=${bnd_version}", "--parallel", "--stacktrace", "--debug", "build")
				.withPluginClasspath()
				.forwardOutput()
				.build()

		then:
		result.task(":test").outcome == SUCCESS
		result.task(":jar").outcome == SUCCESS
		result.task(":${taskname}").outcome == SUCCESS

		testProjectBuildDir.isDirectory()

		File jartask_bundle = new File(testProjectBuildDir, "libs/${testProject}-1.0.0.jar")
		jartask_bundle.isFile()
		JarFile jartask_jar = new JarFile(jartask_bundle)
		Attributes jartask_manifest = jartask_jar.getManifest().getMainAttributes()

		jartask_manifest.getValue("Bundle-SymbolicName") == "${testProject}"
		jartask_manifest.getValue("Bundle-Version") == "1.0.0"
		jartask_manifest.getValue("Export-Package") =~ /doubler/
		jartask_manifest.getValue("Test-Cases") == "doubler.impl.DoublerImplOSGiTest"
		jartask_jar.getEntry("doubler/Doubler.class")
		jartask_jar.getEntry("doubler/packageinfo")
		jartask_jar.getEntry("doubler/impl/DoublerImpl.class")
		jartask_jar.getEntry("doubler/impl/packageinfo")
		jartask_jar.getEntry("doubler/impl/DoublerImplOSGiTest.class")
		!jartask_jar.getEntry("doubler/impl/DoublerImplUnitTest.class")
		jartask_jar.getEntry("OSGI-OPT/src/")
		jartask_jar.getEntry("OSGI-OPT/src/doubler/packageinfo")
		jartask_jar.getEntry("OSGI-OPT/src/doubler/impl/packageinfo")
		jartask_jar.getInputStream(jartask_jar.getEntry("OSGI-OPT/src/doubler/packageinfo")).text =~ /version 1\.0/
		jartask_jar.getInputStream(jartask_jar.getEntry("OSGI-OPT/src/doubler/impl/packageinfo")).text =~ /version 1\.2/
		jartask_jar.getEntry("foo.txt")
		jartask_jar.getInputStream(jartask_jar.getEntry("foo.txt")).text =~ /Hi!/
		!jartask_jar.getEntry("test.txt")
		jartask_jar.close()

		when:
		File testxml = new File(testProjectBuildDir, "test-results/test/TEST-doubler.impl.DoublerImplUnitTest.xml")
		assert testxml.isFile()
		def testsuite = new XmlSlurper().parse(testxml)

		then:
		testsuite.@tests == 1
		testsuite.@errors == 0
		testsuite.@failures == 0
		testsuite.testcase.size() == 1
		testsuite.testcase[0].@name == "testIt"
		testsuite.testcase[0].@classname == "doubler.impl.DoublerImplUnitTest"

		when:
		testxml = new File(testProjectBuildDir, "test-results/${taskname}/TEST-${testProject}-1.0.0.xml")
		assert testxml.isFile()
		testsuite = new XmlSlurper().parse(testxml)

		then:
		testsuite.@tests == 1
		testsuite.@errors == 0
		testsuite.@failures == 0
		testsuite.testcase.size() == 1
		testsuite.testcase[0].@name == "testIt"
		testsuite.testcase[0].@classname == "doubler.impl.DoublerImplOSGiTest"
	}

	def "Bnd TestOSGi Task Working Dir Test"() {
		given:
		String testProject = "testosgitask2"
		File testProjectDir = new File(testResources, testProject).canonicalFile
		assert testProjectDir.isDirectory()
		File testProjectBuildDir = new File(testProjectDir, "build").canonicalFile
		String taskname = "testosgi"

		when:
		def result = TestHelper.getGradleRunner()
				.withProjectDir(testProjectDir)
				.withArguments("-Pbnd_version=${bnd_version}", "--parallel", "--stacktrace", "--debug", "build")
				.withPluginClasspath()
				.forwardOutput()
				.build()

		then:
		result.task(":test").outcome == SUCCESS
		result.task(":jar").outcome == SUCCESS
		result.task(":${taskname}").outcome == SUCCESS

		testProjectBuildDir.isDirectory()
		new File(testProjectBuildDir, "tmp/${taskname}/temptemp" ).isDirectory()

		when:
		File testxml = new File(testProjectBuildDir, "test-results/test/TEST-doubler.impl.DoublerImplUnitTest.xml")
		assert testxml.isFile()
		def testsuite = new XmlSlurper().parse(testxml)

		then:
		testsuite.@tests == 1
		testsuite.@errors == 0
		testsuite.@failures == 0
		testsuite.testcase.size() == 1
		testsuite.testcase[0].@name == "testIt"
		testsuite.testcase[0].@classname == "doubler.impl.DoublerImplUnitTest"

		when:
		testxml = new File(testProjectBuildDir, "test-results/${taskname}/TEST-${testProject}-1.0.0.xml")
		assert testxml.isFile()
		testsuite = new XmlSlurper().parse(testxml)

		then:
		testsuite.@tests == 1
		testsuite.@errors == 0
		testsuite.@failures == 0
		testsuite.testcase.size() == 1
		testsuite.testcase[0].@name == "testIt"
		testsuite.testcase[0].@classname == "doubler.impl.DoublerImplOSGiTest"
	}

	def "Bnd TestOSGi Task Replace bundles Test"() {
		given:
		String testProject = "testosgitask3"
		File testProjectDir = new File(testResources, testProject).canonicalFile
		assert testProjectDir.isDirectory()
		File testProjectBuildDir = new File(testProjectDir, "build").canonicalFile
		String taskname = "testosgi"

		when:
		def result = TestHelper.getGradleRunner()
				.withProjectDir(testProjectDir)
				.withArguments("-Pbnd_version=${bnd_version}", "--parallel", "--stacktrace", "--debug", "build")
				.withPluginClasspath()
				.forwardOutput()
				.build()

		then:
		result.task(":test").outcome == SUCCESS
		result.task(":jar").outcome == SUCCESS
		result.task(":${taskname}").outcome == SUCCESS

		testProjectBuildDir.isDirectory()

		when:
		File testxml = new File(testProjectBuildDir, "test-results/test/TEST-doubler.impl.DoublerImplUnitTest.xml")
		assert testxml.isFile()
		def testsuite = new XmlSlurper().parse(testxml)

		then:
		testsuite.@tests == 1
		testsuite.@errors == 0
		testsuite.@failures == 0
		testsuite.testcase.size() == 1
		testsuite.testcase[0].@name == "testIt"
		testsuite.testcase[0].@classname == "doubler.impl.DoublerImplUnitTest"

		when:
		testxml = new File(testProjectBuildDir, "test-results/${taskname}/TEST-${testProject}-1.0.0.xml")
		assert testxml.isFile()
		testsuite = new XmlSlurper().parse(testxml)

		then:
		testsuite.@tests == 1
		testsuite.@errors == 0
		testsuite.@failures == 0
		testsuite.testcase.size() == 1
		testsuite.testcase[0].@name == "testIt"
		testsuite.testcase[0].@classname == "doubler.impl.DoublerImplOSGiTest"
	}

	def "Bnd TestOSGi Task ignore failure Test"() {
		given:
		String testProject = "testosgitask4"
		File testProjectDir = new File(testResources, testProject).canonicalFile
		assert testProjectDir.isDirectory()
		File testProjectBuildDir = new File(testProjectDir, "build").canonicalFile

		when:
		def result = TestHelper.getGradleRunner()
				.withProjectDir(testProjectDir)
				.withArguments("-Pbnd_version=${bnd_version}", "--parallel", "--stacktrace", "--debug", "--continue", "build")
				.withPluginClasspath()
				.forwardOutput()
				.buildAndFail()

		then:
		result.task(":jar").outcome == SUCCESS
		testProjectBuildDir.isDirectory()

		when:
		String taskname = "testosgiIgnoreFail"
		File testxml = new File(testProjectBuildDir, "testing-results/${taskname}/TEST-${testProject}-1.0.0.xml")
		assert testxml.isFile()
		def testsuite = new XmlSlurper().parse(testxml)

		then:
		result.task(":${taskname}").outcome == SUCCESS
		testsuite.@tests == 1
		testsuite.@errors == 1
		testsuite.@failures == 0
		testsuite.testcase.size() == 1
		testsuite.testcase[0].@name == "testIt"
		testsuite.testcase[0].@classname == "doubler.impl.DoublerImplOSGiTest"

		when:
		taskname = "testosgiFail"
		testxml = new File(testProjectBuildDir, "${taskname}-results/TEST-${testProject}-1.0.0.xml")
		assert testxml.isFile()
		testsuite = new XmlSlurper().parse(testxml)

		then:
		result.task(":${taskname}").outcome == FAILED
		testsuite.@tests == 1
		testsuite.@errors == 1
		testsuite.@failures == 0
		testsuite.testcase.size() == 1
		testsuite.testcase[0].@name == "testIt"
		testsuite.testcase[0].@classname == "doubler.impl.DoublerImplOSGiTest"
	}

	def "Bnd TestOSGi Task runs tests without archives configuration"() {
		given:
		String testProject = "testosgitask1"
		File testProjectDir = new File(testResources, "${testProject}-no-archives").canonicalFile
		testProjectDir.deleteDir()
		copyDirectory(new File(testResources, testProject).canonicalFile, testProjectDir)
		new File(testProjectDir, "settings.gradle").text = "rootProject.name = '${testProject}'\n"
		File testProjectBuildDir = new File(testProjectDir, "build").canonicalFile
		String taskname = "testosgi"

		when:
		def result = TestHelper.getGradleRunner()
				.withProjectDir(testProjectDir)
				.withArguments("-Pbnd_version=${bnd_version}", "-PremoveArchives", "--parallel", "--stacktrace", taskname)
				.withPluginClasspath()
				.forwardOutput()
				.build()

		then:
		result.task(":${taskname}").outcome == SUCCESS

		and: "the project's own bundle was resolved"
		new File(testProjectBuildDir, "testosgi.bndrun").text.contains("${testProject};version=")

		and: "the OSGi test really ran"
		File testxml = new File(testProjectBuildDir, "test-results/${taskname}/TEST-${testProject}-1.0.0.xml")
		testxml.isFile()
		def testsuite = new XmlSlurper().parse(testxml)
		testsuite.@tests == 1
		testsuite.@errors == 0
		testsuite.@failures == 0
	}

	private static void copyDirectory(File source, File target) {
		target.mkdirs()
		source.eachFile { file ->
			File destination = new File(target, file.name)
			if (file.directory) {
				copyDirectory(file, destination)
			} else {
				destination.bytes = file.bytes
			}
		}
	}
}
