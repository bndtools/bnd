package bndtools.editor.project;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.osgi.service.repository.Repository;

import aQute.bnd.build.Workspace;
import aQute.bnd.build.model.BndEditModel;
import aQute.bnd.osgi.Constants;
import aQute.bnd.osgi.Processor;
import aQute.bnd.osgi.repository.ResourcesRepository;
import aQute.bnd.service.tags.Tags;
import aQute.bnd.test.jupiter.InjectTemporaryDirectory;
import aQute.lib.io.IO;

class RepositoriesEditModelTest {

	static class TaggedRepository extends ResourcesRepository {
		final String name;

		TaggedRepository(String name, String... tags) {
			this.name = name;
			setTags(Tags.of(tags));
		}

		@Override
		public String toString() {
			return name;
		}
	}

	@InjectTemporaryDirectory
	File				tmp;

	private Workspace	workspace;

	@BeforeEach
	void before() throws Exception {
		IO.mkdirs(new File(tmp, "cnf"));
		IO.store("", new File(tmp, "cnf/build.bnd"));
		workspace = new Workspace(tmp);
		workspace.addBasicPlugin(new TaggedRepository("plain"));
		workspace.addBasicPlugin(new TaggedRepository("resolve", "resolve"));
		workspace.addBasicPlugin(new TaggedRepository("eval", "evaluation"));
	}

	@AfterEach
	void after() throws Exception {
		workspace.close();
	}

	private static List<String> names(BndEditModel model) {
		return new RepositoriesEditModel(model).getOrdered()
			.stream()
			.filter(TaggedRepository.class::isInstance)
			.map(Repository::toString)
			.toList();
	}

	@Test
	void usesTheResolvePhase() throws Exception {
		BndEditModel model = new BndEditModel(workspace);
		assertThat(names(model)).containsExactlyInAnyOrder("plain", "resolve");

		// not saved yet
		model.setGenericString(Constants.PHASES, "resolve;tags=evaluation");
		assertThat(names(model)).containsExactlyInAnyOrder("plain", "eval");

		// inherited
		workspace.setProperty(Constants.PHASES, "resolve;tags='evaluation,resolve'");
		assertThat(names(new BndEditModel(workspace, new Processor(workspace)))).containsExactlyInAnyOrder("plain", "resolve", "eval");
	}

	@Test
	void loadingTheModelReportsPhases() throws Exception {
		BndEditModel model = new BndEditModel(workspace);
		List<Object> events = new ArrayList<>();
		model.addPropertyChangeListener(Constants.PHASES, events::add);
		model.loadFrom("-phases: resolve;tags=evaluation\n");
		assertThat(events).hasSize(1);
		assertThat(names(model)).containsExactlyInAnyOrder("plain", "eval");
	}
}
