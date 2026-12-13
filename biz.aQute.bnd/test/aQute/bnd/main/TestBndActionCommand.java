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
}
