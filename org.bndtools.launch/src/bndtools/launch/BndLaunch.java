package bndtools.launch;

import org.eclipse.debug.core.DebugException;
import org.eclipse.debug.core.ILaunchConfiguration;
import org.eclipse.debug.core.Launch;
import org.eclipse.debug.core.model.IProcess;

/**
 * Terminating a launch in debug mode terminates the debug target first, which
 * calls {@code vm.exit(1)} via JDWP and skips all shutdown hooks. Therefore ask
 * the processes for a graceful shutdown before the default termination.
 */
public class BndLaunch extends Launch {

	public BndLaunch(ILaunchConfiguration launchConfiguration, String mode) {
		super(launchConfiguration, mode, null);
	}

	@Override
	public void terminate() throws DebugException {
		shutdownGracefully();
		super.terminate();
	}

	/**
	 * Ask all processes of this launch to shut down normally and wait for
	 * them. Processes that do not terminate in time are left alone, so that
	 * the default (forced) termination can follow.
	 */
	public void shutdownGracefully() {
		for (IProcess process : getProcesses()) {
			if (process instanceof BndRuntimeProcess bndProcess) {
				bndProcess.shutdownGracefully();
			}
		}
	}
}
