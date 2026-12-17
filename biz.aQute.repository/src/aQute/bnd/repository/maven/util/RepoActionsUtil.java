package aQute.bnd.repository.maven.util;

import java.io.File;
import java.util.Map;
import java.util.function.Function;

import org.osgi.util.promise.Promise;
import org.osgi.util.promise.Promises;

import aQute.bnd.exceptions.Exceptions;
import aQute.bnd.osgi.Jar;
import aQute.bnd.service.IdentifiedAction;
import aQute.maven.api.Archive;
import aQute.maven.provider.TrustedChecksums.TrustedChecksumException;
import aQute.maven.provider.TrustedChecksums.UpdateResult;
import aQute.service.reporter.Reporter;

/**
 * Common helper methods used by MavenBndRepository and BndPomRepository
 */
public class RepoActionsUtil {

	/**
	 * Suffix of the label of the action that forces the update of the trusted
	 * checksums file.
	 */
	public static final String FORCE_LABEL_SUFFIX = " (force: overwrite changed checksums)";

	/**
	 * Add the actions creating or updating the trusted checksums file of a
	 * repository: the normal action that keeps changed trusted checksums and
	 * the force action that overwrites them.
	 *
	 * @param map the action map to add to
	 * @param label the label of the normal action
	 * @param create creates or updates the trusted checksums file, the
	 *            argument is the force flag
	 */
	public static void addTrustedChecksumsActions(Map<String, Runnable> map, String label,
		TrustedChecksumsCreator create) {
		map.put(label, new IdentifiedAction(IdentifiedAction.TRUSTED_CHECKSUMS_CREATE, () -> run(create, false)));
		map.put(label + FORCE_LABEL_SUFFIX,
			new IdentifiedAction(IdentifiedAction.TRUSTED_CHECKSUMS_CREATE_FORCE, () -> run(create, true)));
	}

	private static void run(TrustedChecksumsCreator create, boolean force) {
		try {
			create.create(force);
		} catch (Exception e) {
			throw Exceptions.duck(e);
		}
	}

	/**
	 * Creates or updates the trusted checksums file of a repository.
	 */
	@FunctionalInterface
	public interface TrustedChecksumsCreator {
		void create(boolean force) throws Exception;
	}

	/**
	 * Report the outcome of updating the trusted checksums file.
	 *
	 * @param reporter the reporter
	 * @param repoName the name of the repository
	 * @param file the trusted checksums file
	 * @param result the outcome
	 * @throws TrustedChecksumException if trusted checksums were kept that do
	 *             not match the actual artifacts. The file was written
	 *             nevertheless.
	 */
	public static void reportTrustedChecksumsUpdate(Reporter reporter, String repoName, File file,
		UpdateResult result) {
		if (!result.failed()
			.isEmpty()) {
			reporter.warning(
				"Repository %s: could not get the artifacts %s to compute their trusted checksums. Existing entries were kept in %s",
				repoName, result.failed(), file);
		}
		if (!result.updated()
			.isEmpty()) {
			reporter.warning("Repository %s: overwrote the changed trusted checksums of %s in %s", repoName,
				result.updated(), file);
		}
		if (!result.kept()
			.isEmpty()) {
			throw new TrustedChecksumException(String.format(
				"Repository %s: the checksums of %s do not match their trusted checksums in %s. "
					+ "The trusted checksums were kept, because a changed checksum for an unchanged GAV can mean the artifact was tampered with. "
					+ "Verify the artifacts and use the action '%s' to overwrite the trusted checksums. The other changes were written (added %s, removed %s).",
				repoName, result.kept(), file, IdentifiedAction.TRUSTED_CHECKSUMS_CREATE_FORCE, result.added(),
				result.removed()), null);
		}
	}

	public static void addSources(final Archive archive, Function<Archive, Promise<File>> lookup,
		Map<String, Runnable> map) throws Exception {
		Promise<File> pBinary = lookup(lookup, archive);

		if (pBinary.getFailure() == null) {
			final File binary = pBinary.getValue();
			final File out = new File(binary.getParentFile(), "+" + binary.getName());

			if (!out.isFile()) {
				Archive a = archive.revision.archive("jar", "sources");
				Promise<File> pSources = lookup(lookup, a);

				if (pSources.getFailure() == null) {
					final File sources = pSources.getValue();

					if (sources.isFile() && sources.length() > 1000) {
						map.put("Add Sources", () -> {

							try {

								try (Jar src = new Jar(sources)) {

									try (Jar bin = new Jar(binary)) {
										bin.setDoNotTouchManifest();
										for (String path : src.getResources()
											.keySet())
											bin.putResource("OSGI-OPT/src/" + path, src.getResource(path));
										bin.write(out);
									}
									out.setLastModified(System.currentTimeMillis());
								}
							} catch (Exception e) {
								throw Exceptions.duck(e);
							}
						});
						return;
					}
				}
			}
		}

		map.put("-Add Sources", null);
	}

	// a cached file without trusted checksum makes the lookup throw instead of failing the promise
	private static Promise<File> lookup(Function<Archive, Promise<File>> lookup, Archive archive) {
		try {
			return lookup.apply(archive);
		} catch (Exception e) {
			return Promises.failed(e);
		}
	}

}
