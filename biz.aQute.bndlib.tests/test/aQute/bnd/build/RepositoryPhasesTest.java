package aQute.bnd.build;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;

import org.junit.jupiter.api.Test;

import aQute.bnd.osgi.Constants;
import aQute.bnd.osgi.Processor;
import aQute.bnd.service.tags.Tagged;
import aQute.bnd.service.tags.Tags;

public class RepositoryPhasesTest {

	record Repo(String name, Tags getTags) implements Tagged {
		static Repo of(String name, String... tags) {
			return new Repo(name, Tags.of(tags));
		}

		@Override
		public String toString() {
			return name;
		}
	}

	static final Repo			PLAIN	= Repo.of("plain");
	static final Repo			R437	= Repo.of("r437", "compile_ecl_4.37", "stable");
	static final Repo			R438	= Repo.of("r438", "compile_ecl_4.38");
	static final Repo			RESOLVE	= Repo.of("resolve", "resolve");
	static final Repo			EMPTY	= Repo.of("empty", Tagged.EMPTY_TAGS);
	static final Object			OTHER	= "not tagged";
	static final List<Object>	ALL		= List.of(R438, PLAIN, R437, OTHER, RESOLVE, EMPTY);

	private static List<Object> filter(Processor properties, String phase) {
		List<Object> result = RepositoryPhases.of(properties)
			.filter(phase, ALL);
		assertThat(properties.getErrors()).isEmpty();
		assertThat(properties.getWarnings()).isEmpty();
		return result;
	}

	private static Processor phases(String value) {
		Processor processor = new Processor();
		processor.setProperty(Constants.PHASES, value);
		return processor;
	}

	@Test
	public void testWithoutInstruction() {
		Processor none = new Processor();
		assertThat(filter(none, "build")).isEqualTo(ALL);
		assertThat(filter(none, "test")).isEqualTo(ALL);
		assertThat(filter(none, "runtime")).isEqualTo(ALL);
		assertThat(filter(none, "sources")).isEqualTo(ALL);
		assertThat(filter(none, "other")).isEqualTo(ALL);
		assertThat(filter(none, "resolve")).containsExactly(PLAIN, OTHER, RESOLVE);
		assertThat(RepositoryPhases.of(none)
			.getDefined()).isEmpty();
	}

	@Test
	public void testEmptyInstructionIsNoInstruction() {
		Processor empty = phases("");
		assertThat(filter(empty, "build")).isEqualTo(ALL);
		assertThat(filter(empty, "resolve")).containsExactly(PLAIN, OTHER, RESOLVE);
	}

	@Test
	public void testBuildIsFallbackForTestOnly() {
		Processor build = phases("build;tags=compile_ecl_4.37");
		assertThat(filter(build, "build")).containsExactly(PLAIN, R437, OTHER);
		assertThat(filter(build, "test")).containsExactly(PLAIN, R437, OTHER);
		assertThat(filter(build, "runtime")).isEqualTo(ALL);
		assertThat(filter(build, "sources")).isEqualTo(ALL);
		assertThat(filter(build, "resolve")).containsExactly(PLAIN, OTHER, RESOLVE);

		Processor test = phases("build;tags=compile_ecl_4.37,test;tags=compile_ecl_4.38");
		assertThat(filter(test, "build")).containsExactly(PLAIN, R437, OTHER);
		assertThat(filter(test, "test")).containsExactly(R438, PLAIN, OTHER);
	}

	@Test
	public void testResolveReplacesTheImplicitTag() {
		Processor resolve = phases("resolve;tags='compile_ecl_4.38'");
		assertThat(filter(resolve, "resolve")).containsExactly(R438, PLAIN, OTHER);
		assertThat(filter(phases("resolve;tags='compile_ecl_4.38,resolve'"), "resolve")).containsExactly(R438, PLAIN,
			OTHER, RESOLVE);
		assertThat(RepositoryPhases.of(resolve)
			.getDefined()).containsExactly("resolve");
	}

	@Test
	public void testNoTagsSelectsUntaggedOnly() {
		assertThat(filter(phases("build;tags=''"), "build")).containsExactly(PLAIN, OTHER);
		assertThat(filter(phases("build;tags=' , '"), "build")).containsExactly(PLAIN, OTHER);
		assertThat(filter(phases("build"), "build")).containsExactly(PLAIN, OTHER);
	}

	@Test
	public void testGlobsAndWhitespace() {
		assertThat(filter(phases("build;tags='compile_*'"), "build")).containsExactly(R438, PLAIN, R437, OTHER);
		assertThat(filter(phases("build;tags=' foo , stab?e '"), "build")).containsExactly(PLAIN, R437, OTHER);
	}

	@Test
	public void testOtherPhase() {
		assertThat(filter(phases("mine;tags=stable"), "mine")).containsExactly(PLAIN, R437, OTHER);
	}

	@Test
	public void testSameTagsForPhasesInOneClause() {
		Processor processor = phases("build;runtime;tags=stable");
		assertThat(filter(processor, "build")).containsExactly(PLAIN, R437, OTHER);
		assertThat(filter(processor, "runtime")).containsExactly(PLAIN, R437, OTHER);
	}

	@Test
	public void testMergeCombinesTagsOfSamePhase() {
		Processor processor = phases("build;tags=stable");
		processor.setProperty(Constants.PHASES + ".a", "build;tags=compile_ecl_4.38,runtime;tags=stable");
		processor.setProperty(Constants.PHASES + ".b", "build;tags='resolve'");
		assertThat(filter(processor, "build")).containsExactly(R438, PLAIN, R437, OTHER, RESOLVE);
		assertThat(filter(processor, "runtime")).containsExactly(PLAIN, R437, OTHER);
	}

	@Test
	public void testChildReplacesInheritedAndMergesQualified() throws Exception {
		Processor parent = phases("build;tags=stable,runtime;tags=stable");
		try (Processor child = new Processor(parent)) {
			assertThat(filter(child, "build")).containsExactly(PLAIN, R437, OTHER);

			child.setProperty(Constants.PHASES + ".extra", "build;tags=resolve");
			assertThat(filter(child, "build")).containsExactly(PLAIN, R437, OTHER, RESOLVE);

			child.setProperty(Constants.PHASES, "build;tags=compile_ecl_4.38");
			assertThat(filter(child, "build")).containsExactly(R438, PLAIN, OTHER, RESOLVE);
			assertThat(filter(child, "runtime")).as("the parent's -phases is not used")
				.isEqualTo(ALL);
		}
	}
}
