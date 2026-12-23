package bndtools.views.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import aQute.bnd.build.RepositoryPhases;
import aQute.bnd.osgi.Constants;
import aQute.bnd.osgi.Processor;
import aQute.bnd.service.RepositoryPlugin;
import aQute.lib.deployer.FileRepo;
import bndtools.views.repository.RepositoryPhasesTable.Content;
import bndtools.views.repository.RepositoryPhasesTable.Content.Row;

class RepositoryPhasesTableTest {

	private static RepositoryPlugin repository(String name, String tags) {
		FileRepo repository = new FileRepo();
		repository.setProperties(Map.of(FileRepo.LOCATION, "generated/tmp/" + name, FileRepo.NAME, name, FileRepo.TAGS,
			tags));
		return repository;
	}

	@Test
	void showsDefinedAndDefaultPhases() throws Exception {
		List<RepositoryPlugin> repositories = List.of(repository("plain", ""), repository("one", "one"),
			repository("two", "two,x"));

		try (Processor properties = new Processor()) {
			properties.setProperty(Constants.PHASES, "build;tags=one, mine;tags='two'");
			Content content = Content.of(RepositoryPhases.of(properties), repositories);

			assertThat(content.phases()).containsExactly("build", "test", "resolve", "runtime", "sources", "mine");
			assertThat(content.defined()).containsExactly("build", "mine");
			assertThat(content.rows()).containsExactly( //
				new Row("plain", "", Set.of("build", "test", "resolve", "runtime", "sources", "mine")),
				new Row("one", "one", Set.of("build", "test", "runtime", "sources")),
				new Row("two", "two,x", Set.of("runtime", "sources", "mine")));
		}
	}
}
