package aQute.bnd.repository.p2.provider;

import static aQute.bnd.service.tags.Tags.parse;

import java.io.Closeable;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;

import org.osgi.resource.Capability;
import org.osgi.resource.Requirement;

import aQute.bnd.annotation.plugin.BndPlugin;
import aQute.bnd.build.Container;
import aQute.bnd.build.Workspace;
import aQute.bnd.build.WorkspaceLayout;
import aQute.bnd.exceptions.Exceptions;
import aQute.bnd.http.HttpClient;
import aQute.bnd.osgi.repository.BaseRepository;
import aQute.bnd.service.Actionable;
import aQute.bnd.service.Plugin;
import aQute.bnd.service.Refreshable;
import aQute.bnd.service.Registry;
import aQute.bnd.service.RegistryPlugin;
import aQute.bnd.service.RepositoryPlugin;
import aQute.bnd.version.Version;
import aQute.lib.converter.Converter;
import aQute.lib.io.IO;
import aQute.p2.packed.Unpack200;
import aQute.p2.provider.Feature;
import aQute.p2.provider.FeatureExpander;
import aQute.service.reporter.Reporter;

/**
 * A p2 repository
 */
@BndPlugin(name = "P2 Repo", parameters = P2Config.class)
public class P2Repository extends BaseRepository
	implements Plugin, RegistryPlugin, RepositoryPlugin, Refreshable, Closeable, Actionable {
	private P2Config	config;
	private Registry	registry;
	private Workspace	workspace;
	private volatile P2Indexer	p2Index;
	private static final Object	RESERVATIONS	= new Object();
	/*
	 * The index file and URL of this repository once it initializes, guarded
	 * by RESERVATIONS. The url is written before the index file.
	 */
	private volatile File		reservedIndex;
	private volatile URI		reservedUrl;
	private Reporter	reporter;
	private String		name;

	@Override
	public File get(String bsn, Version version, Map<String, String> properties, DownloadListener... listeners)
		throws Exception {
		if (!hasUrl())
			return null;
		return getP2Index().get(bsn, version, properties, listeners);

	}

	/**
	 * A repository without url is misconfigured. It is reported once when its
	 * properties are set and then acts as an empty repository so that it does
	 * not break the workspace.
	 */
	private boolean hasUrl() {
		return config != null && config.url() != null;
	}

	private synchronized P2Indexer getP2Index() {
		if (p2Index != null)
			return p2Index;

		return p2Index = getP2Index0();
	}

	P2Indexer getP2Index0() {
		this.workspace = registry.getPlugin(Workspace.class);
		HttpClient client = registry.getPlugin(HttpClient.class);
		URI url = config.url();

		if (url == null)
			throw new IllegalArgumentException(
				"For p2 repository " + name + " you must set the url parameter to the repository");

		try {
			name = config.name(client.toName(url));
			String configuredLocation = config.location("cnf/cache/p2-" + name + "/");
			File configuredFile = workspace.getFile(configuredLocation);
			File indexFile;
			File location;
			if (isDirectoryLocation(configuredLocation, configuredFile)) {
				location = configuredFile;
				indexFile = new File(location, "index.xml.gz");
			} else {
				indexFile = configuredFile;
				location = indexFile.getParentFile();
				if (indexFile.isDirectory())
					removeLegacyIndexDirectory(indexFile);
			}

			String cache = config.cache();
			if (cache != null)
				location = workspace.getFile(cache);

			reserveIndex(url, indexFile);
			try {
				// the build directory is captured, the workspace can switch to
				// another one while the indexer is still running
				File buildDir = workspace.getLayout() == WorkspaceLayout.BND ? workspace.getBuildDir() : null;
				return new P2Indexer(new Unpack200(this.workspace), reporter, location, indexFile, client, url, name,
					buildDir);
			} catch (Exception | Error e) {
				reservedIndex = null;
				throw e;
			}
		} catch (Exception e) {
			throw Exceptions.duck(e);
		}
	}

	private static boolean isDirectoryLocation(String configuredLocation, File configuredFile) {
		return configuredLocation.endsWith("/") || configuredLocation.endsWith("\\")
			|| (configuredFile.isDirectory() && !isIndexFileName(configuredFile.getName()));
	}

	/**
	 * An index is only valid for the repository URL it was created from. Two
	 * repositories with different URLs that share an index file would rewrite
	 * the index of each other on every initialization, so the repository that
	 * comes second is refused.
	 * <p>
	 * The index is reserved before the indexer reads it, and check and
	 * reservation are atomic across the repository instances, so that two
	 * repositories that initialize concurrently cannot both pass the check.
	 */
	private void reserveIndex(URI url, File indexFile) throws Exception {
		File canonical = indexFile.getCanonicalFile();
		List<P2Repository> others = registry.getPlugins(P2Repository.class);
		synchronized (RESERVATIONS) {
			for (P2Repository other : others) {
				File otherIndex = other.reservedIndex;
				URI otherUrl = other.reservedUrl;
				if (other == this || otherIndex == null || otherUrl.equals(url) || !canonical.equals(otherIndex))
					continue;

				throw new IllegalArgumentException(String.format(
					"P2 repositories %s (%s) and %s (%s) use the same index file %s. Each would rewrite the index of the other; set a distinct location for one of them.",
					name, url, other.name, otherUrl, indexFile));
			}
			reservedUrl = url;
			reservedIndex = canonical;
		}
	}

	private static boolean isIndexFileName(String name) {
		return name.endsWith(".xml") || name.endsWith(".xml.gz");
	}

	/**
	 * Earlier bnd versions always treated the location as a directory and
	 * created {@code <location>/index.xml.gz}. Remove such a directory when
	 * it only holds the generated index and bundle links so the index file
	 * can be written at the configured location.
	 */
	private void removeLegacyIndexDirectory(File directory) throws IOException {
		File[] children = directory.listFiles();
		if (children != null) {
			for (File child : children) {
				String childName = child.getName();
				if (!child.isFile() || !(childName.equals("index.xml.gz") || childName.endsWith(".jar")))
					throw new IllegalArgumentException(directory
						+ " is a directory, not an index file, and contains other files than a generated index; remove it or change the location");
			}
		}
		if (reporter != null)
			reporter.warning("Replacing the index directory %s of an earlier bnd version by an index file",
				directory);
		IO.delete(directory);
	}

	@Override
	public boolean canWrite() {
		return false;
	}

	@Override
	public List<String> list(String pattern) throws Exception {
		if (!hasUrl())
			return new ArrayList<>();
		return getP2Index().list(pattern);
	}

	@Override
	public SortedSet<Version> versions(String bsn) throws Exception {
		if (!hasUrl())
			return new TreeSet<>();
		return getP2Index().versions(bsn);
	}

	@Override
	public String getName() {
		return name;
	}

	@Override
	public String getLocation() {
		P2Indexer index = getP2Index();
		return index.location.getPath();
	}

	@Override
	public void setProperties(Map<String, String> map) throws Exception {
		this.config = Converter.cnv(P2Config.class, map);
		this.name = this.config.name("p2-" + config.url());
		super.setTags(parse(config.tags(), DEFAULT_REPO_TAGS));
		if (!hasUrl() && reporter != null)
			reporter.error(
				"The p2 repository %s has no url parameter and remains empty. Configured parameters: %s",
				name, map.keySet());
	}

	@Override
	public void setReporter(Reporter reporter) {
		this.reporter = reporter;
	}

	@Override
	public void setRegistry(Registry registry) {
		this.registry = registry;
	}

	@Override
	public boolean refresh() throws Exception {
		if (!hasUrl())
			return false;
		getP2Index().refresh();
		return true;
	}

	@Override
	public Map<Requirement, Collection<Capability>> findProviders(Collection<? extends Requirement> requirements) {
		if (!hasUrl()) {
			Map<Requirement, Collection<Capability>> result = new HashMap<>();
			for (Requirement requirement : requirements)
				result.put(requirement, new ArrayList<>());
			return result;
		}
		return getP2Index().getBridge()
			.getRepository()
			.findProviders(requirements);
	}

	/**
	 * Expand an Eclipse feature container into its member bundles, see
	 * {@link FeatureExpander#getMembers}.
	 */
	@Override
	public List<Container> getTypedResourceMembers(Container container, Set<String> visited) throws Exception {
		return FeatureExpander.getMembers(this, container, visited);
	}

	@Override
	public File getRoot() throws Exception {
		P2Indexer index = getP2Index();
		return index.location;
	}

	@Override
	public PutResult put(InputStream stream, PutOptions options) throws Exception {
		throw new UnsupportedOperationException("Cannot write to a p2 repo ");
	}

	@Override
	public void close() throws IOException {
		reservedIndex = null;
		IO.close(p2Index);
	}

	@Override
	public String toString() {
		return "P2Repository [" + getName() + "]";
	}

	@Override
	public Map<String, Runnable> actions(Object... target) throws Exception {
		if (target.length == 0 && hasUrl()) {
			P2Indexer index = getP2Index();
			if (index.indexFile.isFile()) {
				Map<String, Runnable> menu = new LinkedHashMap<>();
				menu.put("Refresh from " + index.url, () -> {
					try {
						// may wait for another process, so outside the workspace lock
						index.reread();
						workspace.writeLocked(() -> {
							workspace.refresh();
							return null;
						});
					} catch (Exception e) {
						throw Exceptions.duck(e);
					}
				});
				return menu;
			}
		}
		return null;
	}

	@Override
	public String tooltip(Object... target) throws Exception {
		if (target.length == 0) {
			if (!hasUrl())
				return "P2: " + name + "\n" //
					+ "url        not set, the repository is empty";
			P2Indexer index = getP2Index();

			return "P2: " + name + "\n" //
				+ "index      " + index.indexFile.getAbsolutePath() + "\n" //
				+ "uri        " + index.url + "\n" //
				+ "hash       " + index.urlHash;
		}
		return null;
	}

	@Override
	public String title(Object... target) throws Exception {
		return null;
	}

	/**
	 * Get all features available in this P2 repository.
	 *
	 * @return a list of features, or empty list if none available
	 * @throws Exception if an error occurs while fetching features
	 */
	public List<Feature> getFeatures() throws Exception {
		if (!hasUrl())
			return new ArrayList<>();
		return getP2Index().getFeatures();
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
		if (!hasUrl())
			return null;
		return getP2Index().getFeature(id, version);
	}

}
