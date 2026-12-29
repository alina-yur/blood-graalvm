# Blood Fractals

Mandelbrot and Burning Ship in your terminal. [Blood](https://github.com/anomalyco/blood) compiles each fractal to WebAssembly, and [GraalWasm](https://www.graalvm.org/webassembly/) lets the viewer switch between them while it runs.

![Red ink reveals Burning Ship over Mandelbrot](docs/ink-switch-preview.gif)

## Build and run

Use a current [GraalVM](https://www.graalvm.org/downloads/) with Native Image, Maven, [Blood 0.0.26](https://github.com/anomalyco/blood/releases/tag/v0.0.26), and a Wasm-capable Clang and linker. Set `JAVA_HOME` to your GraalVM installation.

```sh
mvn -Pnative package
./target/blood-fractals --demo
```

If your GraalVM release differs from the [POM default](pom.xml#L12), add `-Dgraalvm.version=VERSION` with its matching GraalWasm version.

The Apple Silicon executable loops between the fractals every three seconds in demo mode. For manual controls, run `./target/blood-fractals`. Press **Space** for a close-up, **Tab** to switch fractals with an ink reveal, **+ / −** to zoom, **arrows** to pan, **D** to toggle the demo, or **Q** to quit. iTerm2 displays the frames as inline images. [Burning Ship close-up](docs/burning-ship.png)

## Architecture

```mermaid
flowchart TB
    Blood["Blood fractal source"] -->|Blood compiler| Modules["mandelbrot.wasm · ship.wasm"]
    Modules -. Bundled as resources .-> Engine
    subgraph App["Executable built with GraalVM Native Image"]
        Viewer["Viewer"] -->|render_frame| Engine["GraalWasm"]
        Engine -->|Escape values from Wasm memory| Viewer
    end
    Terminal["Terminal"] -->|Keys via JLine| Viewer
    Viewer -->|Inline PNGs or ANSI half-blocks| Terminal
```

Each fractal render uses one `render_frame` call and one bulk memory read. [Build script](scripts/build-wasm.sh#L30-L38) · [Wasm calls](src/main/java/demo/blood/Fractals.java#L98-L122)

## Verify

```sh
./target/blood-fractals --verify
```

This calls a Blood export through GraalWasm and checks both rendered frames against reference checksums. Each fractal module is about 3 KB and has zero imports. [See the Wasm calls](src/main/java/demo/blood/Fractals.java#L69-L121)

## License

[Apache-2.0](LICENSE)
