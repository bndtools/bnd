package biz.aQute.resolve.analysis;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.nio.file.Path;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import aQute.bnd.build.Container;
import aQute.bnd.build.Workspace;
import aQute.bnd.service.RepositoryPlugin;
import aQute.bnd.test.jupiter.InjectTemporaryDirectory;
import aQute.lib.io.IO;

public class BndRunAnalyzerTest {

	@InjectTemporaryDirectory
	Path		tmp;
	File		ws;
	Workspace	workspace;

	@BeforeEach
	public void before() throws Exception {
		ws = tmp.resolve("ws")
			.toFile();
		File index = IO.getFile("testdata/repo3.index.xml");
		store("-plugin.repo: aQute.bnd.repository.osgi.OSGiRepository; name=Repo3; locations=\""
			+ index.toURI() + "\"\n", IO.getFile(ws, "cnf/build.bnd"));

		// project references gogo.runtime on the buildpath
		store("-buildpath: org.apache.felix.gogo.runtime\n", IO.getFile(ws, "p/bnd.bnd"));

		// bndrun references framework and gogo.shell
		store("""
			-runfw: org.apache.felix.framework
			-runbundles: org.apache.felix.gogo.shell
			""", IO.getFile(ws, "p/run.bndrun"));

		store("""
			-standalone: %s
			-runfw: org.apache.felix.framework
			-runbundles: org.apache.felix.gogo.command
			""".formatted(index.toURI()), IO.getFile(ws, "p/standalone.bndrun"));

		workspace = new Workspace(ws);
	}

	private static void store(String content, File file) throws Exception {
		IO.mkdirs(file.getParentFile());
		IO.store(content, file);
	}

	@AfterEach
	public void after() {
		IO.close(workspace);
	}

	@Test
	public void testUnreferencedBundles() throws Exception {
		List<RepositoryPlugin> repos = BndRunAnalyzer.listRepositories(workspace);
		assertThat(repos).extracting(RepositoryPlugin::getName)
			.contains("Repo3")
			.doesNotContain(Workspace.BND_CACHE_REPONAME);

		File run = IO.getFile(ws, "p/run.bndrun");
		File standalone = IO.getFile(ws, "p/standalone.bndrun");
		BndRunAnalyzer.Result result = new BndRunAnalyzer().analyze(workspace, List.of(run, standalone), repos);

		assertThat(result.bndruns()).containsExactly(run);
		assertThat(result.skipped()).containsExactly(standalone);
		assertThat(result.bsnsPerRepo()
			.get("Repo3")).containsExactly("org.apache.felix.gogo.command");
		assertThat(result.print()).contains("Repo3 (1)", "org.apache.felix.gogo.command");
	}

	@Test
	public void testWithoutBndruns() throws Exception {
		BndRunAnalyzer.Result result = new BndRunAnalyzer().analyze(workspace, List.of(),
			BndRunAnalyzer.listRepositories(workspace));

		assertThat(result.bsnsPerRepo()
			.get("Repo3")).containsExactly("org.apache.felix.framework", "org.apache.felix.gogo.command",
				"org.apache.felix.gogo.shell");
	}

	@Test
	public void testBrokenBndrunDoesNotAbort() throws Exception {
		File missing = IO.getFile(ws, "p/missing.bndrun");
		File broken = IO.getFile(ws, "p/broken.bndrun");
		store("-runfw: does.not.exist\n", broken);
		File run = IO.getFile(ws, "p/run.bndrun");
		BndRunAnalyzer.Result result = new BndRunAnalyzer().analyze(workspace, List.of(missing, broken, run),
			BndRunAnalyzer.listRepositories(workspace));

		assertThat(result.errors()).anyMatch(e -> e.startsWith("p/missing.bndrun: "))
			.anyMatch(e -> e.startsWith("p/broken.bndrun: ") && e.contains("does.not.exist"));
		assertThat(result.bndruns()).containsExactly(broken, run);
		assertThat(result.bsnsPerRepo()
			.get("Repo3")).containsExactly("org.apache.felix.gogo.command");
	}

	@Test
	public void testCollectReferences() throws Exception {
		List<Container> references = BndRunAnalyzer.collectReferences(workspace,
			List.of(IO.getFile(ws, "p/run.bndrun")));
		BndRunAnalyzer.Result result = new BndRunAnalyzer().analyze(BndRunAnalyzer.listRepositories(workspace),
			references);
		assertThat(result.bsnsPerRepo()
			.get("Repo3")).containsExactly("org.apache.felix.gogo.command");
	}
}
