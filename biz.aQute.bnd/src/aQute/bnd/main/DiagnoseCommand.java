package aQute.bnd.main;

import aQute.bnd.main.bnd.ProjectWorkspaceOptions;
import aQute.bnd.osgi.Processor;
import aQute.lib.getopt.Arguments;
import aQute.lib.getopt.Description;
import aQute.lib.getopt.Options;

/**
 * Diagnoses of a bnd workspace which look for anomalies, bad practices or
 * optimization potential. Each check is a sub command, e.g.
 * {@code bnd diagnose unreferencedbundles}.
 * <p>
 * This class only routes the sub commands: each {@code _<name>} method
 * declares the options of a check (getopt needs them for parsing, help and
 * the generated docs) and delegates to the class implementing the check.
 * <p>
 * The class and its sub command methods must be public for getopt; everything
 * else is package private and not meant to be used outside of the bnd CLI.
 */
@Description("Diagnose a bnd workspace or its projects: find anomalies, bad practices or optimization potential")
public class DiagnoseCommand extends Processor {

	public enum Format {
		text,
		json
	}

	@Description("Diagnose a bnd workspace or its projects: find anomalies, bad practices or optimization potential")
	interface DiagnoseOptions extends Options {}

	private final bnd bnd;

	DiagnoseCommand(bnd bnd) {
		super(bnd);
		this.bnd = bnd;
		getSettings(bnd);
	}

	@Description("List bundles in the repositories of the workspace which are not referenced by any .bndrun file (-runfw, -runbundles, -runpath) or project (-buildpath, -testpath, -runpath, ${repo;...}) of the workspace. "
		+ "Without arguments all **/*.bndrun files of the workspace (or project) are analyzed. The build output folders of the projects (target-dir, bin, testbin) and the workspace cache are excluded.")
	@Arguments(arg = {
		"[bndrun-glob...]"
	})
	interface UnreferencedBundlesOptions extends ProjectWorkspaceOptions {
		@Description("Output format: text (default) or json")
		Format format(Format deflt);

		@Description("Fail (non-zero exit code) if there are unreferenced bundles or errors while analyzing")
		boolean fail();

		@Description("Ignore bundles whose Bundle-SymbolicName matches the glob. Can be repeated.")
		String[] ignore();
	}

	@Description("List bundles in the repositories of the workspace which are not referenced by any .bndrun file or project of the workspace")
	public void _unreferencedbundles(UnreferencedBundlesOptions options) throws Exception {
		new UnreferencedBundlesAnalysis(bnd, options).run(this);
	}
}
