package bndtools.views.repository;

import java.io.File;
import java.net.URI;

import org.eclipse.core.resources.IFile;
import org.eclipse.core.filesystem.EFS;
import org.eclipse.core.runtime.IPath;
import org.eclipse.ui.IEditorInput;
import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.IFileEditorInput;
import org.eclipse.ui.IURIEditorInput;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.PartInitException;
import org.eclipse.ui.ide.IDE;

import aQute.bnd.build.Run;
import aQute.bnd.build.Workspace;
import aQute.bnd.osgi.Constants;
import aQute.bnd.osgi.Processor;
import aQute.lib.io.IO;

/**
 * Helpers to show the repositories of a {@code .bndrun} file that is not part
 * of a bnd workspace (or that uses {@code -standalone}).
 */
public final class StandaloneBndrun {

	private StandaloneBndrun() {}

	public static boolean isBndrun(File file) {
		return file != null && file.isFile() && file.getName()
			.endsWith(".bndrun");
	}

	/**
	 * A bndrun is standalone when it has a {@code -standalone} header or no
	 * enclosing bnd workspace ({@code cnf} directory).
	 */
	public static boolean isStandalone(File file) {
		if (!isBndrun(file)) {
			return false;
		}
		try (Processor p = new Processor()) {
			p.setProperties(file);
			if (p.getProperty(Constants.STANDALONE) != null) {
				return true;
			}
		} catch (Exception e) {
			return false;
		}
		for (File dir = file.getAbsoluteFile()
			.getParentFile(); dir != null; dir = dir.getParentFile()) {
			if (new File(dir, Workspace.CNFDIR).isDirectory()) {
				return false;
			}
		}
		return true;
	}

	public static Workspace open(File file) throws Exception {
		return Run.createRun(null, file)
			.getWorkspace();
	}

	/** Open a bndrun file that may live outside the Eclipse workspace. */
	public static void openEditor(IWorkbenchPage page, File file) throws Exception {
		IDE.openEditorOnFileStore(page, EFS.getStore(file.toURI()));
	}

	/** Open (or reuse) the pinned Repositories view for a standalone bndrun. */
	public static void showView(IWorkbenchPage page, File file) throws PartInitException {
		RepositoriesView.open(page, file);
	}

	public static File toFile(IEditorPart editor) {
		if (editor == null) {
			return null;
		}
		IEditorInput input = editor.getEditorInput();
		if (input instanceof IFileEditorInput fei) {
			IFile f = fei.getFile();
			IPath location = f.getLocation();
			return location != null ? location.toFile() : null;
		}
		if (input instanceof IURIEditorInput uei) {
			URI uri = uei.getURI();
			if (uri != null && "file".equalsIgnoreCase(uri.getScheme())) {
				return IO.getFile(uri.getPath());
			}
		}
		return null;
	}
}
