package demo.blood;

import java.io.IOException;
import java.util.EnumMap;
import org.graalvm.polyglot.Context;
import org.graalvm.polyglot.Source;
import org.graalvm.polyglot.Value;
import org.graalvm.polyglot.io.ByteSequence;

final class Fractals implements AutoCloseable {
    static final int MAX_WIDTH = 768;
    static final int MAX_HEIGHT = 512;
    private static final int BUFFER_BYTES = MAX_WIDTH * MAX_HEIGHT * Short.BYTES;

    enum Kind {
        MANDELBROT("Mandelbrot", "/wasm/mandelbrot.wasm",
                new View(-0.55, 0, 2.45), new View(-0.743643887037151, 0.13182590420533, 0.00015)),
        SHIP("Burning Ship", "/wasm/ship.wasm",
                new View(-0.55, -0.35, 2.60), new View(-1.755, -0.025, 0.088));

        final String label;
        final String resource;
        final View home;
        final View detail;

        Kind(String label, String resource, View home, View detail) {
            this.label = label;
            this.resource = resource;
            this.home = home;
            this.detail = detail;
        }
    }

    record View(double x, double y, double span) {
        View move(double dx, double dy) {
            return new View(x + dx * span, y + dy * span, span);
        }

        View zoom(double factor) {
            return new View(x, y, Math.clamp(span * factor, 1e-10, 24.0));
        }
    }

    private final Context context = Context.newBuilder("wasm").build();
    private final EnumMap<Kind, Module> modules = new EnumMap<>(Kind.class);

    String runtime() {
        var engine = context.getEngine();
        return engine.getImplementationName() + " / GraalWasm " + engine.getVersion();
    }

    void smoke() throws IOException {
        int result = load("/wasm/smoke.wasm").exports().getMember("add").execute(40, 2).asInt();
        if (result != 42) {
            throw new IllegalStateException("Blood add(40, 2) returned " + result);
        }
    }

    Module module(Kind kind) throws IOException {
        var module = modules.get(kind);
        if (module == null) {
            module = new Module(load(kind.resource));
            modules.put(kind, module);
        }
        return module;
    }

    private Loaded load(String resource) throws IOException {
        try (var input = Fractals.class.getResourceAsStream(resource)) {
            if (input == null) {
                throw new IOException("Missing embedded Wasm module " + resource);
            }
            byte[] bytes = input.readAllBytes();
            var source = Source.newBuilder("wasm", ByteSequence.create(bytes), resource).build();
            Value exports = context.eval(source).newInstance().getMember("exports");
            Value constructors = exports.getMember("__wasm_call_ctors");
            if (constructors != null) {
                constructors.executeVoid();
            }
            return new Loaded(exports, bytes.length);
        }
    }

    @Override
    public void close() {
        context.close();
    }

    private record Loaded(Value exports, int bytes) {}

    static final class Module {
        final int wasmBytes;
        private final int pointer;
        private final Value memory;
        private final Value render;
        private final byte[] pixels = new byte[BUFFER_BYTES];

        Module(Loaded loaded) {
            wasmBytes = loaded.bytes();
            memory = loaded.exports().getMember("memory");
            render = loaded.exports().getMember("render_frame");
            pointer = loaded.exports().getMember("blood_alloc").execute(BUFFER_BYTES, 16).asInt();
            if (pointer == 0) {
                throw new IllegalStateException("Blood could not allocate the frame buffer");
            }
        }

        byte[] frame(int width, int height, View view, int iterations) {
            if (width < 1 || height < 1 || width > MAX_WIDTH || height > MAX_HEIGHT) {
                throw new IllegalArgumentException("Unsupported frame dimensions");
            }
            int count = width * height;
            double step = view.span() / height;
            double left = view.x() - width * step / 2;
            double top = view.y() - height * step / 2;

            int written = render.execute(pointer, count, width, height, left, top, step, iterations).asInt();
            if (written != count) {
                throw new IllegalStateException("Blood returned " + written + " of " + count + " pixels");
            }
            memory.readBuffer(Integer.toUnsignedLong(pointer), pixels, 0, count * Short.BYTES);
            return pixels;
        }
    }
}
