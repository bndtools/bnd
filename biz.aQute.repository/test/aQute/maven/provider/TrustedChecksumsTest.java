package aQute.maven.provider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;

import java.io.File;
import java.lang.reflect.InvocationTargetException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import aQute.bnd.osgi.Processor;
import aQute.lib.io.IO;
import aQute.libg.cryptography.SHA1;
import aQute.libg.cryptography.SHA256;
import aQute.maven.api.Archive;
import aQute.maven.api.Revision;
import aQute.maven.provider.TrustedChecksums.ArtifactChecksum;
import aQute.maven.provider.TrustedChecksums.ChecksumPolicy;
import aQute.maven.provider.TrustedChecksums.TrustedChecksumException;
import aQute.maven.provider.TrustedChecksums.UpdateResult;

public class TrustedChecksumsTest {
	@Test
	public void testParseValidChecksum() throws Exception {
	    String line = "org.example:artifact:1.0=sha256:abc123def456";
	    ArtifactChecksum ac = ArtifactChecksum.parse(line);
	    assertEquals(Archive.valueOf("org.example:artifact:1.0"), ac.archive());
	    assertEquals("sha256", ac.hashType());
	    assertEquals("abc123def456", ac.hash());
	}

	@Test
	public void testParseValidChecksum2() throws Exception {
		// check if trimming works correctly
		String source = " #comment line \n" + " org.example:artifact:1.0 = sha256 : abc123def456  ";
		List<ArtifactChecksum> list = TrustedChecksums.read(source);
		assertThat(list).hasSize(1);

		ArtifactChecksum ac = list.get(0);
		assertEquals(Archive.valueOf("org.example:artifact:1.0"), ac.archive());
		assertEquals("sha256", ac.hashType());
		assertEquals("abc123def456", ac.hash());
	}

	@Test
	public void testParseInvalidFormat() throws Exception {
	    String invalidLine = "invalid_format_no_equals";
	    assertThrows(IllegalArgumentException.class, () ->
	        ArtifactChecksum.parse(invalidLine)
	    );
	}

	@Test
	public void testChecksumPolicyFromString() throws Exception {
		assertEquals(ChecksumPolicy.LENIENT, ChecksumPolicy.fromString("lenient"));
		assertEquals(ChecksumPolicy.STRICT, ChecksumPolicy.fromString("strict"));
		assertEquals(ChecksumPolicy.STRICT_JAR_ONLY, ChecksumPolicy.fromString("strict-jar-only"));
		assertEquals(ChecksumPolicy.LENIENT, ChecksumPolicy.fromString(""));
		assertEquals(ChecksumPolicy.LENIENT, ChecksumPolicy.fromString(null));
		assertEquals(ChecksumPolicy.LENIENT, ChecksumPolicy.fromString("  lenient  "));
		assertEquals(ChecksumPolicy.STRICT, ChecksumPolicy.fromString("  STRICT  "));
		assertEquals(ChecksumPolicy.STRICT_JAR_ONLY, ChecksumPolicy.fromString("  STRICT-JAR-ONLY  "));
	}

	@Test
	public void testChecksumPolicyFromStringInvalid() throws Exception {
		assertThrows(IllegalArgumentException.class, () ->
			ChecksumPolicy.fromString("invalid")
		);
	}

	@Test
	public void testLenientModeNoChecksumsFile(@TempDir File tmpDir) throws Exception {
		// In lenient mode, if there's no checksums file, it should return false (not throw)
		File nonExistentFile = new File(tmpDir, "nonexistent.checksums");
		TrustedChecksums tc = new TrustedChecksums(nonExistentFile, ChecksumPolicy.LENIENT);
		tc.open();

		Archive archive = Archive.valueOf("org.example:artifact:1.0");
		File dummyFile = new File(tmpDir, "dummy.jar");
		Files.write(dummyFile.toPath(), "test".getBytes(StandardCharsets.UTF_8));

		// Should not throw, should return false
		boolean result = tc.checkTrustedChecksum(archive, dummyFile);
		assertEquals(false, result);
	}

	@Test
	public void testStrictModeNoChecksumsFile(@TempDir File tmpDir) throws Exception {
		// In strict mode, if there's no checksums file, it should throw
		File nonExistentFile = new File(tmpDir, "nonexistent.checksums");
		TrustedChecksums tc = new TrustedChecksums(nonExistentFile, ChecksumPolicy.STRICT);
		tc.open();

		Archive archive = Archive.valueOf("org.example:artifact:1.0");
		File dummyFile = new File(tmpDir, "dummy.jar");
		Files.write(dummyFile.toPath(), "test".getBytes(StandardCharsets.UTF_8));

		// Should throw
		assertThrows(TrustedChecksumException.class, () ->
			tc.checkTrustedChecksum(archive, dummyFile)
		);
	}

	@Test
	public void testLenientModeMissingEntry(@TempDir File tmpDir) throws Exception {
		// In lenient mode, if a dependency is missing from checksums, it should return false (not throw)
		File checksumsFile = new File(tmpDir, "test.checksums");
		String checksumContent = "org.example:other:1.0=sha256:abc123def456\n";
		Files.write(checksumsFile.toPath(), checksumContent.getBytes(StandardCharsets.UTF_8));

		TrustedChecksums tc = new TrustedChecksums(checksumsFile, ChecksumPolicy.LENIENT);
		tc.open();

		Archive archive = Archive.valueOf("org.example:artifact:1.0");
		File dummyFile = new File(tmpDir, "dummy.jar");
		Files.write(dummyFile.toPath(), "test".getBytes(StandardCharsets.UTF_8));

		// Should not throw, should return false
		boolean result = tc.checkTrustedChecksum(archive, dummyFile);
		assertEquals(false, result);
	}

	@Test
	public void testStrictModeMissingEntry(@TempDir File tmpDir) throws Exception {
		// In strict mode, if a dependency is missing from checksums, it should throw
		File checksumsFile = new File(tmpDir, "test.checksums");
		String checksumContent = "org.example:other:1.0=sha256:abc123def456\n";
		Files.write(checksumsFile.toPath(), checksumContent.getBytes(StandardCharsets.UTF_8));

		TrustedChecksums tc = new TrustedChecksums(checksumsFile, ChecksumPolicy.STRICT);
		tc.open();

		Archive archive = Archive.valueOf("org.example:artifact:1.0");
		File dummyFile = new File(tmpDir, "dummy.jar");
		Files.write(dummyFile.toPath(), "test".getBytes(StandardCharsets.UTF_8));

		// Should throw
		TrustedChecksumException ex = assertThrows(TrustedChecksumException.class, () ->
			tc.checkTrustedChecksum(archive, dummyFile)
		);
		assertThat(ex.getMessage()).contains("Strict checksum policy").contains("no checksum entry found");
	}

	@Test
	public void testStrictModeWrongVersion(@TempDir File tmpDir) throws Exception {
		// In strict mode, if the version doesn't match, it should throw
		File checksumsFile = new File(tmpDir, "test.checksums");
		String checksumContent = "org.example:artifact:1.33=sha256:abc123def456\n";
		Files.write(checksumsFile.toPath(), checksumContent.getBytes(StandardCharsets.UTF_8));

		TrustedChecksums tc = new TrustedChecksums(checksumsFile, ChecksumPolicy.STRICT);
		tc.open();

		// Trying to verify version 1.37 when checksums has 1.33
		Archive archive = Archive.valueOf("org.example:artifact:1.37");
		File dummyFile = new File(tmpDir, "dummy.jar");
		Files.write(dummyFile.toPath(), "test".getBytes(StandardCharsets.UTF_8));

		// Should throw
		TrustedChecksumException ex = assertThrows(TrustedChecksumException.class, () ->
			tc.checkTrustedChecksum(archive, dummyFile)
		);
		assertThat(ex.getMessage()).contains("Strict checksum policy").contains("no checksum entry found");
	}

	@Test
	public void testLenientModeWrongVersion(@TempDir File tmpDir) throws Exception {
		// In lenient mode, if the version doesn't match, it should return false (not throw)
		File checksumsFile = new File(tmpDir, "test.checksums");
		String checksumContent = "org.example:artifact:1.33=sha256:abc123def456\n";
		Files.write(checksumsFile.toPath(), checksumContent.getBytes(StandardCharsets.UTF_8));

		TrustedChecksums tc = new TrustedChecksums(checksumsFile, ChecksumPolicy.LENIENT);
		tc.open();

		// Trying to verify version 1.37 when checksums has 1.33
		Archive archive = Archive.valueOf("org.example:artifact:1.37");
		File dummyFile = new File(tmpDir, "dummy.jar");
		Files.write(dummyFile.toPath(), "test".getBytes(StandardCharsets.UTF_8));

		// Should not throw, should return false
		boolean result = tc.checkTrustedChecksum(archive, dummyFile);
		assertEquals(false, result);
	}

	@Test
	public void testStrictJarOnlySkipsClassifierValidation(@TempDir File tmpDir) throws Exception {
		// In strict-jar-only mode, classifiers (sources, javadoc, etc.) should be skipped
		File checksumsFile = new File(tmpDir, "test.checksums");
		String checksumContent = "org.example:artifact:1.0=sha256:abc123def456\n";
		Files.write(checksumsFile.toPath(), checksumContent.getBytes(StandardCharsets.UTF_8));

		TrustedChecksums tc = new TrustedChecksums(checksumsFile, ChecksumPolicy.STRICT_JAR_ONLY);
		tc.open();

		// Try with sources classifier - should return false without throwing
		Archive sourcesArchive = Archive.valueOf("org.example:artifact:jar:sources:1.0");
		File dummyFile = new File(tmpDir, "dummy-sources.jar");
		Files.write(dummyFile.toPath(), "test".getBytes(StandardCharsets.UTF_8));

		// Should not throw, should return false (skipped)
		boolean result = tc.checkTrustedChecksum(sourcesArchive, dummyFile);
		assertEquals(false, result);
	}

	@Test
	public void testStrictJarOnlyValidatesBaseJar(@TempDir File tmpDir) throws Exception {
		// In strict-jar-only mode, base JARs (no classifier) should still be validated
		File checksumsFile = new File(tmpDir, "test.checksums");
		String checksumContent = "org.example:artifact:1.0=sha256:abc123def456\n";
		Files.write(checksumsFile.toPath(), checksumContent.getBytes(StandardCharsets.UTF_8));

		TrustedChecksums tc = new TrustedChecksums(checksumsFile, ChecksumPolicy.STRICT_JAR_ONLY);
		tc.open();

		// Try with base JAR (no classifier) - should throw if not found
		Archive baseArchive = Archive.valueOf("org.example:other:1.0");
		File dummyFile = new File(tmpDir, "dummy.jar");
		Files.write(dummyFile.toPath(), "test".getBytes(StandardCharsets.UTF_8));

		// Should throw because base JARs are validated in strict-jar-only mode
		TrustedChecksumException ex = assertThrows(TrustedChecksumException.class, () ->
			tc.checkTrustedChecksum(baseArchive, dummyFile)
		);
		assertThat(ex.getMessage()).contains("Strict checksum policy").contains("no checksum entry found");
	}

	@Test
	public void testStrictJarOnlyWithValidClassifierEntry(@TempDir File tmpDir) throws Exception {
		// In strict-jar-only mode, if a classifier has an explicit entry, it should be validated
		File checksumsFile = new File(tmpDir, "test.checksums");
		String checksumContent = "org.example:artifact:1.0=sha256:abc123def456\n"
			+ "org.example:artifact:jar:sources:1.0=sha256:sources123\n";
		Files.write(checksumsFile.toPath(), checksumContent.getBytes(StandardCharsets.UTF_8));

		TrustedChecksums tc = new TrustedChecksums(checksumsFile, ChecksumPolicy.STRICT_JAR_ONLY);
		tc.open();

		// A classifier with an entry is verified, the dummy file does not match
		Archive sourcesArchive = Archive.valueOf("org.example:artifact:jar:sources:1.0");
		File dummyFile = new File(tmpDir, "dummy-sources.jar");
		Files.write(dummyFile.toPath(), "test".getBytes(StandardCharsets.UTF_8));

		assertThrows(TrustedChecksumException.class, () -> tc.checkTrustedChecksum(sourcesArchive, dummyFile));

		// A matching file passes
		File sourcesFile = new File(tmpDir, "artifact-1.0-sources.jar");
		Files.write(sourcesFile.toPath(), "sources".getBytes(StandardCharsets.UTF_8));
		Files.write(checksumsFile.toPath(), ("org.example:artifact:jar:sources:1.0=sha1:" + SHA1.digest(sourcesFile)
			.asHex() + "\n").getBytes(StandardCharsets.UTF_8));
		tc.open();
		assertEquals(true, tc.checkTrustedChecksum(sourcesArchive, sourcesFile));
	}

	@Test
	public void testStrictJarOnlyWithJavadocClassifier(@TempDir File tmpDir) throws Exception {
		// In strict-jar-only mode, javadoc classifiers should be skipped
		File checksumsFile = new File(tmpDir, "test.checksums");
		String checksumContent = "org.example:artifact:1.0=sha256:abc123def456\n";
		Files.write(checksumsFile.toPath(), checksumContent.getBytes(StandardCharsets.UTF_8));

		TrustedChecksums tc = new TrustedChecksums(checksumsFile, ChecksumPolicy.STRICT_JAR_ONLY);
		tc.open();

		// Try with javadoc classifier - should return false without throwing
		Archive javadocArchive = Archive.valueOf("org.example:artifact:jar:javadoc:1.0");
		File dummyFile = new File(tmpDir, "dummy-javadoc.jar");
		Files.write(dummyFile.toPath(), "test".getBytes(StandardCharsets.UTF_8));

		// Should not throw, should return false (skipped)
		boolean result = tc.checkTrustedChecksum(javadocArchive, dummyFile);
		assertEquals(false, result);
	}

	@Test
	public void testStrictJarOnlySkipsOtherExtensions(@TempDir File tmpDir) throws Exception {
		// In strict-jar-only mode, only main jars are verified, not poms etc.
		File checksumsFile = new File(tmpDir, "test.checksums");
		Files.write(checksumsFile.toPath(),
			"org.example:artifact:1.0=sha1:0123456789abcdef0123456789abcdef01234567\n"
				.getBytes(StandardCharsets.UTF_8));

		TrustedChecksums tc = new TrustedChecksums(checksumsFile, ChecksumPolicy.STRICT_JAR_ONLY);
		tc.open();

		File dummyFile = new File(tmpDir, "dummy.pom");
		Files.write(dummyFile.toPath(), "test".getBytes(StandardCharsets.UTF_8));

		// no entry: skipped
		assertEquals(false, tc.checkTrustedChecksum(Archive.valueOf("org.example:other:pom:1.0"), dummyFile));
		assertEquals(false, tc.checkTrustedChecksum(Archive.valueOf("org.example:other:zip:1.0"), dummyFile));
		// main jar without entry: fails
		assertThrows(TrustedChecksumException.class,
			() -> tc.checkTrustedChecksum(Archive.valueOf("org.example:other:1.0"), dummyFile));
	}

	@Test
	public void testStrictJarOnlyVerifiesOtherExtensionsWithEntry(@TempDir File tmpDir) throws Exception {
		// e.g. a zip in the index: the generator writes an entry, so it is
		// verified
		File zip = new File(tmpDir, "other-1.0.zip");
		Files.write(zip.toPath(), "zip".getBytes(StandardCharsets.UTF_8));
		File checksumsFile = new File(tmpDir, "test.checksums");
		Files.write(checksumsFile.toPath(), ("org.example:other:zip:1.0=sha1:" + SHA1.digest(zip)
			.asHex() + "\n").getBytes(StandardCharsets.UTF_8));

		TrustedChecksums tc = new TrustedChecksums(checksumsFile, ChecksumPolicy.STRICT_JAR_ONLY);
		tc.open();

		assertEquals(true, tc.checkTrustedChecksum(Archive.valueOf("org.example:other:zip:1.0"), zip));

		File tampered = new File(tmpDir, "tampered.zip");
		Files.write(tampered.toPath(), "tampered".getBytes(StandardCharsets.UTF_8));
		assertThrows(TrustedChecksumException.class,
			() -> tc.checkTrustedChecksum(Archive.valueOf("org.example:other:zip:1.0"), tampered));
	}

	@Test
	public void testStrictVerifiesPoms(@TempDir File tmpDir) throws Exception {
		File checksumsFile = new File(tmpDir, "test.checksums");
		Files.write(checksumsFile.toPath(),
			"org.example:artifact:1.0=sha1:0123456789abcdef0123456789abcdef01234567\n"
				.getBytes(StandardCharsets.UTF_8));

		TrustedChecksums tc = new TrustedChecksums(checksumsFile, ChecksumPolicy.STRICT);
		tc.open();

		File dummyFile = new File(tmpDir, "dummy.pom");
		Files.write(dummyFile.toPath(), "test".getBytes(StandardCharsets.UTF_8));

		assertThrows(TrustedChecksumException.class,
			() -> tc.checkTrustedChecksum(Archive.valueOf("org.example:artifact:pom:1.0"), dummyFile));
	}

	@Test
	public void testIsRequired() throws Exception {
		Archive jar = Archive.valueOf("org.example:artifact:1.0");
		Archive pom = Archive.valueOf("org.example:artifact:pom:1.0");
		Archive sources = Archive.valueOf("org.example:artifact:jar:sources:1.0");

		assertThat(TrustedChecksums.isMainJar(jar)).isTrue();
		assertThat(TrustedChecksums.isMainJar(pom)).isFalse();
		assertThat(TrustedChecksums.isMainJar(sources)).isFalse();

		TrustedChecksums jarOnly = new TrustedChecksums(null, ChecksumPolicy.STRICT_JAR_ONLY);
		assertThat(jarOnly.isRequired(jar)).isTrue();
		assertThat(jarOnly.isRequired(pom)).isFalse();
		assertThat(jarOnly.isRequired(sources)).isFalse();

		TrustedChecksums lenient = new TrustedChecksums(null, ChecksumPolicy.LENIENT);
		assertThat(lenient.isRequired(jar)).isFalse();
		assertThat(lenient.isRequired(pom)).isFalse();

		TrustedChecksums strict = new TrustedChecksums(null, ChecksumPolicy.STRICT);
		assertThat(strict.isRequired(jar)).isTrue();
		assertThat(strict.isRequired(pom)).isTrue();
		assertThat(strict.isRequired(sources)).isTrue();
	}

	@Test
	public void testRecordPomArchives(@TempDir File tmpDir) throws Exception {
		MavenRepository repo = localRepo(new File(tmpDir, "m2"));
		install(repo, "org.example:parent:pom:1.0", """
			<project><modelVersion>4.0.0</modelVersion>
			<groupId>org.example</groupId><artifactId>parent</artifactId><version>1.0</version>
			<packaging>pom</packaging></project>
			""");
		install(repo, "org.example:child:pom:1.0", """
			<project><modelVersion>4.0.0</modelVersion>
			<parent><groupId>org.example</groupId><artifactId>parent</artifactId><version>1.0</version></parent>
			<artifactId>child</artifactId></project>
			""");

		assertThat(repo.getPom(Archive.valueOf("org.example:child:1.0")
			.getRevision())).isNotNull();
		assertThat(repo.getRecordedPomArchives()).isEmpty();

		repo = localRepo(new File(tmpDir, "m2"));
		repo.recordPomArchives();
		assertThat(repo.getPom(Archive.valueOf("org.example:child:1.0")
			.getRevision())).isNotNull();
		assertThat(repo.getPom(Archive.valueOf("org.example:missing:1.0")
			.getRevision())).isNull();
		assertThat(repo.getRecordedPomArchives()).containsExactlyInAnyOrder(
			Archive.valueOf("org.example:child:pom:1.0"), Archive.valueOf("org.example:parent:pom:1.0"));
	}

	@Test
	public void testStrictPomFailureIsNotCached(@TempDir File tmpDir) throws Exception {
		MavenRepository repo = localRepo(new File(tmpDir, "m2"));
		File pom = install(repo, "org.example:artifact:pom:1.0", """
			<project><modelVersion>4.0.0</modelVersion>
			<groupId>org.example</groupId><artifactId>artifact</artifactId><version>1.0</version></project>
			""");
		Revision revision = Archive.valueOf("org.example:artifact:1.0")
			.getRevision();

		File checksumsFile = new File(tmpDir, "test.checksums");
		IO.store("org.example:artifact:1.0=sha1:0123456789abcdef0123456789abcdef01234567\n", checksumsFile);
		TrustedChecksums tc = new TrustedChecksums(checksumsFile, ChecksumPolicy.STRICT);
		tc.open();
		repo.setTrustedChecksums(tc);

		// the pom has no entry: fails every time, and does not block
		assertTimeoutPreemptively(Duration.ofSeconds(30), () -> {
			assertThrows(InvocationTargetException.class, () -> repo.getPom(revision));
			assertThrows(InvocationTargetException.class, () -> repo.getPom(revision));
		});

		// after adding the entry, the pom is obtained
		IO.store("org.example:artifact:pom:1.0=sha1:" + SHA1.digest(pom)
			.asHex() + "\n", checksumsFile);
		tc.open();
		assertThat(repo.getPom(revision)).isNotNull();
	}

	@Test
	public void testUpdateTrustedChecksumFileOptional(@TempDir File tmpDir) throws Exception {
		MavenRepository repo = localRepo(new File(tmpDir, "m2"));
		File jar = install(repo, "org.example:artifact:1.0", "jar");
		File sources = install(repo, "org.example:artifact:jar:sources:1.0", "sources");
		File checksumsFile = new File(tmpDir, "test.checksums");
		// an entry of an optional archive that no longer exists
		IO.store("org.example:gone:jar:sources:1.0=sha1:0123456789abcdef0123456789abcdef01234567\n",
			checksumsFile);

		UpdateResult result = TrustedChecksums.updateTrustedChecksumFile(repo, checksumsFile,
			List.of(Archive.valueOf("org.example:artifact:1.0"), Archive.valueOf("org.example:missing:1.0")),
			TrustedChecksums.sourcesArchives(List.of(Archive.valueOf("org.example:artifact:1.0"),
				Archive.valueOf("org.example:gone:1.0"))),
			false);

		// a missing optional archive is not a failure, a missing required one
		// is
		assertThat(result.failed()).containsExactly(Archive.valueOf("org.example:missing:1.0"));
		assertThat(result.added()).containsExactlyInAnyOrder(Archive.valueOf("org.example:artifact:1.0"),
			Archive.valueOf("org.example:artifact:jar:sources:1.0"));
		assertThat(result.removed()).containsExactly(Archive.valueOf("org.example:gone:jar:sources:1.0"));
		assertThat(IO.collect(checksumsFile))
			.contains("org.example:artifact:1.0=sha1:" + SHA1.digest(jar)
				.asHex())
			.contains("org.example:artifact:jar:sources:1.0=sha1:" + SHA1.digest(sources)
				.asHex())
			.doesNotContain("org.example:gone");
	}

	@Test
	public void testSourcesArchives() throws Exception {
		assertThat(TrustedChecksums.sourcesArchives(List.of(Archive.valueOf("org.example:a:1.0"),
			Archive.valueOf("org.example:b:pom:1.0"), Archive.valueOf("org.example:c:jar:tests:1.0"))))
			.containsExactly(Archive.valueOf("org.example:a:jar:sources:1.0"));
	}

	@Test
	public void testTrustReleased(@TempDir File tmpDir) throws Exception {
		File jar = new File(tmpDir, "a.jar");
		IO.store("jar", jar);
		File pom = new File(tmpDir, "a.pom");
		IO.store("pom", pom);
		Map<Archive, File> released = new LinkedHashMap<>();
		released.put(Archive.valueOf("org.example:a:1.0"), jar);
		released.put(Archive.valueOf("org.example:a:pom:1.0"), pom);
		String jarSha1 = SHA1.digest(jar)
			.asHex();
		String pomSha1 = SHA1.digest(pom)
			.asHex();

		// lenient: only existing entries are updated, e.g. of a snapshot
		File lenientFile = new File(tmpDir, "lenient.checksums");
		IO.store("org.example:a:pom:1.0=sha1:0123456789abcdef0123456789abcdef01234567\n", lenientFile);
		TrustedChecksums lenient = new TrustedChecksums(lenientFile, ChecksumPolicy.LENIENT);
		lenient.open();
		assertThat(lenient.trust(released)).containsExactly(Archive.valueOf("org.example:a:pom:1.0"));
		assertThat(IO.collect(lenientFile)).contains("org.example:a:pom:1.0=sha1:" + pomSha1)
			.doesNotContain("org.example:a:1.0=");
		assertThat(lenient.checkTrustedChecksum(Archive.valueOf("org.example:a:pom:1.0"), pom)).isTrue();

		// strict-jar-only: the main jar is required
		File jarOnlyFile = new File(tmpDir, "jaronly.checksums");
		TrustedChecksums jarOnly = new TrustedChecksums(jarOnlyFile, ChecksumPolicy.STRICT_JAR_ONLY);
		jarOnly.open();
		assertThat(jarOnly.trust(released)).containsExactly(Archive.valueOf("org.example:a:1.0"));
		assertThat(IO.collect(jarOnlyFile)).contains("org.example:a:1.0=sha1:" + jarSha1)
			.doesNotContain(":pom:");
		assertThat(jarOnly.checkTrustedChecksum(Archive.valueOf("org.example:a:1.0"), jar)).isTrue();

		// strict: everything, and nothing changes the second time
		File strictFile = new File(tmpDir, "strict.checksums");
		TrustedChecksums strict = new TrustedChecksums(strictFile, ChecksumPolicy.STRICT);
		strict.open();
		assertThat(strict.trust(released)).hasSize(2);
		assertThat(strict.trust(released)).isEmpty();
		assertThat(strict.checkTrustedChecksum(Archive.valueOf("org.example:a:pom:1.0"), pom)).isTrue();
	}

	private static MavenRepository localRepo(File base) throws Exception {
		// a local only repository without trusted checksums verification
		return new MavenRepository(base, "test", List.of(), List.of(), Executors.newCachedThreadPool(),
			new Processor());
	}

	private static File install(MavenRepository repo, String gav, String content) throws Exception {
		File file = repo.toLocalFile(Archive.valueOf(gav));
		IO.mkdirs(file.getParentFile());
		IO.store(content, file);
		return file;
	}

	@Test
	public void testUpdateTrustedChecksumFile(@TempDir File tmpDir) throws Exception {
		MavenRepository repo = localRepo(new File(tmpDir, "m2"));
		File unchanged = install(repo, "org.example:unchanged:1.0", "unchanged");
		File changed = install(repo, "org.example:changed:1.0", "changed");
		File sha256 = install(repo, "org.example:sha256:1.0", "sha256");
		File added = install(repo, "org.example:added:1.0", "added");

		File checksumsFile = new File(tmpDir, "test.checksums");
		IO.store("# comment\n" //
			+ "org.example:unchanged:1.0=sha1:" + SHA1.digest(unchanged)
				.asHex()
			+ "\n" //
			+ "org.example:changed:1.0=sha1:" + SHA1.digest("original".getBytes(StandardCharsets.UTF_8))
				.asHex()
			+ "\n" //
			+ "org.example:sha256:1.0=sha256:" + SHA256.digest(sha256)
				.asHex()
			+ "\n" //
			+ "org.example:removed:1.0=sha1:abcdef\n", checksumsFile);

		List<Archive> archives = List.of(Archive.valueOf("org.example:unchanged:1.0"),
			Archive.valueOf("org.example:changed:1.0"), Archive.valueOf("org.example:sha256:1.0"),
			Archive.valueOf("org.example:added:1.0"));

		UpdateResult result = TrustedChecksums.updateTrustedChecksumFile(repo, checksumsFile, archives, false);

		assertThat(result.added()).containsExactly(Archive.valueOf("org.example:added:1.0"));
		assertThat(result.removed()).containsExactly(Archive.valueOf("org.example:removed:1.0"));
		assertThat(result.kept()).containsExactly(Archive.valueOf("org.example:changed:1.0"));
		assertThat(result.updated()).isEmpty();
		assertThat(result.failed()).isEmpty();

		TrustedChecksums tc = new TrustedChecksums(checksumsFile, ChecksumPolicy.STRICT);
		tc.open();
		assertThat(tc.checkTrustedChecksum(Archive.valueOf("org.example:unchanged:1.0"), unchanged)).isTrue();
		assertThat(tc.checkTrustedChecksum(Archive.valueOf("org.example:added:1.0"), added)).isTrue();
		// the hash type of an existing entry is retained
		assertThat(tc.get(Archive.valueOf("org.example:sha256:1.0"))
			.hashType()).isEqualTo("sha256");
		assertThat(tc.checkTrustedChecksum(Archive.valueOf("org.example:sha256:1.0"), sha256)).isTrue();
		assertThat(tc.get(Archive.valueOf("org.example:removed:1.0"))).isNull();
		// the changed checksum was kept and still fails
		File changedFile = changed;
		assertThrows(TrustedChecksumException.class,
			() -> tc.checkTrustedChecksum(Archive.valueOf("org.example:changed:1.0"), changedFile));
		// the verification deleted the file
		changed = install(repo, "org.example:changed:1.0", "changed");

		// force overwrites the changed checksum
		result = TrustedChecksums.updateTrustedChecksumFile(repo, checksumsFile, archives, true);
		assertThat(result.added()).isEmpty();
		assertThat(result.removed()).isEmpty();
		assertThat(result.kept()).isEmpty();
		assertThat(result.updated()).containsExactly(Archive.valueOf("org.example:changed:1.0"));

		tc.open();
		assertThat(tc.checkTrustedChecksum(Archive.valueOf("org.example:changed:1.0"), changed)).isTrue();

		// nothing changed, the file is not written
		long lastModified = checksumsFile.lastModified() - 10_000;
		checksumsFile.setLastModified(lastModified);
		result = TrustedChecksums.updateTrustedChecksumFile(repo, checksumsFile, archives, false);
		assertThat(result.added()).isEmpty();
		assertThat(result.updated()).isEmpty();
		assertThat(result.kept()).isEmpty();
		assertThat(checksumsFile.lastModified()).isEqualTo(lastModified);
	}

	@Test
	public void testUpdateTrustedChecksumFileCreatesNewFile(@TempDir File tmpDir) throws Exception {
		MavenRepository repo = localRepo(new File(tmpDir, "m2"));
		File a = install(repo, "org.example:a:1.0", "a");
		File checksumsFile = new File(tmpDir, "sub/test.checksums");

		UpdateResult result = TrustedChecksums.updateTrustedChecksumFile(repo, checksumsFile,
			List.of(Archive.valueOf("org.example:a:1.0")), false);
		assertThat(result.added()).containsExactly(Archive.valueOf("org.example:a:1.0"));
		assertThat(IO.collect(checksumsFile)).startsWith("#")
			.contains("org.example:a:1.0=sha1:" + SHA1.digest(a)
				.asHex());
	}

	@Test
	public void testUpdateTrustedChecksumFileSnapshotsAndMissing(@TempDir File tmpDir) throws Exception {
		MavenRepository repo = localRepo(new File(tmpDir, "m2"));
		File snapshot = install(repo, "org.example:snap:1.0-SNAPSHOT", "new snapshot");

		File checksumsFile = new File(tmpDir, "test.checksums");
		IO.store("org.example:snap:1.0-SNAPSHOT=sha1:abcdef\n" //
			+ "org.example:missing:1.0=sha1:123456\n", checksumsFile);

		UpdateResult result = TrustedChecksums.updateTrustedChecksumFile(repo, checksumsFile,
			List.of(Archive.valueOf("org.example:snap:1.0-SNAPSHOT"), Archive.valueOf("org.example:missing:1.0"),
				Archive.valueOf("org.example:missingnew:1.0")),
			false);

		// snapshots are mutable, their checksum is updated without force
		assertThat(result.updated()).containsExactly(Archive.valueOf("org.example:snap:1.0-SNAPSHOT"));
		assertThat(result.kept()).isEmpty();
		assertThat(result.failed()).containsExactlyInAnyOrder(Archive.valueOf("org.example:missing:1.0"),
			Archive.valueOf("org.example:missingnew:1.0"));

		TrustedChecksums tc = new TrustedChecksums(checksumsFile, ChecksumPolicy.STRICT);
		tc.open();
		assertThat(tc.checkTrustedChecksum(Archive.valueOf("org.example:snap:1.0-SNAPSHOT"), snapshot)).isTrue();
		// the entry of an archive that could not be obtained is kept
		assertThat(tc.get(Archive.valueOf("org.example:missing:1.0"))
			.hash()).isEqualTo("123456");
		assertThat(tc.get(Archive.valueOf("org.example:missingnew:1.0"))).isNull();
	}
}
