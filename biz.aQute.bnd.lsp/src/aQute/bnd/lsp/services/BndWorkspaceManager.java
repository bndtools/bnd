package aQute.bnd.lsp.services;

import java.io.File;
import java.net.URI;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.locks.ReentrantLock;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import aQute.bnd.build.Project;
import aQute.bnd.build.Run;
import aQute.bnd.build.Workspace;
import aQute.bnd.osgi.Constants;
import aQute.bnd.osgi.Macro;
import aQute.bnd.osgi.Processor;
import aQute.bnd.service.RepositoryPlugin;
import aQute.lib.io.IO;

public class BndWorkspaceManager {
	private static final Logger					logger		= LoggerFactory.getLogger(BndWorkspaceManager.class);

	private final Map<File, Workspace>			workspaces	= new ConcurrentHashMap<>();
	private final Map<File, StandaloneEntry>	standalone	= new ConcurrentHashMap<>();
	private final Map<File, ReentrantLock>		locks		= new ConcurrentHashMap<>();
	private final ExecutorService				executor	= Executors.newSingleThreadExecutor(r -> {
																Thread t = new Thread(r, "bnd-lsp-workspace");
																t.setDaemon(true);
																return t;
															});

	public BndWorkspaceManager() {}

	public static File getFileFromUri(String uriStr) {
		if (uriStr == null || uriStr.isBlank()) {
			return null;
		}
		try {
			String cleaned = uriStr.trim();
			if ((cleaned.startsWith("\"") && cleaned.endsWith("\""))
				|| (cleaned.startsWith("'") && cleaned.endsWith("'"))) {
				cleaned = cleaned.substring(1, cleaned.length() - 1).trim();
			}
			if (cleaned.startsWith("file:")) {
				try {
					URI uri = URI.create(cleaned);
					try {
						return Paths.get(uri).toFile();
					} catch (Exception e) {
						String p = uri.getPath();
						if (p != null) {
							if (p.startsWith("/") && p.length() > 2 && p.charAt(2) == ':') {
								p = p.substring(1);
							}
							return new File(p);
						}
					}
				} catch (Exception e) {
					// Fallback: decode URI string directly
					String decoded = java.net.URLDecoder.decode(cleaned.substring(5), java.nio.charset.StandardCharsets.UTF_8);
					while (decoded.startsWith("/")) {
						if (decoded.length() > 2 && decoded.charAt(2) == ':') {
							decoded = decoded.substring(1);
							break;
						}
						decoded = decoded.substring(1);
					}
					return new File(decoded);
				}
			}
			return new File(cleaned);
		} catch (Exception e) {
			logger.warn("Could not parse file from URI {}", uriStr, e);
			return null;
		}
	}

	public Workspace getWorkspaceForFile(File file) {
		closeMissingWorkspaces();
		if (file == null)
			return null;

		File cnfDir = findCnfDir(file);
		if (cnfDir == null)
			return null;

		File wsRoot = cnfDir.getParentFile();
		if (wsRoot == null)
			return null;

		return workspaces.computeIfAbsent(wsRoot, root -> {
			try {
				logger.info("Initializing bnd workspace at {}", root);
				return Workspace.getWorkspace(root);
			} catch (Exception e) {
				logger.error("Failed to initialize bnd workspace at {}", root, e);
				return null;
			}
		});
	}

	public Workspace getWorkspaceForUri(String uriStr) {
		File file = getFileFromUri(uriStr);
		return file != null ? getWorkspaceForFile(file) : null;
	}

	public Project getProjectForFile(File file) {
		Workspace ws = getWorkspaceForFile(file);
		if (ws == null)
			return null;

		try {
			// Workspace.getProjectFromFile only accepts the project directory itself
			for (File dir = file.isDirectory() ? file : file.getParentFile(); dir != null; dir = dir.getParentFile()) {
				Project project = ws.getProjectFromFile(dir);
				if (project != null)
					return project;
			}
			return null;
		} catch (Exception e) {
			logger.debug("Could not get project for file {}", file, e);
			return null;
		}
	}

	public Project getProjectForUri(String uriStr) {
		File file = getFileFromUri(uriStr);
		return file != null ? getProjectForFile(file) : null;
	}

	public Processor getProcessorForFile(File file) {
		if (file == null)
			return null;

		if (file.getName()
			.endsWith(".bndrun")) {
			if (isStandaloneBndrun(file)) {
				Workspace standaloneWs = getStandaloneWorkspace(file);
				if (standaloneWs != null) {
					try {
						return new Run(standaloneWs, file);
					} catch (Exception e) {
						logger.debug("Failed to create standalone Run for {}", file, e);
					}
				}
			} else {
				Workspace ws = getWorkspaceForFile(file);
				if (ws != null) {
					try {
						return Run.createRun(ws, file);
					} catch (Exception e) {
						logger.debug("Failed to create Run for {}", file, e);
					}
				}
			}
		}

		Project project = getProjectForFile(file);
		if (project != null)
			return project;

		return getWorkspaceForFile(file);
	}

	public List<RepositoryPlugin> getRepositories(File file) {
		Workspace ws = getWorkspaceOrStandalone(file);
		if (ws == null)
			return Collections.emptyList();

		try {
			return ws.getRepositories();
		} catch (Exception e) {
			logger.debug("Failed to list repositories for {}", file, e);
			return Collections.emptyList();
		}
	}

	public Collection<Project> getAllProjects(File file) {
		Workspace ws = getWorkspaceForFile(file);
		if (ws == null)
			return Collections.emptyList();

		try {
			return ws.getAllProjects();
		} catch (Exception e) {
			logger.debug("Failed to list projects for {}", file, e);
			return Collections.emptyList();
		}
	}

	public String expandMacro(String macroExpression, File file) {
		if (macroExpression == null)
			return null;
		String expr = replaceHere(macroExpression, file);
		Processor processor = getProcessorForFile(file);
		Processor owned = null;
		if (processor == null) {
			owned = new Processor();
			if (file != null) {
				File abs = file.getAbsoluteFile();
				if (abs.isFile()) {
					owned.setProperties(abs);
				} else if (abs.getParentFile() != null) {
					owned.setBase(abs.getParentFile());
				}
			}
			processor = owned;
		}

		try {
			Macro macro = new Macro(processor);
			return macro.process(expr);
		} catch (Exception e) {
			logger.debug("Macro expansion error: {}", macroExpression, e);
			return null;
		} finally {
			if (owned != null) {
				try {
					owned.close();
				} catch (Exception e) {
					// ignore
				}
			}
		}
	}

	/**
	 * Replaces {@code ${.}} the same way {@code UTF8Properties.replaceHere}
	 * does when bnd loads a properties file. {@code Macro} itself does not
	 * handle {@code .}, so raw editor text passed to {@link #expandMacro}
	 * would otherwise leave {@code ${.}} unexpanded.
	 */
	static String replaceHere(String expression, File file) {
		if (file == null || !expression.contains("${.}"))
			return expression;
		File parent = file.getAbsoluteFile()
			.getParentFile();
		String here = parent == null ? "." : IO.absolutePath(parent);
		if (here.endsWith("/")) {
			here += ".";
		}
		return expression.replace("${.}", here);
	}

	public void closeMissingWorkspaces() {
		for (File root : workspaces.keySet()) {
			if (new File(root, "cnf/build.bnd").isFile())
				continue;
			ReentrantLock lock = locks.computeIfAbsent(root, key -> new ReentrantLock());
			lock.lock();
			try {
				if (new File(root, "cnf/build.bnd").isFile())
					continue;
				Workspace workspace = workspaces.remove(root);
				if (workspace != null) {
					workspace.close();
					logger.info("Closed deleted bnd workspace at {}", root);
				}
			} catch (Exception e) {
				logger.warn("Failed to close deleted bnd workspace at {}", root, e);
			} finally {
				lock.unlock();
			}
		}
	}

	public void refreshWorkspace(File file) {
		Workspace ws = getWorkspaceForFile(file);
		if (ws != null) {
			ReentrantLock lock = locks.computeIfAbsent(ws.getBase(), k -> new ReentrantLock());
			lock.lock();
			try {
				ws.refresh();
				logger.info("Refreshed bnd workspace at {}", ws.getBase());
			} catch (Exception e) {
				logger.error("Failed to refresh workspace at {}", ws.getBase(), e);
			} finally {
				lock.unlock();
			}
		}
	}

	/**
	 * Whether the file belongs to the workspace configuration in
	 * {@code cnf}.
	 */
	public boolean isWorkspaceConfiguration(File file) {
		Workspace ws = getWorkspaceForFile(file);
		return ws != null && file.getAbsoluteFile()
			.toPath()
			.startsWith(ws.getBuildDir()
				.getAbsoluteFile()
				.toPath());
	}

	/**
	 * Read the workspace and project configuration again. Needed when a
	 * file was added to or removed from the workspace configuration, which
	 * {@link #refreshWorkspace(File)} does not notice.
	 */
	public void reloadWorkspace(File file) {
		Workspace ws = getWorkspaceForFile(file);
		if (ws != null) {
			ReentrantLock lock = locks.computeIfAbsent(ws.getBase(), k -> new ReentrantLock());
			lock.lock();
			try {
				ws.forceRefresh();
				ws.refresh();
				for (Project project : ws.getAllProjects()) {
					project.forceRefresh();
				}
				logger.info("Reloaded bnd workspace at {}", ws.getBase());
			} catch (Exception e) {
				logger.error("Failed to reload workspace at {}", ws.getBase(), e);
			} finally {
				lock.unlock();
			}
		}
	}

	public <T> Future<T> executeWithWorkspaceLock(File file, WorkspaceTask<T> task) {
		return executor.submit(() -> {
			Workspace ws = getWorkspaceForFile(file);
			if (ws == null) {
				return task.run(null);
			}
			ReentrantLock lock = locks.computeIfAbsent(ws.getBase(), k -> new ReentrantLock());
			lock.lock();
			try {
				return task.run(ws);
			} finally {
				lock.unlock();
			}
		});
	}

	/**
	 * Returns {@code true} when {@code file} is a {@code .bndrun} file that is
	 * either outside any bnd workspace or declares {@code -standalone}
	 * (directly or via {@code -include}).
	 */
	public boolean isStandaloneBndrun(File file) {
		if (file == null || !file.isFile() || !file.getName()
			.endsWith(".bndrun"))
			return false;
		if (findCnfDir(file) == null)
			return true;
		try (Processor processor = new Processor()) {
			processor.setProperties(file);
			return processor.getProperty(Constants.STANDALONE) != null;
		} catch (Exception e) {
			logger.debug("Failed to inspect .bndrun {}", file, e);
			return false;
		}
	}

	/**
	 * Workspace of a {@code .bndrun} that is not inside a bnd workspace (or
	 * that has {@code -standalone}, directly or via {@code -include}). Cached
	 * per file and rebuilt when the file or any included file changes; closed
	 * on {@link #shutdown()}.
	 */
	public Workspace getStandaloneWorkspace(File file) {
		if (file == null || !file.isFile() || !file.getName()
			.endsWith(".bndrun"))
			return null;
		File key = file.getAbsoluteFile();
		StandaloneEntry entry = standalone.compute(key, (k, old) -> {
			if (old != null && old.isUpToDate())
				return old;
			if (old != null)
				closeQuietly(old.workspace);
			try {
				Run run = Run.createRun(null, key);
				Map<File, Long> timestamps = new LinkedHashMap<>();
				timestamps.put(key, key.lastModified());
				for (File included : run.getIncluded()) {
					File abs = included.getAbsoluteFile();
					timestamps.put(abs, abs.lastModified());
				}
				return new StandaloneEntry(run.getWorkspace(), timestamps);
			} catch (Exception e) {
				logger.debug("Failed to create standalone workspace for {}", key, e);
				return null;
			}
		});
		return entry == null ? null : entry.workspace;
	}

	/**
	 * The standalone workspace for a standalone {@code .bndrun} (even inside a
	 * bnd workspace), otherwise the enclosing bnd workspace.
	 */
	public Workspace getWorkspaceOrStandalone(File file) {
		if (isStandaloneBndrun(file)) {
			return getStandaloneWorkspace(file);
		}
		return getWorkspaceForFile(file);
	}

	private static void closeQuietly(Workspace ws) {
		try {
			ws.close();
		} catch (Exception e) {
			// ignore
		}
	}

	private record StandaloneEntry(Workspace workspace, Map<File, Long> timestamps) {
		boolean isUpToDate() {
			for (Map.Entry<File, Long> entry : timestamps.entrySet()) {
				File f = entry.getKey();
				if (!f.isFile() || f.lastModified() != entry.getValue()) {
					return false;
				}
			}
			return true;
		}
	}

	public void shutdown() {
		executor.shutdown();
		for (StandaloneEntry entry : standalone.values()) {
			closeQuietly(entry.workspace());
		}
		standalone.clear();
		for (Workspace ws : workspaces.values()) {
			try {
				ws.close();
			} catch (Exception e) {
				// ignore
			}
		}
		workspaces.clear();
	}

	private static File findCnfDir(File start) {
		File current = start.isDirectory() ? start : start.getParentFile();
		while (current != null && current.exists()) {
			File cnf = new File(current, "cnf");
			if (cnf.isDirectory() && new File(cnf, "build.bnd").isFile()) {
				return cnf;
			}
			current = current.getParentFile();
		}
		return null;
	}

	@FunctionalInterface
	public interface WorkspaceTask<T> {
		T run(Workspace ws) throws Exception;
	}
}
