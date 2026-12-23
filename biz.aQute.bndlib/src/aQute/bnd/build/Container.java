package aQute.bnd.build;

import java.io.BufferedReader;
import java.io.File;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.jar.JarFile;
import java.util.jar.JarInputStream;
import java.util.jar.Manifest;
import java.util.stream.Collectors;

import aQute.bnd.build.DownloadBlocker.Stage;
import aQute.bnd.header.Attrs;
import aQute.bnd.header.Parameters;
import aQute.bnd.osgi.BundleId;
import aQute.bnd.osgi.Constants;
import aQute.bnd.osgi.Jar;
import aQute.bnd.osgi.Processor;
import aQute.bnd.osgi.Resource;
import aQute.bnd.service.Strategy;
import aQute.lib.io.IO;

public class Container {
	public enum TYPE {
		REPO,
		PROJECT,
		EXTERNAL,
		LIBRARY,
		ERROR,
		/**
		 * A typed resource: an identity whose OSGi identity capability carries a
		 * {@code type} attribute other than a plain bundle, e.g. an Eclipse
		 * feature ({@code org.eclipse.update.feature}), an OSGi feature or a
		 * Karaf feature. Such a resource is a container of included bundles
		 * and, possibly, of other typed resources; on a path it expands to its
		 * members, see {@link Container#getMembers()}. The expansion is
		 * delegated to the repository that recognizes the identity type, see
		 * {@link aQute.bnd.service.RepositoryPlugin#getTypedResourceMembers}.
		 */
		TYPED_RESOURCE
	}

	private volatile File					file;
	private final String					path;
	private final TYPE						type;
	private final String					bsn;
	private final String					version;
	private volatile String					error;
	private final Project					project;
	private volatile DownloadBlocker		db;
	private volatile Map<String, String>	attributes;
	private long							manifestTime;
	private Manifest						manifest;
	private volatile File[]					bundleClasspathExpansion;
	private volatile String					phase;
	public String							warning	= "";

	Container(Project project, String bsn, String version, TYPE type, File source, String error,
		Map<String, String> attributes, DownloadBlocker db) {
		this.bsn = bsn;
		this.version = version;
		this.type = type;
		this.file = source != null ? source : new File("/" + bsn + ":" + version + ":" + type);
		this.path = IO.absolutePath(file);

		this.project = project;
		this.error = error;

		if (attributes == null || attributes.isEmpty()) {
			attributes = Collections.emptyMap();
		} else if (attributes.containsKey("expand-bcp")) {
			this.bundleClasspathExpansion = new File[0];
		}
		this.attributes = attributes;
		this.db = db;

	}

	public Container(Project project, String bsn, File file, Map<String, String> attributes) {
		this(project, bsn, Constants.VERSION_ATTR_PROJECT, TYPE.PROJECT, file, null, attributes, null);
	}

	public Container(Project project, File file, Map<String, String> attributes) {
		this(project, bsnFromFile(file), file, attributes);
	}

	public Container(Project project, File file) {
		this(project, file, null);
	}

	public Container(File file, DownloadBlocker db) {
		this(file, db, null);
	}

	public Container(File file, DownloadBlocker db, Attrs attributes) {
		this(null, bsnFromFile(file), Constants.VERSION_ATTR_PROJECT, TYPE.EXTERNAL, file, null, attributes, db);
	}

	private Container(Project project, String message) {
		this.project = project;
		this.bsn = "<unknown>";
		this.version = "<unknown>";
		this.warning = message;
		this.type = TYPE.ERROR;
		this.path = "unknown";
	}

	private static String bsnFromFile(File file) {
		String name = file.getName();
		int length = name.length();
		if ((length > 4) && name.endsWith(".jar")) {
			name = name.substring(0, length - 4);
		}
		return name;
	}

	public File getFile() {
		DownloadBlocker blocker = db;
		if (blocker != null) {
			File f = blocker.getFile();
			Map<String, String> dbAttrs = blocker.getAttributes();
			if (!dbAttrs.isEmpty()) {
				dbAttrs.forEach(getWritableAttributes()::putIfAbsent);
			}
			if (blocker.getStage() == Stage.FAILURE) {
				String r = blocker.getReason();
				if (error == null) {
					error = r;
				}
				return new File(r + ": " + f);
			}
			this.file = f;
			this.db = null;
		}
		return file;
	}

	/**
	 * Iterate over the containers and get the files they represent. If a file
	 * is already in the list, it is not added again.
	 *
	 * @param files
	 * @throws Exception
	 */
	public boolean contributeFiles(List<File> files, Processor reporter) throws Exception {
		switch (type) {
			case EXTERNAL :
			case REPO :
				for (File f : getBundleClasspathFiles()) {
					if (!files.contains(f)) {
						files.add(f);
					}
				}
				return true;

			case PROJECT :
				File[] fs = project.build();
				reporter.getInfo(project);
				if (fs == null)
					return false;

				for (File f : fs) {
					if (!files.contains(f)) {
						files.add(f);
					}
				}
				return true;

			case LIBRARY :
			case TYPED_RESOURCE :
				List<Container> containers = getMembers();
				for (Container container : containers) {
					if (!container.contributeFiles(files, reporter))
						return false;
				}
				return true;

			case ERROR :
				reporter.error("%s", getError());
				return false;
		}
		return false;
	}

	public String getBundleSymbolicName() {
		return bsn;
	}

	public String getVersion() {
		return version;
	}

	public TYPE getType() {
		return type;
	}

	public String getError() {
		return error;
	}

	@Override
	public boolean equals(Object other) {
		if (other instanceof Container container)
			return path.equals(container.path);
		return false;
	}

	@Override
	public int hashCode() {
		return path.hashCode();
	}

	public Project getProject() {
		return project;
	}

	/**
	 * Must show the file name or the error formatted as a file name
	 */
	@Override
	public String toString() {
		if (getError() != null)
			return "/error/" + getError();
		return IO.absolutePath(getFile());
	}

	public Map<String, String> getAttributes() {
		return attributes;
	}

	public void putAttribute(String name, String value) {
		getWritableAttributes().put(name, value);
	}

	private synchronized Map<String, String> getWritableAttributes() {
		if (attributes == Collections.<String, String> emptyMap()) {
			return attributes = new HashMap<>();
		}
		return attributes;
	}

	/**
	 * The phase that selects the repositories for the members of this
	 * container, see {@link RepositoryPhases}. A repository that expands a
	 * typed resource must pass it to
	 * {@link Project#getBundle(String, String, Strategy, Map, String)}.
	 *
	 * @return the phase or <code>null</code> if all repositories can be used
	 */
	public String getPhase() {
		return phase;
	}

	void setPhase(String phase) {
		this.phase = phase;
	}

	/**
	 * Return this if this is anything else but a library or a typed resource.
	 * If it is a library, return the members. This could work recursively,
	 * e.g., libraries can point to libraries. If it is a typed resource
	 * (e.g. a feature), return the contained bundles and the members of
	 * included typed resources, recursively.
	 *
	 * @throws Exception
	 */
	public List<Container> getMembers() throws Exception {
		return getMembers(new HashSet<>());
	}

	/**
	 * Like {@link #getMembers()} but reusing a cycle-detection guard, keyed
	 * by {@code bsn:version}, that is shared across a whole nested typed
	 * resource expansion. Repository implementations expanding a typed
	 * resource (see
	 * {@link aQute.bnd.service.RepositoryPlugin#getTypedResourceMembers})
	 * must pass the {@code visited} set they received along unchanged when
	 * recursively expanding a nested member.
	 *
	 * @throws Exception
	 */
	public List<Container> getMembers(Set<String> visited) throws Exception {
		List<Container> result = project.newList();

		// Are ww a library? If no, we are the result
		if (getType() == TYPE.LIBRARY) {
			// We are a library, parse the file. This is
			// basically a specification clause per line.
			// I.e. you can do bsn; version, bsn2; version. But also
			// spread it out over lines.
			try (BufferedReader rd = IO.reader(getFile(), Constants.DEFAULT_CHARSET)) {
				String line;
				while ((line = rd.readLine()) != null) {
					line = line.trim();
					if (!line.startsWith("#") && line.length() > 0) {
						List<Container> list = project.getBundles(Strategy.HIGHEST, line, null, phase);
						result.addAll(list);
					}
				}
			}
		} else if (getType() == TYPE.TYPED_RESOURCE) {
			result.addAll(project.getTypedResourceMembers(this, visited));
		} else
			result.add(this);

		return result;
	}

	/**
	 * Flatten a container in the output list. (e.g. expand any libraries).
	 *
	 * @param container the container to flatten
	 * @param list the result list
	 */
	public static void flatten(Container container, List<Container> list) throws Exception {
		if (container.getType() == TYPE.LIBRARY || container.getType() == TYPE.TYPED_RESOURCE) {
			flatten(container.getMembers(), list);
		} else
			list.add(container);
	}

	/**
	 * Take a container list and flatten it (e.g. expand any libraries).
	 *
	 * @param containers The containers to flatten, can be null
	 * @return a list of containers guaranteed to contain no libraries
	 */
	public static List<Container> flatten(Collection<Container> containers) throws Exception {
		List<Container> list = new ArrayList<>();
		flatten(containers, list);
		return list;
	}

	/**
	 * Take a container list and flatten it (e.g. expand any libraries).
	 *
	 * @param containers The containers to flatten, can be null
	 * @param list of containers guaranteed to contain no libraries
	 */

	public static void flatten(Collection<Container> containers, List<Container> list) throws Exception {
		if (containers == null)
			return;

		for (Container container : containers) {
			flatten(container, list);
		}

	}

	/**
	 * Answer the manifest for this container (if possible). Manifest is cached
	 * until the file is renewed.
	 */

	public Manifest getManifest() throws Exception {
		File file = getFile();
		if (getError() != null || file == null)
			return null;
		if (file.isDirectory()) {
			File manifestFile = IO.getFile(file, JarFile.MANIFEST_NAME);
			if (manifestTime < manifestFile.lastModified()) {
				Manifest manifest = new Manifest();
				try (InputStream stream = IO.stream(manifestFile)) {
					manifest.read(stream);
				}
				this.manifest = manifest;
				manifestTime = manifestFile.lastModified();
			}
		} else {
			if (manifestTime < file.lastModified()) {
				try (JarInputStream jin = new JarInputStream(IO.stream(file))) {
					manifest = jin.getManifest();
				}
				manifestTime = file.lastModified();
			}
		}
		return manifest;
	}

	/**
	 * @throws Exception
	 */

	private File[] getBundleClasspathFiles() throws Exception {
		File[] bce = bundleClasspathExpansion;
		if (bce == null) {
			return bundleClasspathExpansion = new File[] {
				getFile()
			};
		}
		if (bce.length != 0) {
			return bce;
		}

		File file = getFile();
		Manifest m = getManifest();
		String bundleClassPath;
		if (m == null || (bundleClassPath = m.getMainAttributes()
			.getValue(Constants.BUNDLE_CLASSPATH)) == null) {
			return bundleClasspathExpansion = new File[] {
				file
			};
		}

		File bundleClasspathDirectory = IO.getFile(file.getParentFile(), "." + file.getName() + "-bcp");
		Parameters header = new Parameters(bundleClassPath, project);
		List<File> files = new ArrayList<>(header.size());
		IO.mkdirs(bundleClasspathDirectory);

		int n = 0;
		Jar jar = null;
		try {
			for (Map.Entry<String, Attrs> entry : header.entrySet()) {
				if (".".equals(entry.getKey())) {
					files.add(file);
				} else {
					File member = new File(bundleClasspathDirectory, n + "-" + toName(entry.getKey()));
					if (!isCurrent(file, member)) {

						if (jar == null) {
							jar = new Jar(file);
						}

						Resource resource = jar.getResource(entry.getKey());
						if (resource == null) {
							warning += "Invalid bcp entry: " + entry.getKey() + "\n";
						} else {
							IO.copy(resource.openInputStream(), member);
							member.setLastModified(file.lastModified());
						}

					}
					files.add(member);
				}
				n++;
			}
		} finally {
			if (jar != null)
				jar.close();
		}

		return bundleClasspathExpansion = files.toArray(bce);
	}

	private boolean isCurrent(File file, File member) {
		return member.isFile() && member.lastModified() == file.lastModified();
	}

	private String toName(String key) {
		int n = key.lastIndexOf('/');
		return key.substring(n + 1);
	}

	public String getWarning() {
		return warning;
	}

	/**
	 * Convert a set of containers to a list of paths. Only containers that have
	 * no error will be converted. Any errors will be collected in the errors
	 * parameter. If the errors parameter is null, an exception is thrown for
	 * the first erroneous container.
	 *
	 * @param errors a list of errors or null
	 * @param containers the containers to convert.
	 */
	static public List<String> toPaths(List<String> errors, Collection<Container> containers) {
		return containers.stream()
			.filter(container -> {
				if (container.getError() == null)
					return true;

				if (errors != null) {
					errors.add(container.getError());
				} else
					throw new IllegalArgumentException("Container " + container + " has error " + container.getError());

				return false;
			})
			.map(Container::getFile)
			.map(File::getAbsolutePath)
			.collect(Collectors.toList());
	}

	public static Container error(Project project, String message) {

		return new Container(project, message);
	}

	public boolean isOk() {
		return getError() == null;
	}

	public BundleId getBundleId() {
		return new BundleId(getBundleSymbolicName(), getVersion());
	}
}
