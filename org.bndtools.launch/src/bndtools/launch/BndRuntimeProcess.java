package bndtools.launch;

import java.util.Map;
import java.util.concurrent.TimeUnit;

import org.eclipse.debug.core.DebugException;
import org.eclipse.debug.core.ILaunch;
import org.eclipse.debug.core.model.RuntimeProcess;

/**
 * A {@link RuntimeProcess} that first asks the launched OSGi framework to shut
 * down normally (SIGTERM on Linux/macOS), so that the bnd shutdown hook
 * ({@code -runshutdownhook}) runs and the console output stays visible. Only if
 * the process does not exit in time, the default forced termination is used.
 */
public class BndRuntimeProcess extends RuntimeProcess {

	private static final long	SHUTDOWN_TIMEOUT_SECONDS	= 10;
	private static final long	MONITOR_TIMEOUT_MILLIS		= 2_000;

	public BndRuntimeProcess(ILaunch launch, Process process, String name, Map<String, String> attributes) {
		super(launch, process, name, attributes);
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
			// Do not use Process.destroy(): it also closes the streams, which
			// loses the output written by the shutdown hooks.
			process.toHandle()
				.destroy();
			if (!process.waitFor(SHUTDOWN_TIMEOUT_SECONDS, TimeUnit.SECONDS)) {
				return false;
			}
			// Let the process monitor of RuntimeProcess fire the termination
			// events and close the streams after the pending output was read.
			long deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(MONITOR_TIMEOUT_MILLIS);
			while (!isTerminated() && System.nanoTime() < deadline) {
				Thread.sleep(50);
			}
			return isTerminated();
		} catch (UnsupportedOperationException e) {
			return false;
		} catch (InterruptedException e) {
			Thread.currentThread()
				.interrupt();
			return false;
		}
	}
}
