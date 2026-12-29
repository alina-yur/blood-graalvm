package demo.blood;

import java.io.IOException;
import java.util.Arrays;
import java.util.Locale;
import java.util.zip.CRC32;

public final class Main {
    private Main() {}

    public static void main(String[] args) throws IOException {
        boolean verify = args.length == 1 && args[0].equals("--verify");
        boolean demo = args.length == 1 && args[0].equals("--demo");
        if (args.length != 0 && !verify && !demo) {
            System.err.println("Usage: blood-fractals [--demo | --verify]");
            System.exit(2);
        }
        try (var fractals = new Fractals()) {
            if (verify) {
                verify(fractals);
            } else {
                new Viewer(fractals).run(demo);
            }
        }
    }

    private static void verify(Fractals fractals) throws IOException {
        fractals.smoke();
        System.out.println(fractals.runtime());
        System.out.println("Blood smoke: add(40, 2) = 42");

        int width = 160;
        int height = 88;
        int iterations = 220;
        for (var kind : Fractals.Kind.values()) {
            long start = System.nanoTime();
            var module = fractals.module(kind);
            byte[] frame = module.frame(width, height, kind.home, iterations);
            long first = System.nanoTime() - start;
            var crc = new CRC32();
            crc.update(frame, 0, width * height * Short.BYTES);

            long expectedCrc = switch (kind) {
                case MANDELBROT -> 0x18292e67L;
                case SHIP -> 0x00c2d650L;
            };
            if (crc.getValue() != expectedCrc
                    || sample(module, 0, 0) != 0
                    || sample(module, 3, 0) != 29) {
                throw new IllegalStateException("Unexpected pixels from " + kind.label
                        + " (CRC32 %08x)".formatted(crc.getValue()));
            }

            for (int i = 0; i < 40; i++) {
                module.frame(width, height, kind.home, iterations);
            }
            long[] samples = new long[50];
            for (int i = 0; i < samples.length; i++) {
                start = System.nanoTime();
                module.frame(width, height, kind.home, iterations);
                samples[i] = System.nanoTime() - start;
            }
            Arrays.sort(samples);
            double median = (samples[24] + samples[25]) / 2e6;
            double p95 = samples[47] / 1e6;
            System.out.printf(Locale.ROOT,
                    "%s: %,d bytes | %d×%d @ %d | CRC32 %08x | first %.2f ms | warm median %.2f ms, p95 %.2f ms%n",
                    kind.label, module.wasmBytes, width, height, iterations, crc.getValue(), first / 1e6, median, p95);
        }
    }

    private static int sample(Fractals.Module module, double x, double y) {
        byte[] pixel = module.frame(1, 1, new Fractals.View(x, y, 1), 220);
        return (pixel[0] & 255) | (pixel[1] & 255) << 8;
    }
}
