package bndtools.launch;

import org.eclipse.core.runtime.CoreException;
import org.eclipse.debug.core.model.IDebugElement;
import org.eclipse.debug.internal.core.commands.TerminateCommand;

/**
 * The default terminate command of the debug view calls
 * {@code terminate()} on the selected element, e.g. a thread or debug target.
 * In debug mode this ends up in {@code vm.exit(1)}, which skips the shutdown
 * hooks. So for bnd launches shut down gracefully first. Everything else
 * behaves like the default command.
 */
public class BndTerminateCommand extends TerminateCommand {

	@Override
	protected void execute(Object target) throws CoreException {
		if (target instanceof IDebugElement element && element.getLaunch() instanceof BndLaunch launch) {
			launch.shutdownGracefully();
		}
		super.execute(target);
	}
}
