package bndtools.views.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.File;
import java.net.URI;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

class RepositoriesViewDropTest {

	public static class SingleFileAndUriTarget {
		final List<File>	droppedFiles	= new ArrayList<>();
		final List<URI>		droppedUris		= new ArrayList<>();

		public boolean dropTarget(File file) {
			if (file.getName()
				.endsWith(".pom") || file.getName()
					.equals("pom.xml")) {
				droppedFiles.add(file);
				return true;
			}
			return false;
		}

		public boolean dropTarget(URI uri) {
			droppedUris.add(uri);
			return true;
		}
	}

	public static class NoDropTarget {}

	@Test
	void hasDropTargetMatchesSingleFileMethodForFileArray() {
		SingleFileAndUriTarget target = new SingleFileAndUriTarget();

		assertThat(RepositoriesView.hasDropTarget(target, URI.class)).isTrue();
		assertThat(RepositoriesView.hasDropTarget(target, File.class)).isTrue();
		assertThat(RepositoriesView.hasDropTarget(target, File[].class)).isTrue();
		assertThat(RepositoriesView.hasDropTarget(target, String.class)).isFalse();
		assertThat(RepositoriesView.hasDropTarget(new NoDropTarget(), File[].class)).isFalse();
	}

	@Test
	void invokeDropTargetDispatchesFileArrayToSingleFileMethod() throws Exception {
		SingleFileAndUriTarget target = new SingleFileAndUriTarget();
		File pomXml = new File("pom.xml");
		File dotPom = new File("example-1.0.pom");
		File jar = new File("example-1.0.jar");

		boolean accepted = RepositoriesView.invokeDropTarget(target, new File[] {
			pomXml, jar, dotPom
		});

		assertThat(accepted).isTrue();
		assertThat(target.droppedFiles).containsExactly(pomXml, dotPom);
	}

	@Test
	void invokeDropTargetReturnsFalseWhenNoFileInArrayAccepted() throws Exception {
		SingleFileAndUriTarget target = new SingleFileAndUriTarget();

		boolean accepted = RepositoriesView.invokeDropTarget(target, new File[] {
			new File("example-1.0.jar")
		});

		assertThat(accepted).isFalse();
		assertThat(target.droppedFiles).isEmpty();
	}

	@Test
	void invokeDropTargetDispatchesUri() throws Exception {
		SingleFileAndUriTarget target = new SingleFileAndUriTarget();
		URI uri = URI.create(
			"https://repo1.maven.org/maven2/org/osgi/org.osgi.service.component.annotations/1.5.1/org.osgi.service.component.annotations-1.5.1.pom");

		assertThat(RepositoriesView.invokeDropTarget(target, uri)).isTrue();
		assertThat(target.droppedUris).containsExactly(uri);
	}

	@Test
	void parsePomInputHandlesRemoteUrlsAndLocalFiles() throws Exception {
		Object remote = RepositoriesView.parsePomInput(
			"  https://repo1.maven.org/maven2/org/osgi/org.osgi.service.component.annotations/1.5.1/org.osgi.service.component.annotations-1.5.1.pom\nTitle  ");
		assertThat(remote).isInstanceOf(URI.class);
		assertThat(remote.toString()).isEqualTo(
			"https://repo1.maven.org/maven2/org/osgi/org.osgi.service.component.annotations/1.5.1/org.osgi.service.component.annotations-1.5.1.pom");

		Object fileUri = RepositoriesView.parsePomInput("file:///tmp/pom.xml");
		assertThat(fileUri).isInstanceOf(URI.class);

		Object localPath = RepositoriesView.parsePomInput("/tmp/pom.xml");
		assertThat(localPath).isEqualTo(new File("/tmp/pom.xml"));
	}
}
