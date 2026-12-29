package demo.blood;

import java.io.IOException;
import java.util.EnumMap;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;
import org.jline.keymap.BindingReader;
import org.jline.keymap.KeyMap;
import org.jline.terminal.Size;
import org.jline.terminal.Terminal;
import org.jline.terminal.TerminalBuilder;
import org.jline.utils.NonBlockingReader;

final class Viewer {
    private static final String ESC = "\033[";
    private static final String RESET = ESC + "0m";
    private static final String MUTED = ESC + "38;2;177;134;140m";
    private static final String BRIGHT = ESC + "38;2;255;100;116m";
    private static final int SAMPLES_PER_AXIS = 2;
    private static final int[] PALETTE = palette();

    private enum Key { UP, DOWN, LEFT, RIGHT, IN, OUT, SWITCH, DETAIL, RESET, DEMO, QUIT, OTHER }

    private record Layout(int width, int height, int sampleWidth, int sampleHeight,
                          int pixelWidth, int pixelHeight, int left, int top) {}

    private record Frame(int[] colors, double zoom, int iterations) {}

    private final Fractals fractals;
    private final boolean inlineImages = "iTerm.app".equals(System.getenv("TERM_PROGRAM"))
            && System.getenv("TMUX") == null;
    private final EnumMap<Fractals.Kind, Fractals.View> views = new EnumMap<>(Fractals.Kind.class);
    private Fractals.Kind kind = Fractals.Kind.MANDELBROT;

    Viewer(Fractals fractals) {
        this.fractals = fractals;
        for (var mode : Fractals.Kind.values()) {
            views.put(mode, mode.home);
        }
    }

    void run(boolean startDemo) throws IOException {
        try (var terminal = TerminalBuilder.builder().system(true).dumb(false).provider("jni").build()) {
            var stop = new AtomicBoolean();
            terminal.handle(Terminal.Signal.INT, signal -> stop.set(true));
            var saved = terminal.enterRawMode();
            var writer = terminal.writer();
            try {
                writer.print(ESC + "?1049h" + ESC + "?25l" + ESC + "2J"
                        + BRIGHT + "Loading Blood fractals…" + RESET);
                terminal.flush();
                loop(terminal, stop, startDemo);
            } finally {
                writer.print(RESET + ESC + "?25h" + ESC + "?1049l");
                terminal.flush();
                terminal.setAttributes(saved);
            }
        }
    }

    private void loop(Terminal terminal, AtomicBoolean stop, boolean startDemo) throws IOException {
        var reader = new BindingReader(terminal.reader());
        var keys = keyMap();
        Demo demo = startDemo ? new Demo(System.nanoTime()) : null;
        String caption = "";
        Size previousSize = null;
        Layout layout = null;
        Frame frame = null;
        int[] visible = null;
        InkReveal ink = null;
        boolean switchPending = false;
        boolean dirty = true;
        while (!stop.get()) {
            if (demo != null) {
                var shot = demo.at(System.nanoTime());
                kind = shot.kind();
                var previousView = views.put(kind, shot.view());
                dirty = dirty || !shot.view().equals(previousView) || !shot.caption().equals(caption);
                caption = shot.caption();
            }
            Size size = terminal.getSize();
            boolean resized = !size.equals(previousSize);
            if (resized) {
                layout = layout(size);
                visible = null;
                ink = null;
                dirty = true;
                previousSize = size;
            }

            if (dirty || ink != null) {
                if (layout == null) {
                    terminal.writer().print(ESC + "2J" + ESC + "H" + "Enlarge the terminal · q quits");
                } else {
                    if (dirty) {
                        frame = render(layout);
                        ink = switchPending && visible != null
                                ? new InkReveal(visible, frame.colors(), layout.pixelWidth(), layout.pixelHeight(),
                                        kind == Fractals.Kind.SHIP ? 0.36 : 0.70)
                                : null;
                    }
                    if (ink != null && ink.done()) {
                        ink = null;
                    }
                    visible = ink == null ? frame.colors() : ink.frame();
                    terminal.writer().print(paint(size, layout, frame, visible, caption, resized));
                }
                terminal.flush();
                switchPending = false;
                dirty = false;
            }

            int next = terminal.reader().peek(demo == null && ink == null ? 100 : 25);
            if (next == NonBlockingReader.READ_EXPIRED) {
                continue;
            }
            if (next < 0) {
                break;
            }
            Key key = reader.readBinding(keys);
            if (key == null || key == Key.QUIT) {
                break;
            }
            if (key == Key.DEMO) {
                demo = demo == null ? new Demo(System.nanoTime()) : null;
                caption = "";
                dirty = true;
            } else if (key != Key.OTHER) {
                demo = null;
                caption = "";
                switchPending = key == Key.SWITCH;
                dirty = handle(key);
            }
        }
    }

    private boolean handle(Key key) {
        var view = views.get(kind);
        switch (key) {
            case UP -> views.put(kind, view.move(0, -0.12));
            case DOWN -> views.put(kind, view.move(0, 0.12));
            case LEFT -> views.put(kind, view.move(-0.12, 0));
            case RIGHT -> views.put(kind, view.move(0.12, 0));
            case IN -> views.put(kind, view.zoom(0.72));
            case OUT -> views.put(kind, view.zoom(1 / 0.72));
            case RESET -> views.put(kind, kind.home);
            case DETAIL -> views.put(kind, kind.detail);
            case SWITCH -> kind = kind == Fractals.Kind.MANDELBROT ? Fractals.Kind.SHIP : Fractals.Kind.MANDELBROT;
            default -> { return false; }
        }
        return true;
    }

    private Layout layout(Size size) {
        int columns = size.getColumns();
        int rows = size.getRows();
        if (columns < 28 || rows < 7) {
            return null;
        }
        int width = Math.min(columns - 2, 240);
        int height = Math.min(rows - 4, 80) * 2;
        double scale = inlineImages
                ? Math.min(8, Math.min((double) Fractals.MAX_WIDTH / width, (double) Fractals.MAX_HEIGHT / height))
                : SAMPLES_PER_AXIS;
        int sampleWidth = (int) (width * scale);
        int sampleHeight = (int) (height * scale);
        int left = 1 + (columns - width) / 2;
        int top = 3 + (rows - 4 - height / 2) / 2;
        return new Layout(width, height, sampleWidth, sampleHeight,
                inlineImages ? sampleWidth : width, inlineImages ? sampleHeight : height, left, top);
    }

    private Frame render(Layout layout) throws IOException {
        var view = views.get(kind);
        double zoom = kind.home.span() / view.span();
        int iterations = (int) Math.clamp(220 + 46 * Math.log(Math.max(1.0, zoom)), 220, 900);
        byte[] pixels = fractals.module(kind).frame(layout.sampleWidth(), layout.sampleHeight(), view, iterations);
        int[] colors = new int[layout.pixelWidth() * layout.pixelHeight()];
        if (inlineImages) {
            for (int i = 0; i < colors.length; i++) {
                colors[i] = colorAt(pixels, i * Short.BYTES);
            }
        } else {
            int stride = layout.sampleWidth() * Short.BYTES;
            for (int y = 0; y < layout.height(); y++) {
                for (int x = 0; x < layout.width(); x++) {
                    int offset = (y * stride + x * Short.BYTES) * SAMPLES_PER_AXIS;
                    colors[y * layout.width() + x] = averagedColor(pixels, offset, stride);
                }
            }
        }
        return new Frame(colors, zoom, iterations);
    }

    private String paint(Size size, Layout layout, Frame frame, int[] colors, String caption, boolean resized)
            throws IOException {
        int columns = size.getColumns();
        var out = new StringBuilder(layout.width() * layout.height() * 16);
        if (inlineImages) {
            // Keep the previous frame visible while the terminal receives the new PNG.
            out.append(ESC).append("?2026h");
        }
        if (resized) {
            out.append(ESC).append("2J");
        }
        out.append(ESC).append("1;2H").append(BRIGHT).append(kind.label);
        out.append(MUTED).append("  /  ").append(fit("Blood → Wasm → GraalWasm", columns - kind.label.length() - 7));
        out.append(RESET).append(ESC).append("K");
        String status = caption.isEmpty()
                ? String.format(Locale.ROOT, "%.2f×   %d × %d   %d iterations", frame.zoom(),
                        layout.pixelWidth(), layout.pixelHeight(), frame.iterations())
                : caption;
        out.append(ESC).append("2;2H").append(MUTED).append(fit(status, columns - 2)).append(RESET).append(ESC).append("K");

        if (inlineImages) {
            out.append(ESC).append(layout.top()).append(';').append(layout.left()).append('H');
            TerminalImage.append(out, layout.width(), layout.height() / 2,
                    layout.pixelWidth(), layout.pixelHeight(), colors);
        } else {
            appendBlocks(out, colors, layout);
        }

        String controls = columns >= 76
                ? "D demo   Tab switch   Space detail   +/− zoom   Arrows pan   R reset   Q quit"
                : "D demo   Tab switch   +/− zoom   Q quit";
        out.append(ESC).append(size.getRows() - 1).append(";2H").append(MUTED)
                .append(fit(controls, columns - 2)).append(RESET).append(ESC).append("K");
        if (inlineImages) {
            out.append(ESC).append("?2026l");
        }
        return out.toString();
    }

    private static void appendBlocks(StringBuilder out, int[] colors, Layout layout) {
        int width = layout.width();
        for (int y = 0; y < layout.height(); y += 2) {
            out.append(ESC).append(layout.top() + y / 2).append(';').append(layout.left()).append('H');
            int oldUpper = -1;
            int oldLower = -1;
            for (int x = 0; x < width; x++) {
                int upper = colors[y * width + x];
                int lower = colors[(y + 1) * width + x];
                if (upper != oldUpper) {
                    ansiColor(out, 38, upper);
                    oldUpper = upper;
                }
                if (lower != oldLower) {
                    ansiColor(out, 48, lower);
                    oldLower = lower;
                }
                out.append('▀');
            }
            out.append(RESET);
        }
    }

    private static KeyMap<Key> keyMap() {
        var keys = new KeyMap<Key>();
        keys.setNomatch(Key.OTHER);
        keys.bind(Key.UP, ESC + "A", "\033OA");
        keys.bind(Key.DOWN, ESC + "B", "\033OB");
        keys.bind(Key.RIGHT, ESC + "C", "\033OC");
        keys.bind(Key.LEFT, ESC + "D", "\033OD");
        keys.bind(Key.IN, "+", "=");
        keys.bind(Key.OUT, "-", "_");
        keys.bind(Key.SWITCH, "\t");
        keys.bind(Key.DETAIL, " ");
        keys.bind(Key.RESET, "r", "R");
        keys.bind(Key.DEMO, "d", "D");
        keys.bind(Key.QUIT, "q", "Q", "\003", "\004");
        return keys;
    }

    private static int colorAt(byte[] pixels, int offset) {
        return PALETTE[(pixels[offset] & 255) | (pixels[offset + 1] & 255) << 8];
    }

    private static int averagedColor(byte[] pixels, int offset, int stride) {
        int a = colorAt(pixels, offset);
        int b = colorAt(pixels, offset + Short.BYTES);
        int c = colorAt(pixels, offset + stride);
        int d = colorAt(pixels, offset + stride + Short.BYTES);
        int red = ((a >> 16) + (b >> 16) + (c >> 16) + (d >> 16) + 2) / 4;
        int green = (((a >> 8) & 255) + ((b >> 8) & 255) + ((c >> 8) & 255) + ((d >> 8) & 255) + 2) / 4;
        int blue = ((a & 255) + (b & 255) + (c & 255) + (d & 255) + 2) / 4;
        return red << 16 | green << 8 | blue;
    }

    private static void ansiColor(StringBuilder out, int channel, int rgb) {
        out.append(ESC).append(channel).append(";2;").append(rgb >> 16).append(';')
                .append((rgb >> 8) & 255).append(';').append(rgb & 255).append('m');
    }

    private static int[] palette() {
        int[] colors = new int[1 << 16];
        int[] stops = {0x090307, 0x230713, 0x500b20, 0x9b1226, 0xe52c3f, 0xff624e, 0xffc4a8};
        colors[0] = stops[0];
        for (int i = 1; i < colors.length; i++) {
            double step = Math.log1p((i - 1) / 64.0);
            double ripples = 0.5 - 0.5 * Math.cos((step - 1.8) * 4.2);
            double shade = Math.min(5.999, step * 0.74 + ripples * Math.min(1.35, step * 0.40));
            int index = (int) shade;
            double mix = shade - index;
            int rgb = 0;
            for (int shift = 16; shift >= 0; shift -= 8) {
                int a = (stops[index] >> shift) & 255;
                int b = (stops[index + 1] >> shift) & 255;
                rgb |= (int) Math.round(a + (b - a) * mix) << shift;
            }
            colors[i] = rgb;
        }
        return colors;
    }

    private static String fit(String text, int width) {
        return text.substring(0, Math.min(text.length(), width));
    }
}
