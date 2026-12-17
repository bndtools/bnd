package aQute.bnd.service;

import static java.util.Objects.requireNonNull;

/**
 * A {@link Runnable} with a stable, language independent identifier. Instances
 * can be used as values in the map returned by
 * {@link Actionable#actions(Object...)}.
 * <p>
 * The keys of that map are display labels which may be localized, may contain
 * the hierarchical {@code " :: "} separator and may change between releases.
 * Wrapping an action in an {@code IdentifiedAction} gives scriptable callers
 * (e.g. the {@code bnd action} command) a stable name to address the action.
 * The same id should be used for the same function across different
 * {@link Actionable} implementations, e.g. {@code trusted-checksums.create}.
 * <p>
 * Since the type is a {@link Runnable}, existing callers that only use the
 * labels and run the actions are not affected.
 *
 * @param id the stable identifier of the action, must not be {@code null}
 * @param action the action to run, must not be {@code null}
 */
public record IdentifiedAction(String id, Runnable action) implements Runnable {

	/**
	 * Well known id for the action that creates or updates the trusted
	 * checksums file of a repository. Checksums of new artifacts are added and
	 * checksums of artifacts no longer in the repository are removed. Trusted
	 * checksums that differ from the actual artifact are kept and reported.
	 */
	public static final String	TRUSTED_CHECKSUMS_CREATE		= "trusted-checksums.create";

	/**
	 * Well known id for the action that creates or updates the trusted
	 * checksums file of a repository like {@link #TRUSTED_CHECKSUMS_CREATE}
	 * but also overwrites trusted checksums that differ from the actual
	 * artifact.
	 */
	public static final String	TRUSTED_CHECKSUMS_CREATE_FORCE	= "trusted-checksums.create.force";

	public IdentifiedAction {
		requireNonNull(id, "id");
		requireNonNull(action, "action");
	}

	@Override
	public void run() {
		action.run();
	}

	/**
	 * Return the id of the given action if it is an {@link IdentifiedAction},
	 * otherwise {@code null}.
	 *
	 * @param action the action, may be {@code null}
	 * @return the id or {@code null}
	 */
	public static String idOf(Runnable action) {
		return (action instanceof IdentifiedAction ia) ? ia.id() : null;
	}
}
