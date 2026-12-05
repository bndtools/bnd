package bndtools.launch;

import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import org.eclipse.core.runtime.CoreException;
import org.eclipse.debug.core.DebugException;
import org.eclipse.debug.core.DebugPlugin;
import org.eclipse.debug.core.ILaunch;
import org.eclipse.debug.core.ILaunchConfiguration;
import org.eclipse.debug.core.model.RuntimeProcess;

/**
 * A {@link RuntimeProcess} that first asks the launched OSGi framework to shut
 * down normally (SIGTERM on Linux/macOS), so that the bnd shutdown hook
 * ({@code -runshutdownhook}) runs and the console output stays visible. Only if
 * the process does not exit in time, the default forced termination is used.
 */
public class BndRuntimeProcess extends RuntimeProcess {

	private final long	shutdownTimeoutSeconds;
	private final long	monitorTimeoutMillis;

	/**
	 * @param shutdownTimeoutSeconds how long to wait for the process to exit
	 *            after the termination request, before it is forced
	 * @param monitorTimeoutMillis how long to wait until Eclipse has processed
	 *            the exit of the process
	 */
	public BndRuntimeProcess(ILaunch launch, Process process, String name, Map<String, String> attributes,
		long shutdownTimeoutSeconds, long monitorTimeoutMillis) {
		super(launch, process, name, attributes);
		this.shutdownTimeoutSeconds = shutdownTimeoutSeconds;
		this.monitorTimeoutMillis = monitorTimeoutMillis;
	}

	@Override
	public void terminate() throws DebugException {
		if (!shutdownGracefully()) {
			super.terminate();
		}
	}

	/**
	 * Request a normal termination of the process and wait for it to exit.
	 *
	 * @return {@code true} if the process has terminated, {@code false} if
	 *         graceful termination is not supported or did not complete in
	 *         time, so that the caller should force the termination.
	 */
	public boolean shutdownGracefully() {
		Process process = getSystemProcess();
		if (process == null) {
			return isTerminated();
		}
		if (!process.supportsNormalTermination()) {
			return false;
		}
		try {
			// a snapshot, taken before the process exits
			List<ProcessHandle> descendants = getDescendants(process);
			// Do not use Process.destroy(): it also closes the streams, which
			// loses the output written by the shutdown hooks.
			if (!process.toHandle()
				.destroy() && process.isAlive()) {
				// the request could not be sent, waiting would be pointless
				return false;
			}
			if (!process.waitFor(shutdownTimeoutSeconds, TimeUnit.SECONDS)) {
				return false;
			}
			// Let the process monitor of RuntimeProcess fire the termination
			// events and close the streams after the pending output was read.
			long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(monitorTimeoutMillis);
			while (!isTerminated() && System.nanoTime() < deadline) {
				Thread.sleep(50);
			}
			// like RuntimeProcess.terminate(): do not leave orphans behind
			descendants.forEach(ProcessHandle::destroy);
			return isTerminated();
		} catch (UnsupportedOperationException e) {
			return false;
		} catch (InterruptedException e) {
			Thread.currentThread()
				.interrupt();
			return false;
		}
	}

	/**
	 * The descendants of the process, unless the launch configuration disables
	 * terminating them (same as {@link RuntimeProcess#terminate()}).
	 */
	private List<ProcessHandle> getDescendants(Process process) {
		try {
			ILaunchConfiguration config = getLaunch().getLaunchConfiguration();
			if (config != null && !config.getAttribute(DebugPlugin.ATTR_TERMINATE_DESCENDANTS, true)) {
				return List.of();
			}
			return process.descendants()
				.toList();
		} catch (CoreException | UnsupportedOperationException e) {
			return List.of();
		}
	}
}
