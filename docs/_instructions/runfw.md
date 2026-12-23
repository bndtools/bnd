---
layout: bnd
title: -runfw REPO-ENTRY
class: Launcher
summary: |
   Specify the framework JAR's entry in a repository.
parent: Instruction Reference
note: AUTO-GENERATED FILE - DO NOT EDIT. You can add manual content via same filename in ext folder. 
---

- Example: `-runfw: org.eclipse.osgi; version=3.10`

- Pattern: `.*`

<!-- Manual content from: ext/runfw.md --><br /><br />

The `-runfw` instruction sets the framework to use. This framework will be added to the `-runpath`. Any exported packages or capabilities listed in the manifest of the framework are automatically added to the system capabilities.

For example:

	-runfw: org.eclipse.osgi; version=3.10

By default the framework can come from any repository. The `runtime` phase of the [-phases](phases.html) instruction restricts the repositories by their tags. The resolver uses the `resolve` phase to find the capabilities of the framework.

**Note** – Do not use `runframework`, this instruction is deprecated and had very different intent and syntax.
