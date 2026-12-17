package aQute.bnd.repository.maven.provider;

import org.osgi.annotation.versioning.ProviderType;

@ProviderType
public interface Configuration {

	/**
	 * The urls to the remote release repository.
	 */
	String releaseUrl();

	/**
	 * The url of the staging release repository.
	 */
	String stagingUrl();

	/**
	 * The urls to the remote snapshot repository.
	 */
	String snapshotUrl();

	/**
	 * The path to the local repository
	 */
	// default "~/.m2/repository"
	String local(String deflt);

	// default false
	boolean readOnly();

	/**
	 * The name of this repository
	 *
	 * @param deflt
	 */
	String name(String deflt);

	/**
	 * The path to the index file
	 *
	 * @param deflt
	 */
	String index(String deflt);

	/**
	 * The path to the trusted checksum file corresponding to index file
	 *
	 */
	String checksumFile();

	/**
	 * If <code>true</code> the checksumFile will be automatically generated on
	 * initialization.
	 *
	 * @deprecated targeted for removal in bnd 8.0, because it rewrites the
	 *             trusted checksums file, which should be reviewed and
	 *             committed, on every initialization and trusts whatever was
	 *             downloaded. Use the "Generate/Create Trusted Checksums File"
	 *             action in Bndtools or
	 *             {@code bnd action trusted-checksums.create} instead.
	 */
	@Deprecated(forRemoval = true, since = "7.6.0")
	boolean checksumRecord();

	/**
	 * Content added to the index file. Content maybe one line without CR/LF as
	 * long as there is a comma or whitespace separating the GAVs. Further same
	 * format as the index file.
	 */
	String source();

	/**
	 * Do not update the index when a file is released
	 */
	boolean noupdateOnRelease();

	/**
	 * Sets the time in seconds when to check for changes in the pom-files
	 */
	// default: 5 seconds
	int poll_time(int pollTimeInSecs);

	/**
	 * Allow redeploy
	 */
	boolean redeploy();

	/**
	 * Ignore maven information in META-INF/maven/....
	 */

	boolean ignore_metainf_maven();

	/**
	 * Extensions for files that contain multiple JARs
	 */
	String multi();

	/**
	 * @return a comma separated list of tags.
	 */
	String tags();

	/**
	 * @return SonatypeMode for this repository none, manual or autopublish
	 */
	@SuppressWarnings("removal")
	SonatypeMode sonatypeMode(String deflt);

	/**
	 * The policy for validating trusted checksums
	 *
	 * @param deflt default value if not specified
	 * @return the checksum policy: "strict" or "lenient"
	 */
	String checksumPolicy(String deflt);
}
