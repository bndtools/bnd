package aQute.bnd.main;

import java.io.File;
import java.io.OutputStream;
import java.io.PrintStream;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import aQute.bnd.build.Project;
import aQute.bnd.build.Workspace;
import aQute.bnd.main.DiagnoseCommand.UnreferencedBundlesOptions;
import aQute.bnd.main.bnd.HandledProjectWorkspaceOptions;
import aQute.lib.json.JSONCodec;
import aQute.libg.glob.Glob;
import aQute.service.reporter.Reporter;
import biz.aQute.resolve.analysis.BndRunAnalyzer;

/**
 * {@code bnd diagnose unreferencedbundles}: lists the bundles in the
 * repositories of the workspace which are not referenced by any
 * {@code .bndrun} file or project of the workspace. See
 * {@link BndRunAnalyzer}.
 */
class UnreferencedBundlesAnalysis {

	/**
	 * The result of the analysis.
	 */
	static class Result {
		/** Repository name -> unreferenced Bundle-SymbolicNames */
		final Map<String, List<String>>	unreferenced	= new TreeMap<>();
		/** Analyzed inputs, relative to the workspace */
		final List<String>				inputs			= new ArrayList<>();
		/** Skipped inputs, with the reason */
		final List<String>				skipped			= new ArrayList<>();
		/** Errors in single inputs, which did not abort the analysis */
		final List<String>				errors			= new ArrayList<>();

		/**
		 * @return the JSON representation. The keys are the JSON contract of
		 *         {@code --json}.
		 */
		Map<String, Object> toJson() {
			Map<String, Object> json = new LinkedHashMap<>();
			json.put("unreferenced", unreferenced);
			json.put("inputs", inputs);
			json.put("skipped", skipped);
			json.put("errors", errors);
			return json;
		}

		int unreferencedCount() {
			return unreferenced.values()
				.stream()
				.mapToInt(List::size)
				.sum();
		}
	}

	private final bnd							bnd;
	private final UnreferencedBundlesOptions	options;

	UnreferencedBundlesAnalysis(bnd bnd, UnreferencedBundlesOptions options) {
		this.bnd = bnd;
		this.options = options;
	}

	/**
	 * Run the analysis, print the result and report a failure if requested
	 * with {@code --fail}.
	 */
	void run(Reporter reporter) throws Exception {
		HandledProjectWorkspaceOptions hwpo = bnd.handleOptions(options, aQute.bnd.main.bnd.BNDRUN_ALL);
		Workspace ws = hwpo.workspace();
		if (ws == null || ws.isDefaultWorkspace()) {
			reporter.error("Not in a workspace");
			return;
		}

		Result result = analyze(ws, hwpo.files());

		if (DiagnoseCommand.Format.json == options.format(DiagnoseCommand.Format.text)) {
			printJson(result, bnd.out);
		} else {
			printText(result, bnd.out, options.verbose());
		}

		for (String error : result.errors) {
			reporter.warning("%s", error);
		}

		if (options.fail()) {
			int count = result.unreferencedCount();
			if (count > 0 || !result.errors.isEmpty()) {
				reporter.error("%s unreferenced bundle(s), %s error(s)", count, result.errors.size());
			}
		}
	}

	Result analyze(Workspace ws, List<File> files) throws Exception {
		List<Path> excludedDirs = excludedDirs(ws);
		List<File> bndruns = new ArrayList<>();
		for (File f : files) {
			Path path = f.toPath()
				.toAbsolutePath()
				.normalize();
			if (excludedDirs.stream()
				.noneMatch(path::startsWith)) {
				bndruns.add(f);
			}
		}

		BndRunAnalyzer.Result analyzed = new BndRunAnalyzer().analyze(ws, bndruns,
			BndRunAnalyzer.listRepositories(ws));

		Result result = new Result();
		analyzed.bndruns()
			.forEach(f -> result.inputs.add(relative(ws, f)));
		ws.getAllProjects()
			.forEach(p -> result.inputs.add(relative(ws, p.getPropertiesFile())));
		analyzed.skipped()
			.forEach(f -> result.skipped.add(relative(ws, f) + " (standalone)"));
		result.errors.addAll(analyzed.errors());

		List<Glob> ignores = new ArrayList<>();
		if (options.ignore() != null) {
			for (String ignore : options.ignore()) {
				ignores.add(new Glob(ignore));
			}
		}

		for (Map.Entry<String, Collection<String>> entry : analyzed.bsnsPerRepo()
			.entrySet()) {
			List<String> bsns = new ArrayList<>();
			for (String bsn : entry.getValue()) {
				if (ignores.stream()
					.noneMatch(g -> g.matches(bsn))) {
					bsns.add(bsn);
				}
			}
			if (!bsns.isEmpty()) {
				result.unreferenced.put(entry.getKey(), bsns);
			}
		}
		return result;
	}

	static void printJson(Result result, PrintStream out) throws Exception {
		new JSONCodec().enc()
			.indent("  ")
			.to((OutputStream) out)
			.put(result.toJson())
			.flush();
		out.println();
	}

	static void printText(Result result, PrintStream out, boolean verbose) {
		if (verbose) {
			out.println("Analyzed inputs:");
			result.inputs.forEach(i -> out.println("  " + i));
			if (!result.skipped.isEmpty()) {
				out.println("Skipped inputs:");
				result.skipped.forEach(i -> out.println("  " + i));
			}
			out.println();
		}

		result.unreferenced.forEach((repo, bsns) -> {
			out.printf("%s (%d):%n", repo, bsns.size());
			bsns.forEach(bsn -> out.println("  " + bsn));
		});

		if (!result.errors.isEmpty()) {
			out.println("Errors:");
			result.errors.forEach(e -> out.println("  " + e));
		}

		out.printf("%d unreferenced bundle(s), %d input(s) analyzed, %d skipped, %d error(s)%n",
			result.unreferencedCount(), result.inputs.size(), result.skipped.size(), result.errors.size());
	}

	/**
	 * The folders whose files are not sources and therefore not analyzed: the
	 * build output folders of each project ({@code target-dir}, {@code bin},
	 * {@code testbin}, as configured for the project) and the cache folder of
	 * the workspace, which holds cached resolutions as bndrun files. The cache
	 * folder of every bnd version is excluded, not only the current one.
	 */
	static List<Path> excludedDirs(Workspace ws) throws Exception {
		List<File> dirs = new ArrayList<>();
		for (Project p : ws.getAllProjects()) {
			dirs.add(p.getTargetDir());
			dirs.add(p.getSrcOutput());
			dirs.add(p.getTestOutput());
		}
		// Workspace.CACHEDIR is cache/<bnd version>
		dirs.add(new File(ws.getBuildDir(), Workspace.CACHEDIR).getParentFile());

		List<Path> result = new ArrayList<>();
		for (File dir : dirs) {
			if (dir != null) {
				result.add(dir.toPath()
					.toAbsolutePath()
					.normalize());
			}
		}
		return result;
	}

	static String relative(Workspace ws, File file) {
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
}
