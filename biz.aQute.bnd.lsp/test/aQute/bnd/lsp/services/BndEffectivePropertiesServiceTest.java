package aQute.bnd.lsp.services;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.stream.Collectors;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class BndEffectivePropertiesServiceTest {
	@TempDir
	Path temporary;

	@BeforeEach
	void realTemporary() throws Exception {
		// avoid Windows 8.3 short names in the temp path
		temporary = temporary.toRealPath();
	}

	@Test
	void secretsAreHiddenByDefaultAndRevealedOnlyOnRequest() throws Exception {
		Path target = temporary.resolve("launch.bndrun");
		Files.writeString(target, "");
		String text = "-standalone: true\nrepo.password: example-secret\n"
			+ "-connection-settings: server;id=example;password=example-secret\n"
			+ "repo.token: ${env;TEST_TOKEN}\n";
		var service = new BndEffectivePropertiesService();
		var hidden = service.evaluate(target.toFile(), text, 1, true, true);
		assertThat(hidden.toString()).doesNotContain("example-secret");
		assertThat(hidden.rows()).anySatisfy(row -> {
			assertThat(row.key()).isEqualTo("repo.password");
			assertThat(row.value()).isEqualTo("<set-but-hidden>");
			assertThat(row.formattedValue()).doesNotContain("example-secret");
		});
		var revealed = service.evaluate(target.toFile(), text, 1, true, true, true);
		assertThat(revealed.toString()).contains("example-secret");
		var raw = service.evaluate(target.toFile(), text, 1, false, false);
		assertThat(raw.rows()).anySatisfy(row -> {
			assertThat(row.key()).isEqualTo("repo.token");
			assertThat(row.value()).isEqualTo("${env;TEST_TOKEN}");
		});
	}

	@Test
	void unsavedSnapshotReplacesDeletedPropertiesAndLoadsIncludes() throws Exception {
		Files.createDirectories(temporary.resolve("cnf"));
		Files.writeString(temporary.resolve("cnf/build.bnd"), "inherited: parent\noverride: parent\n");
		Path project = Files.createDirectory(temporary.resolve("project"));
		Files.writeString(project.resolve("included.bnd"), "included: disk\n");
		Path target = project.resolve("bnd.bnd");
		String saved = "deleted: stale\noverride: local\n";
		Files.writeString(target, saved);
		String text = "-include: included.bnd\nadded: fresh\nexpanded: ${added}\n";
		var result = new BndEffectivePropertiesService().evaluate(target.toFile(), text, 2, true, false);
		Map<String, String> values = result.rows().stream()
			.collect(Collectors.toMap(BndEffectivePropertiesService.Row::key, BndEffectivePropertiesService.Row::value));
		assertThat(values).containsEntry("added", "fresh").containsEntry("expanded", "fresh")
			.containsEntry("inherited", "parent").containsEntry("override", "parent")
			.containsEntry("included", "disk").doesNotContainKey("deleted");
		assertThat(Files.readString(target)).isEqualTo(saved);
		assertThat(result.documentVersion()).isEqualTo(2);
		assertThat(result.dependencies()).contains(project.resolve("included.bnd").toFile().toURI().toString());
	}

	@Test
	void mergesOnlyInstructionsAndSupportedHeaders() throws Exception {
		Path target = temporary.resolve("launch.bndrun");
		Files.writeString(target, "");
		String text = "-standalone: true\nvalue: fresh\n-test: alpha\n-test.extra: beta\n"
			+ "ordinary.one: ${value}\nordinary.two: second\n";
		var service = new BndEffectivePropertiesService();
		var merged = service.evaluate(target.toFile(), text, 1, true, true);
		assertThat(merged.rows()).anySatisfy(row -> {
			assertThat(row.key()).isEqualTo("-test");
			assertThat(row.value()).isEqualTo("alpha,beta");
		});
		assertThat(merged.rows()).extracting(BndEffectivePropertiesService.Row::key)
			.contains("ordinary.one", "ordinary.two").doesNotContain("-test.extra");
		var raw = service.evaluate(target.toFile(), text, 1, false, true);
		assertThat(raw.merged()).isFalse();
		assertThat(raw.rows()).anySatisfy(row -> {
			assertThat(row.key()).isEqualTo("ordinary.one");
			assertThat(row.value()).isEqualTo("${value}");
		});
	}

	@Test
	void subBundleAndWorkspaceSnapshotsKeepTheirContext() throws Exception {
		Files.createDirectories(temporary.resolve("cnf/ext"));
		Path build = temporary.resolve("cnf/build.bnd");
		Files.writeString(build, "workspace.value: disk\n");
		Path project = Files.createDirectory(temporary.resolve("project"));
		Files.writeString(project.resolve("bnd.bnd"), "-sub: *.bnd\nproject.value: inherited\n");
		Path sub = project.resolve("sub.bnd");
		Files.writeString(sub, "deleted: disk\n");
		var service = new BndEffectivePropertiesService();
		var result = service.evaluate(sub.toFile(), "new: ${project.value}\n", 1, true, false);
		assertThat(result.rows()).anySatisfy(row -> {
			assertThat(row.key()).isEqualTo("new");
			assertThat(row.value()).isEqualTo("inherited");
		});
		assertThat(result.rows()).extracting(BndEffectivePropertiesService.Row::key).doesNotContain("deleted");
		var workspace = service.evaluate(build.toFile(), "workspace.value: unsaved\n", 2, true, false);
		assertThat(workspace.rows()).anySatisfy(row -> {
			assertThat(row.key()).isEqualTo("workspace.value");
			assertThat(row.value()).isEqualTo("unsaved");
		});
		assertThat(Files.readString(build)).isEqualTo("workspace.value: disk\n");
	}

	@Test
	void displaysDecoratedInstructionsInMergedView() throws Exception {
		Path target = temporary.resolve("launch.bndrun");
		Files.writeString(target, "");
		var service = new BndEffectivePropertiesService();

		String decoratorOnly = """
			-standalone: true
			-runbundles+: \\
			    demo;startlevel=11,\\
			    *;startlevel=99
			""";
		var onlyResult = service.evaluate(target.toFile(), decoratorOnly, 1, true, true);
		Map<String, String> onlyValues = onlyResult.rows().stream()
			.collect(Collectors.toMap(BndEffectivePropertiesService.Row::key, BndEffectivePropertiesService.Row::value));
		assertThat(onlyValues).containsEntry("-runbundles+", "demo;startlevel=11,*;startlevel=99")
			.doesNotContainKey("-runbundles");

		String combined = """
			-standalone: true
			-runbundles: demo;version=1.0, other;version=2.0
			-runbundles+: demo;startlevel=11
			-runbundles+.default: *;startlevel=99
			-runbundles++: extra;startlevel=5
			""";
		var combinedResult = service.evaluate(target.toFile(), combined, 2, true, true);
		Map<String, String> combinedValues = combinedResult.rows().stream()
			.collect(Collectors.toMap(BndEffectivePropertiesService.Row::key, BndEffectivePropertiesService.Row::value));
		assertThat(combinedValues)
			.containsEntry("-runbundles",
				"extra;startlevel=5,demo;version=\"1.0\";startlevel=11,other;version=\"2.0\";startlevel=99")
			.containsEntry("-runbundles+", "demo;startlevel=11,*;startlevel=99")
			.containsEntry("-runbundles++", "extra;startlevel=5")
			.doesNotContainKey("-runbundles+.default");

		String doublePlusLiteralOnly = """
			-standalone: true
			-runbundles++: extra;startlevel=5
			""";
		var literalResult = service.evaluate(target.toFile(), doublePlusLiteralOnly, 3, true, true);
		Map<String, String> literalValues = literalResult.rows().stream()
			.collect(Collectors.toMap(BndEffectivePropertiesService.Row::key, BndEffectivePropertiesService.Row::value));
		assertThat(literalValues)
			.containsEntry("-runbundles", "extra;startlevel=5")
			.containsEntry("-runbundles++", "extra;startlevel=5");

		String doublePlusGlobOnly = """
			-standalone: true
			-runbundles++: *;startlevel=99
			""";
		var globResult = service.evaluate(target.toFile(), doublePlusGlobOnly, 4, true, true);
		Map<String, String> globValues = globResult.rows().stream()
			.collect(Collectors.toMap(BndEffectivePropertiesService.Row::key, BndEffectivePropertiesService.Row::value));
		assertThat(globValues)
			.containsEntry("-runbundles++", "*;startlevel=99")
			.doesNotContainKey("-runbundles");
	}
}
