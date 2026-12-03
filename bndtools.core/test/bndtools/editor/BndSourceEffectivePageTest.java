package bndtools.editor;

import static org.assertj.core.api.Assertions.assertThat;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import org.assertj.core.api.SoftAssertions;
import org.assertj.core.api.junit.jupiter.InjectSoftAssertions;
import org.assertj.core.api.junit.jupiter.SoftAssertionsExtension;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.api.io.TempDir;

import aQute.bnd.osgi.Processor;
import bndtools.editor.BndSourceEffectivePage.PropertyRow;
import bndtools.editor.completion.BndHover;

@ExtendWith(SoftAssertionsExtension.class)
class BndSourceEffectivePageTest {

	@InjectSoftAssertions
	SoftAssertions	softly;

	@TempDir
	Path			tempDir;

	private Supplier<Processor> processorSupplier(Processor owner) {
		return () -> {
			Processor p = new Processor(owner);
			p.setBase(owner.getBase());
			return p;
		};
	}

	@Test
	void decoratorOnlyDisplaysMergedDecoratorAndOmitsEmptyBase() throws Exception {
		Path bndFile = tempDir.resolve("test.bndrun");
		Files.writeString(bndFile, """
			-runbundles+: \\
			    demo;startlevel=11,\\
			    *;startlevel=99
			""");
		try (Processor owner = new Processor()) {
			owner.setProperties(bndFile.toFile());
			List<PropertyRow> rows = BndSourceEffectivePage.computeEffectiveRows(processorSupplier(owner), true, true);
			Map<String, PropertyRow> byKey = rows.stream()
				.collect(Collectors.toMap(PropertyRow::title, r -> r));

			softly.assertThat(byKey)
				.containsKey("-runbundles+")
				.doesNotContainKey("-runbundles");
			softly.assertThat(byKey.get("-runbundles+")
				.value())
				.isEqualTo("demo;startlevel=11,*;startlevel=99");
			softly.assertThat(byKey.get("-runbundles+")
				.provenances())
				.containsExactly(bndFile.toAbsolutePath()
					.toString());

			String source = BndSourceEffectivePage.formatEffectiveSource(rows);
			softly.assertThat(source)
				.contains("-runbundles+:")
				.contains("demo;startlevel=11")
				.contains("*;startlevel=99")
				.doesNotContain("-runbundles:");
		}
	}

	@Test
	void baseAndMergedDecoratorsDisplayBothDecoratedBaseAndMergedDecorator() throws Exception {
		Path baseFile = tempDir.resolve("base.bnd");
		Files.writeString(baseFile, """
			-runbundles: demo;version=1.0, other;version=2.0
			""");
		Path childFile = tempDir.resolve("app.bndrun");
		Files.writeString(childFile, """
			-include: base.bnd
			-runbundles+: demo;startlevel=11
			-runbundles+.default: *;startlevel=99
			""");
		try (Processor owner = new Processor()) {
			owner.setProperties(childFile.toFile());
			List<PropertyRow> rows = BndSourceEffectivePage.computeEffectiveRows(processorSupplier(owner), true, true);
			Map<String, PropertyRow> byKey = rows.stream()
				.collect(Collectors.toMap(PropertyRow::title, r -> r));

			softly.assertThat(byKey)
				.containsKeys("-runbundles", "-runbundles+")
				.doesNotContainKey("-runbundles+.default");
			softly.assertThat(byKey.get("-runbundles")
				.value())
				.isEqualTo("demo;version=\"1.0\";startlevel=11,other;version=\"2.0\";startlevel=99");
			softly.assertThat(byKey.get("-runbundles")
				.provenances())
				.containsExactlyInAnyOrder(baseFile.toAbsolutePath()
					.toString(),
					childFile.toAbsolutePath()
						.toString());
			softly.assertThat(byKey.get("-runbundles+")
				.value())
				.isEqualTo("demo;startlevel=11,*;startlevel=99");
			softly.assertThat(byKey.get("-runbundles+")
				.provenances())
				.containsExactly(childFile.toAbsolutePath()
					.toString());
		}
	}

	@Test
	void doublePlusDecoratorWithLiteralShowsBothBaseAndDecorator() throws Exception {
		Path bndFile = tempDir.resolve("doubleplus.bndrun");
		Files.writeString(bndFile, """
			-runbundles++: extra;startlevel=5
			""");
		try (Processor owner = new Processor()) {
			owner.setProperties(bndFile.toFile());
			List<PropertyRow> rows = BndSourceEffectivePage.computeEffectiveRows(processorSupplier(owner), true, true);
			Map<String, PropertyRow> byKey = rows.stream()
				.collect(Collectors.toMap(PropertyRow::title, r -> r));

			softly.assertThat(byKey)
				.containsKeys("-runbundles", "-runbundles++");
			softly.assertThat(byKey.get("-runbundles")
				.value())
				.isEqualTo("extra;startlevel=5");
			softly.assertThat(byKey.get("-runbundles++")
				.value())
				.isEqualTo("extra;startlevel=5");
		}
	}

	@Test
	void doublePlusDecoratorWithOnlyGlobOmitsEmptyBase() throws Exception {
		Path bndFile = tempDir.resolve("doubleplus-glob.bndrun");
		Files.writeString(bndFile, """
			-runbundles++: *;startlevel=99
			""");
		try (Processor owner = new Processor()) {
			owner.setProperties(bndFile.toFile());
			List<PropertyRow> rows = BndSourceEffectivePage.computeEffectiveRows(processorSupplier(owner), true, true);
			Map<String, PropertyRow> byKey = rows.stream()
				.collect(Collectors.toMap(PropertyRow::title, r -> r));

			softly.assertThat(byKey)
				.containsKey("-runbundles++")
				.doesNotContainKey("-runbundles");
			softly.assertThat(byKey.get("-runbundles++")
				.value())
				.isEqualTo("*;startlevel=99");
		}
	}

	@Test
	void singlePlusDecoratorIsNotDecoratedByDoublePlusDecorator() throws Exception {
		Path bndFile = tempDir.resolve("both-decorators.bndrun");
		Files.writeString(bndFile, """
			-runbundles: demo;version=1.0
			-runbundles+: demo;startlevel=11
			-runbundles++: extra;startlevel=5
			""");
		try (Processor owner = new Processor()) {
			owner.setProperties(bndFile.toFile());
			List<PropertyRow> rows = BndSourceEffectivePage.computeEffectiveRows(processorSupplier(owner), true, true);
			Map<String, PropertyRow> byKey = rows.stream()
				.collect(Collectors.toMap(PropertyRow::title, r -> r));

			softly.assertThat(byKey)
				.containsKeys("-runbundles", "-runbundles+", "-runbundles++");
			softly.assertThat(byKey.get("-runbundles")
				.value())
				.isEqualTo("extra;startlevel=5,demo;version=\"1.0\";startlevel=11");
			softly.assertThat(byKey.get("-runbundles+")
				.value())
				.isEqualTo("demo;startlevel=11");
			softly.assertThat(byKey.get("-runbundles++")
				.value())
				.isEqualTo("extra;startlevel=5");

			String hover = BndHover.syntaxHoverText("-runbundles+", owner);
			assertThat(hover).contains("-runbundles+=")
				.contains("demo;startlevel=11")
				.doesNotContain("extra;startlevel=5");
		}
	}

	@Test
	void mergedHeaderDecoratorDisplaysBothBaseAndDecorator() throws Exception {
		Path bndFile = tempDir.resolve("headers.bnd");
		Files.writeString(bndFile, """
			Import-Package: com.example.a, com.example.b
			Import-Package+: com.example.a;resolution:=optional
			""");
		try (Processor owner = new Processor()) {
			owner.setProperties(bndFile.toFile());
			List<PropertyRow> rows = BndSourceEffectivePage.computeEffectiveRows(processorSupplier(owner), true, true);
			Map<String, PropertyRow> byKey = rows.stream()
				.collect(Collectors.toMap(PropertyRow::title, r -> r));

			softly.assertThat(byKey)
				.containsKeys("Import-Package", "Import-Package+");
			softly.assertThat(byKey.get("Import-Package")
				.value())
				.isEqualTo("com.example.a;resolution:=optional,com.example.b");
			softly.assertThat(byKey.get("Import-Package+")
				.value())
				.isEqualTo("com.example.a;resolution:=optional");
		}
	}

	@Test
	void unmergedModeShowsIndividualDecoratorKeys() throws Exception {
		Path bndFile = tempDir.resolve("unmerged.bndrun");
		Files.writeString(bndFile, """
			sl: 11
			-runbundles+: demo;startlevel=${sl}
			-runbundles+.default: *;startlevel=99
			""");
		try (Processor owner = new Processor()) {
			owner.setProperties(bndFile.toFile());
			List<PropertyRow> expanded = BndSourceEffectivePage.computeEffectiveRows(processorSupplier(owner), true,
				false);
			Map<String, String> expandedByKey = expanded.stream()
				.collect(Collectors.toMap(PropertyRow::title, PropertyRow::value));
			softly.assertThat(expandedByKey)
				.containsEntry("-runbundles+", "demo;startlevel=11")
				.containsEntry("-runbundles+.default", "*;startlevel=99");

			List<PropertyRow> raw = BndSourceEffectivePage.computeEffectiveRows(processorSupplier(owner), false, true);
			Map<String, String> rawByKey = raw.stream()
				.collect(Collectors.toMap(PropertyRow::title, PropertyRow::value));
			softly.assertThat(rawByKey)
				.containsEntry("-runbundles+", "demo;startlevel=${sl}")
				.containsEntry("-runbundles+.default", "*;startlevel=99");
		}
	}
}
