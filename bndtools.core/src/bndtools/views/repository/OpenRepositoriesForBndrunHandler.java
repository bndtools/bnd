package bndtools.views.repository;

import java.io.File;

import org.eclipse.core.commands.AbstractHandler;
import org.eclipse.core.commands.ExecutionEvent;
import org.eclipse.core.commands.ExecutionException;
import org.eclipse.core.resources.IFile;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.PartInitException;
import org.eclipse.ui.handlers.HandlerUtil;

public class OpenRepositoriesForBndrunHandler extends AbstractHandler {

	@Override
	public Object execute(ExecutionEvent event) throws ExecutionException {
		File file = null;
		if (HandlerUtil.getCurrentSelection(event) instanceof IStructuredSelection selection
			&& selection.getFirstElement() instanceof IFile ifile && ifile.getLocation() != null) {
			file = ifile.getLocation()
				.toFile();
		}
		if (!StandaloneBndrun.isBndrun(file)) {
			file = StandaloneBndrun.toFile(HandlerUtil.getActiveEditor(event));
		}
		if (!StandaloneBndrun.isBndrun(file)) {
			return null;
		}
		IWorkbenchPage page = HandlerUtil.getActiveWorkbenchWindow(event)
			.getActivePage();
		try {
			RepositoriesView.open(page, file);
		} catch (PartInitException e) {
			throw new ExecutionException("Cannot open the Repositories view", e);
		}
		return null;
	}
}
