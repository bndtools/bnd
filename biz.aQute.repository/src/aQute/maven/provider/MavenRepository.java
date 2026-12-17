package aQute.maven.provider;

import java.io.Closeable;
import java.io.File;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Properties;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.regex.Matcher;

import org.osgi.util.promise.Deferred;
import org.osgi.util.promise.Promise;
import org.osgi.util.promise.PromiseFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import aQute.bnd.repository.maven.provider.SonatypeMode;
import aQute.bnd.service.url.State;
import aQute.bnd.service.url.TaggedData;
import aQute.bnd.version.MavenVersion;
import aQute.lib.io.IO;
import aQute.lib.strings.Strings;
import aQute.maven.api.Archive;
import aQute.maven.api.IMavenRepo;
import aQute.maven.api.Program;
import aQute.maven.api.Release;
import aQute.maven.api.Revision;
import aQute.service.reporter.Reporter;

public class MavenRepository implements IMavenRepo, Closeable {
	final static Logger							logger			= LoggerFactory.getLogger(MavenRepository.class);
	private final File							base;
	private final String						id;
	private final List<MavenBackingRepository>	release			= new ArrayList<>();
	private final MavenBackingRepository		stagingRepository;
	private final List<MavenBackingRepository>	snapshot		= new ArrayList<>();
	private final PromiseFactory				promiseFactory;
	private final boolean						localOnly;
	private final Map<Revision, Promise<POM>>	poms			= new WeakHashMap<>();
	private final Reporter						reporter;
	@SuppressWarnings("removal")
	private SonatypeMode						sonatypeMode	= SonatypeMode.NONE;
	private String								sonatypeReleaseUrl	= null;
	private String								sonatypeSnapshotUrl	= null;
	private TrustedChecksums					trustedChecksums;
	private volatile Set<Archive>				pomArchives;

	public MavenRepository(File base, String id, List<MavenBackingRepository> release,
		List<MavenBackingRepository> snapshot, Executor executor, Reporter reporter) throws Exception {
		this(base, id, release, null, snapshot, executor, reporter);
	}

	public MavenRepository(File base, String id, List<MavenBackingRepository> release,
		MavenBackingRepository stagingRepository, List<MavenBackingRepository> snapshot, Executor executor,
		Reporter reporter) throws Exception {
		this.base = base;
		this.id = id;
		this.stagingRepository = stagingRepository;
		if (release != null)
			this.release.addAll(release);
		if (snapshot != null)
			this.snapshot.addAll(snapshot);

		this.promiseFactory = new PromiseFactory(Objects.requireNonNull(executor));
		this.localOnly = this.release.isEmpty() && this.snapshot.isEmpty();
		IO.mkdirs(base);
		this.reporter = reporter;
	}

	@Override
	public List<Revision> getRevisions(Program program) throws Exception {
		List<Revision> revisions = new ArrayList<>();

		for (MavenBackingRepository mbr : release)
			mbr.getRevisions(program, revisions);

		for (MavenBackingRepository mbr : snapshot)
			if (!release.contains(mbr))
				mbr.getRevisions(program, revisions);

		return revisions;
	}

	@Override
	public List<Archive> getSnapshotArchives(Revision revision) throws Exception {

		if (!revision.isSnapshot())
			return null;

		List<Archive> archives = new ArrayList<>();
		for (MavenBackingRepository mbr : snapshot) {
			List<Archive> snapshotArchives = mbr.getSnapshotArchives(revision);
			archives.addAll(snapshotArchives);
		}
		if (archives.isEmpty()) {
			reporter.error("No metadata for revision %s", revision);
		}

		return archives;
	}

	@Override
	public Archive getResolvedArchive(Revision revision, String extension, String classifier) throws Exception {
		if (revision.isSnapshot()) {
			for (MavenBackingRepository mbr : snapshot) {
				MavenVersion v = mbr.getVersion(revision, false);
				if (v != null)
					return revision.archive(v, extension, classifier);
			}
			reporter.error("No metadata for revision %s", revision);
			return null;
		} else {
			return revision.archive(extension, classifier);
		}
	}

	@Override
	public Release release(final Revision revision, final Properties context) throws Exception {
		logger.debug("Release {} to {}", revision, this);
		if (revision.isSnapshot()) {
			return new SnapshotReleaser(this, revision, snapshot.isEmpty() ? null : snapshot.get(0), context);
		}

		MavenBackingRepository releaseRepo = stagingRepository;
		if (releaseRepo == null) {
			releaseRepo = release.isEmpty() ? null : release.get(0);
		}

		return new Releaser(this, revision, releaseRepo, context);
	}

	@Override
	public Promise<File> get(final Archive archive) throws Exception {
		return get(archive, true, false);
	}

	@Override
	public Promise<File> get(Archive archive, boolean force) throws Exception {
		return get(archive, true, force);
	}

	private Promise<File> get(Archive archive, boolean thrw, boolean force) throws Exception {
		final File file = toLocalFile(archive);

		if (file.isFile() && !archive.isSnapshot()) {
			return promiseFactory.resolved(file);
		}

		if (localOnly || (!force && isFresh(file))) {
			return promiseFactory.resolved(file.isFile() ? file : null);
		}

		return promiseFactory.submit(() -> {
			File f = getFile(archive, file, force);
			if (thrw && f == null) {
				throw new FileNotFoundException(
					"For Maven artifact " + archive + " from " + (archive.isSnapshot() ? snapshot : release));
			}
			return f;
		});
	}

	private boolean isFresh(File file) {
		if (!file.isFile())
			return false;

		long now = System.currentTimeMillis();
		long diff = now - file.lastModified();
		return diff < TimeUnit.DAYS.toMillis(1);
	}

	File getFile(Archive archive, File file, boolean force) throws Exception {
		State result = null;

		if (archive.isSnapshot()) {
			Archive resolved = resolveSnapshot(archive, force);
			if (resolved == null) {
				// Cannot resolved snapshot
				if (file.isFile()) // use local copy
					return file;
				return null;
			}
			result = fetch(snapshot, resolved.remotePath, file);
		}

		if (result == null)
			result = fetch(release, archive.remotePath, file);

		if (result == null)
			throw new IllegalStateException("Neither release nor remote repo set");

		switch (result) {
			case NOT_FOUND :
				return null;
			case OTHER :
				throw new IOException("Could not fetch " + archive.toString());

			case UNMODIFIED :
			case UPDATED :
			default :
				checkTrustedChecksum(archive, file);
				return file;
		}
	}

	private State fetch(List<MavenBackingRepository> mbrs, String remotePath, File file) throws Exception {
		State error = State.NOT_FOUND;

		for (MavenBackingRepository mbr : mbrs) {
			TaggedData fetch = mbr.fetch(remotePath, file);
			switch (fetch.getState()) {
				case NOT_FOUND :
					break;
				case OTHER :
					error = State.OTHER;
					logger.error("Fetching artifact gives error {} : {} {}", remotePath, fetch.getResponseCode(),
						fetch);
					break;

				case UNMODIFIED :
				case UPDATED :
					return fetch.getState();
			}
		}
		return error;
	}

	@Override
	public Archive resolveSnapshot(Archive archive) throws Exception {
		return resolveSnapshot(archive, false);
	}

	@Override
	public Archive resolveSnapshot(Archive archive, boolean force) throws Exception {
		if (!force && archive.isResolved())
			return archive;

		for (MavenBackingRepository mbr : snapshot) {
			MavenVersion version = mbr.getVersion(archive.revision, force);
			if (version != null)
				return archive.resolveSnapshot(version);
		}
		reporter.error("No metadata for revision %s", archive.revision);
		return null;
	}

	public File toLocalFile(String path) {
		return IO.getFile(base, path);
	}

	@Override
	public File toLocalFile(Archive archive) {
		File file = toLocalFile(archive.localPath);
		checkTrustedChecksum(archive, file);
		return file;
	}

	@Override
	public long getLastUpdated(Revision revision) throws Exception {
		if (revision.isSnapshot()) {
			File metafile = toLocalFile(revision.metadata(id));
			return metafile.lastModified();
		} else {
			File dir = toLocalFile(revision.path);
			return dir.lastModified();
		}
	}

	@Override
	public Archive getArchive(String s) throws Exception {
		Matcher matcher = ARCHIVE_P.matcher(Strings.trim(s));
		if (!matcher.matches())
			return null;

		String group = Strings.trim(matcher.group("group"));
		String artifact = Strings.trim(matcher.group("artifact"));
		String extension = Strings.trim(matcher.group("extension"));
		String classifier = Strings.trim(matcher.group("classifier"));
		String version = Strings.trim(matcher.group("version"));

		return Program.valueOf(group, artifact)
			.version(version)
			.archive(extension, classifier);
	}

	@Override
	public void close() throws IOException {
		for (MavenBackingRepository mbr : snapshot)
			IO.close(mbr);
		for (MavenBackingRepository mbr : release)
			IO.close(mbr);
	}

	@Override
	public URI toRemoteURI(Archive archive) throws Exception {
		if (archive.revision.isSnapshot()) {
			if (!snapshot.isEmpty()) {
				return snapshot.get(0)
					.toURI(archive.remotePath);
			}
		} else if (!release.isEmpty()) {
			return release.get(0)
				.toURI(archive.remotePath);
		}
		return toLocalFile(archive).toURI();
	}

	public void store(Archive archive, InputStream in) throws IOException {
		File file = IO.getFile(base, archive.localPath);
		IO.copy(in, file);
	}

	@Override
	public boolean refresh() throws IOException {
		snapshot.forEach(MavenBackingRepository::refreshSnapshots);
		release.forEach(MavenBackingRepository::refreshSnapshots);
		return false;
	}

	@Override
	public String toString() {
		return "MavenRepository [base=" + base + ", id=" + id + ", release=" + release + ", snapshot=" + snapshot
			+ ", localOnly=" + localOnly + "]";
	}

	@Override
	public String getName() {
		return id;
	}

	@Override
	public POM getPom(InputStream pomFile) throws Exception {
		return new POM(this, pomFile, true);
	}

	private POM getPom(File pomFile) throws Exception {
		return new POM(this, pomFile, true);
	}

	@Override
	public POM getPom(Revision revision) throws Exception {
		if (revision == null) {
			return null;
		}
		return getPomPromise(revision).getValue();
	}

	private Promise<POM> getPomPromise(final Revision revision) throws Exception {
		Deferred<POM> deferred;
		synchronized (poms) {
			Promise<POM> promise = poms.get(revision);
			// a failed promise is removed by its onFailure callback, which
			// runs asynchronously: do not return it in the meantime
			if (promise != null && !(promise.isDone() && promise.getFailure() != null)) {
				return promise;
			}
			deferred = promiseFactory.deferred();
			poms.put(revision, deferred.getPromise());
		}
		Archive pomArchive = revision.getPomArchive();
		Promise<File> file;
		try {
			file = get(pomArchive, false, false);
		} catch (Exception e) {
			// e.g. a trusted checksum failure of a local file. Resolve the
			// deferred, otherwise later calls for this revision wait forever
			file = promiseFactory.failed(e);
		}
		Promise<POM> promise = deferred.getPromise();
		promise.onFailure(e -> {
			// do not cache failures, e.g. a trusted checksum failure may
			// be fixed by updating the trusted checksums file
			synchronized (poms) {
				poms.remove(revision, promise);
			}
		});
		deferred.resolveWith(file.map(pomFile -> {
			if (pomFile == null) {
				return null;
			}
			Set<Archive> recorded = pomArchives;
			if (recorded != null) {
				recorded.add(pomArchive);
			}
			try {
				return getPom(pomFile);
			} catch (Exception e) {
				logger.error("Failed to parse pom {} from file {}", revision, pomFile, e);
				return null;
			}
		}));
		return promise;
	}

	@Override
	public List<MavenBackingRepository> getSnapshotRepositories() {
		return Collections.unmodifiableList(snapshot);
	}

	public MavenBackingRepository getStagingRepository() {
		return stagingRepository;
	}

	@Override
	public List<MavenBackingRepository> getReleaseRepositories() {
		return Collections.unmodifiableList(release);
	}

	@Override
	public boolean isLocalOnly() {
		return localOnly;
	}

	@Override
	public boolean exists(Archive archive) throws Exception {
		File file = File.createTempFile(Archive.POM_EXTENSION, ".xml");
		try {
			File result = getFile(archive.getPomArchive(), file, false);
			return result != null;
		} catch (Exception e) {
			return false;
		} finally {
			IO.delete(file);
		}
	}

	public void clear(Revision revision) {
		synchronized (poms) {
			poms.remove(revision);
		}
	}

	@SuppressWarnings("removal")
	public void setSonatypeMode(SonatypeMode sonatypeMode) {
		this.sonatypeMode = sonatypeMode;
	}

	@SuppressWarnings("removal")
	public SonatypeMode getSonatypeMode() {
		return sonatypeMode;
	}

	public void setSonatypePublisherUrl(String sonatypeReleaseUrl) {
		this.sonatypeReleaseUrl = sonatypeReleaseUrl;
	}

	public String getSonatypePublisherUrl() {
		return sonatypeReleaseUrl;
	}

	public void setSonatypePublishSnapshotUrl(String sonatypeSnapshotUrl) {
		this.sonatypeSnapshotUrl = sonatypeSnapshotUrl;
	}

	public String getSonatypePublishSnapshotUrl() {
		return sonatypeSnapshotUrl;
	}

	/**
	 * Start recording the pom archives that are obtained through
	 * {@link #getPom(Revision)}. This includes the poms obtained while parsing
	 * other poms, e.g. parent poms and imported BOMs. Poms that are already
	 * cached by this repository are not obtained again and therefore not
	 * recorded, so call this on a new repository.
	 *
	 * @see #getRecordedPomArchives()
	 */
	public void recordPomArchives() {
		if (pomArchives == null) {
			pomArchives = ConcurrentHashMap.newKeySet();
		}
	}

	/**
	 * The pom archives that were obtained through {@link #getPom(Revision)}
	 * since {@link #recordPomArchives()} was called.
	 *
	 * @return the recorded pom archives, empty if recording was not started
	 */
	public Set<Archive> getRecordedPomArchives() {
		Set<Archive> recorded = pomArchives;
		return recorded == null ? Set.of() : Set.copyOf(recorded);
	}

	public void setTrustedChecksums(TrustedChecksums trustedChecksums) {
		this.trustedChecksums = trustedChecksums;
	}

	private boolean checkTrustedChecksum(Archive archive, File file) {
		if (trustedChecksums == null || archive == null || file == null || !file.isFile()) {
			return false;
		}

		return trustedChecksums.checkTrustedChecksum(archive, file);
	}

}
