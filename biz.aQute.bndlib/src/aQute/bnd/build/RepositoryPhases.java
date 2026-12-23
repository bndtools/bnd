package aQute.bnd.build;

import static aQute.bnd.osgi.Constants.PHASES;
import static aQute.bnd.osgi.Constants.PHASES_TAGS_ATTRIBUTE;
import static aQute.bnd.osgi.Constants.PHASE_BUILD;
import static aQute.bnd.osgi.Constants.PHASE_RESOLVE;
import static aQute.bnd.osgi.Constants.PHASE_TEST;
import static aQute.bnd.osgi.Constants.REPOTAGS_RESOLVE;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Objects;
import java.util.Set;

import aQute.bnd.header.Attrs;
import aQute.bnd.osgi.Constants;
import aQute.bnd.osgi.Processor;
import aQute.bnd.service.tags.Tagged;
import aQute.lib.strings.Strings;

/**
 * Selects the repositories for a phase, as defined by the
 * {@link Constants#PHASES} instruction. A repository is in a phase when it has
 * no tags or when at least one of its tags matches one of the tags of the
 * phase.
 * <p>
 * A phase that is not defined has a fallback:
 * <ul>
 * <li>{@link Constants#PHASE_TEST} is the same as
 * {@link Constants#PHASE_BUILD}
 * <li>{@link Constants#PHASE_RESOLVE} has the tag
 * {@link Constants#REPOTAGS_RESOLVE}
 * <li>any other phase has all repositories
 * </ul>
 * An instance is a snapshot of the instruction and is immutable.
 */
public final class RepositoryPhases {

	private final Map<String, Set<String>> phases;

	private RepositoryPhases(Map<String, Set<String>> phases) {
		this.phases = phases;
	}

	/**
	 * @param properties the processor, for example a project or a bndrun, that
	 *            defines or inherits the {@link Constants#PHASES} instruction
	 * @return the phases as currently defined by the given processor
	 */
	public static RepositoryPhases of(Processor properties) {
		Map<String, Set<String>> phases = new LinkedHashMap<>();
		for (Entry<String, Attrs> clause : properties.getMergedParameters(PHASES)
			.entrySet()) {
			Set<String> tags = phases.computeIfAbsent(Processor.removeDuplicateMarker(clause.getKey()),
				phase -> new LinkedHashSet<>());
			Strings.splitAsStream(clause.getValue()
				.get(PHASES_TAGS_ATTRIBUTE))
				.forEach(tags::add);
		}
		return new RepositoryPhases(phases);
	}

	/**
	 * @return the names of the phases that are defined by the instruction, in
	 *         the order of the instruction. A fallback is used for any other
	 *         phase.
	 */
	public Set<String> getDefined() {
		return Collections.unmodifiableSet(phases.keySet());
	}

	/**
	 * Select the repositories of a phase.
	 *
	 * @param phase the name of the phase
	 * @param repos the repositories to select from. An object that is not
	 *            {@link Tagged} is always selected.
	 * @return a new list with the repositories in the phase, in the order of
	 *         the given repositories
	 */
	public <T> List<T> filter(String phase, Collection<T> repos) {
		List<T> result = new ArrayList<>(repos);
		Set<String> tags = tags(phase);
		if (tags != null) {
			// Do not use Registry.getPlugins(Class,String...) for this, it
			// does not filter at all when there are no tags.
			String[] globs = tags.toArray(String[]::new);
			result.removeIf(repo -> repo instanceof Tagged tagged && !tagged.getTags()
				.includesAny(globs));
		}
		return result;
	}

	/**
	 * @return the tags of the phase or <code>null</code> if the phase is not
	 *         restricted
	 */
	private Set<String> tags(String phase) {
		Objects.requireNonNull(phase, "phase");
		Set<String> tags = phases.get(phase);
		if (tags != null)
			return tags;

		return switch (phase) {
			case PHASE_TEST -> tags(PHASE_BUILD);
			case PHASE_RESOLVE -> Set.of(REPOTAGS_RESOLVE);
			default -> null;
		};
	}

	@Override
	public String toString() {
		return phases.toString();
	}
}
