---
title: Repositories View
layout: bnd
parent: Getting Started
nav_order: 5
---
The Bndtools **Repositories** view lists the repositories configured for your bnd workspace. It can also show the repositories of a single `.bndrun` file that is **not** part of a bnd workspace, for example a launch file kept in a separate folder with `-standalone`.

## Standalone `.bndrun` files

A `.bndrun` is treated as standalone when it has a `-standalone` header or when no `cnf` directory exists in any parent folder. Its repositories come from `-standalone` and `-plugin` in the file itself:

```
-standalone: true
-plugin.shared: aQute.bnd.repository.osgi.OSGiRepository;\
    name="Shared";\
    locations="https://example.com/index.xml"
```

A standalone view has no workspace repository (the projects of an Eclipse workspace) and no workspace-wide offline preference. The online/offline button applies to that view only.

### Opening the repositories of a `.bndrun`

* Select a `.bndrun` file in the Package Explorer or Navigator, then choose **Show Repositories (standalone)** from the context menu.
* Or use the Repositories button in the toolbar while the `.bndrun` editor is active.

The view opens with the title `Repositories: <file>.bndrun` and the file's location as tooltip. Opening the same file again activates the existing view.

## Multiple views and pinning

Like the Eclipse Console view, the Repositories view can be opened several times. The toolbar has two buttons:

| Button | Effect |
| --- | --- |
| **New Repositories View** | Opens another instance showing the same repositories. |
| **Pin** (pin icon) | When checked, the view keeps its repositories. When unchecked, it follows the active standalone `.bndrun` editor. |

* A view opened for a `.bndrun` starts pinned.
* The primary view of the bnd workspace starts pinned, so it does not change when you switch editors.
* An unpinned view only follows editors of standalone `.bndrun` files. Other editors are ignored.
* Each view keeps its `.bndrun` and pin state when Eclipse restarts.

## Phases

The **Show Repository Phases** button in the toolbar replaces the tree with a table. It shows the tags of each repository and which [phases](/instructions/phases.html) use it: `build`, `test`, `resolve`, `runtime`, `sources` and any other phase in the `-phases` instruction. A phase that the instruction does not define is shown in parentheses, the table then shows the default.

The table is read-only. It shows the phases of the workspace, or of the `.bndrun` file in a standalone view. A project or a `.bndrun` file in the workspace can have its own `-phases` instruction.

## Limitations

* Standalone views are not notified when a repository changes elsewhere. Use **Refresh** to reload them.
* Dragging a bundle from a standalone view into an editor uses the settings of the bnd workspace.

## Language server

The `bnd.repositories.*` commands of the bnd language server accept a standalone `.bndrun` as their `workspace` argument and return the same repositories, without a workspace repository.
