<p align="center">
  <img src="assets/logo.svg" alt="rethinkj" width="96">
</p>

# rethinkj UI

A native, GPU-rendered desktop UI framework for Java 25. It renders everything itself (text, layout, animations, and controls) using wgpu in SDL windows, and can also run headless without a window so automated tests and AI agents can drive your app with scripts and inspect screenshots and element trees.

Inspired by [rune](https://github.com/anomalyco/rune) for Rust.

![The Workbench example: a schema tree, a query editor with completions and a result grid](examples/src/test/resources/golden/workbench-completion.png)

## Status

Early preview (`0.1.0-SNAPSHOT` on Maven Central Snapshots). The API may still change before the first stable release. Targets desktop platforms: **Windows 11+** and **Linux** (x64) with **JDK 25**.

## Start a desktop app

Follow [Installation](https://ui.rethinkj.com/docs/get-started) for a complete Maven or Gradle project, including the native libraries for your platform. [The first app](https://ui.rethinkj.com/docs/get-started/first-app) walks through a [working Java example](examples/src/test/java/com/rethinkj/ui/examples/docs/Lights.java). Its state holds a single boolean. The view draws a lamp and a switch, and pressing the switch changes the state and rebuilds the view.

Choose the modules you need from the Maven group `com.rethinkj.ui`. Dependencies between modules are transitive.

| To build | Add |
| --- | --- |
| A custom view with layout, text, input, animation, rendering and windows | `rethinkj-ui-core` |
| A desktop UI with themed controls, forms, data grids, trees, tabs, menus and Markdown | `rethinkj-ui-kit` (includes core) |
| A code editor or diff view | `rethinkj-ui-editor` (includes kit) |
| Syntax highlighting | [Language modules](https://ui.rethinkj.com/docs/components/code-editor/languages) for SQL, JSON, Java or JavaScript and TypeScript |
| A canvas, routed diagram or Git history | `rethinkj-ui-diagram` (includes kit) |
| A time ruler, multitrack arrangement, automation or piano roll like [Studio](https://ui.rethinkj.com/docs/examples/studio) | `rethinkj-ui-timeline` (includes kit) |
| SVG images and icons | `rethinkj-ui-svg` (includes core) |

The Java code uses only `java.base` from the JDK. For a typical kit app, add `rethinkj-ui-fonts`, `rethinkj-ui-icons` and either `rethinkj-ui-natives-linux-x64` or `rethinkj-ui-natives-windows-x64` at runtime. On the classpath, run Java with `--enable-native-access=ALL-UNNAMED`. See [Platforms and native libraries](https://ui.rethinkj.com/docs/reference/platforms) for module-path flags and Linux requirements.

| | |
| --- | --- |
| ![The data grid with pending changes and a filter, light theme](examples/src/test/resources/golden/browser-light.png) | ![The Manual example showing a Markdown document](examples/src/test/resources/golden/manual-dark-1x-top.png) |

## Run the examples from source

Use JDK 25 and Maven 3.9+. The first build also needs a C/C++ toolchain, Rust and libclang. Follow [Build from source](https://ui.rethinkj.com/docs/get-started/from-source) for setup.

```sh
mvn verify
mvn -q -pl examples -am compile exec:exec
mvn -q -pl examples -am compile exec:exec -Dexample=Workbench
```

The default example is [LightSwitch](https://ui.rethinkj.com/docs/examples/light-switch). Choose another app from the [examples gallery](https://ui.rethinkj.com/docs/examples) with `-Dexample`.

## Test without a window

Run LightSwitch with its [input script](examples/src/test/resources/scripts/light-switch.txt) from the repository root. This uses the CPU renderer and needs no GPU or desktop session. Text still needs the native font libraries.

```sh
mvn -q -pl examples -am compile exec:exec -Dargs="--script examples/src/test/resources/scripts/light-switch.txt --out target/light-switch"
```

Open `target/light-switch/light-switch-on.png` to see the lit lamp. In `light-switch-on.tree.txt`, look for `role=switch`, `label="Lamp"` and `checked`. [Testing and agents](https://ui.rethinkj.com/docs/testing) shows how to script your own app and check its state.

## Documentation

Full documentation is at **[ui.rethinkj.com](https://ui.rethinkj.com)** (also available as Markdown for AI agents via [llms.txt](https://ui.rethinkj.com/llms.txt) and [llms-full.txt](https://ui.rethinkj.com/llms-full.txt)).

## Contributing

Pull requests are welcome; see [CONTRIBUTING.md](CONTRIBUTING.md). Report security problems as described in [SECURITY.md](SECURITY.md).

## License

MIT — see [LICENSE](LICENSE). Bundled fonts, icons, and native libraries include their own licenses in their modules.
