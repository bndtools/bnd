package biz.aQute.resolve.analysis;

import java.io.File;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.jar.Manifest;

import org.osgi.resource.Capability;
import org.osgi.resource.Requirement;
import org.osgi.resource.Resource;
import org.osgi.service.repository.Repository;

import aQute.bnd.build.Container;
import aQute.bnd.build.Project;
import aQute.bnd.build.RepoCollector;
import aQute.bnd.build.SubProject;
import aQute.bnd.build.Workspace;
import aQute.bnd.exceptions.Exceptions;
import aQute.bnd.osgi.Constants;
import aQute.bnd.osgi.resource.MultiReleaseNamespace;
import aQute.bnd.osgi.resource.ResourceUtils;
import aQute.bnd.service.RepositoryPlugin;
import biz.aQute.resolve.Bndrun;

/**
 * Headless analysis which finds the bundles (by Bundle-SymbolicName) in the
 * repositories of a workspace which are not referenced anywhere in the
 * workspace.
 * <p>
 * A bundle is considered referenced if its BSN occurs in
 * <ul>
 * <li>{@code -runfw}, {@code -runbundles} or {@code -runpath} of one of the
 * analyzed {@code .bndrun} files, or</li>
 * <li>{@code -buildpath}, {@code -testpath}, the classpath or
 * {@code -runpath} of any project of the workspace, or</li>
 * <li>a {@code ${repo;...}} macro of any project or sub-project of the
 * workspace.</li>
 * </ul>
 * Only repositories which implement the OSGi {@link Repository} interface are
 * analyzed.
 * <p>
 * This class has no dependency on Eclipse and is used by the bnd CLI
 * ({@code bnd diagnose unreferencedbundles}) as well as by Bndtools.
 */
public class BndRunAnalyzer {

	/**
	 * The result of an analysis.
	 *
	 * @param bsnsPerRepo the unreferenced BSNs per repository name. Contains
	 *            an entry for every analyzed repository, potentially with an
	 *            empty collection.
	 * @param bndruns the {@code .bndrun} files which were analyzed
	 * @param skipped the {@code .bndrun} files which were skipped, e.g.
	 *            because they are standalone bndruns which do not belong to
	 *            the workspace
	 * @param errors errors which occurred while collecting references. An
	 *            error in one input does not abort the analysis.
	 */
	public record Result(Map<String, Collection<String>> bsnsPerRepo, List<File> bndruns, List<File> skipped,
		List<String> errors) {

		public Result(Map<String, Collection<String>> bsnsPerRepo) {
			this(bsnsPerRepo, List.of(), List.of(), List.of());
		}

		/**
		 * @return a human readable report
		 */
		public String print() {
			StringBuilder output = new StringBuilder(
				"Showing unreferenced Bundles. That means, 'Bundle Symbolic Names' (BSN) over all repositories, which are not referenced in -runfw, -runbundles, -buildpath, -testpath, -runpath, -includeresource with ${repo;...}): \n"
					+ "You can use that to cleanup your repositories and remove unused bundles.\n\n");

			for (Map.Entry<String, Collection<String>> entry : bsnsPerRepo.entrySet()) {
				Collection<String> collection = entry.getValue();
				if (collection != null && !collection.isEmpty()) {
					output.append(entry.getKey())
						.append(" (")
						.append(collection.size())
						.append("):\n\n")
						.append(String.join("\n", collection))
						.append("\n\n");
				}
			}

			if (!errors.isEmpty()) {
				output.append("Errors:\n\n")
					.append(String.join("\n", errors))
					.append("\n\n");
			}
			return output.toString();
		}

	}

	public BndRunAnalyzer() {}

	/**
	 * Analyze the workspace. All projects of the workspace and the given
	 * bndrun files are used to collect references. Errors in single projects
	 * or bndrun files are reported in {@link Result#errors()} and do not abort
	 * the analysis. Standalone bndrun files (with {@code -standalone}) are
	 * skipped and reported in {@link Result#skipped()}.
	 *
	 * @param ws the workspace
	 * @param bndRuns the bndrun files to analyze
	 * @param repos the repositories to analyze, see
	 *            {@link #listRepositories(Workspace)}
	 * @return the result
	 */
	public Result analyze(Workspace ws, Collection<File> bndRuns, List<RepositoryPlugin> repos) {
		List<String> errors = new ArrayList<>();
		List<File> analyzed = new ArrayList<>();
		List<File> skipped = new ArrayList<>();
		Set<String> referenced = new TreeSet<>();

		for (Project project : ws.getAllProjects()) {
			try {
				collectBsns(referenced, projectReferences(project));
				project.getErrors()
					.forEach(e -> errors.add(project.getName() + ": " + e));
			} catch (Exception e) {
				errors.add(project.getName() + ": " + Exceptions.causes(e));
			}
		}

		for (File file : bndRuns) {
			if (!file.isFile()) {
				errors.add(relative(ws, file) + ": file does not exist");
				continue;
			}
			try (Bndrun run = new Bndrun(ws, file)) {
				if (run.isStandAlone()) {
					skipped.add(file);
					continue;
				}
				collectBsns(referenced, bndrunReferences(run));
				run.getErrors()
					.forEach(e -> errors.add(relative(ws, file) + ": " + e));
				analyzed.add(file);
			} catch (Exception e) {
				errors.add(relative(ws, file) + ": " + Exceptions.causes(e));
			}
		}

		Map<String, Collection<String>> bsnsPerRepo = new LinkedHashMap<>();
		for (RepositoryPlugin repo : repos) {
			try {
				Map<String, Collection<String>> r = bsnsPerRepo(referenced, List.of(repo));
				bsnsPerRepo.putAll(r);
			} catch (Exception e) {
				errors.add(repo.getName() + ": " + Exceptions.causes(e));
			}
		}

		return new Result(bsnsPerRepo, analyzed, skipped, errors);
	}

	/**
	 * Analyze the given repositories against already collected references.
	 *
	 * @param repos the repositories
	 * @param references the references, e.g. from
	 *            {@link #collectReferences(Workspace, List)}
	 * @return the result
	 */
	public Result analyze(List<RepositoryPlugin> repos, Collection<Container> references) {
		Set<String> referenced = new TreeSet<>();
		try {
			collectBsns(referenced, references);
		} catch (Exception e) {
			throw Exceptions.duck(e);
		}
		return new Result(bsnsPerRepo(referenced, repos));
	}

	/**
	 * List the repositories of the workspace which are relevant for the
	 * analysis. This excludes the bnd cache repository.
	 *
	 * @param ws the workspace
	 * @return the repositories
	 */
	public static List<RepositoryPlugin> listRepositories(Workspace ws) {
		List<RepositoryPlugin> result = new ArrayList<>();
		for (RepositoryPlugin repo : ws.getRepositories()) {
			if (Workspace.BND_CACHE_REPONAME.equals(repo.getName())) {
				continue;
			}
			result.add(repo);
		}
		return result;
	}

	/**
	 * Collect the references of all projects of the workspace and of the
	 * given bndrun files. Throws on the first error.
	 *
	 * @param ws the workspace
	 * @param bndRuns the bndrun files
	 * @return the containers referenced
	 */
	public static List<Container> collectReferences(Workspace ws, List<File> bndRuns) {
		List<Container> result = new ArrayList<>();
		try {
			for (Project project : ws.getAllProjects()) {
				result.addAll(projectReferences(project));
			}
			for (File file : bndRuns) {
				Bndrun run = Bndrun.createBndrun(ws, file);
				result.addAll(bndrunReferences(run));
			}
		} catch (Exception e) {
			throw Exceptions.duck(e);
		}
		return result;
	}

	private static String relative(Workspace ws, File file) {
		try {
			return ws.getBase()
				.toPath()
				.relativize(file.toPath())
				.toString()
				.replace(File.separatorChar, '/');
		} catch (IllegalArgumentException e) {
			return file.getPath();
		}
	}

	private static Map<String, Collection<String>> bsnsPerRepo(Set<String> referenced, List<RepositoryPlugin> repos) {
		Map<String, Collection<String>> repoToBsnsMap = new LinkedHashMap<>();
		Set<Requirement> wildcard = Collections.singleton(ResourceUtils.createWildcardRequirement());

		for (RepositoryPlugin repoPlugin : repos) {
			if (!(repoPlugin instanceof Repository osgiRepo)) {
				continue;
			}
			Set<String> repoBsns = new TreeSet<>();

			Map<Requirement, Collection<Capability>> providers = osgiRepo.findProviders(wildcard);
			for (Collection<Capability> caps : providers.values()) {
				for (Capability providerCap : caps) {
					Resource resource = providerCap.getResource();
					if (!resource.getCapabilities(MultiReleaseNamespace.MULTI_RELEASE_NAMESPACE)
						.isEmpty()) {
						// skip synthetic / multirelease jar resources
						continue;
					}
					String bsn = ResourceUtils.getIdentity(resource);
					if (bsn != null) {
						repoBsns.add(bsn);
					}
				}
			}

			repoBsns.removeAll(referenced);
			repoToBsnsMap.computeIfAbsent(repoPlugin.getName(), name -> new LinkedHashSet<>())
				.addAll(repoBsns);
		}
		return repoToBsnsMap;
	}

	private static void collectBsns(Set<String> referenced, Collection<Container> containers) throws Exception {
		for (Container c : containers) {
			String bsn = bsnFromContainer(c);
			if (bsn != null) {
				referenced.add(bsn);
			}
		}
	}

	private static String bsnFromContainer(Container c) throws Exception {
		String bsn = c.getBundleSymbolicName();

		if (isMavenGAV(bsn)) {
			Manifest manifest = c.getManifest();
			if (manifest != null) {
				String tmp = manifest.getMainAttributes()
					.getValue(Constants.BUNDLE_SYMBOLICNAME);
				if (tmp != null) {
					bsn = tmp;
				}
			}
		}
		return bsn;
	}

	private static boolean isMavenGAV(String bsn) {
		return bsn != null && bsn.indexOf(':') != -1;
	}

	/**
	 * @return containers for -buildpath, -testpath, classpath, -runpath and
	 *         ${repo;...} references of the project and its sub-projects
	 */
	private static Collection<Container> projectReferences(Project project) throws Exception {
		Collection<Container> result = new LinkedHashSet<>();
		result.addAll(project.getBuildpath());
		result.addAll(project.getTestpath());
		result.addAll(project.getClasspath());
		result.addAll(project.getRunpath());
		result.addAll(RepoCollector.collectRepoReferences(project));
		for (SubProject sp : project.getSubProjects()) {
			result.addAll(RepoCollector.collectRepoReferences(sp));
		}
		return result;
	}

	/**
	 * @return containers for -runbundles, -runfw, -runpath
	 */
	private static Collection<Container> bndrunReferences(Bndrun run) throws Exception {
		Collection<Container> result = new LinkedHashSet<>();
		result.addAll(run.getRunbundles());
		result.addAll(run.getRunFw());
		result.addAll(run.getRunpath());
		return result;
	}

}
