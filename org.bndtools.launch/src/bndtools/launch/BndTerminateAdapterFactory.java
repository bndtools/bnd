package bndtools.launch;

import org.eclipse.core.runtime.IAdapterFactory;
import org.eclipse.debug.core.commands.ITerminateHandler;
import org.eclipse.debug.core.model.IDebugElement;
import org.eclipse.debug.internal.core.commands.CommandAdapterFactory;
import org.osgi.service.component.annotations.Component;

/**
 * Provides {@link BndTerminateCommand} for the Java debug elements of
 * {@link BndLaunch}es, registered via the
 * {@code org.eclipse.core.runtime.adapters} extension point (see plugin.xml of
 * bndtools.core). The component name has to match the {@code ExtensionFacade}
 * id used there.
 * <p>
 * For everything else the adapters of Eclipse are used, because the adapter
 * manager does not fall back to another factory if this one returns
 * {@code null}.
 */
@Component(service = IAdapterFactory.class)
public class BndTerminateAdapterFactory implements IAdapterFactory {

	private final ITerminateHandler	terminateHandler	= new BndTerminateCommand();
	private final IAdapterFactory	eclipseFactory		= new CommandAdapterFactory();

	@Override
	public <T> T getAdapter(Object adaptableObject, Class<T> adapterType) {
		if (adapterType == ITerminateHandler.class && adaptableObject instanceof IDebugElement element
			&& element.getLaunch() instanceof BndLaunch) {
			return adapterType.cast(terminateHandler);
		}
		return eclipseFactory.getAdapter(adaptableObject, adapterType);
	}

	@Override
	public Class<?>[] getAdapterList() {
		return eclipseFactory.getAdapterList();
	}
}
