---
layout: bnd
title: action
summary: |
   Execute an action on a repo, or if no name is give, list the actions. An action can be addressed by its label or by its stable id (e.g. trusted-checksums.create). Works in a project directory or, if not in a project, in a workspace directory.
parent: bnd CLI Commands
note: AUTO-GENERATED FILE - DO NOT EDIT. You can add manual content via same filename in _ext sub-folder. 
---

### Synopsis: 
	   action [options]  <[action...]>

#### Options: 
- `[ -f --filter <glob> ]` Only use the actionables (e.g. repositories) whose title matches this glob
- `[ -p --project <string> ]` Identify another project
- `[ -t --tooltip ]` Show the tooltip of each actionable when listing

<!-- Manual content from: ext/action.md --><br /><br />
## Description

Repositories (and other plugins) that implement `aQute.bnd.service.Actionable` offer actions, for example
the entries shown in the context menu of the Bndtools *Repositories View*. The `action` command lists these
actions and runs them from the command line, e.g. in CI or Gradle-only builds without Eclipse.

The command works in a project directory and, when not in a project, in a workspace directory. Repository
plugins are configured on workspace level, so running it in the workspace root is fine.

Without arguments, the actions of all actionables whose title matches the `--filter` glob (default `*`) are
listed. Each argument is the name of an action to run on every matching actionable. An action can be
addressed by:

1. its exact *label*, as shown in the listing and in Bndtools (labels may be localized, contain
   ` :: ` sub-menu separators, and may change), or
2. its stable *id*, shown in square brackets in the listing. The same id is used for the same function on
   different repository types, so ids are the preferred way to script actions.

If an action name does not match any action of a matching actionable, or an action fails, an error is
reported and `bnd` exits with a non-zero exit code.

## Stable action ids

| Id | Repositories | Description |
|----|--------------|-------------|
| `trusted-checksums.create` | [MavenBndRepository](/plugins/maven), [BndPomRepository](/plugins/pomrepo) | Create or update the [trusted checksums file](/plugins/maven#generating-checksums-file-in-bndtools) of the repository. Checksums of new artifacts are added and those of removed artifacts are removed. Trusted checksums that differ from the artifact are kept and reported as an error. A `BndPomRepository` must have `checksumFile` configured. Also available when the repository failed to initialize because of the trusted checksum verification. |
| `trusted-checksums.create.force` | [MavenBndRepository](/plugins/maven), [BndPomRepository](/plugins/pomrepo) | Like `trusted-checksums.create`, but also overwrites trusted checksums that differ from the artifact. |
| `revisions.update.micro` | [MavenBndRepository](/plugins/maven) | Update all revisions in the index to the highest MICRO version. |
| `revisions.update.minor` | [MavenBndRepository](/plugins/maven) | Update all revisions in the index to the highest MINOR version. |
| `revisions.update.major` | [MavenBndRepository](/plugins/maven) | Update all revisions in the index to the highest MAJOR version. |

Plugin authors can give their actions a stable id by wrapping the `Runnable` in an
`aQute.bnd.service.IdentifiedAction` in the map returned by `Actionable.actions(Object...)`.

## Examples

List the actions of all repositories:

	   bnd action
	   # Maven Central
	   ## actions
	     Update Revisions :: To higher MICRO revision [revisions.update.micro]
	     Update Revisions :: To higher MINOR revision [revisions.update.minor]
	     Update Revisions :: To higher MAJOR revision [revisions.update.major]
	     Convert :: Text <--> pom.xml
	     Create Trusted Checksums file [trusted-checksums.create]
	     Create Trusted Checksums file (force: overwrite changed checksums) [trusted-checksums.create.force]

Regenerate the trusted checksums file of all repositories supporting it:

	   bnd action trusted-checksums.create

Regenerate the trusted checksums file of a single repository, by id or by label:

	   bnd action -f "Maven Central" trusted-checksums.create
	   bnd action -f "Maven Central" "Create Trusted Checksums file"

Also overwrite trusted checksums that differ from the artifacts, after verifying that the artifacts are legitimate:

	   bnd action -f "Maven Central" trusted-checksums.create.force
