---
layout: bnd
title: -testpath REPO-SPEC ( ',' REPO-SPEC )
class: Project
summary: |
   The specified JARs from a repository are added to the remote JVM's classpath if the JVM is started in test mode in addition to the -runpath JARs.
parent: Instruction Reference
note: AUTO-GENERATED FILE - DO NOT EDIT. You can add manual content via same filename in ext folder. 
---

- Example: `-testpath=som.bundle.symbolicname;version=latest`

- Pattern: `.*`

<!-- Manual content from: ext/testpath.md --><br /><br />

The `-testpath` instruction specifies JARs from a repository that should be added to the remote JVM's classpath when the JVM is started in test mode. These JARs are included in addition to those specified by `-runpath` and are typically used to provide test dependencies, such as JUnit or other testing libraries.

This is useful for ensuring that all necessary test dependencies are available during test execution without including them in the main runtime classpath.

By default an entry can come from any repository. The `test` phase of the [-phases](phases.html) instruction restricts the repositories by their tags. If there is no `test` phase then the `build` phase is used.

An entry can also reference an Eclipse feature, which expands to the bundles of the feature, see [-buildpath](buildpath.html#eclipse-features).
