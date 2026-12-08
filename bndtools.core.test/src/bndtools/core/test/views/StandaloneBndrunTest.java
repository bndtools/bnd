package bndtools.core.test.views;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import aQute.bnd.build.Workspace;
import aQute.bnd.build.WorkspaceLayout;
import aQute.lib.io.IO;
import bndtools.views.repository.StandaloneBndrun;

class StandaloneBndrunTest {

	@TempDir
	File tmp;

	private File bndrun(File dir, String name, String content) throws Exception {
		IO.mkdirs(dir);
		File f = new File(dir, name);
		IO.store(content, f);
		return f;
	}

	@Test
	void bndrunWithoutWorkspaceIsStandalone() throws Exception {
		File f = bndrun(tmp, "a.bndrun", "-runfw: org.apache.felix.framework\n");
		assertThat(StandaloneBndrun.isBndrun(f)).isTrue();
		assertThat(StandaloneBndrun.isStandalone(f)).isTrue();
	}

	@Test
	void bndrunInsideWorkspaceIsNotStandalone() throws Exception {
		IO.mkdirs(new File(tmp, "cnf"));
		File f = bndrun(new File(tmp, "proj"), "a.bndrun", "-runfw: org.apache.felix.framework\n");
		assertThat(StandaloneBndrun.isStandalone(f)).isFalse();
	}

	@Test
	void standaloneHeaderInsideWorkspaceIsStandalone() throws Exception {
		IO.mkdirs(new File(tmp, "cnf"));
		File f = bndrun(new File(tmp, "proj"), "a.bndrun", "-standalone: true\n");
		assertThat(StandaloneBndrun.isStandalone(f)).isTrue();
	}

	@Test
	void nonBndrunIsRejected() throws Exception {
		File f = bndrun(tmp, "bnd.bnd", "Bundle-Version: 1.0\n");
		assertThat(StandaloneBndrun.isBndrun(f)).isFalse();
		assertThat(StandaloneBndrun.isStandalone(f)).isFalse();
		assertThat(StandaloneBndrun.isBndrun(null)).isFalse();
	}

	@Test
	void openCreatesStandaloneWorkspace() throws Exception {
		File f = bndrun(tmp, "a.bndrun", "-standalone: true\n");
		Workspace ws = StandaloneBndrun.open(f);
		try {
			assertThat(ws.getLayout()).isEqualTo(WorkspaceLayout.STANDALONE);
			assertThat(ws.isDefaultWorkspace()).isFalse();
		} finally {
			ws.close();
		}
	}
}
