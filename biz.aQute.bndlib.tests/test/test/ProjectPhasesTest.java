package test;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.util.Collection;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import aQute.bnd.build.Container;
import aQute.bnd.build.Project;
import aQute.bnd.build.Workspace;
import aQute.bnd.osgi.Constants;
import aQute.bnd.osgi.EmbeddedResource;
import aQute.bnd.osgi.Jar;
import aQute.bnd.service.Strategy;
import aQute.bnd.test.jupiter.InjectTemporaryDirectory;
import aQute.lib.io.IO;

/**
 * Test the -phases instruction in a project. The workspace has the repositories
 * old (tag old), new (tag new) and plain (no tags), in this order.
 */
public class ProjectPhasesTest {
	private static final String	PHASES	= "build;tags=old, test;tags=new, runtime;tags='new', resolve;tags=old";

	@InjectTemporaryDirectory
	File						tmp;

	private Workspace			workspace;

	@BeforeEach
	public void before() throws Exception {
		IO.mkdirs(new File(tmp, "cnf"));
		IO.store("""
			-plugin: \\
				aQute.lib.deployer.FileRepo; location=${workspace}/cnf/old; readonly=true; name=old; tags=old,\\
				aQute.lib.deployer.FileRepo; location=${workspace}/cnf/new; readonly=true; name=new; tags='new,x',\\
				aQute.lib.deployer.FileRepo; location=${workspace}/cnf/plain; readonly=true; name=plain
			""", new File(tmp, "cnf/build.bnd"));
		bundle("old", "api", "1.0.0");
		bundle("old", "api", "1.1.0");
		bundle("old", "only.old", "1.0.0");
		bundle("new", "api", "1.0.0");
		bundle("new", "api", "2.0.0");
		bundle("new", "only.new", "1.0.0");
		bundle("plain", "only.plain", "1.0.0");
		workspace = new Workspace(tmp);
	}

	@AfterEach
	public void after() throws Exception {
		workspace.close();
	}

	private void bundle(String repo, String bsn, String version) throws Exception {
		File file = new File(tmp, "cnf/" + repo + "/" + bsn + "/" + bsn + "-" + version + ".jar");
		IO.mkdirs(file.getParentFile());
		try (Jar jar = new Jar(bsn)) {
			jar.putResource("repo.txt", new EmbeddedResource(repo.getBytes(), 0L));
			jar.write(file);
		}
	}

	private Project project(String name, String... lines) throws Exception {
		File dir = new File(tmp, name);
		IO.mkdirs(dir);
		IO.store(String.join("\n", lines) + "\n", new File(dir, Project.BNDFILE));
		return workspace.getProject(name);
	}

	/**
	 * @return repo/file for each container, or bsn:ERROR
	 */
	private List<String> names(Collection<Container> containers) {
		return containers.stream()
			.map(c -> c.getError() != null ? c.getBundleSymbolicName() + ":ERROR"
				: c.getFile()
					.getParentFile()
					.getParentFile()
					.getName() + "/"
					+ c.getFile()
						.getName())
			.toList();
	}

	private List<String> bundles(Project project, Strategy strategy, String spec, String source) throws Exception {
		return names(project.getBundles(strategy, spec, source));
	}

	@Test
	public void testEachPathUsesItsPhase() throws Exception {
		Project project = project("p", "-phases: " + PHASES, //
			"-buildpath: api;version='[1,3)'", //
			"-testpath: api;version='[1,3)'", //
			"-runbundles: api;version='[1,3)'", //
			"-runpath: api;version='[1,2)'", //
			"-runfw: only.new;version='[1,2)'");

		assertThat(names(project.getBuildpath())).containsExactly("old/api-1.0.0.jar");
		assertThat(names(project.getTestpath())).containsExactly("new/api-2.0.0.jar");
		assertThat(names(project.getRunbundles())).containsExactly("new/api-2.0.0.jar");
		assertThat(names(project.getRunpath())).containsExactly("new/api-1.0.0.jar");
		assertThat(names(project.getRunFw())).containsExactly("new/only.new-1.0.0.jar");
		assertThat(bundles(project, Strategy.HIGHEST, "api", Constants.DISTRO)).containsExactly("old/api-1.1.0.jar");
		assertThat(project.check()).isTrue();
	}

	@Test
	public void testInheritedFromWorkspace() throws Exception {
		workspace.setProperty(Constants.PHASES, PHASES);
		Project project = project("p", "");
		assertThat(bundles(project, Strategy.HIGHEST, "api", Constants.BUILDPATH)).containsExactly("old/api-1.1.0.jar");
		assertThat(bundles(project, Strategy.HIGHEST, "api", Constants.RUNPATH)).containsExactly("new/api-2.0.0.jar");
	}

	@Test
	public void testWithoutPhasesAllRepositoriesAreUsed() throws Exception {
		Project project = project("p", "");
		for (String source : List.of(Constants.BUILDPATH, Constants.TESTPATH, Constants.RUNBUNDLES, Constants.RUNPATH,
			Constants.RUNFW, Constants.DISTRO)) {
			assertThat(bundles(project, Strategy.HIGHEST, "api,only.old,only.new,only.plain", source)).as(source)
				.containsExactly("new/api-2.0.0.jar", "old/only.old-1.0.0.jar", "new/only.new-1.0.0.jar",
					"plain/only.plain-1.0.0.jar");
		}
	}

	@Test
	public void testDistroIsNotRestrictedByTheImplicitResolveTag() throws Exception {
		Project project = project("p", "-phases: build;tags=old");
		assertThat(bundles(project, Strategy.HIGHEST, "api", Constants.DISTRO)).containsExactly("new/api-2.0.0.jar");
	}

	@Test
	public void testLookups() throws Exception {
		Project project = project("p", "-phases: " + PHASES);

		// exact
		assertThat(bundles(project, Strategy.EXACT, "api;version=1.0.0", Constants.BUILDPATH))
			.containsExactly("old/api-1.0.0.jar");
		assertThat(bundles(project, Strategy.EXACT, "api;version=1.0.0", Constants.TESTPATH))
			.containsExactly("new/api-1.0.0.jar");
		assertThat(bundles(project, Strategy.HIGHEST, "api;version=1.0.0;strategy=exact", Constants.TESTPATH))
			.containsExactly("new/api-1.0.0.jar");

		// latest & range
		assertThat(bundles(project, Strategy.HIGHEST, "api;version=latest", Constants.BUILDPATH))
			.containsExactly("old/api-1.1.0.jar");
		assertThat(bundles(project, Strategy.LOWEST, "api;version='[1.1,3)'", Constants.TESTPATH))
			.containsExactly("new/api-2.0.0.jar");

		// wildcard
		assertThat(bundles(project, Strategy.HIGHEST, "*", Constants.BUILDPATH)).containsExactly("old/api-1.1.0.jar",
			"old/only.old-1.0.0.jar", "plain/only.plain-1.0.0.jar");
		assertThat(bundles(project, Strategy.HIGHEST, "*", Constants.RUNBUNDLES)).containsExactly("new/api-2.0.0.jar",
			"new/only.new-1.0.0.jar", "plain/only.plain-1.0.0.jar");
		assertThat(project.check()).isTrue();

		// not in the phase
		assertThat(bundles(project, Strategy.EXACT, "only.new;version=1.0.0", Constants.BUILDPATH))
			.containsExactly("only.new:ERROR");
		assertThat(bundles(project, Strategy.HIGHEST, "only.new", Constants.BUILDPATH))
			.containsExactly("only.new:ERROR");
	}

	@Test
	public void testRepoAttributeSelectsWithinThePhase() throws Exception {
		Project project = project("p", "-phases: build;tags='old,new'", "");
		assertThat(bundles(project, Strategy.HIGHEST, "api;repo=old", Constants.BUILDPATH))
			.containsExactly("old/api-1.1.0.jar");

		project = project("q", "-phases: build;tags=new", "");
		assertThat(bundles(project, Strategy.HIGHEST, "api;repo=old", Constants.BUILDPATH))
			.containsExactly("api:ERROR");
		assertThat(bundles(project, Strategy.HIGHEST, "*;repo=old", Constants.BUILDPATH)).isEmpty();
	}

	@Test
	public void testLibMembersStayInThePhase() throws Exception {
		File lib = new File(tmp, "cnf/plain/group/group-1.0.0.lib");
		IO.mkdirs(lib.getParentFile());
		IO.store("api;version='[1,3)'\nonly.plain;version='[1,3)'\n", lib);

		Project project = project("p", "-phases: " + PHASES);
		// the entry after the library must still use the phase
		assertThat(bundles(project, Strategy.HIGHEST, "group,api;version='[1,1.1)'", Constants.BUILDPATH))
			.containsExactly("old/api-1.1.0.jar", "plain/only.plain-1.0.0.jar", "old/api-1.0.0.jar");
		assertThat(bundles(project, Strategy.HIGHEST, "group", Constants.RUNBUNDLES))
			.containsExactly("new/api-2.0.0.jar", "plain/only.plain-1.0.0.jar");
	}

	@Test
	public void testPhaseIsOnlyActiveForItsPath() throws Exception {
		Project project = project("p", "-phases: " + PHASES, "api=${repo;api;latest}",
			"-buildpath+: api;from='${repo;only.new;latest}'");

		assertThat(bundles(project, Strategy.HIGHEST, "api", Constants.BUILDPATH)).containsExactly("old/api-1.1.0.jar");

		// a phase must not stick to the thread
		assertThat(project.getBundle("only.old", "1.0.0", Strategy.EXACT, Map.of())
			.getError()).isNull();
		assertThat(project.getBundle("only.new", "1.0.0", Strategy.EXACT, Map.of())
			.getError()).isNull();
		assertThat(project.getProperty("api")).endsWith("api-2.0.0.jar");
		assertThat(project.getRepositories()).hasSizeGreaterThanOrEqualTo(3);
		assertThat(bundles(project, Strategy.HIGHEST, "api", null)).containsExactly("new/api-2.0.0.jar");
		assertThat(project.check()).isTrue();
	}

	@Test
	public void testDependencyProjectUsesItsOwnPhases() throws Exception {
		Project dependency = project("dep", "-phases: build;tags=new", "-buildpath: api;version='[1,3)';strategy=highest",
			"-resourceonly: true");
		Project project = project("p", "-phases: build;tags=old", "-buildpath: dep;version=latest, api;version='[1,3)'");

		assertThat(project.getBuildpath()).extracting(c -> c.getFile()
			.getName())
			.contains("api-1.0.0.jar");
		assertThat(project.getDependson()).containsExactly(dependency);
		assertThat(names(dependency.getBuildpath())).containsExactly("new/api-2.0.0.jar");
		assertThat(project.check()).isTrue();
	}

	@Test
	public void testLookupByHash() throws Exception {
		File ws = new File(tmp, "hash");
		IO.copy(IO.getFile("testresources/ws-versionhash"), ws);
		IO.store("""
			-plugin: \\
				aQute.bnd.deployer.repository.LocalIndexedRepo; name=repo1; local=${workspace}/cnf/repo1; pretty=true; tags=one,\\
				aQute.bnd.deployer.repository.LocalIndexedRepo; name=repo2; local=${workspace}/cnf/repo2; pretty=true; tags=two
			""", new File(ws, "cnf/build.bnd"));
		String spec = "tmp;version=hash;hash=7fe83bfd5999fa4ef9cec40282d5d67dd0ff3303bac6b8c7b0e8be80a821441c";

		try (Workspace workspace = new Workspace(ws)) {
			Project project = workspace.getProject("p1");
			List<String> found = names(project.getBundles(Strategy.HIGHEST, spec, null));
			assertThat(found).hasSize(1)
				.doesNotContain("tmp:ERROR");
			boolean one = project.getBundles(Strategy.HIGHEST, spec, null)
				.get(0)
				.getFile()
				.getPath()
				.contains("repo1");

			project.setProperty(Constants.PHASES,
				"build;tags=" + (one ? "one" : "two") + ",runtime;tags=" + (one ? "two" : "one"));
			assertThat(bundles(project, Strategy.HIGHEST, spec, Constants.BUILDPATH)).isEqualTo(found);
			assertThat(bundles(project, Strategy.HIGHEST, spec, Constants.RUNBUNDLES)).containsExactly("tmp:ERROR");
		}
	}
}
