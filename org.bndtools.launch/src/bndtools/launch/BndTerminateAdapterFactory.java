package bndtools.launch;

import org.eclipse.core.runtime.IAdapterFactory;
import org.eclipse.debug.core.commands.ITerminateHandler;
import org.eclipse.debug.core.model.ITerminate;
import org.osgi.service.component.annotations.Component;

/**
 * Provides {@link BndTerminateCommand} for the Java debug elements, registered
 * via the {@code org.eclipse.core.runtime.adapters} extension point (see
 * plugin.xml of bndtools.core). The component name has to match the
 * {@code ExtensionFacade} id used there.
 */
@Component(service = IAdapterFactory.class)
public class BndTerminateAdapterFactory implements IAdapterFactory {

	private final ITerminateHandler terminateHandler = new BndTerminateCommand();

	@Override
	public <T> T getAdapter(Object adaptableObject, Class<T> adapterType) {
		if (adapterType == ITerminateHandler.class && adaptableObject instanceof ITerminate) {
			return adapterType.cast(terminateHandler);
		}
		return null;
	}

	@Override
	public Class<?>[] getAdapterList() {
		return new Class<?>[] {
			ITerminateHandler.class
		};
	}
}
