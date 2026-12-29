package demo.blood;

record Demo(long startedAt) {
    private static final double SCENE_SECONDS = 3;

    Shot at(long now) {
        double elapsed = (now - startedAt) / 1e9 % (2 * SCENE_SECONDS);
        if (elapsed < SCENE_SECONDS) {
            return shot(Fractals.Kind.MANDELBROT, elapsed, "DEMO 1/2  ·  mandelbrot.wasm");
        }
        return shot(Fractals.Kind.SHIP, elapsed - SCENE_SECONDS, "DEMO 2/2  ·  Switched to ship.wasm");
    }

    private static Shot shot(Fractals.Kind kind, double elapsed, String caption) {
        double time = Math.clamp((elapsed - 0.40) / 1.85, 0.0, 1.0);
        double ease = time * time * (3 - 2 * time);
        var start = kind.home;
        var end = kind.detail;
        double span = start.span() * Math.pow(end.span() / start.span(), ease);
        double travel = (start.span() - span) / (start.span() - end.span());
        var view = new Fractals.View(
                start.x() + (end.x() - start.x()) * travel,
                start.y() + (end.y() - start.y()) * travel,
                span);
        return new Shot(kind, view, caption);
    }

    record Shot(Fractals.Kind kind, Fractals.View view, String caption) {}
}
