---
layout: bnd
title: -phases PHASE ( ';' PHASE )* ( ';tags=' TAGS )? ( ',' ... )*
class: Workspace
summary: |
   Define which tagged repositories are used for which purpose.
parent: Instruction Reference
note: AUTO-GENERATED FILE - DO NOT EDIT. You can add manual content via same filename in ext folder. 
---

- Example: `-phases=build;tags='compile', resolve;tags='compile,runtime'`

- Values: `build,test,resolve,runtime,sources`

- Pattern: `.*`

### Directives 

- `tags` A comma separated list of tags, globs are allowed. An empty list selects only the repositories without tags.
  - Example: `tags='compile,eclipse_*'`

  - Pattern: `.*`

<!-- Manual content from: ext/phases.md --><br /><br />

By default bnd uses all repositories of a workspace to build, test and run, and the repositories without tags or with the tag `resolve` to resolve. The `-phases` instruction restricts this. It selects the repositories for each purpose, called a _phase_, by their tags. See [Tagging of repository plugins](/plugins/#tagging-of-repository-plugins) for how to add tags to a repository.

For example, compile against one Eclipse release but resolve against another:

	-phases: \
		build;   tags='compile_ecl_4.37', \
		resolve; tags='compile_ecl_4.38,evaluation', \
		sources; tags='compile_ecl_4.37,research'

## Phases

| Phase | Used for | If the phase is not defined |
| --- | --- | --- |
| `build` | [-buildpath](buildpath.html) | all repositories |
| `test` | [-testpath](testpath.html) | the same as `build` |
| `resolve` | resolving a `.bndrun` file, [-distro](distro.html) | resolving uses the repositories without tags and those with the tag `resolve`, `-distro` uses all repositories |
| `runtime` | [-runbundles](runbundles.html), [-runpath](runpath.html), [-runfw](runfw.html) | all repositories |
| `sources` | finding the sources of a bundle in an IDE | all repositories |

Other names are allowed, but bnd itself does not use them.

## Rules

* A repository is in a phase when it has **no tags**, or when at least one of its tags matches one of the tags of the phase. The tags of a phase can be globs, for example `tags='compile_*'`.
* `tags=''`, or no `tags` attribute, selects only the repositories without tags.
* Once `build` is defined, a repository with tags that do not match is no longer used for the `-buildpath`. Check the tags of existing repositories before you add a phase.
* A `resolve` phase replaces the implicit tag `resolve`. Add it to the `tags` of the phase when these repositories must still be used.
* The `repo` attribute of an entry on a path, and [-runrepos](runrepos.html) when resolving, select from the repositories in the phase. They cannot add a repository that is not in the phase.
* The projects of the workspace are always used.
* [-releaserepo](releaserepo.html), [-baselinerepo](baselinerepo.html), [-deployrepo](deployrepo.html) and the `${repo}` macro are not restricted.

## Where to define phases

In `cnf/build.bnd` the instruction applies to the whole workspace. A `-phases` instruction in the `bnd.bnd` file of a project, or in a `.bndrun` file, **replaces** the one from the workspace. For example, a project that builds against another set of repositories:

	-phases: build; tags='compile_ecl_4.38'

This project uses the defaults for the phases that it does not define, not the phases of the workspace. To add to the phases of the workspace instead, use a name with a suffix. The instructions are merged, and the tags for the same phase are combined:

	-phases.extra: build; tags='experimental'

When [-propertyconflicts](propertyconflicts.html) is enabled, a `-phases` instruction that replaces an inherited one is reported, like for any other merged instruction.

A [-standalone](standalone.html) `.bndrun` file does not use the workspace, so it needs its own `-phases`:

	-standalone: \
		repo/index.xml; name=Main; tags=main, \
		eval/index.xml; name=Evaluation; tags=evaluation
	-phases: \
		resolve; tags='main,evaluation', \
		runtime; tags='main,evaluation'

## Resolving and running

The resolver uses the repositories of the `resolve` phase, also for the capabilities of the framework in `-runfw`. The files that are launched, and the entries on the `-runpath` while resolving, come from the repositories of the `runtime` phase. When `resolve` is restricted and `runtime` is not, a version range in `-runbundles` can therefore select another version than the resolver did. Define both phases with the same tags to avoid this.

## Bndtools

The **Repositories** view can show which repositories are used in each phase, see [Repositories View](/chapters/127-repositories-view.html#phases).
