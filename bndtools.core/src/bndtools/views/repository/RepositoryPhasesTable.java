package bndtools.views.repository;

import static aQute.bnd.osgi.Constants.PHASES;
import static aQute.bnd.osgi.Constants.PHASE_BUILD;
import static aQute.bnd.osgi.Constants.PHASE_RESOLVE;
import static aQute.bnd.osgi.Constants.PHASE_RUNTIME;
import static aQute.bnd.osgi.Constants.PHASE_SOURCES;
import static aQute.bnd.osgi.Constants.PHASE_TEST;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import org.eclipse.swt.SWT;
import org.eclipse.swt.layout.GridData;
import org.eclipse.swt.layout.GridLayout;
import org.eclipse.swt.widgets.Composite;
import org.eclipse.swt.widgets.Label;
import org.eclipse.swt.widgets.Table;
import org.eclipse.swt.widgets.TableColumn;
import org.eclipse.swt.widgets.TableItem;

import aQute.bnd.build.RepositoryPhases;
import aQute.bnd.service.RepositoryPlugin;
import aQute.bnd.service.tags.Tags;

/**
 * A read-only table that shows which repositories are in which phase. The rows
 * are the repositories, the columns are the phases.
 */
class RepositoryPhasesTable extends Composite {

	private static final List<String>	BND_PHASES	= List.of(PHASE_BUILD, PHASE_TEST, PHASE_RESOLVE, PHASE_RUNTIME,
		PHASE_SOURCES);
	private static final String			IN_PHASE	= "\u2713";

	/**
	 * The content of the table.
	 *
	 * @param phases the names of the columns
	 * @param defined the names of the phases that are defined by -phases, the
	 *            others are fallbacks
	 * @param rows a row for each repository
	 */
	record Content(List<String> phases, Set<String> defined, List<Row> rows) {

		/**
		 * @param included the phases that use the repository
		 */
		record Row(String repository, String tags, Set<String> included) {}

		static Content of(RepositoryPhases phases, Collection<RepositoryPlugin> repositories) {
			Set<String> columns = new LinkedHashSet<>(BND_PHASES);
			columns.addAll(phases.getDefined());

			List<Row> rows = new ArrayList<>();
			for (RepositoryPlugin repository : repositories) {
				Set<String> included = new LinkedHashSet<>();
				for (String phase : columns) {
					if (!phases.filter(phase, List.of(repository))
						.isEmpty())
						included.add(phase);
				}
				rows.add(new Row(repository.getName(), Tags.print(repository.getTags()), included));
			}
			return new Content(List.copyOf(columns), phases.getDefined(), rows);
		}
	}

	private final Table table;

	RepositoryPhasesTable(Composite parent) {
		super(parent, SWT.NONE);
		GridLayout layout = new GridLayout(1, false);
		layout.marginWidth = 0;
		layout.marginHeight = 0;
		setLayout(layout);

		Label label = new Label(this, SWT.WRAP);
		label.setText("Repositories used in each phase. A phase that " + PHASES
			+ " does not define is shown in parentheses. A project or bndrun file can have its own " + PHASES + ".");
		label.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, false));

		table = new Table(this, SWT.FULL_SELECTION | SWT.H_SCROLL | SWT.V_SCROLL);
		table.setLayoutData(new GridData(SWT.FILL, SWT.FILL, true, true));
		table.setHeaderVisible(true);
		table.setLinesVisible(true);
	}

	void setContent(Content content) {
		table.setRedraw(false);
		try {
			table.removeAll();
			for (TableColumn column : table.getColumns())
				column.dispose();

			column("Repository", SWT.LEFT);
			column("Tags", SWT.LEFT);
			for (String phase : content.phases()) {
				column(content.defined()
					.contains(phase) ? phase : "(" + phase + ")", SWT.CENTER);
			}

			for (Content.Row row : content.rows()) {
				TableItem item = new TableItem(table, SWT.NONE);
				item.setText(0, row.repository());
				item.setText(1, row.tags());
				int index = 2;
				for (String phase : content.phases()) {
					item.setText(index++, row.included()
						.contains(phase) ? IN_PHASE : "");
				}
			}

			for (TableColumn column : table.getColumns())
				column.pack();
		} finally {
			table.setRedraw(true);
		}
	}

	private void column(String text, int style) {
		new TableColumn(table, style).setText(text);
	}

	@Override
	public boolean setFocus() {
		return table.setFocus();
	}
}
