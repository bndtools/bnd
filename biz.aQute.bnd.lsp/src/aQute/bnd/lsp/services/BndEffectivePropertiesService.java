package aQute.bnd.lsp.services;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Properties;

import aQute.bnd.build.Workspace;
import aQute.bnd.build.Run;
import aQute.bnd.build.Project;
import aQute.bnd.build.model.BndEditModel;
import aQute.bnd.help.Syntax;
import aQute.bnd.osgi.Constants;
import aQute.bnd.osgi.Instructions;
import aQute.bnd.osgi.Processor;
import aQute.bnd.osgi.Processor.PropertyKey;
import aQute.bnd.osgi.SecretRedactor;
import aQute.lib.utf8properties.UTF8Properties;

public class BndEffectivePropertiesService {

	public record Provenance(String label, String uri) {}

	public record Row(String key, String value, String formattedValue, List<Provenance> provenances,
		List<String> errors) {}

	public record Result(int schemaVersion, String uri, Integer documentVersion, boolean expanded, boolean merged,
		List<Row> rows, String effectiveSource, List<String> dependencies, List<String> diagnostics) {}

	public Result evaluate(File file, String text, Integer version, boolean expanded, boolean merged) throws Exception {
		return evaluate(file, text, version, expanded, merged, false);
	}

	public Result evaluate(File file, String text, Integer version, boolean expanded, boolean merged,
		boolean showSecrets) throws Exception {
		file = file.getCanonicalFile();
		Snapshot snapshot = new Snapshot(file, text);
		File root = file.getParentFile();
		while (root != null && !new File(root, "cnf/build.bnd").isFile()) {
			root = root.getParentFile();
		}
		Workspace workspace = null;
		try {
			if (root != null) {
				workspace = new Workspace(root, Workspace.CNFDIR) {
					@Override
					public Properties loadProperties(File source) throws IOException {
						return snapshot.load(source, this);
					}
				};
			}
			if (workspace != null && file.equals(workspace.getPropertiesFile().getCanonicalFile())) {
				return collect(workspace, file, version, expanded, merged, showSecrets);
			}
			if (workspace != null && file.getParentFile().getParentFile().equals(root)
				&& new File(file.getParentFile(), Project.BNDFILE).isFile()
				&& !file.getName().endsWith(".bndrun")) {
				try (Project project = new Project(workspace, file.getParentFile()) {
					@Override
					public Properties loadProperties(File source) throws IOException {
						return snapshot.load(source, this);
					}
				}) {
					if (file.getName().equals(Project.BNDFILE)) {
						return collect(project, file, version, expanded, merged, showSecrets);
					}
					if (new Instructions(project.getProperty(Constants.SUB)).matches(file.getName())
						&& !project.is(Constants.NOBUNDLES)) {
						try (Processor sub = new Processor(project) {
							@Override
							public Properties loadProperties(File source) throws IOException {
								return snapshot.load(source, this);
							}
						}) {
							sub.setProperties(file);
							sub.use(project);
							return collect(sub, file, version, expanded, merged, showSecrets);
						}
					}
				}
			}
			try (Processor input = new Processor() {
				@Override
				public Properties loadProperties(File source) throws IOException {
					return snapshot.load(source, this);
				}
			}) {
				input.setProperties(file);
				if (workspace == null || input.getProperty(Constants.STANDALONE) != null) {
					if (workspace != null) {
						workspace.close();
					}
					workspace = Workspace.createStandaloneWorkspace(input, file.toURI());
				}
			}
			try (Run owner = new Run(workspace, file) {
				@Override
				public Properties loadProperties(File source) throws IOException {
					return snapshot.load(source, this);
				}
			}) {
				return collect(owner, file, version, expanded, merged, showSecrets);
			}
		} finally {
			if (workspace != null) {
				workspace.close();
			}
		}
	}

	private Result collect(Processor owner, File file, Integer version, boolean expanded, boolean merge,
		boolean showSecrets) {
		boolean merged = expanded && merge;
		List<PropertyKey> visible = PropertyKey.findVisible(owner.getPropertyKeys(key -> true));
		Map<String, List<PropertyKey>> groups = new LinkedHashMap<>();
		for (PropertyKey property : visible) {
			String key = merged ? mergedKey(property.key()) : property.key();
			groups.computeIfAbsent(key, ignored -> new ArrayList<>()).add(property);
		}
		Map<String, List<PropertyKey>> effectiveGroups;
		if (merged) {
			Map<String, List<PropertyKey>> decoratorsByBase = new LinkedHashMap<>();
			for (Map.Entry<String, List<PropertyKey>> entry : groups.entrySet()) {
				String key = entry.getKey();
				if (isDecoratorKey(key)) {
					String base = BndEditModel.getStem(key);
					decoratorsByBase.computeIfAbsent(base, ignored -> new ArrayList<>()).addAll(entry.getValue());
				}
			}
			effectiveGroups = new LinkedHashMap<>();
			for (Map.Entry<String, List<PropertyKey>> entry : groups.entrySet()) {
				String key = entry.getKey();
				if (isDecoratorKey(key)) {
					String base = BndEditModel.getStem(key);
					if (!groups.containsKey(base) && !effectiveGroups.containsKey(base)
						&& groups.containsKey(base + "++")) {
						try (Processor probe = new Processor(owner)) {
							probe.setBase(owner.getBase());
							probe.setPropertiesFile(file);
							if (!probe.decorated(base).isEmpty()) {
								effectiveGroups.put(base, new ArrayList<>(decoratorsByBase.get(base)));
							}
						} catch (Exception ignored) {
							// Base evaluation errors will be reported on the decorator row if any.
						}
					}
					effectiveGroups.put(key, entry.getValue());
				} else {
					List<PropertyKey> allProps = new ArrayList<>(entry.getValue());
					if (decoratorsByBase.containsKey(key)) {
						allProps.addAll(decoratorsByBase.get(key));
					}
					effectiveGroups.put(key, allProps);
				}
			}
		} else {
			effectiveGroups = groups;
		}
		List<Row> rows = new ArrayList<>();
		StringBuilder source = new StringBuilder();
		List<String> diagnostics = new ArrayList<>(owner.getErrors());
		diagnostics.addAll(owner.getWarnings());
		if (!showSecrets) {
			diagnostics = diagnostics.stream().map(SecretRedactor::redactDiagnostic).toList();
		}
		for (Map.Entry<String, List<PropertyKey>> entry : effectiveGroups.entrySet()) {
			String key = entry.getKey();
			List<String> errors = new ArrayList<>();
			String value = "";
			try (Processor evaluation = new Processor(owner)) {
				evaluation.setBase(owner.getBase());
				evaluation.setPropertiesFile(file);
				if (!expanded) {
					value = entry.getValue().get(0).getRawValue();
				} else if (merged && isDecoratorKey(key)) {
					value = evaluation.mergeProperties(key);
				} else if (merged && (Syntax.isInstruction(key) || Constants.MERGED_HEADERS.contains(key))) {
					value = evaluation.decorated(key).toString();
				} else {
					value = evaluation.getProperty(key);
				}
				errors.addAll(evaluation.getErrors());
				errors.addAll(evaluation.getWarnings());
			} catch (Exception exception) {
				errors.add(String.valueOf(exception.getMessage()));
			}
			value = value == null ? "" : value;
			if (!showSecrets) {
				value = SecretRedactor.redactProperty(key, value, expanded);
			}
			String formatted = value;
			try {
				String candidate = SecretRedactor.HIDDEN.equals(value) ? value : BndEditModel.format(key, value);
				formatted = candidate == null ? value : candidate;
			} catch (Exception exception) {
				errors.add(String.valueOf(exception.getMessage()));
			}
			if (!showSecrets) {
				errors.replaceAll(SecretRedactor::redactDiagnostic);
			}
			List<Provenance> provenances = entry.getValue().stream()
				.map(property -> property.getProvenance().orElse("[unknown]"))
				.distinct().map(label -> new Provenance(label, new File(label).isFile()
					? new File(label).toURI().toString() : null)).toList();
			rows.add(new Row(key, value, formatted, provenances, errors));
			source.append(escape(key, true)).append(": ").append(escape(value, false)).append('\n');
		}
		LinkedHashSet<String> dependencies = new LinkedHashSet<>();
		owner.getSelfAndAncestors().forEach(dependency -> dependencies.add(dependency.toURI().toString()));
		return new Result(1, file.toURI().toString(), version, expanded, merged, rows, source.toString(),
			new ArrayList<>(dependencies), diagnostics);
	}

	static String mergedKey(String key) {
		String stem = BndEditModel.getStem(key);
		if (!Syntax.isInstruction(stem) && !Constants.MERGED_HEADERS.contains(stem)) {
			return key;
		}
		int dot = key.indexOf('.');
		String head = dot < 0 ? key : key.substring(0, dot);
		if (head.equals(stem) || head.equals(stem + "+") || head.equals(stem + "++")) {
			return head;
		}
		return key;
	}

	static boolean isDecoratorKey(String key) {
		String stem = BndEditModel.getStem(key);
		if (!Syntax.isInstruction(stem) && !Constants.MERGED_HEADERS.contains(stem)) {
			return false;
		}
		return key.equals(stem + "+") || key.equals(stem + "++");
	}

	private static String escape(String text, boolean key) {
		StringBuilder escaped = new StringBuilder();
		for (int index = 0; index < text.length(); index++) {
			char character = text.charAt(index);
			switch (character) {
				case '\\' -> escaped.append("\\\\");
				case '\n' -> escaped.append("\\n");
				case '\r' -> escaped.append("\\r");
				case '\t' -> escaped.append("\\t");
				case ' ', ':', '=', '#', '!' -> {
					if (key || index == 0) escaped.append('\\');
					escaped.append(character);
				}
				default -> escaped.append(character);
			}
		}
		return escaped.toString();
	}

	private record Snapshot(File file, String text) {
		Properties load(File source, Processor reporter) throws IOException {
			UTF8Properties properties = new UTF8Properties();
			if (text != null && file.equals(source.getCanonicalFile())) {
				properties.load(text, source, reporter, Constants.OSGI_SYNTAX_HEADERS);
			} else {
				try {
					properties.load(source, reporter, Constants.OSGI_SYNTAX_HEADERS);
				} catch (Exception exception) {
					throw new IOException("Cannot load " + source, exception);
				}
			}
			return properties.replaceHere(source.getParentFile());
		}
	}
}
