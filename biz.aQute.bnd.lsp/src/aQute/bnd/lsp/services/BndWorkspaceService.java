package aQute.bnd.lsp.services;

import java.io.File;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import org.eclipse.lsp4j.DidChangeConfigurationParams;
import org.eclipse.lsp4j.DidChangeWatchedFilesParams;
import org.eclipse.lsp4j.ExecuteCommandParams;
import org.eclipse.lsp4j.FileChangeType;
import org.eclipse.lsp4j.FileEvent;
import org.eclipse.lsp4j.services.LanguageClient;
import org.eclipse.lsp4j.services.WorkspaceService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import aQute.bnd.build.Project;
import aQute.bnd.build.ProjectBuilder;
import aQute.bnd.build.Run;
import aQute.bnd.build.Workspace;
import aQute.bnd.differ.Baseline;
import aQute.bnd.differ.Baseline.BundleInfo;
import aQute.bnd.differ.Baseline.Info;
import aQute.bnd.differ.DiffPluginImpl;
import aQute.bnd.header.Parameters;
import aQute.bnd.lsp.Constants;
import aQute.bnd.osgi.Builder;
import aQute.bnd.osgi.Instructions;
import aQute.bnd.osgi.Jar;
import aQute.bnd.osgi.Processor;
import aQute.bnd.print.JarPrinter;
import aQute.bnd.service.RepositoryPlugin;
import aQute.bnd.version.Version;
import aQute.libg.cryptography.SHA1;
import aQute.libg.filelock.ProcessLock;
import biz.aQute.resolve.RunResolution;

public class BndWorkspaceService implements WorkspaceService {
	private static final Logger			logger	= LoggerFactory.getLogger(BndWorkspaceService.class);
	private static final long			BNDRUN_LOCK_TIMEOUT_MINUTES	= 10;

	private final BndWorkspaceManager	workspaceManager;
	private final BndLaunchService		launchService;
	private final BndRepositoriesService	repositoriesService;
	private final BndExportService		exportService;
	private final BndWizardService wizardService = new BndWizardService();
	private LanguageClient				client;
	private BndTextDocumentService documents;
	private volatile BndAutoBuildService autoBuildService;
	private boolean effectivePropertiesTrusted;

	public void setAutoBuildService(BndAutoBuildService autoBuildService) {
		this.autoBuildService = autoBuildService;
	}

	public void configureEffectiveProperties(BndTextDocumentService documents, boolean trusted) {
		this.documents = documents;
		this.effectivePropertiesTrusted = trusted;
	}

	public BndWorkspaceService(BndWorkspaceManager workspaceManager) {
		this.workspaceManager = workspaceManager;
		this.launchService = new BndLaunchService(workspaceManager);
		this.repositoriesService = new BndRepositoriesService(workspaceManager);
		this.exportService = new BndExportService(workspaceManager);
	}

	public void shutdown() {
		launchService.shutdown();
		wizardService.close();
	}

	public void setClient(LanguageClient client) {
		this.client = client;
	}

	@Override
	public CompletableFuture<Object> executeCommand(ExecuteCommandParams params) {
		return CompletableFuture.supplyAsync(() -> {
			String command = params.getCommand();
			List<Object> args = params.getArguments();

			try {
				switch (command) {
					case Constants.COMMAND_WIZARD_LIST :
						return wizardService.list(repositoriesRequest(args));
					case Constants.COMMAND_WIZARD_CREATE :
						return wizardService.create(repositoriesRequest(args));
					case Constants.COMMAND_WIZARD_PLAN :
						return wizardService.plan(repositoriesRequest(args));
					case Constants.COMMAND_WIZARD_APPLY :
						return wizardService.apply(repositoriesRequest(args));
					case Constants.COMMAND_WIZARD_DISPOSE :
						return wizardService.dispose(repositoriesRequest(args));
					case Constants.COMMAND_EFFECTIVE_PROPERTIES :
						return executeEffectiveProperties(args);
						case Constants.COMMAND_RESOLUTION_ANALYZE :
							if (!effectivePropertiesTrusted) {
								throw new IllegalStateException("Resolution analysis requires a trusted workspace.");
							}
							return BndResolutionService.analyze(workspaceManager, args);
					case Constants.COMMAND_RESOLVE_BNDRUN :
						return executeResolveBndrun(args);
					case Constants.COMMAND_BUILD_PROJECT :
						return executeBuildProject(args);
					case Constants.COMMAND_BUILD_WORKSPACE :
						return executeBuildWorkspace(args);
					case Constants.COMMAND_BUILD_CLEAN :
						return executeClean(args);
					case Constants.COMMAND_BUILD_AUTO :
						return executeBuildAuto(args);
					case Constants.COMMAND_BASELINE :
						return executeBaseline(args);
					case Constants.COMMAND_MACRO_EXPAND :
						return executeMacroExpand(args);
					case Constants.COMMAND_REPO_LIST :
						return executeRepoList(args);
					case Constants.COMMAND_JAR_PRINT :
						return executeJarPrint(args);
					case Constants.COMMAND_JAR_PRINT_TEXT :
						return executeJarPrintText(args);
					case Constants.COMMAND_LAUNCH_PREPARE :
						return executeLaunchPrepare(args);
					case Constants.COMMAND_LAUNCH_DISPOSE :
						return executeLaunchDispose(args);
					case Constants.COMMAND_EXPORT :
						return executeExport(args);
					case Constants.COMMAND_REPOSITORIES_LIST :
						return repositoriesService.list(repositoriesRequest(args));
					case Constants.COMMAND_REPOSITORIES_BUNDLES :
						return repositoriesService.bundles(repositoriesRequest(args));
					case Constants.COMMAND_REPOSITORIES_VERSIONS :
						return repositoriesService.versions(repositoriesRequest(args));
					case Constants.COMMAND_REPOSITORIES_FEATURE :
						return repositoriesService.feature(repositoriesRequest(args));
					case Constants.COMMAND_REPOSITORIES_GET :
						return repositoriesService.get(repositoriesRequest(args));
					case Constants.COMMAND_REPOSITORIES_SEARCH :
						return repositoriesService.search(repositoriesRequest(args));
					case Constants.COMMAND_REPOSITORIES_ACTIONS :
						return repositoriesService.actions(repositoriesRequest(args));
					case Constants.COMMAND_REPOSITORIES_RUN_ACTION :
						return repositoriesService.runAction(repositoriesRequest(args));
					case Constants.COMMAND_REPOSITORIES_REFRESH :
						return repositoriesService.refresh(repositoriesRequest(args));
					case Constants.COMMAND_REPOSITORIES_PUT :
						return repositoriesService.put(repositoriesRequest(args));
					case Constants.COMMAND_REPOSITORIES_DOWNLOAD :
						return repositoriesService.download(repositoriesRequest(args));
					case Constants.COMMAND_WORKSPACE_OFFLINE :
						return repositoriesService.offline(repositoriesRequest(args));
					default :
						logger.warn("Unknown command: {}", command);
						return null;
				}
			} catch (Exception e) {
				logger.error("Error executing command {}", command, e);
				Map<String, Object> err = new HashMap<>();
				err.put("error", e.getMessage());
				return err;
			}
		});
	}

	private Object executeEffectiveProperties(List<Object> args) throws Exception {
		if (!effectivePropertiesTrusted || documents == null) {
			throw new IllegalStateException("Effective properties require a trusted workspace.");
		}
		if (args == null || args.size() != 1) {
			throw new IllegalArgumentException("Expected one effective-properties request.");
		}
		JsonObject request = new Gson().toJsonTree(args.get(0)).getAsJsonObject();
		String uri = request.get("uri").getAsString();
		File file = new File(URI.create(uri));
		if (!file.isFile() || !(file.getName().endsWith(".bnd") || file.getName().endsWith(".bndrun"))) {
			throw new IllegalArgumentException("Expected an existing .bnd or .bndrun file.");
		}
		var snapshot = documents.getSnapshot(uri);
		Integer version = request.has("documentVersion") && !request.get("documentVersion").isJsonNull()
			? request.get("documentVersion").getAsInt() : null;
		if (version != null && (snapshot == null || snapshot.version() != version)) {
			return Map.of("error", "Document changed; refresh Effective properties.", "code", "staleDocument");
		}
		boolean expanded = !request.has("expanded") || request.get("expanded").getAsBoolean();
		boolean merged = !request.has("merged") || request.get("merged").getAsBoolean();
		boolean showSecrets = request.has("showSecrets") && request.get("showSecrets").getAsBoolean();
		return new BndEffectivePropertiesService().evaluate(file, snapshot == null ? null : snapshot.text(),
			snapshot == null ? null : snapshot.version(), expanded, merged, showSecrets);
	}

	private Object executeLaunchPrepare(List<Object> args) throws Exception {
		if (!effectivePropertiesTrusted) {
			throw new IllegalStateException("Launching requires a trusted workspace.");
		}
		if (args == null || args.size() != 1) {
			throw new IllegalArgumentException("Expected one launch request.");
		}
		JsonObject request = new Gson().toJsonTree(args.get(0))
			.getAsJsonObject();
		File file = getFileFromUri(request.get("uri")
			.getAsString());
		BndLaunchService.Kind kind = request.has("kind") && "test".equals(request.get("kind")
			.getAsString()) ? BndLaunchService.Kind.test : BndLaunchService.Kind.run;
		List<String> tests = new ArrayList<>();
		if (request.has("tests") && request.get("tests")
			.isJsonArray()) {
			request.getAsJsonArray("tests")
				.forEach(test -> tests.add(test.getAsString()));
		}
		boolean build = !request.has("build") || request.get("build")
			.getAsBoolean();
		try {
			return launchService.prepare(new BndLaunchService.Request(file, kind, tests, build));
		} catch (BndLaunchService.LaunchException e) {
			return Map.of("error", e.getMessage(), "errors", e.getErrors());
		}
	}

	private JsonObject repositoriesRequest(List<Object> args) {
		if (!effectivePropertiesTrusted) {
			throw new IllegalStateException("Repositories require a trusted workspace.");
		}
		if (args == null || args.size() != 1 || args.get(0) == null) {
			throw new IllegalArgumentException("Expected one repositories request.");
		}
		JsonElement request = new Gson().toJsonTree(args.get(0));
		if (!request.isJsonObject()) {
			throw new IllegalArgumentException("Expected one repositories request.");
		}
		return request.getAsJsonObject();
	}

	/**
	 * Argument: {@code {uri, exporter?, build?}}. The exporter defaults to
	 * {@code bnd.executablejar}; {@code bnd.runbundles} writes a folder.
	 * Builds the exported bundles first unless {@code build} is false.
	 */
	private Object executeExport(List<Object> args) throws Exception {
		if (!effectivePropertiesTrusted) {
			throw new IllegalStateException("Exporting requires a trusted workspace.");
		}
		if (args == null || args.size() != 1 || args.get(0) == null) {
			throw new IllegalArgumentException("Expected one export request.");
		}
		JsonObject request = new Gson().toJsonTree(args.get(0))
			.getAsJsonObject();
		if (!request.has("uri")) {
			throw new IllegalArgumentException("Missing export file URI");
		}
		File file = getFileFromUri(request.get("uri")
			.getAsString());
		String exporter = request.has("exporter") && !request.get("exporter")
			.isJsonNull() ? request.get("exporter")
				.getAsString() : null;
		boolean build = !request.has("build") || request.get("build")
			.getAsBoolean();
		return exportService.export(new BndExportService.Request(file, exporter, build));
	}

	private Object executeLaunchDispose(List<Object> args) {
		if (args == null || args.isEmpty() || args.get(0) == null) {
			throw new IllegalArgumentException("Missing launch id");
		}
		String id = args.get(0) instanceof String s ? s
			: new Gson().toJsonTree(args.get(0))
				.getAsString();
		return Map.of("disposed", launchService.dispose(id));
	}

	/**
	 * Arguments: the .bndrun URI, optionally followed by a boolean
	 * {@code writeChanges} (default {@code true}). With {@code false} the
	 * resolution is computed but the file is not touched; {@code changed}
	 * reports whether the current -runbundles differ from the result.
	 */
	private Object executeResolveBndrun(List<Object> args) throws Exception {
		if (args == null || args.isEmpty()) {
			throw new IllegalArgumentException("Missing .bndrun file URI argument");
		}

		String uriStr = args.get(0)
			.toString();
		File file = getFileFromUri(uriStr);
		if (file == null || !file.isFile()) {
			throw new IllegalArgumentException("Invalid file: " + uriStr);
		}
		boolean writeChanges = args.size() < 2 || args.get(1) == null || !"false".equals(args.get(1)
			.toString());

		Workspace ws = workspaceManager.getWorkspaceForFile(file);
		if (ws == null) {
			throw new IllegalStateException("Not in a bnd workspace: " + file);
		}

		// Another process with this workspace open can resolve and write the
		// same file. Serialize them so the later one resolves the updated file.
		File lockFile = new File(ws.getBuildDir(),
			"cache/locks/bndrun-" + SHA1.digest(file.getCanonicalPath()
				.getBytes(StandardCharsets.UTF_8))
				.asHex()
				+ ".lock");
		ProcessLock lock = null;
		if (writeChanges) {
			try {
				lock = ProcessLock.lock(lockFile, BNDRUN_LOCK_TIMEOUT_MINUTES, TimeUnit.MINUTES);
			} catch (TimeoutException e) {
				return Map.of("success", false, "error", "Could not resolve " + file.getName() + ": " + e.getMessage());
			}
		}
		try (biz.aQute.resolve.Bndrun bndrun = biz.aQute.resolve.Bndrun.createBndrun(ws, file)) {
			RunResolution res = bndrun.resolve();
			if (res.isOK()) {
				boolean changed = bndrun.update(res, false, writeChanges);
				if (writeChanges && changed) {
					workspaceManager.refreshWorkspace(file);
				}

				Map<String, Object> result = new HashMap<>();
				result.put("success", true);
				result.put("changed", changed);
				result.put("written", writeChanges && changed);
				result.put("resolvedBundles", res.getRunBundlesAsString());
				return result;
			} else {
				Map<String, Object> result = new HashMap<>();
				result.put("success", false);
				result.put("error", res.report(true));
				return result;
			}
		} finally {
			if (lock != null) {
				lock.close();
			}
		}
	}

	private Object executeBuildProject(List<Object> args) throws Exception {
		if (args == null || args.isEmpty()) {
			throw new IllegalArgumentException("Missing project file URI");
		}

		File file = getFileFromUri(args.get(0)
			.toString());
		Project project = workspaceManager.getProjectForFile(file);
		if (project == null) {
			throw new IllegalStateException("Could not find project for: " + file);
		}

		File[] built = project.build();
		List<String> files = new ArrayList<>();
		if (built != null) {
			for (File f : built) {
				files.add(f.getAbsolutePath());
			}
		}

		Map<String, Object> result = new HashMap<>();
		result.put("success", project.isOk());
		result.put("builtFiles", files);
		result.put("errors", project.getErrors());
		result.put("warnings", project.getWarnings());
		return result;
	}

	/**
	 * Argument: optionally a boolean that switches automatic builds on or off.
	 * Returns the resulting state.
	 */
	private Object executeBuildAuto(List<Object> args) {
		BndAutoBuildService auto = autoBuildService;
		if (auto == null) {
			throw new IllegalStateException("Automatic builds are not available");
		}
		if (args != null && !args.isEmpty()) {
			auto.setEnabled(Boolean.parseBoolean(args.get(0)
				.toString()));
		}
		Map<String, Object> result = new HashMap<>();
		result.put("enabled", auto.isEnabled());
		result.put("active", auto.isActive());
		if (auto.isEnabled() && !auto.isTrusted()) {
			result.put("reason", "untrusted");
		}
		return result;
	}

	private Object executeBuildWorkspace(List<Object> args) throws Exception {
		File file = (args != null && !args.isEmpty()) ? getFileFromUri(args.get(0)
			.toString()) : null;
		Workspace ws = file != null ? workspaceManager.getWorkspaceForFile(file) : null;
		if (ws == null) {
			throw new IllegalStateException("Workspace not found");
		}

		List<String> builtProjects = new ArrayList<>();
		for (Project p : ws.getAllProjects()) {
			p.build();
			if (p.isOk()) {
				builtProjects.add(p.getName());
			}
		}

		Map<String, Object> result = new HashMap<>();
		result.put("success", true);
		result.put("builtProjects", builtProjects);
		return result;
	}

	/**
	 * Argument: a file URI. Inside a project, cleans that project; otherwise
	 * cleans every project of the enclosing workspace.
	 */
	private Object executeClean(List<Object> args) throws Exception {
		if (args == null || args.isEmpty() || args.get(0) == null) {
			throw new IllegalArgumentException("Missing project or workspace file URI");
		}
		File file = getFileFromUri(args.get(0)
			.toString());
		Project project = workspaceManager.getProjectForFile(file);
		List<Project> projects;
		if (project != null) {
			projects = List.of(project);
		} else {
			Workspace ws = workspaceManager.getWorkspaceForFile(file);
			if (ws == null) {
				throw new IllegalStateException("Not in a bnd workspace: " + file);
			}
			projects = new ArrayList<>(ws.getAllProjects());
		}

		List<String> cleaned = new ArrayList<>();
		List<String> errors = new ArrayList<>();
		for (Project p : projects) {
			p.clear();
			p.clean();
			if (p.isOk()) {
				cleaned.add(p.getName());
			} else {
				p.getErrors()
					.forEach(e -> errors.add(p.getName() + ": " + e));
			}
		}
		workspaceManager.refreshWorkspace(file);

		Map<String, Object> result = new HashMap<>();
		result.put("success", errors.isEmpty());
		result.put("cleanedProjects", cleaned);
		result.put("errors", errors);
		return result;
	}

	/**
	 * Argument: a file URI inside a project. Baselines every sub-bundle of
	 * the project against its -baseline repository the same way the CLI
	 * {@code baseline} command does, without touching the build output.
	 */
	private Object executeBaseline(List<Object> args) throws Exception {
		if (args == null || args.isEmpty() || args.get(0) == null) {
			throw new IllegalArgumentException("Missing project file URI");
		}
		File file = getFileFromUri(args.get(0)
			.toString());
		Project project = workspaceManager.getProjectForFile(file);
		if (project == null) {
			throw new IllegalStateException("Could not find project for: " + file);
		}

		List<Map<String, Object>> bundles = new ArrayList<>();
		List<String> errors = new ArrayList<>();
		boolean mismatch = false;
		try (ProjectBuilder parent = project.getBuilder(null)) {
			for (Builder b : parent.getSubBuilders()) {
				ProjectBuilder pb = (ProjectBuilder) b;
				Map<String, Object> entry = new LinkedHashMap<>();
				entry.put("bsn", pb.getBsn());
				bundles.add(entry);
				try (Jar older = pb.getBaselineJar()) {
					if (older == null) {
						entry.put("baselined", false);
						entry.put("reason", "No baseline JAR available; set " + aQute.bnd.osgi.Constants.BASELINE);
						continue;
					}
					// baseline here, not inside build()
					pb.setProperty(aQute.bnd.osgi.Constants.BASELINE, "");
					try (Jar newer = pb.build()) {
						DiffPluginImpl differ = new DiffPluginImpl();
						differ.setIgnore(new Parameters(pb.getProperty(aQute.bnd.osgi.Constants.DIFFIGNORE), pb));
						Instructions diffpackages = new Instructions(
							new Parameters(pb.getProperty(aQute.bnd.osgi.Constants.DIFFPACKAGES), pb));
						Baseline baseline = new Baseline(pb, differ);
						Set<Info> infos = baseline.baseline(newer, older, diffpackages);
						BundleInfo binfo = baseline.getBundleInfo();

						entry.put("baselined", true);
						entry.put("mismatch", binfo.mismatch);
						entry.put("newerVersion", str(binfo.newerVersion));
						entry.put("olderVersion", str(binfo.olderVersion));
						entry.put("suggestedVersion", str(binfo.suggestedVersion));
						entry.put("reason", binfo.reason);
						mismatch |= binfo.mismatch;

						List<Map<String, Object>> packages = new ArrayList<>();
						infos.stream()
							.sorted((x, y) -> x.packageName.compareTo(y.packageName))
							.forEach(info -> {
								Map<String, Object> pkg = new LinkedHashMap<>();
								pkg.put("name", info.packageName);
								pkg.put("delta", info.packageDiff.getDelta()
									.toString());
								pkg.put("mismatch", info.mismatch);
								pkg.put("newerVersion", str(info.newerVersion));
								pkg.put("olderVersion",
									Version.LOWEST.equals(info.olderVersion) ? null : str(info.olderVersion));
								pkg.put("suggestedVersion", str(info.suggestedVersion));
								pkg.put("suggestedIfProviders", str(info.suggestedIfProviders));
								pkg.put("reason", info.reason);
								pkg.put("warning", info.warning);
								packages.add(pkg);
							});
						entry.put("packages", packages);
					}
				}
				pb.getErrors()
					.forEach(e -> errors.add(pb.getBsn() + ": " + e));
			}
		}

		Map<String, Object> result = new HashMap<>();
		result.put("success", errors.isEmpty() && !mismatch);
		result.put("mismatch", mismatch);
		result.put("bundles", bundles);
		result.put("errors", errors);
		return result;
	}

	private static String str(Version v) {
		return v == null ? null : v.toString();
	}

	private Object executeMacroExpand(List<Object> args) {
		if (args == null || args.isEmpty()) {
			throw new IllegalArgumentException("Missing macro expression");
		}

		String expr = args.get(0)
			.toString();
		File contextFile = args.size() > 1 ? getFileFromUri(args.get(1)
			.toString()) : null;
		String expanded = workspaceManager.expandMacro(expr, contextFile);

		Map<String, Object> result = new HashMap<>();
		result.put("expression", expr);
		result.put("result", expanded);
		return result;
	}

	private Object executeRepoList(List<Object> args) {
		File contextFile = (args != null && !args.isEmpty()) ? getFileFromUri(args.get(0)
			.toString()) : null;
		List<RepositoryPlugin> repos = workspaceManager.getRepositories(contextFile);

		List<Map<String, Object>> repoList = new ArrayList<>();
		for (RepositoryPlugin r : repos) {
			Map<String, Object> entry = new HashMap<>();
			entry.put("name", r.getName());
			entry.put("location", r.getLocation());
			try {
				entry.put("bundles", r.list(null));
			} catch (Exception e) {
				entry.put("bundles", Collections.emptyList());
			}
			repoList.add(entry);
		}

		Map<String, Object> result = new HashMap<>();
		result.put("repositories", repoList);
		return result;
	}

	private Object executeJarPrint(List<Object> args) throws Exception {
		if (args == null || args.isEmpty()) {
			throw new IllegalArgumentException("Missing jar file path");
		}

		File jarFile = new File(args.get(0)
			.toString());
		if (!jarFile.isFile()) {
			throw new IllegalArgumentException("Jar file does not exist: " + jarFile);
		}

		try (Jar jar = new Jar(jarFile)) {
			Map<String, Object> result = new HashMap<>();
			if (jar.getManifest() != null) {
				Map<String, String> headers = new HashMap<>();
				jar.getManifest()
					.getMainAttributes()
					.forEach((k, v) -> headers.put(k.toString(), v.toString()));
				result.put("manifest", headers);
			}
			return result;
		}
	}

	/**
	 * Same report as the bndtools JAR editor Print page: all JarPrinter options.
	 */
	private Object executeJarPrintText(List<Object> args) throws Exception {
		if (args == null || args.size() != 1) {
			throw new IllegalArgumentException("Expected one jar print request.");
		}
		JsonObject request = new Gson().toJsonTree(args.get(0))
			.getAsJsonObject();
		JsonElement uri = request.get("uri");
		if (uri == null || !uri.isJsonPrimitive()) {
			throw new IllegalArgumentException("Missing jar file uri.");
		}
		File jarFile = new File(URI.create(uri.getAsString()));
		if (!jarFile.isFile()) {
			throw new IllegalArgumentException("Jar file does not exist: " + jarFile);
		}
		try (Jar jar = new Jar(jarFile); JarPrinter printer = new JarPrinter()) {
			printer.doPrint(jar, -1, false, false);
			return Map.of("text", printer.toString());
		}
	}

	@Override
	public void didChangeWatchedFiles(DidChangeWatchedFilesParams params) {
		workspaceManager.closeMissingWorkspaces();
		List<File> changed = new ArrayList<>();
		for (FileEvent event : params.getChanges()) {
			File file = getFileFromUri(event.getUri());
			if (file != null) {
				changed.add(file);
				// compiled classes cannot change the workspace configuration
				if (file.getName()
					.endsWith(".class")) {
					continue;
				}
				// a refresh does not notice files added to the workspace
				// configuration, for example in cnf/ext
				if (event.getType() != FileChangeType.Changed && workspaceManager.isWorkspaceConfiguration(file)) {
					workspaceManager.reloadWorkspace(file);
				} else {
					workspaceManager.refreshWorkspace(file);
				}
			}
		}
		BndAutoBuildService auto = autoBuildService;
		if (auto != null) {
			auto.filesChanged(changed);
		}
	}

	@Override
	public void didChangeConfiguration(DidChangeConfigurationParams params) {
		logger.debug("Workspace configuration changed: {}", params.getSettings());
		BndAutoBuildService auto = autoBuildService;
		if (auto == null || params.getSettings() == null) {
			return;
		}
		JsonElement enabled = new Gson().toJsonTree(params.getSettings());
		for (String key : new String[] {
			"bnd", "build", "auto"
		}) {
			enabled = enabled != null && enabled.isJsonObject() ? enabled.getAsJsonObject()
				.get(key) : null;
		}
		if (enabled != null && enabled.isJsonPrimitive() && enabled.getAsBoolean() != auto.isEnabled()) {
			auto.setEnabled(enabled.getAsBoolean());
		}
	}

	private static File getFileFromUri(String uriStr) {
		return BndWorkspaceManager.getFileFromUri(uriStr);
	}
}
