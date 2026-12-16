package aQute.bnd.repository.p2.provider;

import static aQute.bnd.osgi.repository.ResourcesRepository.toResourcesRepository;
import static aQute.bnd.osgi.resource.ResourceUtils.toVersion;

import java.io.Closeable;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.URI;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Objects;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;
import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.jar.Manifest;

import org.osgi.framework.namespace.IdentityNamespace;
import org.osgi.resource.Capability;
import org.osgi.resource.Requirement;
import org.osgi.resource.Resource;
import org.osgi.util.promise.Promise;
import org.osgi.util.promise.PromiseFactory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import aQute.bnd.http.HttpClient;
import aQute.bnd.osgi.Jar;
import aQute.bnd.osgi.repository.BridgeRepository;
import aQute.bnd.osgi.repository.BridgeRepository.ResourceInfo;
import aQute.bnd.osgi.repository.ResourcesRepository;
import aQute.bnd.osgi.repository.XMLResourceGenerator;
import aQute.bnd.osgi.repository.XMLResourceParser;
import aQute.bnd.osgi.resource.CapReqBuilder;
import aQute.bnd.osgi.resource.ResourceBuilder;
import aQute.bnd.osgi.resource.ResourceUtils;
import aQute.bnd.osgi.resource.ResourceUtils.ContentCapability;
import aQute.bnd.service.RepositoryPlugin.DownloadListener;
import aQute.bnd.service.resource.SupportingResource;
import aQute.bnd.service.url.State;
import aQute.bnd.service.url.TaggedData;
import aQute.bnd.util.repository.DownloadListenerPromise;
import aQute.bnd.version.Version;
import aQute.lib.io.IO;
import aQute.libg.cryptography.MD5;
import aQute.libg.filelock.ProcessLock;
import aQute.p2.api.Artifact;
import aQute.p2.api.ArtifactProvider;
import aQute.p2.packed.Unpack200;
import aQute.p2.provider.EclipsePlatform;
import aQute.p2.provider.Feature;
import aQute.p2.provider.P2Impl;
import aQute.p2.provider.TargetImpl;
import aQute.service.reporter.Reporter;

/**
 * This class maintains an OBR index but gets its sources from a P2 or
 * TargetPlatform.
 */
class P2Indexer implements Closeable {
	private final static Logger				logger		= LoggerFactory.getLogger(P2Indexer.class);
	private static final long				MAX_STALE	= TimeUnit.DAYS.toMillis(100);
	/**
	 * How long to wait for another process that reads the same repository
	 * before the index is read without the lock.
	 */
	static volatile long					lockTimeout	= TimeUnit.MINUTES.toMillis(10);
	private final Reporter					reporter;
	private final Unpack200					processor;
	final File								location;
	final URI								url;
	final String							name;
	final String							urlHash;
	final File								indexFile;
	final File								lockFile;
	private final HttpClient				client;
	private final PromiseFactory			promiseFactory;
	private final File						buildDir;
	private volatile BridgeRepository		bridge;
	private static final SupportingResource	RECOVERY	= new ResourceBuilder().build();
	private static final String				ECLIPSE_FEATURE_CAPABILITY	= "org.eclipse.update.feature";

	P2Indexer(Unpack200 processor, Reporter reporter, File location, HttpClient client, URI url, String name)
		throws Exception {
		this(processor, reporter, location, new File(location, "index.xml.gz"), client, url, name);
	}

	P2Indexer(Unpack200 processor, Reporter reporter, File location, File indexFile, HttpClient client, URI url,
		String name) throws Exception {
		this(processor, reporter, location, indexFile, client, url, name, null);
	}

	/**
	 * @param buildDir the build directory (cnf) of the workspace owning the
	 *            files of this indexer, or {@code null} when they are not owned
	 *            by a build directory. Nothing is written once it is gone, and
	 *            it is never recreated.
	 */
	P2Indexer(Unpack200 processor, Reporter reporter, File location, File indexFile, HttpClient client, URI url,
		String name, File buildDir) throws Exception {
		this.buildDir = buildDir == null ? null : buildDir.getAbsoluteFile();
		this.processor = processor;
		this.reporter = reporter;
		this.location = location;
		this.indexFile = indexFile;
		this.client = client;
		this.promiseFactory = client.promiseFactory();
		this.url = url;
		this.name = name;
		this.urlHash = client.toName(url);
		if (this.indexFile.isDirectory())
			throw new IllegalArgumentException(this.indexFile + " is a directory, not an index file");
		File absoluteIndex = this.indexFile.getAbsoluteFile();
		this.lockFile = new File(absoluteIndex.getParentFile(), absoluteIndex.getName() + ".lock");
		ensureDirectory(this.location);

		validate();
		init();
	}

	private void init() throws Exception {
		bridge = new BridgeRepository(locked(() -> readRepository(indexFile)));
	}

	/**
	 * Reading a repository validates the index and, when it is missing or
	 * stale, downloads the artifacts and writes a new index. The lock makes
	 * another process that uses the same index wait for that result instead
	 * of doing the same work and replacing the index file concurrently.
	 */
	private <T> T locked(Callable<T> action) throws Exception {
		ProcessLock lock = null;
		// the lock creates missing parent directories
		ensureDirectory(lockFile.getParentFile());
		try {
			lock = ProcessLock.lock(lockFile, lockTimeout, TimeUnit.MILLISECONDS);
		} catch (TimeoutException | IOException e) {
			if (reporter != null)
				reporter.warning("%s: reading index %s without lock: %s", name, indexFile, e.getMessage());
			else
				logger.warn("{}: reading index {} without lock: {}", name, indexFile, e.getMessage());
		}
		try {
			return action.call();
		} finally {
			IO.close(lock);
		}
	}

	private void checkBuildDir() {
		if (buildDir != null && !buildDir.isDirectory())
			throw new IllegalStateException(
				"The workspace build directory " + buildDir + " no longer exists, not creating the p2 index");
	}

	/**
	 * Create a directory without ever recreating the build directory: the
	 * directories below it are created one by one, which fails when it was
	 * deleted in between.
	 */
	private void ensureDirectory(File dir) throws IOException {
		checkBuildDir();
		Path target = dir.getAbsoluteFile()
			.toPath();
		if (buildDir == null || !target.startsWith(buildDir.toPath())) {
			IO.mkdirs(dir);
			return;
		}
		Path path = buildDir.toPath();
		for (Path name : buildDir.toPath()
			.relativize(target)) {
			path = path.resolve(name);
			try {
				Files.createDirectory(path);
			} catch (FileAlreadyExistsException e) {
				if (!Files.isDirectory(path))
					throw e;
			}
		}
	}

	private void validate() {
		if (!this.location.isDirectory())
			throw new IllegalArgumentException("%s cannot be made a directory" + this.location);
	}

	File get(String bsn, Version version, Map<String, String> properties, DownloadListener... listeners)
		throws Exception {
		String requestedType = properties != null
			? properties.get(IdentityNamespace.CAPABILITY_TYPE_ATTRIBUTE)
			: null;

		Resource resource = findResource(bsn, version, requestedType);
		if (resource == null) {
			resource = getBridge().get(bsn, version);
		}
		if (resource == null)
			return null;

		ContentCapability contentCapability = ResourceUtils.getContentCapability(resource);

		if (contentCapability == null)
			return null;

		URI url = contentCapability.url();

		final File source = client.getCacheFileFor(url);
		// Features may share bsn+version with a bundle; use a distinct link
		// name to avoid overwriting the bundle in the cache (and vice versa)
		boolean isFeature = ResourceUtils.hasType(resource, ECLIPSE_FEATURE_CAPABILITY);
		final File link = new File(location, bsn + "-" + version + (isFeature ? ".feature.jar" : ".jar"));
		checkBuildDir();

		IO.createSymbolicLinkOrCopy(link, source);

		Promise<File> go = client.build()
			.useCache(MAX_STALE)
			.asTag()
			.async(url.toURL())
			.map(tag -> processor.unpackAndLinkIfNeeded(tag, link));

		if (listeners.length == 0)
			return go.getValue();

		new DownloadListenerPromise(reporter, name + ": get " + bsn + ";" + version + " " + url, go, listeners);
		return link;
	}

	private Resource findResource(String bsn, Version version, String requestedType) {
		if (!(getBridge().getRepository() instanceof ResourcesRepository resourcesRepo)) {
			return null;
		}

		org.osgi.framework.Version osgiVersion = org.osgi.framework.Version.parseVersion(version.toString());
		for (Resource resource : resourcesRepo.getResources()) {
			for (Capability identity : resource.getCapabilities(IdentityNamespace.IDENTITY_NAMESPACE)) {
				Object id = identity.getAttributes()
					.get(IdentityNamespace.IDENTITY_NAMESPACE);
				Object capVersion = identity.getAttributes()
					.get(IdentityNamespace.CAPABILITY_VERSION_ATTRIBUTE);
				Object capType = identity.getAttributes()
					.get(IdentityNamespace.CAPABILITY_TYPE_ATTRIBUTE);

				if (!bsn.equals(id) || !osgiVersion.equals(capVersion)) {
					continue;
				}

				// Filter by type: when requestedType is specified, it must match
				// When requestedType is null (default case), exclude features to prefer bundles
				if (requestedType != null) {
					if (!requestedType.equals(capType)) {
						continue;
					}
				} else {
					// Default case: when no specific type requested, skip Eclipse features
					// to ensure bundles are returned instead of empty feature containers
					if (ECLIPSE_FEATURE_CAPABILITY.equals(capType)) {
						continue;
					}
				}

				return resource;
			}
		}

		return null;
	}

	List<String> list(String pattern) throws Exception {
		return getBridge().list(pattern);
	}

	/**
	 * The versions of bsn, excluding Eclipse features which are only found
	 * when requested by type (important e.g. for -buildpath). A p2 repository
	 * can have a bundle and a feature with the same identity, and the bridge
	 * keeps one resource per identity, so a feature may hide the bundle.
	 */
	SortedSet<Version> versions(String bsn) throws Exception {
		BridgeRepository bridge = getBridge();
		Map<Version, ResourceInfo> versionInfos = bridge.versionInfos(bsn);

		TreeSet<Version> versions = new TreeSet<Version>();
		boolean hidden = false;
		Set<Entry<Version, ResourceInfo>> entrySet = versionInfos.entrySet();
		for (Entry<Version, ResourceInfo> entry : entrySet) {
			Resource resource = entry.getValue()
				.getResource();

			if (ResourceUtils.hasType(resource, ECLIPSE_FEATURE_CAPABILITY))
				hidden = true;
			else
				versions.add(entry.getKey());
		}
		if (!hidden)
			return versions;

		Requirement requirement = CapReqBuilder.createIdentityRequirement(bsn, null, null);
		bridge.getRepository()
			.findProviders(Collections.singleton(requirement))
			.getOrDefault(requirement, Collections.emptyList())
			.stream()
			.filter(capability -> !ResourceUtils.hasType(capability.getResource(), ECLIPSE_FEATURE_CAPABILITY))
			.map(capability -> capability.getAttributes()
				.get(IdentityNamespace.CAPABILITY_VERSION_ATTRIBUTE))
			.filter(Objects::nonNull)
			.map(v -> Version.parseVersion(v.toString()))
			.forEach(versions::add);
		return versions;
	}

	private ResourcesRepository readRepository(File index) throws Exception {
		if (index.isFile()) {
			try (XMLResourceParser xp = new XMLResourceParser(index.toURI())) {
				List<Resource> resources = xp.parse();
				if (urlHash.equals(xp.name()) && !requiresReindex(resources)) {
					return new ResourcesRepository(resources);
				}
			}
		}
		return save(readRepository());
	}

	/**
	 * Detect indexes written before feature requirements carried the
	 * {@link Feature#RELATION_ATTRIBUTE} provenance marker. Such stale caches
	 * are re-indexed once so feature expansion can distinguish members
	 * (plugins/includes) from mere dependencies (requires).
	 */
	private boolean requiresReindex(List<Resource> resources) {
		for (Resource resource : resources) {
			if (!ResourceUtils.hasType(resource, ECLIPSE_FEATURE_CAPABILITY))
				continue;

			List<Requirement> requirements = resource.getRequirements(IdentityNamespace.IDENTITY_NAMESPACE);
			if (requirements.isEmpty())
				continue;

			boolean marked = requirements.stream()
				.anyMatch(req -> req.getAttributes()
					.containsKey(Feature.RELATION_ATTRIBUTE));
			if (!marked) {
				logger.info("p2 index {} lacks feature relation markers, re-indexing", indexFile);
				return true;
			}
		}
		return false;
	}

	private ResourcesRepository readRepository() throws Exception {
		ArtifactProvider p2;
		if (isTargetPlatform(this.url))
			p2 = new TargetImpl(processor, client, this.url, promiseFactory);
		else
			p2 = new P2Impl(processor, client, this.url, promiseFactory);

		List<Artifact> artifacts = p2.getAllArtifacts();
		Set<ArtifactID> visitedArtifacts = new HashSet<>(artifacts.size());
		Set<URI> visitedURIs = new HashSet<>(artifacts.size());

		Promise<List<Resource>> all = artifacts.stream()
			.map(a -> {
				if (!visitedURIs.add(a.uri))
					return null;
				if (a.md5 != null) {
					ArtifactID id = new ArtifactID(a.id, toVersion(a.version), a.md5);
					if (!visitedArtifacts.add(id))
						return null;
				}
				Promise<SupportingResource> fetched = fetch(a, 2, 1000L)
					.map(tag -> processor.unpackAndLinkIfNeeded(tag, null))
					.map(file -> processArtifact(a, file))
					.recover(failed -> {
						logger.info("{}: Failed to create resource for {}", name, a.uri, failed.getFailure());
						return RECOVERY;
					});
				return fetched;
			})
			.map(a -> a)
			.filter(Objects::nonNull)
			.collect(promiseFactory.toPromise());

		return all.map(resources -> resources.stream()
			.filter(resource -> resource != RECOVERY)
			.collect(toResourcesRepository()))
			.getValue();
	}


	static boolean isTargetPlatform(URI repositoryUri) {
		String path = repositoryUri.getPath();
		if (path == null) {
			path = repositoryUri.getSchemeSpecificPart();
		}
		if (path == null) {
			return false;
		}
		int queryIndex = path.indexOf('?');
		if (queryIndex >= 0) {
			path = path.substring(0, queryIndex);
		}
		int fragmentIndex = path.indexOf('#');
		if (fragmentIndex >= 0) {
			path = path.substring(0, fragmentIndex);
		}
		return path.endsWith(".target");
	}

	private Promise<TaggedData> fetch(Artifact a, int retries, long delay) {
		return client.build()
			.useCache(MAX_STALE)
			.asTag()
			.async(a.uri)
			.then(success -> success.thenAccept(tag -> checkDownload(a, tag))
				.recoverWith(failed -> {
					if (retries < 1) {
						return null; // no recovery
					}
					logger.info("Retrying invalid download: {}. delay={}, retries={}", failed.getFailure()
						.getMessage(), delay, retries);
					@SuppressWarnings("unchecked")
					Promise<TaggedData> delayed = (Promise<TaggedData>) failed.delay(delay);
					return delayed
						.recoverWith(f -> fetch(a, retries - 1, Math.min(delay * 2L, TimeUnit.MINUTES.toMillis(10))));
				}));
	}

	private void checkDownload(Artifact a, TaggedData tag) throws Exception {
		if (tag.getState() != State.UPDATED) {
			return;
		}
		File file = tag.getFile();
		String remoteDigest = a.md5;
		if (remoteDigest != null) {
			String fileDigest = MD5.digest(file)
				.asHex();
			int start = 0;
			while (start < remoteDigest.length() && Character.isWhitespace(remoteDigest.charAt(start))) {
				start++;
			}
			for (int i = 0; i < fileDigest.length(); i++) {
				if (start + i < remoteDigest.length()) {
					char us = fileDigest.charAt(i);
					char them = remoteDigest.charAt(start + i);
					if (us == them || Character.toLowerCase(us) == Character.toLowerCase(them)) {
						continue;
					}
				}
				IO.delete(file);
				throw new IOException(
					String.format("Invalid content checksum %s for %s; expected %s", fileDigest, a.uri, remoteDigest));
			}
		} else if (a.download_size != -1L) {
			long download_size = file.length();
			if (download_size != a.download_size) {
				IO.delete(file);
				throw new IOException(String.format("Invalid content size %s for %s; expected %s", download_size, a.uri,
					a.download_size));
			}
		}
	}

	/**
	 * Process an artifact (bundle or feature) and convert it to an OSGi
	 * Resource
	 */
	private SupportingResource processArtifact(Artifact artifact, File file) throws Exception {
		ResourceBuilder rb = new ResourceBuilder();

		if (artifact.classifier == aQute.p2.api.Classifier.FEATURE) {
			// Process feature: parse it and add capabilities/requirements
			try (java.io.InputStream in = IO.stream(file)) {
				aQute.p2.provider.Feature feature = new aQute.p2.provider.Feature(in);
				feature.parse();
				Resource featureResource = feature.toResource();

				// Copy all capabilities and requirements from the feature resource
				for (Capability cap : featureResource.getCapabilities(null)) {
					aQute.bnd.osgi.resource.CapReqBuilder cb = new aQute.bnd.osgi.resource.CapReqBuilder(
						cap.getNamespace());
					cap.getAttributes()
						.forEach(cb::addAttribute);
					cap.getDirectives()
						.forEach(cb::addDirective);
					rb.addCapability(cb);
				}

				for (Requirement req : featureResource.getRequirements(null)) {
					aQute.bnd.osgi.resource.CapReqBuilder crb = new aQute.bnd.osgi.resource.CapReqBuilder(
						req.getNamespace());
					req.getAttributes()
						.forEach(crb::addAttribute);
					req.getDirectives()
						.forEach(crb::addDirective);
					rb.addRequirement(crb);
				}
			}
		}

		// Add content capability for the artifact (bundle or feature JAR)
		rb.addFile(file, artifact.uri);

		if (artifact.classifier != aQute.p2.api.Classifier.FEATURE)
			addPlatformFilter(rb, file);

		return rb.build();
	}

	/**
	 * A bundle for a specific platform (e.g. an SWT fragment) declares it in
	 * Eclipse-PlatformFilter; the resolver needs it to exclude other platforms.
	 */
	private void addPlatformFilter(ResourceBuilder rb, File file) {
		try (Jar jar = new Jar(file)) {
			Manifest manifest = jar.getManifest();
			if (manifest == null)
				return;

			CapReqBuilder platform = EclipsePlatform.requirement(manifest.getMainAttributes()
				.getValue(EclipsePlatform.FILTER_HEADER));
			if (platform != null)
				rb.addRequirement(platform);
		} catch (Exception e) {
			logger.debug("{}: cannot read {} of {}", name, EclipsePlatform.FILTER_HEADER, file, e);
		}
	}

	private ResourcesRepository save(ResourcesRepository repository) throws IOException, Exception {
		ensureDirectory(indexFile.getAbsoluteFile()
			.getParentFile());
		XMLResourceGenerator xrg = new XMLResourceGenerator();
		xrg.repository(repository)
			.name(urlHash);
		// Not XMLResourceGenerator.save(File), it recreates missing parent
		// directories. The temporary file fails when the directory is gone.
		File dir = indexFile.getAbsoluteFile()
			.getParentFile();
		File tmp = Files.createTempFile(dir.toPath(), "index", ".xml")
			.toFile();
		try {
			if (indexFile.getName()
				.endsWith(".gz"))
				xrg.compress();
			try (OutputStream out = IO.outputStream(tmp)) {
				xrg.save(out);
			}
			checkBuildDir();
			IO.rename(tmp, indexFile);
		} finally {
			IO.delete(tmp);
		}
		return repository;
	}

	Map<Requirement, Collection<Capability>> findProviders(Collection<? extends Requirement> requirements) {
		return getBridge().getRepository()
			.findProviders(requirements);
	}

	public void refresh() throws Exception {
		init();
	}

	@Override
	public void close() throws IOException {}

	BridgeRepository getBridge() {
		return bridge;
	}

	void reread() throws Exception {
		bridge = new BridgeRepository(locked(() -> {
			indexFile.delete();
			return readRepository(indexFile);
		}));
	}

	/**
	 * Get all features available in this P2 repository.
	 *
	 * @return a list of features, or empty list if none available
	 * @throws Exception if an error occurs while fetching features
	 */
	public List<Feature> getFeatures() throws Exception {
		List<Feature> features = new ArrayList<>();

		// IMPORTANT: We must get resources directly from the repository's raw list.
		// BridgeRepository uses a Map<BSN,Version> which drops duplicate entries.
		// P2 repositories can have BOTH a bundle AND a feature with the same ID/version.
		aQute.bnd.osgi.repository.ResourcesRepository resourcesRepo =
			(aQute.bnd.osgi.repository.ResourcesRepository) getBridge().getRepository();
		List<Resource> allResources = resourcesRepo.getResources();

		// Filter resources with type=org.eclipse.update.feature in identity capability
		for (Resource resource : allResources) {
			List<Capability> identities = resource.getCapabilities(IdentityNamespace.IDENTITY_NAMESPACE);
			for (Capability identity : identities) {
				Object type = identity.getAttributes().get(IdentityNamespace.CAPABILITY_TYPE_ATTRIBUTE);
				if (ECLIPSE_FEATURE_CAPABILITY.equals(type)) {
					String featureId = (String) identity.getAttributes().get(IdentityNamespace.IDENTITY_NAMESPACE);
					logger.debug("Processing feature resource: {}", featureId);

					// Try to extract the full feature from the JAR
					Feature feature = extractFeatureFromResource(resource);
					if (feature == null) {
						// If extraction fails, create a minimal feature from resource metadata
						logger.debug("Full extraction failed for {}, creating minimal feature", featureId);
						feature = createMinimalFeatureFromResource(resource);
						if (feature == null) {
							logger.debug("Minimal feature creation also failed for {}", featureId);
						}
					}
					if (feature != null) {
						features.add(feature);
						logger.debug("Added feature: {} version {}", feature.getId(), feature.getVersion());
					}
					break;
				}
			}
		}

		return features;
	}

	/**
	 * Get a specific feature by ID and version.
	 *
	 * @param id the feature ID
	 * @param version the feature version
	 * @return the feature, or null if not found
	 * @throws Exception if an error occurs while fetching the feature
	 */
	public Feature getFeature(String id, String version) throws Exception {
		// Get all resources from the repository
		org.osgi.service.repository.Repository repository = getBridge().getRepository();

		// Create a wildcard requirement to find all identity capabilities
		aQute.bnd.osgi.resource.RequirementBuilder rb = new aQute.bnd.osgi.resource.RequirementBuilder(
			IdentityNamespace.IDENTITY_NAMESPACE);
		Requirement req = rb.buildSyntheticRequirement();

		// Find all providers
		Map<Requirement, Collection<Capability>> providers = repository.findProviders(
			java.util.Collections.singleton(req));
		Collection<Capability> allCaps = providers.get(req);

		if (allCaps == null || allCaps.isEmpty()) {
			return null;
		}

		// Get unique resources
		Set<Resource> allResources = aQute.bnd.osgi.resource.ResourceUtils.getResources(allCaps);

		org.osgi.framework.Version requestedVersion = org.osgi.framework.Version.parseVersion(version);

		// Find the matching feature resource
		for (Resource resource : allResources) {
			List<Capability> identities = resource.getCapabilities(IdentityNamespace.IDENTITY_NAMESPACE);
			for (Capability identity : identities) {
				Object type = identity.getAttributes().get(IdentityNamespace.CAPABILITY_TYPE_ATTRIBUTE);
				Object idAttr = identity.getAttributes().get(IdentityNamespace.IDENTITY_NAMESPACE);
				Object versionAttr = identity.getAttributes().get(IdentityNamespace.CAPABILITY_VERSION_ATTRIBUTE);

				if (ECLIPSE_FEATURE_CAPABILITY.equals(type) &&
					id.equals(idAttr) &&
					requestedVersion.equals(versionAttr)) {
					return extractFeatureFromResource(resource);
				}
			}
		}

		return null;
	}

	/**
	 * Extract a Feature object from a Resource by downloading and parsing the
	 * feature JAR.
	 *
	 * @param resource the resource representing the feature
	 * @return the parsed Feature, or null if extraction fails
	 */
	private Feature extractFeatureFromResource(Resource resource) {
		try {
			// Get the content capability to find the JAR location
			ContentCapability contentCapability = ResourceUtils.getContentCapability(resource);
			if (contentCapability == null) {
				logger.debug("Feature resource has no content capability, skipping");
				return null;
			}

			URI uri = contentCapability.url();
			logger.debug("Extracting feature from URI: {}", uri);

			// Download and get TaggedData
			TaggedData tag = client.build()
				.useCache(MAX_STALE)
				.get()
				.asTag()
				.go(uri);

			logger.debug("Downloaded feature JAR, state: {}, file: {}", tag.getState(), tag.getFile());

			// Try to unpack if it's a pack.gz or similar format
			File featureFile = processor.unpackAndLinkIfNeeded(tag, null);
			logger.debug("Unpacked feature file: {}", featureFile);

			// Parse the feature.xml from the JAR
			Feature feature = parseFeatureFromJar(featureFile);
			if (feature != null) {
				logger.debug("Successfully extracted feature: {} version {}", feature.getId(), feature.getVersion());
			} else {
				logger.debug("Failed to parse feature from file: {}", featureFile);
			}
			return feature;

		} catch (Exception e) {
			logger.debug("Failed to extract feature from resource: {}", e.getMessage(), e);
			return null;
		}
	}

	/**
	 * Parse a Feature from a feature JAR file.
	 *
	 * @param jarFile the feature JAR file (may be .jar, .zip, or .content from cache)
	 * @return the parsed Feature, or null if parsing fails
	 */
	private Feature parseFeatureFromJar(File jarFile) {
		// Check if file exists and is readable
		if (!jarFile.exists() || !jarFile.canRead()) {
			logger.debug("Feature file not accessible: {}", jarFile);
			return null;
		}

		try (InputStream in = IO.stream(jarFile)) {
			Feature feature = new Feature(in);
			feature.parse();
			return feature;
		} catch (Exception e) {
			logger.debug("Failed to parse feature from {}: {}", jarFile, e.getMessage());
			return null;
		}
	}

	/**
	 * Create a minimal Feature object from resource metadata when full extraction fails.
	 * This ensures features are visible in the repository even if their JARs can't be downloaded/parsed.
	 *
	 * @param resource the resource representing the feature
	 * @return a minimal Feature with id, version, label, and provider, or null if metadata is insufficient
	 */
	private Feature createMinimalFeatureFromResource(Resource resource) {
		try {
			// Extract metadata from identity capability
			String id = null;
			String version = null;
			String label = null;
			String providerName = null;

			List<Capability> identities = resource.getCapabilities(IdentityNamespace.IDENTITY_NAMESPACE);
			for (Capability identity : identities) {
				Map<String, Object> attrs = identity.getAttributes();
				Object typeAttr = attrs.get(IdentityNamespace.CAPABILITY_TYPE_ATTRIBUTE);
				if (ECLIPSE_FEATURE_CAPABILITY.equals(typeAttr)) {
					id = (String) attrs.get(IdentityNamespace.IDENTITY_NAMESPACE);
					Object versionObj = attrs.get(IdentityNamespace.CAPABILITY_VERSION_ATTRIBUTE);
					if (versionObj instanceof org.osgi.framework.Version) {
						version = versionObj.toString();
					} else if (versionObj != null) {
						version = versionObj.toString();
					}
					label = (String) attrs.get("label");
					providerName = (String) attrs.get("provider-name");
					break;
				}
			}

			if (id == null || version == null) {
				logger.debug("Cannot create minimal feature: missing id or version");
				return null;
			}

			// Create a minimal XML document for the Feature
			String xml = String.format(
				"<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n" +
				"<feature id=\"%s\" version=\"%s\"%s%s>\n" +
				"</feature>",
				escapeXml(id),
				escapeXml(version),
				label != null ? " label=\"" + escapeXml(label) + "\"" : "",
				providerName != null ? " provider-name=\"" + escapeXml(providerName) + "\"" : ""
			);

			javax.xml.parsers.DocumentBuilderFactory dbf = aQute.lib.xml.XML.newDocumentBuilderFactory();
			javax.xml.parsers.DocumentBuilder db = dbf.newDocumentBuilder();
			org.w3c.dom.Document doc = db.parse(new java.io.ByteArrayInputStream(xml.getBytes("UTF-8")));

			Feature feature = new Feature(doc);
			feature.parse();

			logger.debug("Created minimal feature from metadata: {} version {}", id, version);
			return feature;

		} catch (Exception e) {
			logger.debug("Failed to create minimal feature from resource metadata: {}", e.getMessage());
			return null;
		}
	}

	/**
	 * Escape XML special characters
	 */
	private String escapeXml(String text) {
		if (text == null) return "";
		return text.replace("&", "&amp;")
				   .replace("<", "&lt;")
				   .replace(">", "&gt;")
				   .replace("\"", "&quot;")
				   .replace("'", "&apos;");
	}
}
