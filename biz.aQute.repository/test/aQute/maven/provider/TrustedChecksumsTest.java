package aQute.maven.provider;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.List;
import java.util.concurrent.Executors;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import aQute.bnd.osgi.Processor;
import aQute.lib.io.IO;
import aQute.libg.cryptography.SHA1;
import aQute.libg.cryptography.SHA256;
import aQute.maven.api.Archive;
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

		// Even if a classifier has an entry, strict-jar-only should skip it
		Archive sourcesArchive = Archive.valueOf("org.example:artifact:jar:sources:1.0");
		File dummyFile = new File(tmpDir, "dummy-sources.jar");
		Files.write(dummyFile.toPath(), "test".getBytes(StandardCharsets.UTF_8));

		// Should return false (skipped) even though an entry exists
		boolean result = tc.checkTrustedChecksum(sourcesArchive, dummyFile);
		assertEquals(false, result);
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
