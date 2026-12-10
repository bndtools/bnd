---
layout: bnd
title: -runshutdownhook TRUE | FALSE
class: Project
summary: |
   Stop framework from a JVM shutdown hook
parent: Instruction Reference
note: AUTO-GENERATED FILE - DO NOT EDIT. You can add manual content via same filename in ext folder. 
---

- Example: `-runshutdownhook: true; timeout=30000`

- Values: `true,false`

- Pattern: `true|false|TRUE|FALSE`

### Directives 

- `timeout` Maximum time in milliseconds to wait for the framework to stop.
  - Example: `timeout=30000`

  - Pattern: `\d+`

<!-- Manual content from: ext/runshutdownhook.md --><br /><br />

# -runshutdownhook

The `-runshutdownhook` instruction makes the launcher stop the framework when the JVM is shutting down (for example Ctrl-C or SIGTERM).

```
-runshutdownhook: true; timeout=30000
```

By default this instruction is `false`.

## Attributes

- `timeout` – Maximum time in milliseconds to wait for the framework to stop. Default is `10000`.

When enabled, this is passed to the launcher as:

- `launch.shutdown.hook`
- `launch.shutdown.hook.timeout`

So exported executable jars can also be configured at startup, for example:

```
java -Dlaunch.shutdown.hook=true -Dlaunch.shutdown.hook.timeout=30000 -jar app.jar
```

## Terminate button in Bndtools

In Eclipse with Bndtools, the *Terminate* button of a launch (Run and Debug mode) first asks the launched JVM to shut down normally (SIGTERM). With `-runshutdownhook: true` this stops the framework, so `@Deactivate` methods and bundle activators are called, as with `stop 0` in the console, and the shutdown output stays visible in the Console. This also works when a thread or stack frame is selected in the Debug view.

Without `-runshutdownhook: true` the JVM is stopped immediately and the framework is *not* stopped.

If the process has not exited after the time configured in *Preferences > Bndtools > Launching > Seconds to wait for a graceful shutdown when terminating* (default 10 seconds), it is killed. Choose a value at least as high as the `timeout` of this instruction. On platforms without support for a normal termination (Windows), the process is killed right away.

To get the default Eclipse behavior instead, disable *Preferences > Bndtools > Launching > Terminate launches gracefully*. This applies to launches started afterwards.
