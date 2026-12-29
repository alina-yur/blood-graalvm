package demo.blood;

final class InkReveal {
    private static final long DURATION_NANOS = 940_000_000L;
    private static final int WINE = 0x170509;
    private static final int RED = 0xed3745;
    private static final int SPARK = 0xff9b78;

    private final int[] from;
    private final int[] to;
    private final byte[] arrival;
    private final int[] result;
    private final int[] reveal = new int[256];
    private final int[] shadow = new int[256];
    private final int[] rim = new int[256];
    private final int[] highlight = new int[256];
    private final long startedAt;

    InkReveal(int[] from, int[] to, int width, int height, double origin) {
        this.from = from;
        this.to = to;
        arrival = arrivalTimes(width, height, origin);
        result = new int[to.length];
        startedAt = System.nanoTime();
    }

    boolean done() {
        return System.nanoTime() - startedAt >= DURATION_NANOS;
    }

    int[] frame() {
        double time = (double) (System.nanoTime() - startedAt) / DURATION_NANOS;
        if (time >= 1.0) {
            return to;
        }
        double front = -42 + 339 * (0.83 * time + 0.17 * ease(time));
        for (int i = 0; i < 256; i++) {
            reveal[i] = (int) (256 * ease((front - i + 9) / 17));
            shadow[i] = edge(i, front + 5, 21, 166);
            rim[i] = edge(i, front - 3, 7.3, 183);
            highlight[i] = edge(i, front - 3, 2.1, 70);
        }
        for (int i = 0; i < result.length; i++) {
            int position = arrival[i] & 255;
            int color = blend(from[i], to[i], reveal[position]);
            color = blend(color, WINE, shadow[position]);
            color = blend(color, RED, rim[position]);
            result[i] = blend(color, SPARK, highlight[position]);
        }
        return result;
    }

    // The front follows a warped radial field. Precompute it once for the viewport.
    private static byte[] arrivalTimes(int width, int height, double origin) {
        float[] distances = new float[width * height];
        float min = Float.POSITIVE_INFINITY;
        float max = Float.NEGATIVE_INFINITY;
        for (int y = 0; y < height; y++) {
            double v = (y + 0.5) / height;
            for (int x = 0; x < width; x++) {
                double u = (x + 0.5) / width;
                double ax = u + 0.037 * Math.sin(17 * v + 7 * u) + 0.021 * Math.cos(28 * v - 12 * u);
                double ay = v + 0.048 * Math.sin(13 * u + 5 * v) + 0.020 * Math.cos(23 * u + 15 * v);
                double radius = Math.hypot((ax - origin) * 1.2, (ay - 0.54) * 0.94);
                double ripples = 0.022 * Math.sin(44 * u + 30 * v) * Math.cos(21 * v - 10 * u);
                double veins = 0.008 * Math.sin(81 * u + 24 * v + 1.7 * Math.sin(18 * v));
                float distance = (float) (radius + ripples + veins);
                distances[y * width + x] = distance;
                min = Math.min(min, distance);
                max = Math.max(max, distance);
            }
        }
        byte[] arrival = new byte[distances.length];
        float scale = 255 / (max - min);
        for (int i = 0; i < arrival.length; i++) {
            arrival[i] = (byte) Math.round((distances[i] - min) * scale);
        }
        return arrival;
    }

    private static double ease(double value) {
        double t = Math.clamp(value, 0.0, 1.0);
        return t * t * (3 - 2 * t);
    }

    private static int edge(int position, double front, double spread, int strength) {
        double distance = (position - front) / spread;
        return (int) (strength * Math.exp(-distance * distance));
    }

    private static int blend(int from, int to, int alpha) {
        int inverse = 256 - alpha;
        // Separate green so the channel products can carry into their own padding byte.
        int redBlue = (from & 0xff00ff) * inverse + (to & 0xff00ff) * alpha;
        int green = (from & 0x00ff00) * inverse + (to & 0x00ff00) * alpha;
        return ((redBlue >>> 8) & 0xff00ff) | ((green >>> 8) & 0x00ff00);
    }
}
