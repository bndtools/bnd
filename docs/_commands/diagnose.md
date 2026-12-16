---
layout: bnd
title: diagnose
summary: |
   Diagnose a bnd workspace or its projects: find anomalies, bad practices or optimization potential
parent: bnd CLI Commands
note: AUTO-GENERATED FILE - DO NOT EDIT. You can add manual content via same filename in _ext sub-folder. 
---

### Synopsis: 
	   diagnose  ...


## Available sub-commands 
-  `unreferencedbundles` - List bundles in the repositories of the workspace which are not referenced by any .bndrun file or project of the workspace 

### unreferencedbundles 
List bundles in the repositories of the workspace which are not referenced by any .bndrun file (-runfw, -runbundles, -runpath) or project (-buildpath, -testpath, -runpath, ${repo;...}) of the workspace. Without arguments all **/*.bndrun files of the workspace (or project) are analyzed. The build output folders of the projects (target-dir, bin, testbin) and the workspace cache are excluded.

#### Synopsis: 
	   unreferencedbundles [options]  <[bndrun-glob...]>

##### Options: 
- `[ -e --exclude <string;> ]` Exclude files by pattern
- `[ -f --fail ]` Fail (non-zero exit code) if there are unreferenced bundles or errors while analyzing
- `[ -F --format <format> ]` Output format: text (default) or json
- `[ -i --ignore <string;> ]` Ignore bundles whose Bundle-SymbolicName matches the glob. Can be repeated.
- `[ -p --project <string> ]` Identify another project
- `[ -v --verbose ]` prints more processing information
- `[ -w --workspace <string> ]` Use the following workspace

<!-- Manual content from: ext/diagnose.md --><br /><br />
## Description

`bnd diagnose` runs checks on a bnd workspace or its projects to find anomalies, bad practices or
optimization potential. Each check is a sub-command. Running `bnd diagnose` without a sub-command lists
the available checks. A check only reports its findings, it does not change anything.

### unreferencedbundles

Lists the bundles in the repositories of the workspace which are not referenced anywhere in the workspace.
This helps to clean up repositories and remove bundles which are no longer needed.
It is the same analysis as the experimental _Analyze bndrun..._ action in Bndtools.

A bundle (by its Bundle-SymbolicName) is considered referenced if it occurs in

- `-runfw`, `-runbundles` or `-runpath` of one of the analyzed `.bndrun` files, or
- `-buildpath`, `-testpath`, the classpath or `-runpath` of any project of the workspace, or
- a `${repo;...}` macro of any project or sub-project of the workspace.

Without arguments, all `**/*.bndrun` files of the workspace (or of the project given with `--project`)
are analyzed. Files in the build output folders of the projects (`target-dir`, `bin` and `testbin`, as
configured for each project) and in the workspace cache (`cnf/cache`) are excluded.
Standalone `.bndrun` files (with `-standalone`) are skipped because they do not use the repositories of the workspace.
All repositories of the workspace which implement the OSGi `Repository` interface are analyzed,
except the bnd cache repository.

A broken input (e.g. a `.bndrun` file which references a missing bundle) does not abort the analysis.
It is reported as an error in the result and as a warning of the command.

Options:

- `--format` Output format: text (default) or json
- `--fail` makes the command fail (non-zero exit code) if there are unreferenced bundles or errors
  while analyzing. This is useful in CI, e.g. GitHub Actions.
- `--ignore <bsn-glob>` ignores bundles whose Bundle-SymbolicName matches the glob. Can be repeated.
- `--verbose` additionally prints the analyzed and skipped inputs.
- `--workspace`, `--project` and `--exclude` select the workspace, project and files, like for `bnd resolve`.

## Examples

    # list all checks
    bnd diagnose

    # check against all bndrun files of the workspace
    bnd diagnose unreferencedbundles

    # only consider the bndrun files of a single project
    bnd diagnose unreferencedbundles -p com.example.app

    # only consider selected bndrun files, ignore some bundles, fail the CI build if there are unreferenced bundles
    bnd diagnose unreferencedbundles --ignore 'org.osgi.*' --fail 'app/*.bndrun'

    # machine readable output
    bnd diagnose unreferencedbundles --format json

Example text output:

    Local (1):
      printAndExit
    1 unreferenced bundle(s), 3 input(s) analyzed, 1 skipped, 0 error(s)

Example JSON output (`unreferenced` maps repository names to Bundle-SymbolicNames):

    {
      "unreferenced": {
        "Local": [
          "printAndExit"
        ]
      },
      "inputs": [
        "p/fw.bndrun",
        "p/bnd.bnd"
      ],
      "skipped": [],
      "errors": []
    }
