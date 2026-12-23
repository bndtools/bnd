package bndtools.views.repository;

import java.io.CharArrayWriter;
import java.io.File;
import java.io.IOException;
import java.io.StringReader;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.URI;
import java.net.URL;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.Set;
import java.util.UUID;
import java.util.jar.JarFile;

import org.bndtools.api.ILogger;
import org.bndtools.api.Logger;
import org.bndtools.core.ui.StickyToolTipSupport;
import org.bndtools.core.ui.icons.Icons;
import org.bndtools.utils.swt.FilterPanelPart;
import org.bndtools.utils.swt.SWTUtil;
import org.eclipse.core.filesystem.EFS;
import org.eclipse.core.filesystem.IFileStore;
import org.eclipse.core.internal.resources.Resource;
import org.eclipse.core.resources.IFile;
import org.eclipse.core.resources.IResource;
import org.eclipse.core.resources.ResourcesPlugin;
import org.eclipse.core.resources.WorkspaceJob;
import org.eclipse.core.runtime.CoreException;
import org.eclipse.core.runtime.IAdaptable;
import org.eclipse.core.runtime.IPath;
import org.eclipse.core.runtime.IProgressMonitor;
import org.eclipse.core.runtime.IStatus;
import org.eclipse.core.runtime.NullProgressMonitor;
import org.eclipse.core.runtime.Status;
import org.eclipse.core.runtime.jobs.IJobChangeEvent;
import org.eclipse.core.runtime.jobs.Job;
import org.eclipse.core.runtime.jobs.JobChangeAdapter;
import org.eclipse.e4.core.services.events.IEventBroker;
import org.eclipse.jface.action.Action;
import org.eclipse.jface.action.GroupMarker;
import org.eclipse.jface.action.IAction;
import org.eclipse.jface.action.IToolBarManager;
import org.eclipse.jface.action.MenuManager;
import org.eclipse.jface.action.Separator;
import org.eclipse.jface.dialogs.IDialogConstants;
import org.eclipse.jface.dialogs.MessageDialog;
import org.eclipse.jface.dialogs.TitleAreaDialog;
import org.eclipse.jface.util.LocalSelectionTransfer;
import org.eclipse.jface.viewers.ISelection;
import org.eclipse.jface.viewers.IStructuredSelection;
import org.eclipse.jface.viewers.StructuredSelection;
import org.eclipse.jface.viewers.TreePath;
import org.eclipse.jface.viewers.TreeViewer;
import org.eclipse.jface.viewers.Viewer;
import org.eclipse.jface.viewers.ViewerDropAdapter;
import org.eclipse.jface.window.Window;
import org.eclipse.jface.wizard.WizardDialog;
import org.eclipse.swt.SWT;
import org.eclipse.swt.custom.StackLayout;
import org.eclipse.swt.dnd.DND;
import org.eclipse.swt.dnd.DropTargetEvent;
import org.eclipse.swt.dnd.FileTransfer;
import org.eclipse.swt.dnd.TextTransfer;
import org.eclipse.swt.dnd.Transfer;
import org.eclipse.swt.dnd.TransferData;
import org.eclipse.swt.dnd.URLTransfer;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.layout.FillLayout;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Display;
import org.eclipse.swt.widgets.FileDialog;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Menu;
import org.eclipse.swt.widgets.Shell;
import org.eclipse.swt.widgets.Text;
import org.eclipse.swt.widgets.Tree;
import org.eclipse.ui.IActionBars;
import org.eclipse.ui.IEditorPart;
import org.eclipse.ui.IMemento;
import org.eclipse.ui.IPartListener2;
import org.eclipse.ui.IViewSite;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchActionConstants;
import org.eclipse.ui.IWorkbenchPage;
import org.eclipse.ui.IWorkbenchPartReference;
import org.eclipse.ui.IWorkbenchWindow;
import org.eclipse.ui.PartInitException;
import org.eclipse.ui.PlatformUI;
import org.eclipse.ui.XMLMemento;
import org.eclipse.ui.actions.ActionFactory;
import org.eclipse.ui.forms.editor.IFormPage;
import org.eclipse.ui.forms.events.HyperlinkAdapter;
import org.eclipse.ui.forms.events.HyperlinkEvent;
import org.eclipse.ui.forms.widgets.FormText;
import org.eclipse.ui.forms.widgets.FormToolkit;
import org.eclipse.ui.ide.IDE;
import org.eclipse.ui.part.ResourceTransfer;
import org.eclipse.ui.part.ViewPart;
import org.eclipse.ui.texteditor.ITextEditor;
import org.osgi.resource.Requirement;
import org.osgi.service.event.Event;
import org.osgi.service.repository.Repository;

import aQute.bnd.build.RepositoryPhases;
import aQute.bnd.build.Workspace;
import aQute.bnd.exceptions.Exceptions;
import aQute.bnd.header.Attrs;
import aQute.bnd.header.Parameters;
import aQute.bnd.http.HttpClient;
import aQute.bnd.osgi.Constants;
import aQute.bnd.osgi.Processor;
import aQute.bnd.osgi.Processor.FileLine;
import aQute.bnd.osgi.resource.FilterParser.PackageExpression;
import aQute.bnd.osgi.resource.ResourceUtils;
import aQute.bnd.service.Actionable;
import aQute.bnd.service.Refreshable;
import aQute.bnd.service.Registry;
import aQute.bnd.service.RemoteRepositoryPlugin;
import aQute.bnd.service.RepositoryPlugin;
import aQute.bnd.service.clipboard.Clipboard;
import aQute.lib.converter.Converter;
import aQute.lib.io.IO;
import aQute.lib.strings.Strings;
import aQute.p2.provider.Feature;
import bndtools.Plugin;
import bndtools.central.Central;
import bndtools.central.RepositoriesViewRefresher;
import bndtools.central.RepositoryUtils;
import bndtools.dnd.gav.GAVIPageListener;
import bndtools.editor.BndEditor;
import bndtools.editor.common.HelpButtons;
import bndtools.model.repo.FeatureVersionNode;
import bndtools.model.repo.IncludedBundleItem;
import bndtools.model.repo.IncludedFeatureItem;
import bndtools.model.repo.RepositoryBundle;
import bndtools.model.repo.RepositoryBundleVersion;
import bndtools.model.repo.RepositoryEntry;
import bndtools.model.repo.RepositoryFeature;
import bndtools.model.repo.RepositoryTreeLabelProvider;
import bndtools.model.repo.SearchableRepositoryTreeContentProvider;
import bndtools.preferences.BndPreferences;
import bndtools.preferences.WorkspaceOfflineChangeAdapter;
import bndtools.utils.HierarchicalLabel;
import bndtools.utils.HierarchicalMenu;
import bndtools.utils.SelectionDragAdapter;
import bndtools.views.ViewEventTopics;
import bndtools.wizards.workspace.AddFilesToRepositoryWizard;
import bndtools.wizards.workspace.WorkspaceSetupWizard;

public class RepositoriesView extends ViewPart implements RepositoriesViewRefresher.RefreshModel {

	private static final String						DROP_TARGET					= "dropTarget";

	private static final ILogger					logger						= Logger
		.getLogger(RepositoriesView.class);

	private final FilterPanelPart					filterPart					= new FilterPanelPart(
		Plugin.getDefault()
			.getScheduler());
	private SearchableRepositoryTreeContentProvider	contentProvider;
	private TreeViewer								viewer;
	private Control									filterPanel;
	private GAVIPageListener						dndgaviPageListener;

	private Action									collapseAllAction;
	private Action									refreshAction;
	private Action									addBundlesAction;
	private Action									advancedSearchAction;
	private Action									downloadAction;
	private String									advancedSearchState;
	private Action									offlineAction;
	private Action showFeaturesAction;
	private Action									showPhasesAction;
	private StackLayout								stackLayout;
	private Composite								mainPanel;
	private RepositoryPhasesTable					phasesTable;
	private final IEventBroker						eventBroker					= PlatformUI.getWorkbench()
		.getService(IEventBroker.class);

	private final BndPreferences					prefs						= new BndPreferences();

	private final WorkspaceOfflineChangeAdapter		workspaceOfflineListener	= new WorkspaceOfflineChangeAdapter() {
																					@Override
																					public void workspaceOfflineChanged(
																						boolean offline) {
																						configureOfflineAction();

																						if (!offline) {
																							// Fire
																							// a
																							// fake
																							// selection
																							// event
																							// so
																							// that
																							// repo
																							// plugins
																							// can
																							// do
																							// what
																							// they
																							// would
																							// do
																							// if
																							// they
																							// were
																							// already
																							// online
																							viewer.setSelection(
																								viewer.getSelection(),
																								false);
																						}
																					}
																				};

	private TreePath[]								lastExpandedPaths;

	public static final String						ID							= "bndtools.repositoriesView";
	private static final String						MEMENTO_BNDRUN				= "bndrun";
	private static final String						MEMENTO_PINNED				= "pinned";

	/** The standalone bndrun shown by this instance; null for the workspace. */
	private volatile File							bndrun;
	private volatile Workspace						standaloneWorkspace;
	private boolean									pinned;
	private Action									pinAction;
	private Action									newViewAction;
	private IPartListener2							editorListener;

	/**
	 * Show the repositories of a standalone bndrun in a pinned view instance.
	 * An already open instance for the same file is reused.
	 */
	public static RepositoriesView open(IWorkbenchPage page, File bndrunFile) throws PartInitException {
		String secondaryId = "bndrun" + Integer.toHexString(bndrunFile.getAbsolutePath()
			.hashCode());
		return show(page, secondaryId, bndrunFile);
	}

	private static RepositoriesView show(IWorkbenchPage page, String secondaryId, File bndrunFile)
		throws PartInitException {
		if (page.showView(ID, secondaryId, IWorkbenchPage.VIEW_ACTIVATE) instanceof RepositoriesView view) {
			view.pinned = true;
			view.showBndrun(bndrunFile);
			return view;
		}
		return null;
	}

	@Override
	public void init(IViewSite site, IMemento memento) throws PartInitException {
		super.init(site, memento);
		boolean primary = site.getSecondaryId() == null;
		pinned = primary || memento == null || !"false".equals(memento.getString(MEMENTO_PINNED));
		if (memento != null) {
			String path = memento.getString(MEMENTO_BNDRUN);
			if (path != null) {
				File f = new File(path);
				if (StandaloneBndrun.isBndrun(f)) {
					bndrun = f;
				}
			}
			if (primary && memento.getString(MEMENTO_PINNED) != null) {
				pinned = Boolean.parseBoolean(memento.getString(MEMENTO_PINNED));
			}
		}
	}

	@Override
	public void saveState(IMemento memento) {
		super.saveState(memento);
		File f = bndrun;
		if (f != null) {
			memento.putString(MEMENTO_BNDRUN, f.getAbsolutePath());
		}
		memento.putString(MEMENTO_PINNED, Boolean.toString(pinned));
	}

	private Workspace getViewWorkspace() {
		Workspace ws = standaloneWorkspace;
		return ws != null ? ws : (bndrun != null ? null : Central.getWorkspaceIfPresent());
	}

	private void updatePartName() {
		File f = bndrun;
		if (f == null) {
			setPartName("Repositories");
			setTitleToolTip("Repositories of the bnd workspace");
		} else {
			setPartName("Repositories: " + f.getName());
			setTitleToolTip(f.getAbsolutePath());
		}
	}

	/** Switch this instance to the repositories of a standalone bndrun. */
	void showBndrun(File file) {
		if (file != null && file.equals(bndrun) && standaloneWorkspace != null) {
			return;
		}
		bndrun = file;
		loadSource();
	}

	private void loadSource() {
		final File file = bndrun;
		updatePartName();
		Job job = new Job("Loading repositories") {
			@Override
			protected IStatus run(IProgressMonitor monitor) {
				Workspace old = standaloneWorkspace;
				standaloneWorkspace = null;
				if (old != null) {
					old.close();
				}
				if (file != null) {
					try {
						standaloneWorkspace = StandaloneBndrun.open(file);
					} catch (Exception e) {
						logger.logError("Cannot load repositories of " + file, e);
					}
				}
				Display.getDefault()
					.asyncExec(() -> {
						if (viewer == null || viewer.getControl()
							.isDisposed()) {
							return;
						}
						configureOfflineAction();
						Central.setRepositories(viewer, RepositoriesView.this);
					});
				return Status.OK_STATUS;
			}
		};
		job.setSystem(true);
		job.schedule();
	}

	private void followEditor(IWorkbenchPartReference ref) {
		if (pinned || !(ref.getPart(false) instanceof IEditorPart editor)) {
			return;
		}
		File f = StandaloneBndrun.toFile(editor);
		if (StandaloneBndrun.isStandalone(f)) {
			showBndrun(f);
		}
	}

	private void createSourceActions() {
		pinAction = new Action("Pin Repositories View", IAction.AS_CHECK_BOX) {
			@Override
			public void run() {
				pinned = isChecked();
				setToolTipText(pinned ? "Unpin: follow the active standalone .bndrun editor"
					: "Pin: keep the current repositories");
			}
		};
		pinAction.setChecked(pinned);
		pinAction.setToolTipText(pinned ? "Unpin: follow the active standalone .bndrun editor"
			: "Pin: keep the current repositories");
		pinAction.setImageDescriptor(Icons.desc("console.pin"));

		newViewAction = new Action("New Repositories View") {
			@Override
			public void run() {
				try {
					show(getSite().getPage(), UUID.randomUUID()
						.toString()
						.substring(0, 8), bndrun);
				} catch (PartInitException e) {
					logger.logError("Cannot open repositories view", e);
				}
			}
		};
		newViewAction.setToolTipText("Open another Repositories view with the same repositories");
		newViewAction.setImageDescriptor(Icons.desc("add"));

		editorListener = new IPartListener2() {
			@Override
			public void partActivated(IWorkbenchPartReference ref) {
				followEditor(ref);
			}

			@Override
			public void partBroughtToTop(IWorkbenchPartReference ref) {
				followEditor(ref);
			}
		};
		getSite().getPage()
			.addPartListener(editorListener);
	}

	private void refreshStandalone(Workspace ws) throws Exception {
		boolean changed = false;
		for (Refreshable rp : ws.getPlugins(Refreshable.class)) {
			changed |= rp.refresh();
		}
		if (changed) {
			Central.setRepositories(viewer, this);
		}
	}

	@Override
	public void createPartControl(final Composite parent) {
		// CREATE CONTROLS

		stackLayout = new StackLayout();
		parent.setLayout(stackLayout);

		FormToolkit toolkit = new FormToolkit(parent.getDisplay());
		Composite defaultParent = toolkit.createComposite(parent, SWT.NONE);
		FillLayout fill = new FillLayout();
		fill.marginHeight = 5;
		fill.marginWidth = 5;
		defaultParent.setLayout(fill);

		if (!Central.hasWorkspaceDirectory() && bndrun == null) {
			FormText form = toolkit.createFormText(defaultParent, true);
			form.setText("<form><p>No workspace configuration found. <a>Create a new Bnd workspace...</a></p></form>",
				true, false);
			form.addHyperlinkListener(new HyperlinkAdapter() {
				@Override
				public void linkActivated(HyperlinkEvent e) {
					IWorkbench workbench = PlatformUI.getWorkbench();
					IWorkbenchWindow window = workbench.getActiveWorkbenchWindow();

					WorkspaceSetupWizard wizard = new WorkspaceSetupWizard();
					wizard.init(workbench, StructuredSelection.EMPTY);
					WizardDialog dialog = new WizardDialog(window.getShell(), wizard);
					dialog.open();
				}
			});
		} else {
			toolkit.createLabel(defaultParent, "Repositories are loading, please wait...");
		}

		stackLayout.topControl = defaultParent;
		parent.layout();

		mainPanel = new Composite(parent, SWT.NONE);
		phasesTable = new RepositoryPhasesTable(parent);
		filterPanel = filterPart.createControl(mainPanel, 5, 5);
		Tree tree = new Tree(mainPanel, SWT.FULL_SELECTION | SWT.MULTI);
		filterPanel.setBackground(tree.getBackground());

		viewer = new TreeViewer(tree);
		dndgaviPageListener = new GAVIPageListener();

		PlatformUI.getWorkbench()
			.getActiveWorkbenchWindow()
			.getPartService()
			.addPartListener(dndgaviPageListener);

		contentProvider = new SearchableRepositoryTreeContentProvider() {
			@Override
			public void inputChanged(Viewer viewer, Object oldInput, Object newInput) {
				super.inputChanged(viewer, oldInput, newInput);

				if (newInput != null) {
					showTreeOrPhases();
					showPhasesAction.setEnabled(true);

					advancedSearchAction.setEnabled(true);
					refreshAction.setEnabled(true);
					collapseAllAction.setEnabled(true);

					configureOfflineAction();
				}
			}
		};
		contentProvider.setLocalFiltering(true);
		contentProvider.setLocalFilterUseLabels(true);
		viewer.setContentProvider(contentProvider);
		StickyToolTipSupport.enableFor(viewer);

		viewer.setLabelProvider(new RepositoryTreeLabelProvider(false));
		getViewSite().setSelectionProvider(viewer);
		Central.addRepositoriesViewer(viewer, RepositoriesView.this);

		// LISTENERS
		filterPart.addPropertyChangeListener(event -> {
			String filter = (String) event.getNewValue();
			updatedFilter(filter);
		});
		ViewerDropAdapter dropAdapter = new ViewerDropAdapter(viewer) {
			@Override
			public boolean validateDrop(Object target, int operation, TransferData transferType) {
				if (target == null)
					return false;

				if (canDrop(target, transferType))
					return true;

				boolean valid = false;
				if (target instanceof RepositoryPlugin) {
					if (((RepositoryPlugin) target).canWrite()) {

						if (URLTransfer.getInstance()
							.isSupportedType(transferType))
							return true;

						if (LocalSelectionTransfer.getTransfer()
							.isSupportedType(transferType)) {
							ISelection selection = LocalSelectionTransfer.getTransfer()
								.getSelection();
							if (selection instanceof IStructuredSelection) {
								for (Iterator<?> iter = ((IStructuredSelection) selection).iterator(); iter
									.hasNext();) {
									Object element = iter.next();
									if (element instanceof RepositoryBundle
										|| element instanceof RepositoryBundleVersion) {
										valid = true;
										break;
									}
									if (element instanceof IFile) {
										valid = true;
										break;
									}
									if (element instanceof IAdaptable) {
										IFile file = ((IAdaptable) element).getAdapter(IFile.class);
										if (file != null) {
											valid = true;
											break;
										}
									}
								}
							}
						} else {
							valid = true;
						}
					}
				}
				return valid;
			}

			@Override
			public void dragEnter(DropTargetEvent event) {
				preferUrlTransfer(event);
				super.dragEnter(event);
				event.detail = DND.DROP_COPY;
			}

			@Override
			public void dragOver(DropTargetEvent event) {
				preferUrlTransfer(event);
				super.dragOver(event);
			}

			@Override
			public void dropAccept(DropTargetEvent event) {
				preferUrlTransfer(event);
				super.dropAccept(event);
			}

			@Override
			public boolean performDrop(Object data) {
				if (RepositoriesView.this.performDrop(getCurrentTarget(), getCurrentEvent().currentDataType, data)) {
					viewer.refresh(getCurrentTarget(), true);
					return true;
				}

				boolean copied = false;
				if (URLTransfer.getInstance()
					.isSupportedType(getCurrentEvent().currentDataType)) {
					try {
						Object raw = (data != null) ? data
							: URLTransfer.getInstance()
								.nativeToJava(getCurrentEvent().currentDataType);
						URI uri = Converter.cnv(URI.class, raw);
						if (uri == null) {
							return false;
						}
						URL url = uri.toURL();

						File tmp = File.createTempFile("dwnl", ".jar");
						try (HttpClient client = new HttpClient()) {
							IO.copy(client.connect(url), tmp);
						}

						if (isJarFile(tmp)) {
							copied = addFilesToRepository((RepositoryPlugin) getCurrentTarget(), new File[] {
								tmp
							});
						} else {
							tmp.delete();
							MessageDialog.openWarning(null, "Unrecognized Artifact",
								"The dropped URL is not recognized as a remote JAR file: " + url.toString());
						}
					} catch (Exception e) {
						return false;
					}
				} else if (data instanceof String[]) {
					String[] paths = (String[]) data;
					File[] files = new File[paths.length];
					for (int i = 0; i < paths.length; i++) {
						files[i] = new File(paths[i]);
					}
					copied = addFilesToRepository((RepositoryPlugin) getCurrentTarget(), files);
				} else if (data instanceof IResource[]) {
					IResource[] resources = (IResource[]) data;
					File[] files = new File[resources.length];
					for (int i = 0; i < resources.length; i++) {
						files[i] = resources[i].getLocation()
							.toFile();
					}
					copied = addFilesToRepository((RepositoryPlugin) getCurrentTarget(), files);
				} else if (data instanceof IStructuredSelection) {
					File[] files = convertSelectionToFiles((IStructuredSelection) data);
					if (files != null && files.length > 0)
						copied = addFilesToRepository((RepositoryPlugin) getCurrentTarget(), files);
				}
				return copied;
			}
		};
		dropAdapter.setFeedbackEnabled(false);
		dropAdapter.setExpandEnabled(false);

		viewer.addDropSupport(DND.DROP_COPY | DND.DROP_MOVE, new Transfer[] {
			URLTransfer.getInstance(), FileTransfer.getInstance(), ResourceTransfer.getInstance(),
			LocalSelectionTransfer.getTransfer()
		}, dropAdapter);
		viewer.addDragSupport(DND.DROP_COPY | DND.DROP_MOVE, new Transfer[] {
			TextTransfer.getInstance(), LocalSelectionTransfer.getTransfer()
		}, new SelectionDragAdapter(viewer));

		viewer.addSelectionChangedListener(event -> {
			boolean writableRepoSelected = false;
			IStructuredSelection selection = (IStructuredSelection) viewer.getSelection();
			Object element = selection.getFirstElement();
			if (element instanceof RepositoryPlugin) {
				RepositoryPlugin repo = (RepositoryPlugin) element;
				writableRepoSelected = repo.canWrite();
			}
			addBundlesAction.setEnabled(writableRepoSelected);
		});

		viewer.addDoubleClickListener(event -> {
			if (!event.getSelection()
				.isEmpty()) {
				IStructuredSelection selection = (IStructuredSelection) event.getSelection();
				final Object element = selection.getFirstElement();
				if (element instanceof FeatureVersionNode) {
					FeatureVersionNode versionNode = (FeatureVersionNode) element;
					RepositoryFeature featureEntry = versionNode.getParent();
					File featureFile = featureEntry.getFile(false);
					if (featureFile != null && featureFile.exists()) {
						openFeatureURI(featureFile.toURI());
					} else {
						boolean download = MessageDialog.openQuestion(getSite().getShell(), "Repositories",
							"This feature has not been downloaded. Download and open it now?");
						if (download) {
							Job downloadJob = new Job("Downloading repository feature " + featureEntry.getBsn()) {
								@Override
								protected IStatus run(IProgressMonitor monitor) {
									final File repoFile = featureEntry.getFile(true);
									if (repoFile != null && repoFile.exists()) {
										getSite().getShell()
											.getDisplay()
											.asyncExec(() -> openFeatureURI(repoFile.toURI()));
									}
									return Status.OK_STATUS;
								}
							};
							downloadJob.setUser(true);
							downloadJob.schedule();
						}
					}
				} else if (element instanceof RepositoryFeature) {
					RepositoryFeature featureEntry = (RepositoryFeature) element;
					File featureFile = featureEntry.getFile(false);
					if (featureFile != null && featureFile.exists()) {
						openFeatureURI(featureFile.toURI());
					} else {
						boolean download = MessageDialog.openQuestion(getSite().getShell(), "Repositories",
							"This feature has not been downloaded. Download and open it now?");
						if (download) {
							Job downloadJob = new Job("Downloading repository feature " + featureEntry.getBsn()) {
								@Override
								protected IStatus run(IProgressMonitor monitor) {
									final File repoFile = featureEntry.getFile(true);
									if (repoFile != null && repoFile.exists()) {
										getSite().getShell()
											.getDisplay()
											.asyncExec(() -> openFeatureURI(repoFile.toURI()));
									}
									return Status.OK_STATUS;
								}
							};
							downloadJob.setUser(true);
							downloadJob.schedule();
						}
					}
				} else if (element instanceof IncludedFeatureItem) {
					// Handle IncludedFeatureItem by resolving the feature and
					// opening its JAR
					IncludedFeatureItem featureItem = (IncludedFeatureItem) element;
					RepositoryPlugin repo = featureItem.getParent()
						.getParent()
						.getRepo();
					Feature.Includes includes = featureItem.getIncludes();
					String featureId = includes.id;
					try {
						if (repo instanceof org.osgi.service.repository.Repository repository) {
							org.osgi.resource.Requirement requirement = bndtools.model.repo.RepositoryFeatureResource
								.getMemberRequirement(featureItem.getParent().getParent().getParent(),
									includes.id, Feature.RELATION_INCLUDE);
							java.util.Collection<org.osgi.resource.Capability> providers = requirement == null
								? java.util.List.of() : repository.findProviders(java.util.List.of(requirement))
									.getOrDefault(requirement, java.util.List.of());
							if (!providers.isEmpty()) {
								// Try to get the feature JAR file
								RepositoryFeature featureBundle = new bndtools.model.repo.RepositoryFeatureResource(repo,
									providers.stream().map(org.osgi.resource.Capability::getResource)
										.max(java.util.Comparator.comparing(aQute.bnd.osgi.resource.ResourceUtils::getVersion))
										.orElseThrow());
								File featureFile = featureBundle.getFile(false);
								if (featureFile != null && featureFile.exists()) {
									openFeatureURI(featureFile.toURI());
								} else {
									boolean download = MessageDialog.openQuestion(getSite().getShell(), "Repositories",
										"The feature '" + featureId
											+ "' has not been downloaded. Download and open it now?");
									if (download) {
										Job downloadJob = new Job("Downloading feature " + featureId) {
											@Override
											protected IStatus run(IProgressMonitor monitor) {
												final File repoFile = featureBundle.getFile(true);
												if (repoFile != null && repoFile.exists()) {
													getSite().getShell()
														.getDisplay()
														.asyncExec(() -> openFeatureURI(repoFile.toURI()));
												}
												return Status.OK_STATUS;
											}
										};
										downloadJob.setUser(true);
										downloadJob.schedule();
									}
								}
							}
						}
					} catch (Exception e) {
						logger.logError("Error opening feature " + featureId, e);
						MessageDialog.openError(getSite().getShell(), "Error",
							"Failed to open feature: " + e.getMessage());
					}
				} else if (element instanceof IncludedBundleItem) {
					// Handle IncludedBundleItem by resolving the bundle and
					// opening it
					IncludedBundleItem bundleItem = (IncludedBundleItem) element;
					RepositoryPlugin repo = bundleItem.getParent()
						.getParent()
						.getRepo();
					String bundleId = bundleItem.getPlugin().id;
					try {
						RepositoryBundle bundle = new RepositoryBundle(repo, bundleId);
						File bundleFile = bundle.getFile(false);
						if (bundleFile != null && bundleFile.exists()) {
							openURI(bundleFile.toURI());
						} else {
							boolean download = MessageDialog.openQuestion(getSite().getShell(), "Repositories",
								"The bundle '" + bundleId + "' has not been downloaded. Download and open it now?");
							if (download) {
								Job downloadJob = new Job("Downloading bundle " + bundleId) {
									@Override
									protected IStatus run(IProgressMonitor monitor) {
										final File repoFile = bundle.getFile(true);
										if (repoFile != null && repoFile.exists()) {
											getSite().getShell()
												.getDisplay()
												.asyncExec(() -> openURI(repoFile.toURI()));
										}
										return Status.OK_STATUS;
									}
								};
								downloadJob.setUser(true);
								downloadJob.schedule();
							}
						}
					} catch (Exception e) {
						logger.logError("Error opening bundle " + bundleId, e);
						MessageDialog.openError(getSite().getShell(), "Error",
							"Failed to open bundle: " + e.getMessage());
					}
				} else if (element instanceof IAdaptable) {
					final URI uri = ((IAdaptable) element).getAdapter(URI.class);
					if (uri == null && element instanceof RepositoryEntry) {
						boolean download = MessageDialog.openQuestion(getSite().getShell(), "Repositories",
							"This repository entry is unable to be opened because it has not been downloaded. Download and open it now?");
						if (download) {
							final RepositoryEntry entry = (RepositoryEntry) element;
							Job downloadJob = new Job("Downloading repository entry " + entry.getBsn()) {
								@Override
								protected IStatus run(IProgressMonitor monitor) {
									final File repoFile = entry.getFile(true);
									if (repoFile != null && repoFile.exists()) {
										getSite().getShell()
											.getDisplay()
											.asyncExec(() -> openURI(repoFile.toURI()));
									}
									return Status.OK_STATUS;
								}
							};
							downloadJob.setUser(true);
							downloadJob.schedule();
						}
					} else if (uri != null) {
						openURI(uri);
					}
				} else if (element instanceof RepositoryPlugin) {
					viewer.setExpandedState(element, !viewer.getExpandedState(element));
				}

			}
		});

		createContextMenu();

		// LAYOUT
		GridLayout layout = new GridLayout(1, false);
		layout.horizontalSpacing = 0;
		layout.verticalSpacing = 0;
		layout.marginWidth = 0;
		layout.marginHeight = 0;
		mainPanel.setLayout(layout);

		tree.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
		filterPanel.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, false));

		// Toolbar
		createActions();
		createSourceActions();
		updatePartName();
		fillToolBar(getViewSite().getActionBars()
			.getToolBarManager());

		prefs.addPropertyChangeListener(workspaceOfflineListener);

		// synthenic call to "refresh" so that we can get the repositories to
		// show up in the UI
		if (bndrun != null) {
			loadSource();
		} else
			new WorkspaceJob("Load repositories") {
			@Override
			public IStatus runInWorkspace(IProgressMonitor monitor) throws CoreException {
				try {
					Central.refreshPlugins();
				} catch (Exception e) {
					// ignore errors there may be no workspace yet
				}
				return Status.OK_STATUS;
			}
		}.schedule();

		IActionBars actionBars = getViewSite().getActionBars();
		actionBars.setGlobalActionHandler(ActionFactory.REFRESH.getId(), refreshAction);

		// Event subscription
		eventBroker.subscribe(ViewEventTopics.REPOSITORIESVIEW_OPEN_ADVANCED_SEARCH.topic(),
			event -> handleOpenAdvancedSearch(event));
	}

	/**
	 * Show the tree or, when the phases are selected, an updated table with the
	 * phases.
	 */
	private void showTreeOrPhases() {
		boolean phases = showPhasesAction.isChecked();
		if (phases) {
			phasesTable.setContent(RepositoryPhasesTable.Content.of(getPhases(), getRepositories()));
		}
		stackLayout.topControl = phases ? phasesTable : mainPanel;
		phasesTable.getParent()
			.layout();
	}

	private RepositoryPhases getPhases() {
		File file = bndrun;
		if (file == null) {
			Workspace workspace = Central.getWorkspaceIfPresent();
			return RepositoryPhases.of(workspace != null ? workspace : new Processor());
		}

		// The workspace of a standalone bndrun only has its plugins
		try (Processor processor = new Processor()) {
			processor.setProperties(file);
			return RepositoryPhases.of(processor);
		} catch (IOException e) {
			throw Exceptions.duck(e);
		}
	}

	private void configureOfflineAction() {
		Workspace workspace = getViewWorkspace();
		if (workspace == null) {
			offlineAction.setChecked(false);
			offlineAction.setToolTipText("Go Offline");
			offlineAction.setImageDescriptor(Icons.desc("connected"));
			offlineAction.setDisabledImageDescriptor(Icons.desc("connected.disabled"));
			offlineAction.setEnabled(false);
			return;
		}

		boolean offline = standaloneWorkspace != null ? standaloneWorkspace.isOffline() : prefs.isWorkspaceOffline();
		if (offline) {
			offlineAction.setChecked(true);
			offlineAction.setToolTipText("Go Online");
			offlineAction.setImageDescriptor(Icons.desc("disconnected"));
			offlineAction.setDisabledImageDescriptor(Icons.desc("disconnected.disabled"));
		} else {
			offlineAction.setChecked(false);
			offlineAction.setToolTipText("Go Offline");
			offlineAction.setImageDescriptor(Icons.desc("connected"));
			offlineAction.setDisabledImageDescriptor(Icons.desc("connected.disabled"));
		}
		offlineAction.setEnabled(true);
	}

	protected void openURI(URI uri) {
		IWorkbenchPage page = getSite().getPage();
		try {
			IFileStore fileStore = EFS.getStore(uri);
			IDE.openEditorOnFileStore(page, fileStore);
		} catch (CoreException e) {
			logger.logError("Error opening editor for " + uri, e);
		}
	}

	protected void openFeatureURI(URI jarUri) {
		openURI(jarUri);
	}

	@Override
	public void setFocus() {
		if (stackLayout.topControl == phasesTable)
			phasesTable.setFocus();
		else
			filterPart.setFocus();
	}

	private static File[] convertSelectionToFiles(ISelection selection) {
		if (!(selection instanceof IStructuredSelection))
			return new File[0];

		IStructuredSelection structSel = (IStructuredSelection) selection;
		List<File> files = new ArrayList<>(structSel.size());

		for (Iterator<?> iter = structSel.iterator(); iter.hasNext();) {
			Object element = iter.next();
			if (element instanceof IFile)
				files.add(((IFile) element).getLocation()
					.toFile());
			else if (element instanceof IAdaptable) {
				IAdaptable adaptable = (IAdaptable) element;
				IFile ifile = adaptable.getAdapter(IFile.class);
				if (ifile != null) {
					files.add(ifile.getLocation()
						.toFile());
				} else {
					File file = adaptable.getAdapter(File.class);
					if (file != null) {
						files.add(file);
					}
				}
			}
		}

		return files.toArray(new File[0]);
	}

	@Override
	public void dispose() {
		PlatformUI.getWorkbench()
			.getActiveWorkbenchWindow()
			.getPartService()
			.removePartListener(dndgaviPageListener);
		Central.removeRepositoriesViewer(viewer);
		if (editorListener != null) {
			getSite().getPage()
				.removePartListener(editorListener);
		}
		Workspace ws = standaloneWorkspace;
		standaloneWorkspace = null;
		if (ws != null) {
			ws.close();
		}
		prefs.removePropertyChangeListener(workspaceOfflineListener);
		super.dispose();
	}

	boolean addFilesToRepository(RepositoryPlugin repo, File[] files) {
		AddFilesToRepositoryWizard wizard = new AddFilesToRepositoryWizard(repo, files);
		WizardDialog dialog = new WizardDialog(getViewSite().getShell(), wizard);
		dialog.open();
		viewer.refresh(repo);
		return true;
	}

	private void updatedFilter(String filterString) {
		viewer.getTree()
			.setRedraw(false);

		try {
			if (filterString == null || filterString.isEmpty()) {
				contentProvider.setFilter(null);
				if (lastExpandedPaths != null) {
					// Rebuild collapsed; refreshing filter-expanded roots would render every bundle of every repository
					viewer.setInput(viewer.getInput());
					restoreExpansionState();
					lastExpandedPaths = null;
				} else {
					viewer.refresh();
				}
			} else {
				if (lastExpandedPaths == null) {
					saveExpansionState();
				}
				contentProvider.setFilter(filterString);
				viewer.refresh();
				viewer.expandToLevel(2);
			}

		} finally {
			viewer.getTree()
				.setRedraw(true);
		}
	}

	void createActions() {
		showPhasesAction = new Action("Show Repository Phases", IAction.AS_CHECK_BOX) {
			@Override
			public void run() {
				showTreeOrPhases();
			}
		};
		showPhasesAction.setEnabled(false);
		showPhasesAction.setToolTipText("Show which repositories are used to build, test, resolve and run");
		showPhasesAction.setImageDescriptor(Icons.desc("checked"));

		showFeaturesAction = new Action("Show Eclipse Features", IAction.AS_CHECK_BOX) {
			@Override
			public void run() {
				contentProvider.setShowFeatures(isChecked());
				Plugin.getDefault().getDialogSettings().put("repositories.showFeatures", isChecked());
				viewer.refresh();
			}
		};
		String showFeatures = Plugin.getDefault().getDialogSettings().get("repositories.showFeatures");
		showFeaturesAction.setChecked(showFeatures == null || Boolean.parseBoolean(showFeatures));
		contentProvider.setShowFeatures(showFeaturesAction.isChecked());
		showFeaturesAction.setToolTipText("Show or hide Eclipse features");
		showFeaturesAction.setImageDescriptor(Icons.desc("feature"));

		collapseAllAction = new Action() {
			@Override
			public void run() {
				viewer.collapseAll();
			}
		};
		collapseAllAction.setEnabled(false);
		collapseAllAction.setText("Collapse All");
		collapseAllAction.setToolTipText("Collapse All");
		collapseAllAction.setImageDescriptor(Icons.desc("collapse"));
		collapseAllAction.setDisabledImageDescriptor(Icons.desc("collapse.disabled"));

		refreshAction = new Action() {
			@Override
			public void run() {
				new WorkspaceJob("Refresh repositories") {

					@Override
					public IStatus runInWorkspace(IProgressMonitor monitor) throws CoreException {
						if (monitor == null)
							monitor = new NullProgressMonitor();

						monitor.subTask("Refresh all repositories");

						try {
							refreshAction.setEnabled(false);
							Workspace standalone = standaloneWorkspace;
							if (standalone != null) {
								refreshStandalone(standalone);
							} else {
								Central.refreshPlugins();
							}
						} catch (Exception e) {
							Throwable t = Exceptions.unrollCause(e, InvocationTargetException.class);

							logger.logError("Unexpected error in refreshing plugns", t);

							return new Status(IStatus.ERROR, Plugin.PLUGIN_ID, "Failed to refresh plugins", t);
						} finally {
							refreshAction.setEnabled(true);
						}
						return Status.OK_STATUS;
					}
				}.schedule();
			}
		};
		refreshAction.setEnabled(false);
		refreshAction.setText("Refresh");
		refreshAction.setToolTipText("Refresh Repositories Tree");
		refreshAction.setImageDescriptor(Icons.desc("refresh"));
		refreshAction.setDisabledImageDescriptor(Icons.desc("refresh.disabled"));

		addBundlesAction = new Action() {
			@Override
			public void run() {
				IStructuredSelection selection = (IStructuredSelection) viewer.getSelection();
				Object element = selection.getFirstElement();
				if (element != null && element instanceof RepositoryPlugin) {
					RepositoryPlugin repo = (RepositoryPlugin) element;
					if (repo.canWrite()) {
						AddFilesToRepositoryWizard wizard = new AddFilesToRepositoryWizard(repo, new File[0]);
						WizardDialog dialog = new WizardDialog(getViewSite().getShell(), wizard);
						dialog.open();

						viewer.refresh(repo);
					}
				}
			}
		};
		addBundlesAction.setEnabled(false);
		addBundlesAction.setText("Add");
		addBundlesAction.setToolTipText("Add Bundles to Repository");
		addBundlesAction.setImageDescriptor(Icons.desc("add"));
		addBundlesAction.setDisabledImageDescriptor(Icons.desc("add.disabled"));

		advancedSearchAction = new Action("Advanced Search", IAction.AS_CHECK_BOX) {
			@Override
			public void run() {
				if (advancedSearchAction.isChecked()) {
					AdvancedSearchDialog dialog = new AdvancedSearchDialog(getSite().getShell());
					if (advancedSearchState != null) {
						try {
							XMLMemento memento = XMLMemento.createReadRoot(new StringReader(advancedSearchState));
							dialog.restoreState(memento);
						} catch (Exception e) {
							logger.logError("Failed to load dialog state", e);
						}
					}

					if (Window.OK == dialog.open()) {
						Requirement req = dialog.getRequirement();
						contentProvider.setRequirementFilter(req);
						SWTUtil.recurseEnable(false, filterPanel);
						viewer.refresh();
						viewer.expandToLevel(2);
					} else {
						advancedSearchAction.setChecked(false);
					}

					try {
						XMLMemento memento = XMLMemento.createWriteRoot("search");
						dialog.saveState(memento);

						CharArrayWriter writer = new CharArrayWriter();
						memento.save(writer);
						advancedSearchState = writer.toString();
					} catch (Exception e) {
						logger.logError("Failed to save dialog state", e);
					}
				} else {
					contentProvider.setRequirementFilter(null);
					SWTUtil.recurseEnable(true, filterPanel);
					viewer.refresh();
				}
			}
		};
		advancedSearchAction.setEnabled(false);
		advancedSearchAction.setText("Advanced Search");
		advancedSearchAction.setToolTipText("Toggle Advanced Search");
		advancedSearchAction.setImageDescriptor(Icons.desc("search"));
		advancedSearchAction.setDisabledImageDescriptor(Icons.desc("search.disabled"));

		downloadAction = new Action() {
			@Override
			public void run() {
				IStructuredSelection selection = (IStructuredSelection) viewer.getSelection();

				// The set of Repos included in the selection; they will be
				// completely downloaded.
				Set<RemoteRepositoryPlugin> repos = Collections.newSetFromMap(new IdentityHashMap<>());
				repos.addAll(selectionByType(selection, RemoteRepositoryPlugin.class));

				// The set of Bundles included in the selection.
				Set<RepositoryBundle> bundles = Collections.newSetFromMap(new IdentityHashMap<>());
				for (RepositoryBundle bundle : selectionByType(selection, RepositoryBundle.class)) {
					// filter out bundles that come from already-selected repos.
					if (!repos.contains(bundle.getRepo()))
						bundles.add(bundle);
				}

				// The set of Bundle Versions included in the selection
				Set<RepositoryBundleVersion> bundleVersions = Collections.newSetFromMap(new IdentityHashMap<>());
				for (RepositoryBundleVersion bundleVersion : selectionByType(selection,
					RepositoryBundleVersion.class)) {
					// filter out bundles that come from already-selected repos.
					if (!repos.contains(bundleVersion.getRepo()))
						bundleVersions.add(bundleVersion);
				}

				RepoDownloadJob downloadJob = new RepoDownloadJob(repos, bundles, bundleVersions);
				downloadJob.schedule();
			}

			private <T> List<T> selectionByType(IStructuredSelection selection, Class<T> type) {
				List<T> result = new ArrayList<>(selection.size());
				@SuppressWarnings("unchecked")
				Iterator<Object> iterator = selection.iterator();
				while (iterator.hasNext()) {
					Object item = iterator.next();
					if (type.isInstance(item)) {
						@SuppressWarnings("unchecked")
						T cast = (T) item;
						result.add(cast);
					}
				}
				return result;
			}
		};
		downloadAction.setEnabled(false);
		downloadAction.setText("Download Repository Content");
		downloadAction.setImageDescriptor(Icons.desc("download"));
		downloadAction.setDisabledImageDescriptor(Icons.desc("download.disabled"));

		offlineAction = new Action("Online/Offline Mode", IAction.AS_CHECK_BOX) {
			@Override
			public void run() {
				Workspace standalone = standaloneWorkspace;
				if (standalone != null) {
					standalone.setOffline(offlineAction.isChecked());
					configureOfflineAction();
				} else if (Central.getWorkspaceIfPresent() != null) {
					prefs.setWorkspaceOffline(offlineAction.isChecked());
				}
			}
		};
		offlineAction.setEnabled(false);
		offlineAction.setToolTipText("Go Offline");
		offlineAction.setImageDescriptor(Icons.desc("connected"));
		offlineAction.setDisabledImageDescriptor(Icons.desc("connected.disabled"));

		viewer.addSelectionChangedListener(event -> {
			IStructuredSelection selection = (IStructuredSelection) event.getSelection();

			boolean enable = false;
			@SuppressWarnings("unchecked")
			List<Object> list = selection.toList();
			for (Object item : list) {
				if (item instanceof RemoteRepositoryPlugin) {
					enable = true;
					break;
				} else if (item instanceof RepositoryEntry) {
					if (!((RepositoryEntry) item).isLocal()) {
						enable = true;
						break;
					}
				}
			}
			downloadAction.setEnabled(enable);
		});
	}

	void createContextMenu() {
		MenuManager mgr = new MenuManager();
		Menu menu = mgr.createContextMenu(viewer.getControl());
		viewer.getControl()
			.setMenu(menu);
		mgr.add(new GroupMarker(IWorkbenchActionConstants.MB_ADDITIONS));
		getSite().registerContextMenu(mgr, viewer);

		mgr.addMenuListener(manager -> {
			try {
				manager.removeAll();
				IStructuredSelection selection = (IStructuredSelection) viewer.getSelection();
				if (!selection.isEmpty()) {
					final Object firstElement = selection.getFirstElement();
					if (firstElement instanceof Actionable || firstElement instanceof RepositoryPlugin) {

						final RepositoryPlugin rp = getRepositoryPlugin(firstElement);

						// use HierarchicalMenu to build up a menue with SubMenu
						// entries
						HierarchicalMenu hmenu = new HierarchicalMenu();

						if (firstElement instanceof RepositoryPlugin) {
							addOpenDefinitionMenuEntry(rp, hmenu);
							addPomMenuEntry(rp, hmenu);
						}

						//
						// Use the Actionable interface to fill the menu
						// Should extend this to allow other menu entries
						// from the view, but currently there are none
						//
						final Actionable act = firstElement instanceof Actionable a ? a : null;
						if (act != null) {
							addCopyToClipboardSubMenueEntries(act, rp, hmenu);
						}

						// add the other actions
						Map<String, Runnable> actions = act != null ? act.actions() : null;

						if (actions != null) {

							for (final Entry<String, Runnable> e1 : actions.entrySet()) {

								String label = e1.getKey();

								hmenu.add(new HierarchicalLabel<Action>(label.replace("&", "&&"), l -> {

									return createAction(l.getLeaf(), l.getDescription(), l.isEnabled(), l.isChecked(),
										rp, e1.getValue());
								}));

							}

						}

						// build the final menue
						hmenu.build(manager);

					}
				}
			} catch (Exception e2) {
				throw new RuntimeException(e2);
			}
		});
	}

	private void fillToolBar(IToolBarManager toolBar) {
		toolBar.add(advancedSearchAction);
		toolBar.add(showFeaturesAction);
		toolBar.add(showPhasesAction);
		toolBar.add(downloadAction);
		toolBar.add(new Separator());
		toolBar.add(refreshAction);
		toolBar.add(collapseAllAction);
		toolBar.add(addBundlesAction);
		toolBar.add(new Separator());
		toolBar.add(offlineAction);
		toolBar.add(new Separator());
		toolBar.add(newViewAction);
		toolBar.add(pinAction);
		toolBar.add(new Separator());
		toolBar.add(HelpButtons.HELP_BTN_REPOSITORIES);
		toolBar.add(new Separator());
	}

	/**
	 * On GTK, browsers advertise both {@code text/uri-list} (matched by
	 * {@link FileTransfer}) and {@code text/x-moz-url} (matched by
	 * {@link URLTransfer}), and SWT preserves the source's target order so
	 * {@code FileTransfer} is selected first and fails on {@code http(s)://}
	 * URIs. Prefer {@link URLTransfer} when present in {@code event.dataTypes}.
	 */
	static void preferUrlTransfer(DropTargetEvent event) {
		if (!"gtk".equals(SWT.getPlatform()) || event == null || event.dataTypes == null) {
			return;
		}
		if (URLTransfer.getInstance()
			.isSupportedType(event.currentDataType)) {
			return;
		}
		for (TransferData td : event.dataTypes) {
			if (URLTransfer.getInstance()
				.isSupportedType(td)) {
				event.currentDataType = td;
				return;
			}
		}
	}

	static boolean hasDropTarget(Object target, Class<?> type) {
		if (target == null || type == null) {
			return false;
		}
		try {
			target.getClass()
				.getMethod(DROP_TARGET, type);
			return true;
		} catch (NoSuchMethodException e) {
			if (type == File[].class) {
				try {
					target.getClass()
						.getMethod(DROP_TARGET, File.class);
					return true;
				} catch (NoSuchMethodException e2) {
					return false;
				}
			}
			return false;
		}
	}

	static boolean invokeDropTarget(Object target, Object java) throws Exception {
		if (target == null || java == null) {
			return false;
		}
		try {
			Method m = target.getClass()
				.getMethod(DROP_TARGET, java.getClass());
			return Boolean.TRUE.equals(m.invoke(target, java));
		} catch (NoSuchMethodException e) {
			if (java instanceof File[] files) {
				try {
					Method m = target.getClass()
						.getMethod(DROP_TARGET, File.class);
					boolean accepted = false;
					for (File file : files) {
						if (file != null && Boolean.TRUE.equals(m.invoke(target, file))) {
							accepted = true;
						}
					}
					return accepted;
				} catch (NoSuchMethodException e2) {
					return false;
				}
			}
			return false;
		}
	}

	/**
	 * Handle the drop on targets that understand drops.
	 *
	 * @param target The current target
	 * @param data The transfer data
	 * @return true if the data is acceptable, otherwise false
	 */
	boolean canDrop(Object target, TransferData data) {
		try {
			Class<?> type = toJavaType(data);
			return hasDropTarget(target, type);
		} catch (Exception e) {
			// Ignore
		}
		return false;
	}

	/**
	 * Try a drop on the target. A drop is allowed if the target implements a
	 * {@code dropTarget} method that returns a boolean.
	 *
	 * @param target the target being dropped upon
	 * @param data the data
	 * @param dropped
	 * @return true if dropped and processed, false if not
	 */
	boolean performDrop(Object target, TransferData data, Object dropped) {
		try {
			Object java = toJava(data, dropped);
			if (java == null) {
				java = toJava(dropped);
				if (java == null)
					return false;
			}

			if (!invokeDropTarget(target, java))
				return false;

			RepositoryPlugin repositoryPlugin = getRepositoryPlugin(target);
			if (repositoryPlugin != null && repositoryPlugin instanceof Refreshable)
				Central.refreshPlugin((Refreshable) repositoryPlugin);
			return true;
		} catch (Exception e) {
			e.printStackTrace();
			return false;
		}
	}

	private Object toJava(Object dropped) {
		if (dropped instanceof IStructuredSelection) {
			IStructuredSelection selection = (IStructuredSelection) dropped;
			if (!selection.isEmpty()) {
				Object firstElement = selection.getFirstElement();
				if (firstElement instanceof Resource) {
					Resource resource = (Resource) firstElement;
					IPath path = resource.getRawLocation();
					if (path != null) {
						File file = path.toFile();
						if (file != null)
							return file;
					}
				}
			}
		}
		return null;
	}

	/**
	 * Return the class of the dropped object
	 *
	 * <pre>
	 *    URLTransfer             URI
	 *    FileTransfer            File[]
	 *    TextTransfer            String
	 *    ImageTransfer           ImageData
	 * </pre>
	 *
	 * @param data the dropped object
	 * @return the class of the dropped object, or null when it's unknown
	 * @throws Exception upon error
	 */
	Class<?> toJavaType(TransferData data) throws Exception {
		if (URLTransfer.getInstance()
			.isSupportedType(data))
			return URI.class;
		if (FileTransfer.getInstance()
			.isSupportedType(data))
			return File[].class;

		if (TextTransfer.getInstance()
			.isSupportedType(data))
			return String.class;

		if (ResourceTransfer.getInstance()
			.isSupportedType(data))
			return String.class;

		if (LocalSelectionTransfer.getTransfer()
			.isSupportedType(data)) {
			ISelection selection = LocalSelectionTransfer.getTransfer()
				.getSelection();
			if (selection instanceof IStructuredSelection) {
				Object firstElement = ((IStructuredSelection) selection).getFirstElement();
				if (firstElement instanceof IFile)
					return File.class;
			}
			return null;
		}

		// if (ImageTransfer.getInstance().isSupportedType(data))
		// return Image.class;
		return null;
	}

	/**
	 * Return a native data type that represents the dropped object
	 *
	 * <pre>
	 *    URLTransfer             URI
	 *    FileTransfer            File[]
	 *    TextTransfer            String
	 *    ImageTransfer           ImageData
	 * </pre>
	 *
	 * @param data the dropped object
	 * @return a native data type that represents the dropped object, or null
	 *         when the data type is unknown
	 * @throws Exception upon error
	 */
	Object toJava(TransferData data) throws Exception {
		return toJava(data, null);
	}

	Object toJava(TransferData data, Object dropped) throws Exception {
		LocalSelectionTransfer local = LocalSelectionTransfer.getTransfer();
		if (local.isSupportedType(data)) {
			ISelection selection = (dropped instanceof ISelection s) ? s : local.getSelection();
			if (selection instanceof IStructuredSelection) {
				Object firstElement = ((IStructuredSelection) selection).getFirstElement();
				if (firstElement instanceof IFile f) {
					IPath location = f.getLocation();
					if (location == null) {
						location = f.getRawLocation();
					}
					return location != null ? location.toFile() : null;
				}
			}
		}
		if (URLTransfer.getInstance()
			.isSupportedType(data)) {
			Object raw = (dropped != null) ? dropped
				: URLTransfer.getInstance()
					.nativeToJava(data);
			return Converter.cnv(URI.class, raw);
		} else if (FileTransfer.getInstance()
			.isSupportedType(data)) {
			Object raw = (dropped != null) ? dropped
				: FileTransfer.getInstance()
					.nativeToJava(data);
			return Converter.cnv(File[].class, raw);
		} else if (TextTransfer.getInstance()
			.isSupportedType(data)) {
			return (dropped != null) ? dropped
				: TextTransfer.getInstance()
					.nativeToJava(data);
		}
		// Need to write the transfer code since the ImageTransfer turns it into
		// something very Eclipsy
		// else if (ImageTransfer.getInstance().isSupportedType(data))
		// return ImageTransfer.getInstance().nativeToJava(data);

		return null;
	}

	private RepositoryPlugin getRepositoryPlugin(Object element) {
		if (element instanceof RepositoryPlugin)
			return (RepositoryPlugin) element;
		else if (element instanceof RepositoryFeature)
			// Check RepositoryFeature BEFORE RepositoryBundle since both extend
			// RepositoryEntry
			return ((RepositoryFeature) element).getRepo();
		else if (element instanceof RepositoryBundle)
			return ((RepositoryBundle) element).getRepo();
		else if (element instanceof RepositoryBundleVersion)
			return ((RepositoryBundleVersion) element).getParentBundle()
				.getRepo();

		return null;
	}

	@Override
	public List<RepositoryPlugin> getRepositories() {
		if (bndrun != null) {
			Workspace ws = standaloneWorkspace;
			return ws != null ? RepositoryUtils.listRepositories(ws, false) : Collections.emptyList();
		}
		return RepositoryUtils.listRepositories(false);
	}

	private static boolean isJarFile(File candidate) {
		try (JarFile jar = new JarFile(candidate)) {
			return jar.getManifest() != null;
		} catch (IOException ex) {
			return false;
		}
	}

	private Action createAction(String label, String description, boolean enabled, boolean checked, RepositoryPlugin rp,
		Runnable r) {

		Action a = new Action(label) {
			@Override
			public void run() {
				Job backgroundJob = new Job("Repository Action '" + getText() + "'") {

					@Override
					protected IStatus run(IProgressMonitor monitor) {
						try {
							r.run();
							if (rp != null && rp instanceof Refreshable)
								Central.refreshPlugin((Refreshable) rp, true);
						} catch (final Exception e) {
							IStatus status = new Status(IStatus.ERROR, Plugin.PLUGIN_ID,
								"Error executing: " + getName(), e);
							Plugin.getDefault()
								.getLog()
								.log(status);
						}
						monitor.done();
						return Status.OK_STATUS;
					}
				};

				backgroundJob.addJobChangeListener(new JobChangeAdapter() {
					@Override
					public void done(IJobChangeEvent event) {
						if (event.getResult()
							.isOK()) {
							viewer.getTree()
								.getDisplay()
								.asyncExec(() -> viewer.refresh());
						}
					}
				});

				backgroundJob.setUser(true);
				backgroundJob.setPriority(Job.SHORT);
				backgroundJob.schedule();
			}
		};
		a.setEnabled(enabled);
		if (description != null)
			a.setDescription(description);
		a.setChecked(checked);

		return a;
	}

	private void addOpenDefinitionMenuEntry(RepositoryPlugin rp, HierarchicalMenu hmenu) {
		FileLine definition = findPluginDefinition(rp);
		if (definition == null) {
			return;
		}
		hmenu.add(new HierarchicalLabel<Action>("Open definition", label -> {
			Action a = new Action(label.getLeaf()) {
				@Override
				public void run() {
					openDefinition(definition);
				}
			};
			a.setDescription("Open the -plugin definition of this repository in an editor.");
			a.setToolTipText(definition.file.getAbsolutePath());
			return a;
		}));
	}

	private void addPomMenuEntry(RepositoryPlugin rp, HierarchicalMenu hmenu) {
		if (rp == null || (!hasDropTarget(rp, URI.class) && !hasDropTarget(rp, File.class))) {
			return;
		}
		hmenu.add(new HierarchicalLabel<Action>("Add POM...", label -> {
			Action a = new Action(label.getLeaf()) {
				@Override
				public void run() {
					promptAndAddPom(rp);
				}
			};
			a.setDescription("Add a GAV to this repository index from a remote POM URL or local POM file.");
			return a;
		}));
	}

	private void promptAndAddPom(RepositoryPlugin rp) {
		Shell shell = getSite().getShell();
		AddPomDialog dialog = new AddPomDialog(shell, rp.getName());
		if (dialog.open() != Window.OK) {
			return;
		}
		String input = dialog.getPomLocation();
		if (input == null || input.isBlank()) {
			return;
		}
		try {
			Object targetArg = parsePomInput(input);
			if (invokeDropTarget(rp, targetArg)) {
				if (rp instanceof Refreshable refreshable) {
					Central.refreshPlugin(refreshable);
				}
				viewer.refresh(rp, true);
			} else {
				MessageDialog.openWarning(shell, "Add POM",
					"Could not add POM from \"" + input + "\" to repository \"" + rp.getName()
						+ "\". Ensure it is a valid pom.xml or *.pom file/URL.");
			}
		} catch (Exception e) {
			MessageDialog.openError(shell, "Add POM",
				"Failed to add POM from \"" + input + "\": " + e.getMessage());
		}
	}

	static Object parsePomInput(String input) throws Exception {
		String trimmed = input.trim();
		if (trimmed.startsWith("http://") || trimmed.startsWith("https://") || trimmed.startsWith("file:")) {
			return Converter.cnv(URI.class, trimmed);
		}
		return new File(trimmed);
	}

	private static class AddPomDialog extends TitleAreaDialog {

		private final String	repoName;
		private Text			locationText;
		private String			pomLocation;

		AddPomDialog(Shell parentShell, String repoName) {
			super(parentShell);
			this.repoName = repoName;
		}

		@Override
		public void create() {
			super.create();
			setTitle("Add POM to " + repoName);
			setMessage("Enter a remote POM URL or browse for a local pom.xml / *.pom file.");
			updateOkEnabled();
		}

		@Override
		protected Control createDialogArea(Composite parent) {
			Composite area = (Composite) super.createDialogArea(parent);
			Composite container = new Composite(area, SWT.NONE);
			container.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
			container.setLayout(new GridLayout(3, false));

			Label label = new Label(container, SWT.NONE);
			label.setText("POM URL or file:");

			locationText = new Text(container, SWT.BORDER);
			GridData gd = new GridData(SWT.FILL, SWT.CENTER, true, false);
			gd.widthHint = 400;
			locationText.setLayoutData(gd);
			locationText.addModifyListener(e -> updateOkEnabled());

			Button browse = new Button(container, SWT.PUSH);
			browse.setText("Browse...");
			browse.addSelectionListener(new SelectionAdapter() {
				@Override
				public void widgetSelected(SelectionEvent e) {
					FileDialog fd = new FileDialog(getShell(), SWT.OPEN);
					fd.setText("Select POM File");
					fd.setFilterExtensions(new String[] {
						"*.pom;pom.xml", "*.*"
					});
					String selected = fd.open();
					if (selected != null) {
						locationText.setText(selected);
					}
				}
			});

			return area;
		}

		private void updateOkEnabled() {
			Button ok = getButton(IDialogConstants.OK_ID);
			if (ok != null) {
				ok.setEnabled(locationText != null && !locationText.getText()
					.isBlank());
			}
		}

		@Override
		protected void okPressed() {
			pomLocation = locationText.getText()
				.trim();
			super.okPressed();
		}

		String getPomLocation() {
			return pomLocation;
		}
	}

	/**
	 * Locate the {@code -plugin} clause in the workspace properties that
	 * created the given repository plugin. Matches on the plugin class name
	 * and, when present, the {@code name} attribute.
	 */
	private FileLine findPluginDefinition(RepositoryPlugin rp) {
		Workspace ws = getViewWorkspace();
		if (ws == null || rp == null) {
			return null;
		}
		String className = rp.getClass()
			.getName();
		String repoName = rp.getName();
		try {
			for (String key : ws.getPropertyKeys(true)) {
				if (!key.equals(Constants.PLUGIN) && !key.startsWith(Constants.PLUGIN + ".")) {
					continue;
				}
				Parameters parameters = new Parameters(ws.getProperty(key), ws);
				for (Entry<String, Attrs> e : parameters.entrySet()) {
					String clauseClass = Processor.removeDuplicateMarker(e.getKey());
					String clauseName = e.getValue()
						.get("name");
					boolean classMatches = className.equals(clauseClass);
					boolean nameMatches = clauseName != null && clauseName.equals(repoName);
					if (!(nameMatches || (classMatches && clauseName == null))) {
						continue;
					}
					File magic = getMagicExtFile(ws, key);
					if (magic != null) {
						return new FileLine(magic, 0, 0);
					}
					FileLine fl = ws.getHeader(key, clauseClass);
					if (fl != null && fl.file != null && fl.file.isFile()) {
						return fl;
					}
				}
			}
		} catch (Exception e) {
			logger.logError("Error locating plugin definition for repository " + repoName, e);
		}
		return null;
	}

	/**
	 * {@code cnf/ext/*.pmvn} and {@code *.pobr} files are converted by
	 * {@code MagicBnd} into a synthetic {@code -plugin.ext.<file>} property;
	 * the file itself is the definition.
	 */
	private static File getMagicExtFile(Workspace ws, String key) {
		String prefix = Constants.PLUGIN + ".ext.";
		if (!key.startsWith(prefix)) {
			return null;
		}
		String fileName = key.substring(prefix.length());
		String[] parts = Strings.extension(fileName);
		if (parts == null || !("pmvn".equals(parts[1]) || "pobr".equals(parts[1]))) {
			return null;
		}
		File f = IO.getFile(ws.getBuildDir(), Workspace.EXT + "/" + fileName);
		return f.isFile() ? f : null;
	}

	private void openDefinition(FileLine definition) {
		IWorkbenchPage page = getSite().getPage();
		try {
			IFile[] files = ResourcesPlugin.getWorkspace()
				.getRoot()
				.findFilesForLocationURI(definition.file.toURI());
			IEditorPart editor = files.length > 0 ? IDE.openEditor(page, files[0], true)
				: IDE.openEditorOnFileStore(page, EFS.getStore(definition.file.toURI()));

			ITextEditor textEditor = null;
			if (editor instanceof BndEditor bndEditor) {
				IFormPage sourcePage = bndEditor.setActivePage(BndEditor.SOURCE_PAGE);
				if (sourcePage instanceof ITextEditor te) {
					textEditor = te;
				}
			} else if (editor != null) {
				textEditor = editor.getAdapter(ITextEditor.class);
			}
			if (textEditor != null && definition.end > definition.start) {
				textEditor.selectAndReveal(definition.start, definition.end - definition.start);
			}
		} catch (CoreException e) {
			logger.logError("Error opening editor for " + definition.file, e);
		}
	}

	private void addCopyToClipboardSubMenueEntries(Actionable act, final RepositoryPlugin rp, HierarchicalMenu hmenu) {

		final Registry registry = getViewWorkspace();
		if (registry == null) {
			return;
		}

		final Clipboard clipboard = registry.getPlugin(Clipboard.class);

		if (clipboard == null) {
			return;
		}

		if (act instanceof RepositoryBundleVersion rbr) {
			hmenu.add(createContextMenueBsn(rp, clipboard, rbr));
			hmenu.add(createContextMenueCopyInfoRepoBundleVersion(act, rp, clipboard, rbr));
		}

		if (act instanceof RepositoryBundle rb) {
			hmenu.add(createContextMenueCopyInfoRepoBundle(act, rp, clipboard, rb));
		}

		if ((act instanceof Repository) || (act instanceof RepositoryPlugin)) {
			hmenu.add(createContextMenueCopyInfoRepo(act, rp, clipboard));
			hmenu.add(createContextMenueCopyBundlesWithSelfImports(act, rp, clipboard));
		}

	}

	private HierarchicalLabel<Action> createContextMenueCopyInfoRepo(Actionable act, final RepositoryPlugin rp,
		final Clipboard clipboard) {
		return new HierarchicalLabel<Action>("Copy to clipboard :: Copy info", (label) -> createAction(label.getLeaf(),
			"Add general info about this entry to clipboard.", true, false, rp, () -> {

				final StringBuilder info = new StringBuilder();

				// append the tooltip content
				try {

					String tooltipContent = act.tooltip();

					if (tooltipContent != null && !tooltipContent.isBlank()) {
						info.append(tooltipContent);
						clipboard.copy(info.toString());
					}
				} catch (Exception e) {
					throw Exceptions.duck(e);
				}

			}));
	}

	private HierarchicalLabel<Action> createContextMenueCopyBundlesWithSelfImports(Actionable act,
		final RepositoryPlugin rp, final Clipboard clipboard) {
		return new HierarchicalLabel<Action>("Copy to clipboard :: Bundles with substitution packages (self-imports)",
			(label) -> createAction(label.getLeaf(),
				"Add list of bundles containing packages which are imported and exported in their Manifest.", true,
				false, rp, () -> {

					final StringBuilder sb = new StringBuilder("Shows list of bundles in the repository '"
						+ rp.getName()
						+ "' containing substitution packages / self-imports (i.e. same package imported and exported) in their Manifest. \n"
						+ "Note: a missing version range can cause wiring / resolution problems.\n"
						+ "See https://docs.osgi.org/specification/osgi.core/8.0.0/framework.module.html#i3238802 "
						+ "and https://docs.osgi.org/specification/osgi.core/8.0.0/framework.module.html#framework.module-import.export.same.package "
						+ "for more information." + "\n\n");

					for (RepositoryBundleVersion rpv : contentProvider.allRepoBundleVersions(rp)) {
						org.osgi.resource.Resource r = rpv.getResource();
						Collection<PackageExpression> selfImports = ResourceUtils.getSubstitutionPackages(r);

						if (!selfImports.isEmpty()) {
							long numWithoutRange = selfImports.stream()
								.filter(pckExp -> pckExp.getRangeExpression() == null)
								.count();

							// Main package information
							sb.append(r.toString())
								.append("\n");
							sb.append("    Substitution packages: ")
								.append(selfImports.size());

							// Additional information about packages without
							// version range
							if (numWithoutRange > 0) {
								sb.append("    (")
									.append(numWithoutRange)
									.append(" without version range)");
							}
							sb.append("\n");

							// List of substitution packages
							sb.append("    [\n");
							for (PackageExpression pckExp : selfImports) {
								sb.append("        ")
									.append(pckExp.toString())
									.append(",\n");
							}
							// Remove the last comma and newline
							if (!selfImports.isEmpty()) {
								sb.setLength(sb.length() - 2);
							}
							sb.append("\n    ]\n\n");
						}

					}

					if (sb.isEmpty()) {
						clipboard.copy("-Empty-");
					} else {
						clipboard.copy(sb.toString());
					}

				}));
	}

	private HierarchicalLabel<Action> createContextMenueCopyInfoRepoBundle(Actionable act, final RepositoryPlugin rp,
		final Clipboard clipboard, RepositoryBundle rb) {
		return new HierarchicalLabel<Action>("Copy to clipboard :: Copy info", (label) -> createAction(label.getLeaf(),
			"Add general info about this entry to clipboard.", true, false, rp, () -> {

				final StringBuilder info = new StringBuilder();

				// append the tooltip content
				try {

					String tooltipContent = act.tooltip(rb.getBsn());

					if (tooltipContent != null && !tooltipContent.isBlank()) {
						info.append(tooltipContent);
						clipboard.copy(info.toString());
					} else {
						// bundle does not seem to have a tooltip
						// let's just add general bundle info
						info.append(rb.toString());
						clipboard.copy(info.toString());
					}

				} catch (Exception e) {
					throw Exceptions.duck(e);
				}

			}));
	}

	private HierarchicalLabel<Action> createContextMenueCopyInfoRepoBundleVersion(Actionable act,
		final RepositoryPlugin rp, final Clipboard clipboard, RepositoryBundleVersion rbr) {

		return new HierarchicalLabel<Action>("Copy to clipboard :: Copy info", (label) -> createAction(label.getLeaf(),
			"Add general info about this entry to clipboard.", true, false, rp, () -> {

				final StringBuilder info = new StringBuilder();

				// append the tooltip content +
				// RepositoryBundleVersion.toString() general info
				try {
					String tooltipContent = act.tooltip(rbr.getBsn(), rbr.getVersion()
						.toString());

					if (tooltipContent != null && !tooltipContent.isBlank()) {
						info.append(tooltipContent);
					}
				} catch (Exception e) {
					throw Exceptions.duck(e);
				}

				if (!info.isEmpty()) {
					info.append('\n');
				}

				info.append(rbr.toString());

				clipboard.copy(info.toString());

			}));
	}

	private HierarchicalLabel<Action> createContextMenueBsn(final RepositoryPlugin rp, final Clipboard clipboard,
		RepositoryBundleVersion rbr) {

		return new HierarchicalLabel<Action>("Copy to clipboard :: Copy bsn+version",
			(label) -> createAction(label.getLeaf(), "Copy bsn;version=version to clipboard.", true, false, rp, () -> {

				String rev = rbr.getBsn() + ";version=" + rbr.getVersion()
					.toString();
				clipboard.copy(rev);

			}));
	}

	private void handleOpenAdvancedSearch(Event event) {

		if (event == null) {
			return;
		}

		// Handle the event, open the dialog
		if (event.getProperty(IEventBroker.DATA) instanceof Requirement req) {

			// fill and open advanced search
			advancedSearchState = AdvancedSearchDialog.toNamespaceSearchPanelMemento(req)
				.toString();
			advancedSearchAction.setChecked(true);
			advancedSearchAction.run();

		}
	}

	private void saveExpansionState() {
		lastExpandedPaths = viewer.getExpandedTreePaths();
	}

	private void restoreExpansionState() {
		viewer.setExpandedTreePaths(lastExpandedPaths);
	}

}
