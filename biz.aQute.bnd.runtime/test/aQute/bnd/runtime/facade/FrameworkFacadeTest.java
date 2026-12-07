package aQute.bnd.runtime.facade;

import static org.assertj.core.api.Assertions.assertThat;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import org.junit.jupiter.api.Test;
import org.osgi.framework.Bundle;
import org.osgi.framework.BundleContext;
import org.osgi.framework.ServiceRegistration;
import org.osgi.framework.hooks.service.ListenerHook;
import org.osgi.framework.hooks.service.ListenerHook.ListenerInfo;

import aQute.launchpad.Launchpad;
import aQute.launchpad.LaunchpadBuilder;

public class FrameworkFacadeTest {
	static final String org_apache_felix_framework = "org.apache.felix.framework;version='[6.0.5,6.0.6)'";

	@Test
	public void testListenerHookDoesNotSynchronizeOnArgumentCollection() throws Exception {
		try (Launchpad fw = new LaunchpadBuilder().runfw(org_apache_felix_framework)
			.create()) {
			BundleContext bundleContext = fw.getBundleContext();
			FrameworkFacade facade = new FrameworkFacade(bundleContext);
			try {
				ListenerHook hook = getListenerHook(facade, bundleContext);
				Collection<ListenerInfo> infos = new ArrayList<>();
				infos.add(new TestListenerInfo(bundleContext));

				assertNotBlockedByCollectionMonitor(infos, () -> hook.added(infos));
				assertNotBlockedByCollectionMonitor(infos, () -> hook.removed(infos));
			} finally {
				facade.close();
			}
		}
	}

	@Test
	@SuppressWarnings("unchecked")
	public void testGetServiceListenersReturnsDefensiveCopy() throws Exception {
		try (Launchpad fw = new LaunchpadBuilder().runfw(org_apache_felix_framework)
			.create()) {
			BundleContext bundleContext = fw.getBundleContext();
			FrameworkFacade facade = new FrameworkFacade(bundleContext);
			try {
				ListenerHook hook = getListenerHook(facade, bundleContext);
				Bundle bundle = bundleContext.getBundle();
				Collection<ListenerInfo> infos = List.of(new TestListenerInfo(bundleContext));

				hook.added(infos);

				Method getServiceListeners = FrameworkFacade.class.getDeclaredMethod("getServiceListeners", Bundle.class);
				getServiceListeners.setAccessible(true);

				List<ListenerInfo> snapshot = (List<ListenerInfo>) getServiceListeners.invoke(facade, bundle);
				int size = snapshot.size();
				assertThat(size).isGreaterThan(0);
				snapshot.clear();

				List<ListenerInfo> secondSnapshot = (List<ListenerInfo>) getServiceListeners.invoke(facade, bundle);
				assertThat(secondSnapshot).hasSize(size);
			} finally {
				facade.close();
			}
		}
	}

	private void assertNotBlockedByCollectionMonitor(Collection<ListenerInfo> infos, Runnable action) throws Exception {
		CountDownLatch started = new CountDownLatch(1);
		AtomicReference<Throwable> failure = new AtomicReference<>();
		Thread thread = new Thread(() -> {
			started.countDown();
			try {
				action.run();
			} catch (Throwable t) {
				failure.set(t);
			}
		});

		synchronized (infos) {
			thread.start();
			assertThat(started.await(1, TimeUnit.SECONDS)).isTrue();
			thread.join(500);
			assertThat(thread.isAlive()).as("listener hook should not block on argument collection monitor")
				.isFalse();
		}

		thread.join(1000);
		assertThat(failure.get()).isNull();
	}

	@SuppressWarnings("unchecked")
	private ListenerHook getListenerHook(FrameworkFacade facade, BundleContext bundleContext) throws Exception {
		Field field = FrameworkFacade.class.getDeclaredField("listenerHook");
		field.setAccessible(true);
		ServiceRegistration<ListenerHook> registration = (ServiceRegistration<ListenerHook>) field.get(facade);
		return bundleContext.getService(registration.getReference());
	}

	private static class TestListenerInfo implements ListenerInfo {
		private final BundleContext bundleContext;

		TestListenerInfo(BundleContext bundleContext) {
			this.bundleContext = bundleContext;
		}

		@Override
		public BundleContext getBundleContext() {
			return bundleContext;
		}

		@Override
		public String getFilter() {
			return null;
		}

		@Override
		public boolean isRemoved() {
			return false;
		}
	}
}
