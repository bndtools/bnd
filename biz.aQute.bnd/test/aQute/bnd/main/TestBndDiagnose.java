package aQute.bnd.main;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.entry;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.List;
import java.util.Map;

import org.junit.Test;

import aQute.lib.json.JSONCodec;

public class TestBndDiagnose extends TestBndMainBase {

	private static final String DIAGNOSE = "diagnose";

	@Test
	public void testListChecks() throws Exception {
		initTestDataAll();

		executeBndCmd(Paths.get(DIAGNOSE), "diagnose");

		expectOutputContains("unreferencedbundles");
	}

	@Test
	public void testAllBndrunsReferenceEverything() throws Exception {
		initTestDataAll();

		executeBndCmd(Paths.get(DIAGNOSE), "diagnose", "unreferencedbundles", "--verbose");

		String out = out();
		// q/all.bndrun references printAndExit, p/fw.bndrun references the
		// framework
		assertThat(out).contains("q/all.bndrun", "p/fw.bndrun", "p/bnd.bnd")
			.contains("q/standalone.bndrun (standalone)")
			.doesNotContain("\n  p/generated/exported.bndrun")
			.doesNotContain("printAndExit")
			.contains("0 unreferenced bundle(s), 3 input(s) analyzed, 1 skipped, 0 error(s)");
		assertThat(getSystemErrContent()).doesNotContainIgnoringCase("error");
	}

	@Test
	public void testCacheIsNotAnalyzed() throws Exception {
		initTestDataAll();
		// bnd caches resolutions as bndrun files in cnf/cache; a cached copy
		// must not count as a reference
		Path cached = folder.getRootPath()
			.resolve(DIAGNOSE)
			.resolve("cnf/cache/7.0.0/resolutions/all.bndrun");
		Files.createDirectories(cached.getParent());
		Files.writeString(cached, "-runbundles: printAndExit\n");

		executeBndCmd(Paths.get(DIAGNOSE), "diagnose", "unreferencedbundles", "--verbose", "**/fw.bndrun",
			"cnf/**/*.bndrun");

		// "  " prefixes the analyzed inputs; the matched files are listed with "- "
		assertThat(out()).doesNotContain("\n  cnf/cache")
			.contains("Local (1):\n  printAndExit\n")
			.contains("1 unreferenced bundle(s), 2 input(s) analyzed, 0 skipped, 0 error(s)");
	}

	@Test
	public void testProjectTargetDirIsNotAnalyzed() throws Exception {
		initTestDataAll();
		// a project with its own target-dir: a bndrun in it is build output
		Path project = folder.getRootPath()
			.resolve(DIAGNOSE)
			.resolve("t");
		Files.createDirectories(project.resolve("out"));
		Files.writeString(project.resolve("bnd.bnd"), "target-dir: out\n");
		Files.writeString(project.resolve("out/exported.bndrun"), "-runbundles: printAndExit\n");

		executeBndCmd(Paths.get(DIAGNOSE), "diagnose", "unreferencedbundles", "--verbose", "p/fw.bndrun",
			"t/**/*.bndrun");

		assertThat(out()).doesNotContain("\n  t/out")
			.contains("Local (1):\n  printAndExit\n")
			.contains("1 unreferenced bundle(s), 3 input(s) analyzed, 0 skipped, 0 error(s)");
	}

	@Test
	public void testUnreferencedBundle() throws Exception {
		initTestDataAll();

		executeBndCmd(Paths.get(DIAGNOSE), "diagnose", "unreferencedbundles", "p/fw.bndrun");

		String out = out();
		assertThat(out).contains("Local (1):\n  printAndExit\n")
			.doesNotContain("org.apache.felix.framework")
			.contains("1 unreferenced bundle(s), 2 input(s) analyzed, 0 skipped, 0 error(s)");
		assertThat(getSystemErrContent()).doesNotContainIgnoringCase("error");
	}

	@Test
	public void testIgnore() throws Exception {
		initTestDataAll();

		executeBndCmd(Paths.get(DIAGNOSE), "diagnose", "unreferencedbundles", "--ignore", "print*", "p/fw.bndrun");

		assertThat(out()).doesNotContain("printAndExit")
			.contains("0 unreferenced bundle(s)");
	}

	@Test
	public void testFail() throws Exception {
		initTestDataAll();

		executeBndCmd(Paths.get(DIAGNOSE), "diagnose", "unreferencedbundles", "--fail", "p/fw.bndrun");

		expectErrorContains("1 unreferenced bundle(s), 0 error(s)");
	}

	@Test
	public void testFailWithoutFindings() throws Exception {
		initTestDataAll();

		executeBndCmd(Paths.get(DIAGNOSE), "diagnose", "unreferencedbundles", "--fail");

		assertThat(getSystemErrContent()).doesNotContainIgnoringCase("error");
	}

	@SuppressWarnings("unchecked")
	@Test
	public void testJson() throws Exception {
		initTestDataAll();

		executeBndCmd(Paths.get(DIAGNOSE), "diagnose", "unreferencedbundles", "--format", "json", "p/fw.bndrun");

		Map<String, Object> result = (Map<String, Object>) new JSONCodec().dec()
			.from(out())
			.get();
		assertThat((Map<String, Object>) result.get("unreferenced")).containsOnly(entry("Local", List.of("printAndExit")));
		assertThat((List<String>) result.get("inputs")).contains("p/fw.bndrun", "p/bnd.bnd");
		assertThat((List<String>) result.get("skipped")).isEmpty();
		assertThat((List<String>) result.get("errors")).isEmpty();
	}

	/**
	 * @return the captured stdout with line separators normalized to \n, so
	 *         the assertions also work on Windows where println writes \r\n
	 */
	private String out() {
		return getSystemOutContent().replace("\r\n", "\n");
	}
}
