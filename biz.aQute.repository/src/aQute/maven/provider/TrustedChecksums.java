package aQute.maven.provider;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.OutputStreamWriter;
import java.lang.reflect.InvocationTargetException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import aQute.bnd.exceptions.Exceptions;
import aQute.lib.io.IO;
import aQute.lib.strings.Strings;
import aQute.libg.cryptography.MD5;
import aQute.libg.cryptography.SHA1;
import aQute.libg.cryptography.SHA256;
import aQute.libg.cryptography.SHA512;
import aQute.maven.api.Archive;
import aQute.maven.api.IMavenRepo;

/**
 * Helper for handling trusted checksum verification for Maven artifacts
 */
public final class TrustedChecksums {

	private static final Logger							logger					= LoggerFactory
		.getLogger(TrustedChecksums.class);
	private static final String							HEADER					= "# Generated Trusted Checksums for each GAV in the maven index";

	private final File						sidecarFile;
	private Map<Archive, ArtifactChecksum>	index	= Map.of();
	private volatile boolean							indexExists				= false;
	private final Map<TrustedChecksumCacheKey, Boolean>	trustedChecksumCache	= new ConcurrentHashMap<>();
	private final ChecksumPolicy						checksumPolicy;

	public enum ChecksumPolicy {
		/**
		 * All artifacts (including classifiers like sources) must have checksum
		 * entries. Recommended for high-security environments.
		 */
		STRICT("strict"),

		/**
		 * Only the main JAR artifacts (extension {@code jar} without a
		 * classifier) must have checksum entries. Other artifacts, i.e.
		 * classifiers like sources, javadoc, tests and other extensions like
		 * {@code pom}, are only verified if they have an entry, as in lenient
		 * mode. Useful as a pragmatic middle ground between strict and
		 * lenient.
		 */
		STRICT_JAR_ONLY("strict-jar-only"),

		/**
		 * No checksum validation is performed. Use only if you trust the
		 * repository completely.
		 */
		LENIENT("lenient");

		private final String name;

		ChecksumPolicy(String name) {
			this.name = name;
		}

		public static ChecksumPolicy fromString(String policy) {
			if (policy == null || policy.isEmpty()) {
				return LENIENT; // default
			}
			return switch (policy.trim()
				.toLowerCase()) {
				case "strict" -> STRICT;
				case "strict-jar-only" -> STRICT_JAR_ONLY;
				case "lenient" -> LENIENT;
				default -> throw new IllegalArgumentException("Unknown checksum policy: " + policy);
			};
		}

		public String getName() {
			return name;
		}
	}

	/**
	 * @deprecated use the other constructor which takes a policy
	 */
	@Deprecated
	public TrustedChecksums(File trustedChecksumFile) {
		this.sidecarFile = trustedChecksumFile;
		this.checksumPolicy = ChecksumPolicy.LENIENT;
	}

	public TrustedChecksums(File trustedChecksumFile, ChecksumPolicy policy) {
		this.sidecarFile = trustedChecksumFile;
		this.checksumPolicy = policy != null ? policy : ChecksumPolicy.LENIENT;
	}

	public File getFile() {
		return this.sidecarFile;
	}

	public ChecksumPolicy getChecksumPolicy() {
		return this.checksumPolicy;
	}

	/**
	 * Fetches a checksum for an Archive. Returns <code>null</code> if no entry
	 * exists.
	 *
	 * @param archive
	 * @return the ArtifactChecksum or <code>null</code> if not found.
	 */
	public ArtifactChecksum get(Archive archive) {
		if (!indexExists)
			return null;
		return index.get(archive);
	}

	/**
	 * Validates a downloaded artifact against a configured trusted checksum.
	 *
	 * @param archive the repository artifact archive
	 * @param file the downloaded artifact file
	 * @return {@code true} if a trusted checksum exists for the artifact and
	 *         the file successfully matches it; {@code false} if no trusted
	 *         checksum is configured
	 * @throws TrustedChecksumException if checksum calculation fails, the file
	 *             does not match the configured trusted checksum, or in strict
	 *             mode when no checksum entry exists. In the mismatch case the
	 *             file is deleted before the exception is thrown.
	 */
	public boolean checkTrustedChecksum(Archive archive, File file) {
		boolean required = isRequired(archive);

		if (!indexExists) {
			if (required) {
				throw new TrustedChecksumException(
					"Strict checksum policy enabled but no trusted checksums file found", null);
			}
			return false;
		}

		ArtifactChecksum expected = get(archive);
		if (expected == null) {
			if (required) {
				throw new TrustedChecksumException(
					"Strict checksum policy enabled but no checksum entry found for: " + archive, null);
			}
			return false;
		}

		TrustedChecksumCacheKey key = TrustedChecksumCacheKey.from(archive, file, expected);

		// cache expensive computeHash
		Boolean cached = trustedChecksumCache.get(key);
		if (cached != null) {
			return cached;
		}

		// Reuse existing checkDigest() with format: "algorithm=hash"
		try {
			String fileHash = computeHash(file, expected.hashType());
			DigestValidator.checkDigest(file, fileHash, expected.hash());
			trustedChecksumCache.put(key, Boolean.TRUE);
			return true;
		} catch (Exception e) {
			throw new TrustedChecksumException(e.getMessage(), e);
		}
	}

	/**
	 * Answer whether the given archive must have a trusted checksum entry
	 * under the checksum policy of this object. An archive that is not
	 * required is still verified if it has an entry.
	 * <ul>
	 * <li>{@link ChecksumPolicy#STRICT}: every archive.</li>
	 * <li>{@link ChecksumPolicy#STRICT_JAR_ONLY}: only main jars, see
	 * {@link #isMainJar(Archive)}.</li>
	 * <li>{@link ChecksumPolicy#LENIENT}: no archive.</li>
	 * </ul>
	 *
	 * @param archive the archive
	 * @return {@code true} if the archive must have an entry
	 */
	public boolean isRequired(Archive archive) {
		return switch (checksumPolicy) {
			case STRICT -> true;
			case STRICT_JAR_ONLY -> isMainJar(archive);
			case LENIENT -> false;
		};
	}

	/**
	 * Answer whether the given archive is a main jar: an archive with the
	 * extension {@code jar} and without a classifier.
	 *
	 * @param archive the archive
	 * @return {@code true} if the archive is a main jar
	 */
	public static boolean isMainJar(Archive archive) {
		return !archive.hasClassifier() && Archive.JAR_EXTENSION.equals(archive.extension);
	}

	/**
	 * Trust the given files of a release, i.e. artifacts that were produced
	 * and released by this workspace. The trusted checksums of the archives
	 * that must have an entry (see {@link #isRequired(Archive)}) or already
	 * have one are added or overwritten, and the file is saved and read again.
	 * The other archives are ignored. The hash type of an existing entry is
	 * retained, new entries use {@code sha1}.
	 *
	 * @param released the released archives and their files
	 * @return the archives whose trusted checksums were added or overwritten
	 * @throws Exception if the file cannot be read or written
	 */
	public synchronized List<Archive> trust(Map<Archive, File> released) throws Exception {
		if (sidecarFile == null || released.isEmpty()) {
			return List.of();
		}
		String oldContent = sidecarFile.isFile() ? IO.collect(sidecarFile) : null;
		Map<Archive, ArtifactChecksum> trusted = new LinkedHashMap<>();
		if (oldContent != null) {
			read(oldContent).forEach(acs -> trusted.putIfAbsent(acs.archive(), acs));
		}
		List<Archive> changed = new ArrayList<>();
		for (Map.Entry<Archive, File> entry : released.entrySet()) {
			Archive archive = entry.getKey();
			ArtifactChecksum old = trusted.get(archive);
			if (old == null && !isRequired(archive)) {
				continue;
			}
			String hashType = old != null ? old.hashType() : "sha1";
			String hash = computeHash(entry.getValue(), hashType);
			if (old == null || !old.hash()
				.equalsIgnoreCase(hash)) {
				trusted.put(archive, new ArtifactChecksum(archive, hashType, hash));
				changed.add(archive);
			}
		}
		if (changed.isEmpty()) {
			return List.of();
		}
		StringBuilder sb = new StringBuilder();
		sb.append(HEADER)
			.append('\n');
		trusted.values()
			.stream()
			.sorted(Comparator.comparing(acs -> acs.archive()
				.toString()))
			.forEach(acs -> sb.append(acs.archive())
				.append('=')
				.append(acs.hashType())
				.append(':')
				.append(acs.hash())
				.append('\n'));
		File parent = sidecarFile.getAbsoluteFile()
			.getParentFile();
		if (parent != null) {
			IO.mkdirs(parent);
		}
		IO.store(sb.toString(), sidecarFile);
		open();
		return List.copyOf(changed);
	}

	public void open() throws IOException {
		if (sidecarFile == null || !sidecarFile.isFile()) {
			return;
		}
		indexExists = true;
		trustedChecksumCache.clear(); // Clear validation cache
		Collection<ArtifactChecksum> set = read(IO.collect(sidecarFile));
		index = set.stream()
			.collect(Collectors.toMap(acs -> acs.archive(), acs -> acs));

	}

	public static void createTrustedChecksumFile(IMavenRepo repo, File checksumFile, Collection<Archive> archives)
		throws Exception {

		if (checksumFile == null || archives == null) {
			return;
		}

		if (checksumFile.isDirectory()) {
			throw new IllegalArgumentException("Trusted Checksum file must not be a directory: " + checksumFile);
		}

		try (FileOutputStream fos = new FileOutputStream(
			checksumFile);
			BufferedWriter writer = new BufferedWriter(new OutputStreamWriter(fos, StandardCharsets.UTF_8))) {

			writer.write(HEADER);
			writer.newLine();

			List<Archive> sorted = archives.stream()
				.sorted(Comparator.comparing(Archive::toString))
				.toList();

			for (Archive arch : sorted) {
				File localFile = repo.toLocalFile(arch);
				String line = arch.toString() + "=sha1:" + SHA1.digest(localFile)
					.asHex();
				writer.write(line);
				writer.newLine();
			}
			writer.flush();
		}
	}

	/**
	 * The outcome of
	 * {@link TrustedChecksums#updateTrustedChecksumFile(IMavenRepo, File, Collection, boolean)}.
	 *
	 * @param added archives that had no trusted checksum and were added
	 * @param removed archives that had a trusted checksum but are no longer in
	 *            the given archives and were removed
	 * @param updated archives whose actual checksum differs from their trusted
	 *            checksum and whose trusted checksum was overwritten. These are
	 *            snapshots and, when {@code force} was used, all changed
	 *            archives.
	 * @param kept archives whose actual checksum differs from their trusted
	 *            checksum and whose trusted checksum was kept. These archives
	 *            fail the trusted checksum verification.
	 * @param failed archives for which no file could be obtained. An existing
	 *            trusted checksum of such an archive was kept.
	 */
	public record UpdateResult(List<Archive> added, List<Archive> removed, List<Archive> updated,
		List<Archive> kept, List<Archive> failed) {

		@Override
		public String toString() {
			return String.format("added=%s, removed=%s, updated=%s, kept=%s, failed=%s", added, removed, updated,
				kept, failed);
		}
	}

	/**
	 * Create or update the trusted checksums file for the given archives.
	 * <p>
	 * Unlike
	 * {@link #createTrustedChecksumFile(IMavenRepo, File, Collection)}, this
	 * method keeps the trust in an existing file:
	 * <ul>
	 * <li>archives without a trusted checksum are added,</li>
	 * <li>trusted checksums of archives that are not in {@code archives} are
	 * removed,</li>
	 * <li>trusted checksums that differ from the checksum of the actual file
	 * are <b>kept</b> and reported in {@link UpdateResult#kept()}, unless
	 * {@code force} is {@code true} or the archive is a snapshot. Then they are
	 * overwritten and reported in {@link UpdateResult#updated()}.</li>
	 * </ul>
	 * The files are obtained with {@link IMavenRepo#get(Archive)}, so missing
	 * files are downloaded. The {@code repo} must therefore not verify the
	 * trusted checksums itself, otherwise this method fails for exactly the
	 * archives it should handle. The hash type of an existing entry is
	 * retained, new entries use {@code sha1}. The file is only written when
	 * its content changes.
	 *
	 * @param repo the repository to obtain the files from, must not verify
	 *            trusted checksums
	 * @param checksumFile the trusted checksums file
	 * @param archives the archives that must be in the file
	 * @param force overwrite trusted checksums that differ from the actual
	 *            files
	 * @return the outcome
	 * @throws Exception if the file cannot be read or written
	 */
	public static UpdateResult updateTrustedChecksumFile(IMavenRepo repo, File checksumFile,
		Collection<Archive> archives, boolean force) throws Exception {
		return updateTrustedChecksumFile(repo, checksumFile, archives, List.of(), force);
	}

	/**
	 * Create or update the trusted checksums file for the given archives and
	 * optional archives, see
	 * {@link #updateTrustedChecksumFile(IMavenRepo, File, Collection, boolean)}.
	 * <p>
	 * An optional archive is handled like the other archives if it exists. If
	 * it does not exist, it is not an error: it gets no entry and an existing
	 * entry is removed. Use this for the archives a repository fetches on
	 * demand and that may not exist, e.g. the sources jars. If an optional
	 * archive cannot be obtained for another reason, it is reported as failed
	 * and its existing entry is kept.
	 *
	 * @param repo the repository to obtain the files from, must not verify
	 *            trusted checksums
	 * @param checksumFile the trusted checksums file
	 * @param archives the archives that must be in the file
	 * @param optional the archives that must be in the file if they exist
	 * @param force overwrite trusted checksums that differ from the actual
	 *            files
	 * @return the outcome
	 * @throws Exception if the file cannot be read or written
	 */
	public static UpdateResult updateTrustedChecksumFile(IMavenRepo repo, File checksumFile,
		Collection<Archive> archives, Collection<Archive> optional, boolean force) throws Exception {
		Objects.requireNonNull(repo, "repo");
		Objects.requireNonNull(checksumFile, "checksumFile");
		Objects.requireNonNull(archives, "archives");
		Objects.requireNonNull(optional, "optional");

		if (checksumFile.isDirectory()) {
			throw new IllegalArgumentException("Trusted Checksum file must not be a directory: " + checksumFile);
		}

		String oldContent = checksumFile.isFile() ? IO.collect(checksumFile) : null;
		Map<Archive, ArtifactChecksum> trusted = new LinkedHashMap<>();
		if (oldContent != null) {
			read(oldContent).forEach(acs -> trusted.putIfAbsent(acs.archive(), acs));
		}

		Set<Archive> required = new HashSet<>(archives);
		List<Archive> sorted = Stream.concat(archives.stream(), optional.stream())
			.distinct()
			.sorted(Comparator.comparing(Archive::toString))
			.toList();
		Set<Archive> absent = new HashSet<>();

		List<Archive> added = new ArrayList<>();
		List<Archive> updated = new ArrayList<>();
		List<Archive> kept = new ArrayList<>();
		List<Archive> failed = new ArrayList<>();
		List<ArtifactChecksum> result = new ArrayList<>();

		for (Archive archive : sorted) {
			ArtifactChecksum old = trusted.get(archive);
			File file;
			try {
				file = getFile(repo, archive);
			} catch (FileNotFoundException e) {
				file = null;
				if (!required.contains(archive)) {
					absent.add(archive); // an optional archive does not exist
					continue;
				}
			}
			if (file == null) {
				failed.add(archive);
				if (old != null) {
					result.add(old);
				}
				continue;
			}
			String hashType = old != null ? old.hashType() : "sha1";
			String hash = computeHash(file, hashType);
			if (old == null) {
				added.add(archive);
				result.add(new ArtifactChecksum(archive, hashType, hash));
			} else if (old.hash()
				.equalsIgnoreCase(hash)) {
				result.add(old);
			} else if (force || archive.isSnapshot()) {
				// snapshots are mutable, their checksum is expected to change
				updated.add(archive);
				result.add(new ArtifactChecksum(archive, hashType, hash));
			} else {
				kept.add(archive);
				result.add(old);
			}
		}

		Set<Archive> wanted = new HashSet<>(sorted);
		wanted.removeAll(absent);
		List<Archive> removed = trusted.keySet()
			.stream()
			.filter(archive -> !wanted.contains(archive))
			.sorted(Comparator.comparing(Archive::toString))
			.toList();

		StringBuilder sb = new StringBuilder();
		sb.append(HEADER)
			.append('\n');
		for (ArtifactChecksum acs : result) {
			sb.append(acs.archive())
				.append('=')
				.append(acs.hashType())
				.append(':')
				.append(acs.hash())
				.append('\n');
		}
		String newContent = sb.toString();
		if (!newContent.equals(oldContent)) {
			File parent = checksumFile.getAbsoluteFile()
				.getParentFile();
			if (parent != null) {
				IO.mkdirs(parent);
			}
			IO.store(newContent, checksumFile);
		}
		return new UpdateResult(List.copyOf(added), removed, List.copyOf(updated), List.copyOf(kept),
			List.copyOf(failed));
	}

	/*
	 * Get the file of an archive, or null if it cannot be obtained.
	 * @throws FileNotFoundException if the archive does not exist
	 */
	private static File getFile(IMavenRepo repo, Archive archive) throws FileNotFoundException {
		try {
			File file = repo.get(archive)
				.getValue();
			if (file == null) {
				// a local only repository resolves a missing file to null
				throw new FileNotFoundException(archive.toString());
			}
			return file.isFile() ? file : null;
		} catch (Exception e) {
			Throwable cause = Exceptions.unrollCause(e, InvocationTargetException.class);
			if (cause instanceof FileNotFoundException fnfe) {
				throw fnfe;
			}
			logger.debug("Failed to get {} for the trusted checksums file", archive, e);
			return null;
		}
	}

	/**
	 * The sources jars of the main jars of the given archives, see
	 * {@link #isMainJar(Archive)}. Repositories fetch these on demand, e.g.
	 * when Bndtools asks for the sources of a bundle.
	 *
	 * @param archives the archives
	 * @return the sources jars
	 */
	public static List<Archive> sourcesArchives(Collection<Archive> archives) {
		return archives.stream()
			.filter(TrustedChecksums::isMainJar)
			.map(archive -> archive.getOther(Archive.JAR_EXTENSION, Archive.SOURCES_CLASSIFIER))
			.toList();
	}

	/**
	 * Parses the content of a .checksums file and returns the ArtifactCheckSum
	 * entries.
	 *
	 * @param source content of the trusted checksum file as a String
	 * @return the parsed de-duplicated ArtifactChecksum entries
	 */
	public static List<ArtifactChecksum> read(String source) {
		Set<ArtifactChecksum> archives = Strings.splitLinesAsStream(source)
			.map(s -> ArtifactChecksum.parse(s))
			.filter(Objects::nonNull)
			.collect(Collectors.toCollection(LinkedHashSet::new));
		return List.copyOf(archives);
	}

	record ArtifactChecksum(Archive archive, String hashType, String hash) {
		public static ArtifactChecksum parse(String line) {

			line = line.trim();

			if (line.startsWith("#") || line.isEmpty())
				return null;

			String[] parts = line.split("=", 2);
			if (parts.length != 2) {
				throw new IllegalArgumentException("Invalid checksum line format: " + line);
			}

			Archive archive = Archive.valueOf(parts[0].trim());

			String rhs = parts[1].trim();
			int colon = rhs.indexOf(':');
			if (colon < 0) {
				throw new IllegalArgumentException("Missing hash type separator: " + line);
			}

			String hashType = rhs.substring(0, colon)
				.trim();
			String hash = rhs.substring(colon + 1)
				.trim();

			return new ArtifactChecksum(archive, hashType, hash);
		}
	}

	public static String computeHash(File file, String hashType) throws Exception {
		return switch (hashType.toLowerCase()) {
			case "sha-256", "sha256" -> SHA256.digest(file)
				.asHex();
			case "sha-512", "sha512" -> SHA512.digest(file)
				.asHex();
			case "md5" -> MD5.digest(file)
				.asHex();
			case "sha1", "sha-1" -> SHA1.digest(file)
				.asHex();
			default -> throw new IllegalArgumentException("Unsupported hash type: " + hashType);
		};
	}

	@Override
	public String toString() {
		return sidecarFile != null ? String.valueOf(sidecarFile) : "-";
	}


	public static class TrustedChecksumException extends RuntimeException {

		private static final long serialVersionUID = 1L;

		public TrustedChecksumException(String message, Throwable cause) {
			super(message, cause);
		}

	}

	private record TrustedChecksumCacheKey(Archive archive, File file, long lastModified, long length,
		String hashType,
		String expectedHash) {
		public static TrustedChecksumCacheKey from(Archive archive, File file, ArtifactChecksum expected) {
			return new TrustedChecksumCacheKey(archive, file.getAbsoluteFile(), file.lastModified(), file.length(),
				expected.hashType(), expected.hash());
		}
	}
}
