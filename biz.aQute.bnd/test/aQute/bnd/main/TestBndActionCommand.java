package aQute.bnd.main;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;

import org.junit.Test;

import aQute.lib.io.IO;

/**
 * Tests for the {@code bnd action} command, run in a workspace directory
 * without a project.
 */
public class TestBndActionCommand extends TestBndMainBase {

	private static final String ACTIONS = "actions";

	@Test
	public void testListActionsInWorkspaceShowsStableIds() throws Exception {
		initTestData(ACTIONS);

		executeBndCmd("action");

		expectNoError();
		expectOutputContains("# Maven");
		expectOutputContains("Create Trusted Checksums file [trusted-checksums.create]");
		expectOutputContains("Update Revisions :: To higher MICRO revision [revisions.update.micro]");
		// BndPomRepository offers its actions without a Clipboard plugin
		expectOutputContains("# Pom");
		expectOutputContains("Generate Trusted Checksums File [trusted-checksums.create]");
	}

	@Test
	public void testExecuteActionById() throws Exception {
		initTestData(ACTIONS);
		File checksums = folder.getFile("cnf/central.checksums");
		assertThat(checksums).doesNotExist();

		executeBndCmd("action", "-f", "Maven", "trusted-checksums.create");

		expectNoError();
		assertThat(checksums).isFile();
		assertThat(IO.collect(checksums)).contains("example:printAndExit:1.0.0=sha1:");
	}

	@Test
	public void testExecuteActionByLabel() throws Exception {
		initTestData(ACTIONS);
		File checksums = folder.getFile("cnf/central.checksums");

		executeBndCmd("action", "-f", "Maven", "Create Trusted Checksums file");

		expectNoError();
		assertThat(checksums).isFile();
	}

	@Test
	public void testUnknownActionIsAnError() throws Exception {
		initTestData(ACTIONS);

		executeBndCmd("action", "does.not.exist");

		expectErrorContains("No action 'does.not.exist' found");
	}

	@Test
	public void testMissingChecksumFileIsAnError() throws Exception {
		initTestData(ACTIONS);

		executeBndCmd("action", "-f", "Pom", "trusted-checksums.create");

		expectErrorContains("Repository Pom has no 'checksumFile' configured");
	}

	private static final String ACTIONS_STRICT = "actionsstrict";

	@Test
	public void testTrustedChecksumsForceActionsAreListed() throws Exception {
		initTestData(ACTIONS_STRICT);

		executeBndCmd("action");

		// the normal and the force action are offered for both repositories
		expectOutputContains("# Maven");
		expectOutputContains("Create Trusted Checksums file [trusted-checksums.create]");
		expectOutputContains(
			"Create Trusted Checksums file (force: overwrite changed checksums) [trusted-checksums.create.force]");
		expectOutputContains("# Pom");
		expectOutputContains("Generate Trusted Checksums File [trusted-checksums.create]");
		expectOutputContains(
			"Generate Trusted Checksums File (force: overwrite changed checksums) [trusted-checksums.create.force]");
	}

	@Test
	public void testCreateTrustedChecksumsWhenStrictInitFails() throws Exception {
		initTestData(ACTIONS_STRICT);
		File checksums = folder.getFile("cnf/central.checksums");
		assertThat(checksums).doesNotExist();

		executeBndCmd("action", "-f", "Maven", "trusted-checksums.create");

		assertThat(capturedStdIO.getSystemErrContent()).doesNotContain("Action 'trusted-checksums.create'");
		assertThat(checksums).isFile();
		assertThat(IO.collect(checksums)).contains("example:printAndExit:1.0.0=sha1:");
	}

	@Test
	public void testCreateTrustedChecksumsForPomWhenStrictInitFails() throws Exception {
		initTestData(ACTIONS_STRICT);
		File checksums = folder.getFile("cnf/pom.checksums");
		assertThat(checksums).doesNotExist();

		executeBndCmd("action", "-f", "Pom", "trusted-checksums.create");

		assertThat(capturedStdIO.getSystemErrContent()).doesNotContain("Action 'trusted-checksums.create'");
		assertThat(checksums).isFile();
		assertThat(IO.collect(checksums)).contains("example:printAndExit:1.0.0=sha1:");
	}

	@Test
	public void testPomStrictJarOnlyLoadsAfterRegeneration() throws Exception {
		initTestData(ACTIONS_STRICT);
		File checksums = folder.getFile("cnf/pom.checksums");

		executeBndCmd("action", "-f", "Pom", "trusted-checksums.create");

		assertThat(capturedStdIO.getSystemErrContent()).doesNotContain("Action 'trusted-checksums.create'");
		// strict-jar-only does not require poms and sources, so they are not
		// recorded
		assertThat(IO.collect(checksums)).contains("example:printAndExit:1.0.0=sha1:")
			.doesNotContain(":pom:")
			.doesNotContain(":sources:");

		executeBndCmd("repo", "-w", folder.getRootPath()
			.toString(), "list", "--from", "Pom");

		expectBundleListed();
	}

	@Test
	public void testPomStrictRecordsPomsAndLoadsAfterRegeneration() throws Exception {
		initTestData(ACTIONS_STRICT);
		File checksums = folder.getFile("cnf/pomstrict.checksums");
		assertThat(checksums).doesNotExist();

		executeBndCmd("action", "-f", "PomStrict", "trusted-checksums.create");

		assertThat(capturedStdIO.getSystemErrContent()).doesNotContain("Action 'trusted-checksums.create'");
		// strict verifies the poms, including the parent poms
		assertThat(IO.collect(checksums)).contains("example:printAndExit:1.0.0=sha1:")
			.contains("example:printAndExit:pom:1.0.0=sha1:")
			.contains("example:parent:pom:1.0.0=sha1:")
			// and the sources jars, which are fetched on demand
			.contains("example:printAndExit:jar:sources:1.0.0=sha1:");

		executeBndCmd("repo", "-w", folder.getRootPath()
			.toString(), "list", "--from", "PomStrict");

		expectBundleListed();
	}

	@Test
	public void testChangedTrustedChecksumIsKeptUnlessForced() throws Exception {
		initTestData(ACTIONS_STRICT);
		File checksums = folder.getFile("cnf/central.checksums");
		IO.store("example:printAndExit:1.0.0=sha1:0123456789abcdef0123456789abcdef01234567\n", checksums);

		executeBndCmd("action", "-f", "Maven", "trusted-checksums.create");

		expectErrorContains("Action 'trusted-checksums.create' on Maven failed");
		expectErrorContains("trusted-checksums.create.force");
		assertThat(IO.collect(checksums))
			.contains("example:printAndExit:1.0.0=sha1:0123456789abcdef0123456789abcdef01234567");

		executeBndCmd("action", "-f", "Maven", "trusted-checksums.create.force");

		assertThat(capturedStdIO.getSystemErrContent()).doesNotContain("Action 'trusted-checksums.create.force'");
		assertThat(IO.collect(checksums)).contains("example:printAndExit:1.0.0=sha1:")
			.doesNotContain("0123456789abcdef0123456789abcdef01234567");
	}

	/*
	 * The bundle is listed with its bsn and version. If its pom fails the
	 * trusted checksum verification, an error resource named
	 * example:printAndExit is listed instead.
	 */
	private void expectBundleListed() {
		assertThat(capturedStdIO.getSystemOutContent()).containsPattern("(?m)^printAndExit\\s+\\[1\\.0\\.0\\]")
			.doesNotContain("example:printAndExit");
	}
}
