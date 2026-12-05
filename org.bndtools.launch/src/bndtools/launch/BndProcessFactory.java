package bndtools.launch;

import java.util.Map;

import org.eclipse.debug.core.ILaunch;
import org.eclipse.debug.core.IProcessFactory;
import org.eclipse.debug.core.model.IProcess;
import org.osgi.service.component.annotations.Component;

import bndtools.preferences.BndPreferences;

/**
 * Registered via the {@code org.eclipse.debug.core.processFactories} extension
 * point (see plugin.xml of bndtools.core). The component name has to match the
 * id of that extension.
 */
@Component(service = IProcessFactory.class)
public class BndProcessFactory implements IProcessFactory {

	@Override
	public IProcess newProcess(ILaunch launch, Process process, String label, Map<String, String> attributes) {
		BndPreferences prefs = new BndPreferences();
		return new BndRuntimeProcess(launch, process, label, attributes, prefs.getLaunchShutdownTimeoutSeconds(),
			prefs.getLaunchShutdownMonitorTimeoutMillis());
	}
}
