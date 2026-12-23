package bndtools.core.test.ui.swtbot;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.IntStream;

import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.Tree;
import org.eclipse.swt.widgets.TreeItem;
import org.eclipse.swtbot.eclipse.finder.SWTWorkbenchBot;
import org.eclipse.swtbot.eclipse.finder.matchers.WidgetMatcherFactory;
import org.eclipse.swtbot.eclipse.finder.widgets.SWTBotView;
import org.eclipse.swtbot.swt.finder.finders.UIThreadRunnable;
import org.eclipse.swtbot.swt.finder.waits.DefaultCondition;
import org.eclipse.swtbot.swt.finder.widgets.SWTBotTable;
import org.eclipse.swtbot.swt.finder.widgets.SWTBotToolbarToggleButton;
import org.eclipse.ui.PlatformUI;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import aQute.bnd.exceptions.Exceptions;
import aQute.lib.io.IO;
import bndtools.central.Central;
import bndtools.core.test.utils.WorkbenchTest;
import bndtools.views.repository.StandaloneBndrun;

/**
 * Asserts that the Repositories view can be opened several times, once per
 * standalone {@code .bndrun}, next to the workspace instance and that each
 * instance only shows its own repositories.
 */
@WorkbenchTest("ui/swtbot/filter")
class StandaloneRepositoriesViewSwtbotTest extends AbstractFeatureSwtbotTest {

	static final String			VIEW_ID			= "bndtools.repositoriesView";
	static final String			STANDALONE_REPO	= "Standalone Fixture";
	static final String			WORKSPACE_REPO	= "Filter Fixture";
	static final List<String>	BUNDLES			= List.of("com.acme.RCPTools", "org.example.logging",
		"org.example.rcp.core", "org.example.rcp.ui", "org.example.util");

	@TempDir
	File						tmp;

	private final List<SWTBotView>	opened		= new ArrayList<>();

	@AfterEach
	void closeViews() {
		for (SWTBotView view : opened) {
			try {
				view.close();
			} catch (RuntimeException e) {
				// already closed
			}
		}
		opened.clear();
	}

	@Test
	void bndrunGetsItsOwnViewWithItsOwnRepositories() throws Exception {
		File bndrun = createBndrun("standalone.bndrun");

		SWTBotView workspaceView = openWorkspaceView();
		SWTBotView standaloneView = openStandaloneView(bndrun);

		assertThat(standaloneView.getTitle()).isEqualTo("Repositories: standalone.bndrun");
		waitForRepository(standaloneView, STANDALONE_REPO, BUNDLES);
		assertThat(repositoryNames(standaloneView)).doesNotContain(WORKSPACE_REPO);

		waitForRepository(workspaceView, WORKSPACE_REPO, BUNDLES);
		assertThat(repositoryNames(workspaceView)).doesNotContain(STANDALONE_REPO);
	}

	@Test
	void openingSameBndrunReusesTheView() throws Exception {
		File bndrun = createBndrun("reuse.bndrun");
		SWTBotView first = openStandaloneView(bndrun);
		waitForRepository(first, STANDALONE_REPO, BUNDLES);

		openStandaloneView(bndrun);

		assertThat(bot.views(WidgetMatcherFactory.withPartName("Repositories: reuse.bndrun")))
				.hasSize(1);
	}

	@Test
	void newViewShowsTheSameRepositoriesAndBothArePinned() throws Exception {
		File bndrun = createBndrun("copy.bndrun");
		SWTBotView original = openStandaloneView(bndrun);
		waitForRepository(original, STANDALONE_REPO, BUNDLES);

		SWTBotToolbarToggleButton pin = original.toolbarToggleButton(
			"Unpin: follow the active standalone .bndrun editor");
		assertThat(pin.isChecked()).as("view opened for a bndrun is pinned")
			.isTrue();

		original.toolbarButton("Open another Repositories view with the same repositories")
			.click();

		SWTWorkbenchBot workbenchBot = bot;
		bot.waitUntil(new DefaultCondition() {
			@Override
			public boolean test() {
				return workbenchBot.views(WidgetMatcherFactory.withPartName("Repositories: copy.bndrun"))
					.size() == 2;
			}

			@Override
			public String getFailureMessage() {
				return "Expected two Repositories views for copy.bndrun";
			}
		});
		for (SWTBotView view : bot.views(WidgetMatcherFactory.withPartName("Repositories: copy.bndrun"))) {
			opened.add(view);
			waitForRepository(view, STANDALONE_REPO, BUNDLES);
		}
	}

	@Test
	void unpinnedViewFollowsActiveStandaloneBndrunEditor() throws Exception {
		File first = createBndrun("first.bndrun");
		File second = createBndrun("second.bndrun");
		SWTBotView view = openStandaloneView(first);
		waitForRepository(view, STANDALONE_REPO, BUNDLES);

		view.toolbarToggleButton("Unpin: follow the active standalone .bndrun editor")
			.click();
		openEditor(second);

		waitForTitle("Repositories: second.bndrun");
		SWTBotView followed = bot.viewByTitle("Repositories: second.bndrun");
		opened.add(followed);
		waitForRepository(followed, STANDALONE_REPO, BUNDLES);
	}

	@Test
	void pinnedViewIgnoresEditorChanges() throws Exception {
		File first = createBndrun("kept.bndrun");
		File second = createBndrun("other.bndrun");
		SWTBotView view = openStandaloneView(first);
		waitForRepository(view, STANDALONE_REPO, BUNDLES);

		openEditor(second);
		bot.sleep(1000);

		assertThat(view.getTitle()).isEqualTo("Repositories: kept.bndrun");
		assertThat(bot.views(WidgetMatcherFactory.withPartName("Repositories: other.bndrun"))).isEmpty();
	}

	@Test
	void pinToggleReportsItsState() throws Exception {
		SWTBotView view = openStandaloneView(createBndrun("toggle.bndrun"));
		SWTBotToolbarToggleButton pin = view.toolbarToggleButton("Unpin: follow the active standalone .bndrun editor");
		assertThat(pin.isChecked()).isTrue();

		pin.click();

		SWTBotToolbarToggleButton unpinned = view.toolbarToggleButton("Pin: keep the current repositories");
		assertThat(unpinned.isChecked()).isFalse();
	}

	@Test
	void phasesTableShowsThePhasesOfTheBndrun() throws Exception {
		File bndrun = createBndrun("phases.bndrun");
		IO.store(IO.collect(bndrun)
			.replace("poll.time=-1", "poll.time=-1; tags=evaluation") + "-phases: runtime;tags=other\n", bndrun);
		SWTBotView view = openStandaloneView(bndrun);
		waitForRepository(view, STANDALONE_REPO, BUNDLES);

		SWTBotToolbarToggleButton phases = view
			.toolbarToggleButton("Show which repositories are used to build, test, resolve and run");
		phases.click();

		SWTBotTable table = view.bot()
			.table();
		assertThat(table.columns()).containsExactly("Repository", "Tags", "(build)", "(test)", "(resolve)", "runtime",
			"(sources)");
		int row = table.indexOf(STANDALONE_REPO, "Repository");
		assertThat(row).isNotNegative();
		assertThat(IntStream.range(1, table.columnCount())
			.mapToObj(column -> table.cell(row, column))).containsExactly("evaluation", "\u2713", "\u2713", "", "",
				"\u2713");

		phases.click();
		waitForRepository(view, STANDALONE_REPO, BUNDLES);
	}

	private void waitForTitle(String title) {
		SWTWorkbenchBot workbenchBot = bot;
		bot.waitUntil(new DefaultCondition() {
			@Override
			public boolean test() {
				return !workbenchBot.views(WidgetMatcherFactory.withPartName(title))
					.isEmpty();
			}

			@Override
			public String getFailureMessage() {
				return "No Repositories view titled '" + title + "'";
			}
		});
	}

	private static void openEditor(File file) {
		AtomicReference<Exception> failure = new AtomicReference<>();
		Display.getDefault()
			.syncExec(() -> {
				try {
					StandaloneBndrun.openEditor(PlatformUI.getWorkbench()
						.getActiveWorkbenchWindow()
						.getActivePage(), file);
				} catch (Exception e) {
					failure.set(e);
				}
			});
		if (failure.get() != null) {
			throw Exceptions.duck(failure.get());
		}
	}

	private File createBndrun(String name) throws Exception {
		File index = new File(Central.getWorkspace()
			.getBuildDir(), "filter-index.xml");
		assertThat(index).exists();
		File bndrun = new File(tmp, name);
		IO.store("""
			-standalone: true
			-plugin.standalone: aQute.bnd.repository.osgi.OSGiRepository; name="%s"; locations="%s"; poll.time=-1
			""".formatted(STANDALONE_REPO, index.toURI()), bndrun);
		return bndrun;
	}

	private SWTBotView openWorkspaceView() {
		show(null);
		SWTBotView view = bot.viewById(VIEW_ID);
		opened.add(view);
		return view;
	}

	private SWTBotView openStandaloneView(File bndrun) {
		show(bndrun);
		SWTBotView view = bot.viewByTitle("Repositories: " + bndrun.getName());
		opened.add(view);
		return view;
	}

	private static void show(File bndrun) {
		AtomicReference<Exception> failure = new AtomicReference<>();
		Display.getDefault()
			.syncExec(() -> {
				try {
					var page = PlatformUI.getWorkbench()
						.getActiveWorkbenchWindow()
						.getActivePage();
					if (bndrun == null) {
						page.showView(VIEW_ID);
					} else {
						StandaloneBndrun.showView(page, bndrun);
					}
				} catch (Exception e) {
					failure.set(e);
				}
			});
		if (failure.get() != null) {
			throw Exceptions.duck(failure.get());
		}
	}

	private static List<String> repositoryNames(SWTBotView view) {
		Tree tree = view.bot()
			.tree().widget;
		return UIThreadRunnable.syncExec(() -> {
			List<String> names = new ArrayList<>();
			for (TreeItem item : tree.getItems()) {
				String text = item.getText();
				names.add(text.contains(" ") && text.indexOf(" [") > 0 ? text.substring(0, text.indexOf(" [")) : text);
			}
			return names;
		});
	}

	private void waitForRepository(SWTBotView view, String repo, List<String> expectedBundles) {
		Tree tree = view.bot()
			.tree().widget;
		AtomicReference<String> state = new AtomicReference<>("not read");
		bot.waitUntil(new DefaultCondition() {
			@Override
			public boolean test() {
				return UIThreadRunnable.syncExec(() -> {
					TreeItem root = null;
					for (TreeItem item : tree.getItems()) {
						if (item.getText()
							.startsWith(repo)) {
							root = item;
						}
					}
					if (root == null) {
						state.set(repo + " root not shown");
						return false;
					}
					root.setExpanded(true);
					List<String> ids = new ArrayList<>();
					for (TreeItem child : root.getItems()) {
						String id = repositoryIdentity(child.getData());
						if (id != null) {
							ids.add(id);
						}
					}
					state.set("bundles=" + ids);
					return ids.containsAll(expectedBundles);
				});
			}

			@Override
			public String getFailureMessage() {
				return view.getTitle() + ": expected " + repo + " with " + expectedBundles + " but " + state.get();
			}
		}, 30_000, 100);
	}
}
