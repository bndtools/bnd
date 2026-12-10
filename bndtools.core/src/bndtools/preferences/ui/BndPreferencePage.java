package bndtools.preferences.ui;

import org.eclipse.jface.fieldassist.ControlDecoration;
import org.eclipse.jface.fieldassist.FieldDecorationRegistry;
import org.eclipse.jface.preference.PreferencePage;
import org.eclipse.swt.SWT;
import org.eclipse.swt.events.SelectionAdapter;
import org.eclipse.swt.events.SelectionEvent;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Button;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Control;
import org.eclipse.swt.widgets.Group;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Spinner;
import org.eclipse.swt.widgets.Text;
import org.eclipse.ui.IWorkbench;
import org.eclipse.ui.IWorkbenchPreferencePage;

import bndtools.preferences.BndPreferences;
import bndtools.preferences.QuickFixVersioning;

public class BndPreferencePage extends PreferencePage implements IWorkbenchPreferencePage {
	public BndPreferencePage() {}

	public static final String		PAGE_ID				= "bndtools.prefPages.basic";
	public static final String		PAGE_ID_BUILD		= "bndtools.prefPages.build";

	private boolean					noCheckCnf			= false;
	private boolean					warnExistingLaunch	= true;
	private boolean					buildBeforeLaunch	= true;
	private boolean					gracefulTerminate	= true;
	private int						shutdownTimeoutSeconds;
	private int						shutdownMonitorTimeoutMillis;
	private boolean					editorOpenSourceTab	= false;
	private boolean					workspaceIsOffline	= false;
	private QuickFixVersioning		quickfixVersioning	= QuickFixVersioning.DEFAULT;
	private final BndPreferences	prefs				= new BndPreferences();

	private Text					prompt;

	@Override
	protected Control createContents(Composite parent) {
		// Layout
		GridLayout layout;
		GridData gd;

		Composite composite = new Composite(parent, SWT.NONE);

		final Button btnOfflineWorkspace = new Button(composite, SWT.CHECK);
		btnOfflineWorkspace.setText(Messages.BndPreferencePage_btnOfflineWorkspace);

		ControlDecoration decoration = new ControlDecoration(btnOfflineWorkspace, SWT.RIGHT | SWT.TOP, composite);
		decoration.setImage(FieldDecorationRegistry.getDefault()
			.getFieldDecoration(FieldDecorationRegistry.DEC_INFORMATION)
			.getImage());
		decoration.setDescriptionText(Messages.BndPreferencePage_decorOfflineWorkspace);

		// Create controls
		Group grpLaunching = new Group(composite, SWT.NONE);
		grpLaunching.setLayoutData(new GridData(SWT.FILL, SWT.FILL, false, false, 1, 1));
		grpLaunching.setText(Messages.BndPreferencePage_grpLaunching_text);
		grpLaunching.setLayout(new GridLayout(1, false));

		final Button btnWarnExistingLaunch = new Button(grpLaunching, SWT.CHECK);
		btnWarnExistingLaunch.setText(Messages.BndPreferencePage_btnWarnExistingLaunch);

		final Button btnBuildBeforeLaunch = new Button(grpLaunching, SWT.CHECK);
		btnBuildBeforeLaunch.setText(Messages.BndPreferencePage_btnBuildBeforeLaunch);

		final Button btnGracefulTerminate = new Button(grpLaunching, SWT.CHECK);
		btnGracefulTerminate.setText(Messages.BndPreferencePage_btnGracefulTerminate);
		btnGracefulTerminate.setToolTipText(Messages.BndPreferencePage_btnGracefulTerminate_tt);

		final Composite shutdownComposite = new Composite(grpLaunching, SWT.NONE);
		shutdownComposite.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, false));
		shutdownComposite.setLayout(new GridLayout(2, false));

		final Spinner spnShutdownTimeout = createSpinner(shutdownComposite,
			Messages.BndPreferencePage_lblShutdownTimeout, Messages.BndPreferencePage_lblShutdownTimeout_tt, 1, 600,
			1);
		final Spinner spnShutdownMonitorTimeout = createSpinner(shutdownComposite,
			Messages.BndPreferencePage_lblShutdownMonitorTimeout,
			Messages.BndPreferencePage_lblShutdownMonitorTimeout_tt, 0, 60_000, 100);

		// Source option
		Group editorGroup = new Group(composite, SWT.NONE);
		editorGroup.setText(Messages.BndPreferencePage_editorGroup);

		final Button btnEditorOpenSourceTab = new Button(editorGroup, SWT.CHECK);
		btnEditorOpenSourceTab.setText(Messages.BndPreferencePage_btnEditorOpenSourceTab);

		// Bndtools Explorer
		Group explorerGroup = new Group(composite, SWT.NONE);
		explorerGroup.setText("Explorer");

		prompt = new Text(explorerGroup, SWT.NONE);
		prompt.setText(prefs.getPrompt());
		Label promptLabel = new Label(explorerGroup, SWT.NONE);
		promptLabel.setText("Macro definition for Explorer message, set to '-' to not have any text");
		explorerGroup.setLayout(new GridLayout(2, false));

		// Load Data
		btnWarnExistingLaunch.setSelection(warnExistingLaunch);
		btnBuildBeforeLaunch.setSelection(buildBeforeLaunch);
		btnGracefulTerminate.setSelection(gracefulTerminate);
		shutdownComposite.setEnabled(gracefulTerminate);
		spnShutdownTimeout.setSelection(shutdownTimeoutSeconds);
		spnShutdownMonitorTimeout.setSelection(shutdownMonitorTimeoutMillis);
		btnEditorOpenSourceTab.setSelection(editorOpenSourceTab);
		btnOfflineWorkspace.setSelection(workspaceIsOffline);
		// headless already done
		// versionControlIgnores already done

		// Listeners
		btnOfflineWorkspace.addSelectionListener(new SelectionAdapter() {
			@Override
			public void widgetSelected(SelectionEvent e) {
				workspaceIsOffline = btnOfflineWorkspace.getSelection();
			}
		});

		btnBuildBeforeLaunch.addSelectionListener(new SelectionAdapter() {
			@Override
			public void widgetSelected(SelectionEvent e) {
				buildBeforeLaunch = btnBuildBeforeLaunch.getSelection();
			}
		});

		btnGracefulTerminate.addSelectionListener(new SelectionAdapter() {
			@Override
			public void widgetSelected(SelectionEvent e) {
				gracefulTerminate = btnGracefulTerminate.getSelection();
				shutdownComposite.setEnabled(gracefulTerminate);
			}
		});

		spnShutdownTimeout.addModifyListener(e -> shutdownTimeoutSeconds = spnShutdownTimeout.getSelection());
		spnShutdownMonitorTimeout
			.addModifyListener(e -> shutdownMonitorTimeoutMillis = spnShutdownMonitorTimeout.getSelection());

		btnWarnExistingLaunch.addSelectionListener(new SelectionAdapter() {
			@Override
			public void widgetSelected(SelectionEvent e) {
				warnExistingLaunch = btnWarnExistingLaunch.getSelection();
			}
		});

		btnEditorOpenSourceTab.addSelectionListener(new SelectionAdapter() {
			@Override
			public void widgetSelected(SelectionEvent e) {
				editorOpenSourceTab = btnEditorOpenSourceTab.getSelection();
			}
		});
		// headless already done
		// versionControlIgnores already done

		Group quickfixVersioningGroup = new Group(composite, SWT.NONE);
		quickfixVersioningGroup.setLayout(new GridLayout(1, false));
		quickfixVersioningGroup.setLayoutData(new GridData(SWT.FILL, SWT.CENTER, true, false, 1, 1));
		quickfixVersioningGroup.setText(Messages.BndPreferencePage_quickfixVersioningGroup);

		final Button btnNoVersion = new Button(quickfixVersioningGroup, SWT.RADIO);
		btnNoVersion.setText(Messages.BndPreferencePage_quickfixVersioning_btnNoVersion);
		btnNoVersion.addSelectionListener(new SelectionAdapter() {
			@Override
			public void widgetSelected(SelectionEvent e) {
				quickfixVersioning = QuickFixVersioning.noversion;
			}
		});
		btnNoVersion.setToolTipText(Messages.BndPreferencePage_quickfixVersioning_btnNoVersion_tt);

		final Button btnLatest = new Button(quickfixVersioningGroup, SWT.RADIO);
		btnLatest.setText(Messages.BndPreferencePage_quickfixVersioning_btnLatest);
		btnLatest.addSelectionListener(new SelectionAdapter() {
			@Override
			public void widgetSelected(SelectionEvent e) {
				quickfixVersioning = QuickFixVersioning.latest;
			}
		});
		btnLatest.setToolTipText(Messages.BndPreferencePage_quickfixVersioning_btnLatest_tt);

		// Set initial values
		switch (quickfixVersioning) {
			case noversion :
				btnNoVersion.setSelection(true);
				break;
			case latest :
				btnLatest.setSelection(true);
				break;
		}

		layout = new GridLayout(1, false);
		composite.setLayout(layout);

		gd = new GridData(SWT.FILL, SWT.FILL, true, false);
		editorGroup.setLayoutData(gd);
		explorerGroup.setLayoutData(gd);
		prompt.setLayoutData(gd);

		layout = new GridLayout(1, false);
		layout.verticalSpacing = 10;
		editorGroup.setLayout(layout);
		layout = new GridLayout(1, false);

		return composite;
	}

	private static Spinner createSpinner(Composite parent, String label, String toolTip, int min, int max,
		int increment) {
		Label lbl = new Label(parent, SWT.NONE);
		lbl.setText(label);
		lbl.setToolTipText(toolTip);
		Spinner spinner = new Spinner(parent, SWT.BORDER);
		spinner.setMinimum(min);
		spinner.setMaximum(max);
		spinner.setIncrement(increment);
		spinner.setToolTipText(toolTip);
		return spinner;
	}

	@Override
	public boolean performOk() {
		prefs.setHideInitCnfWizard(noCheckCnf);
		prefs.setWarnExistingLaunch(warnExistingLaunch);
		prefs.setBuildBeforeLaunch(buildBeforeLaunch);
		prefs.setLaunchGracefulTerminate(gracefulTerminate);
		prefs.setLaunchShutdownTimeoutSeconds(shutdownTimeoutSeconds);
		prefs.setLaunchShutdownMonitorTimeoutMillis(shutdownMonitorTimeoutMillis);
		prefs.setEditorOpenSourceTab(editorOpenSourceTab);
		prefs.setWorkspaceOffline(workspaceIsOffline);
		prefs.setQuickFixVersioning(quickfixVersioning);
		prefs.setPrompt(prompt.getText());
		return true;
	}

	@Override
	public void init(IWorkbench workbench) {
		noCheckCnf = prefs.getHideInitCnfWizard();
		warnExistingLaunch = prefs.getWarnExistingLaunches();
		buildBeforeLaunch = prefs.getBuildBeforeLaunch();
		gracefulTerminate = prefs.getLaunchGracefulTerminate();
		shutdownTimeoutSeconds = prefs.getLaunchShutdownTimeoutSeconds();
		shutdownMonitorTimeoutMillis = prefs.getLaunchShutdownMonitorTimeoutMillis();
		editorOpenSourceTab = prefs.getEditorOpenSourceTab();
		workspaceIsOffline = prefs.isWorkspaceOffline();
		quickfixVersioning = prefs.getQuickFixVersioning();
	}

}
