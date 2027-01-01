package exiles.map;

/** Regression checks for a stationary terrain model while the view changes continuously. */
public final class MapStabilityCheck {
    private static void expect(boolean pass, String message) {
        if (!pass) throw new AssertionError(message);
    }
    private static void near(double actual, double expected, double epsilon, String message) {
        expect(Math.abs(actual - expected) <= epsilon, message + ": expected " + expected + ", got " + actual);
    }

    private static void leafOpacity() {
        // The fade uses pixels per block normalized to a 1080p window, not GUI scale, and can be disabled.
        for (int height : new int[]{480, 720, 1080, 1440, 2160}) {
            double conversion = height / 1080.0;
            near(MapScreen.leafOpacity(true, 2.8 * conversion, height), 1, 1e-6, "Leaves must start solid");
            near(MapScreen.leafOpacity(true, 4.15 * conversion, height), 0.58, 1e-6, "Leaves should be half faded in the transition");
            near(MapScreen.leafOpacity(true, 5.5 * conversion, height), 0.16, 1e-6, "Leaves must stay visible at maximum fade");
            float last = 1;
            double lastValue = 0;
            for (int sample = 0; sample <= 6000; sample++) {
                double scale = conversion * sample / 1000.0;
                float value = MapScreen.leafOpacity(true, scale, height);
                expect(Float.isFinite(value) && value >= 0.159999f && value <= 1, "Opacity is finite and in bounds");
                expect(value <= last + 1e-6, "Zooming in cannot make leaves reappear at " + scale);
                expect(Math.abs(value - last) < 0.001, "Opacity must not jump at " + scale + " : " + last + " -> " + value);
                near(MapScreen.leafOpacity(false, scale, height), 1, 1e-6, "With fade off, leaves are always visible");
                if (sample > 0) near(MapScreen.leafOpacity(true, lastValue, height), last, 1e-7, "Zoom back restores the same alpha");
                last = value;
                lastValue = scale;
            }
        }
        // Right at the old discrete switch boundary, tiny forward/backward wheel motion should not visibly change foliage.
        for (double boundary : new double[]{2.8, 2.8 + 2.7 / 32.0, 4.15, 5.5}) {
            float a = MapScreen.leafOpacity(true, boundary - 1e-5, 1080);
            float b = MapScreen.leafOpacity(true, boundary + 1e-5, 1080);
            expect(Math.abs(a - b) < 1e-5, "No threshold flicker at " + boundary);
        }
    }

    private static void camera() {
        // A terrain point is projected from one immutable set of 3D coordinates throughout rotation/zoom.
        double wx = 140.25, wy = 112.0, wz = -42.75;
        for (int turn = 0; turn <= 720; turn++) {
            double yaw = -Math.PI + turn * Math.PI / 360.0;
            for (double scale : new double[]{0.28, 0.6, 1.09999, 1.10001, 1.89999, 1.90001, 2.8, 4.15, 5.5, 12, 24}) {
                var view = new View(100, -20, scale, yaw, View.TILTED, 90, 1920, 1080);
                var ground = view.ground(view.left(wx, wz), view.top(wx, wy, wz), wy);
                near(ground[0], wx, 1e-7, "Rotated world point X");
                near(ground[1], wz, 1e-7, "Rotated world point Z");
                // A full revolution must produce an identical projection, not a new surface.
                var complete = view.turned(yaw + 2 * Math.PI, view.tilt());
                near(complete.left(wx, wz), view.left(wx, wz), 1e-6, "360-degree world X");
                near(complete.top(wx, wy, wz), view.top(wx, wy, wz), 1e-6, "360-degree world Y");
                // Zoom around a specific anchor on the ground, then return to the original scale.
                var zoomed = view.zoomed(scale * 1.01, 1342.17, 599.25).zoomed(scale, 1342.17, 599.25);
                near(zoomed.x(), view.x(), 1e-7, "Round-trip zoom centre X");
                near(zoomed.z(), view.z(), 1e-7, "Round-trip zoom centre Z");
            }
        }
    }

    private static void angleWrap() {
        // Drag the map over either end of the angle interval; never spin by 2π to get to a nearby heading.
        double from = Math.PI - .04, to = -Math.PI + .04;
        double half = MapScreen.nearAngle(from, to, .5, .0002);
        near(Math.abs(half), Math.PI, 1e-9, "Angle midpoint crosses the seam, not zero");
        for (int i=0; i<20; i++) {
            double next = MapScreen.nearAngle(from,to,.5,.0002);
            expect(Math.abs(Math.IEEEremainder(next-from,2*Math.PI)) < .041, "Shortest move step must never cross the long arc");
            from=next;
        }
        near(from,to,1e-9,"Approaching a wrapped target eventually settles exactly");
        near(Math.abs(MapScreen.nearAngle(-Math.PI+.04,Math.PI-.04,.5,.0002)),Math.PI,1e-9,"Reverse seam is smooth too");
    }

    private static void detail() {
        // The hysteresis band must hold either existing representation on both sides of every boundary.
        int[] modes = {0, 1, 2, 4, 8};
        double[] regular = {1.9, 1.1, 0.6, 0.28};
        double[] simple = {9, 2.8, 1.1, 0.5};
        for (boolean lowQuality : new boolean[]{false, true}) {
            double[] boundaries = lowQuality ? simple : regular;
            for (int i = 0; i < boundaries.length; i++) {
                double boundary = boundaries[i];
                int finer = modes[i], coarser = modes[i + 1];
                // Micro zoom changes inside the hysteresis band cannot alternate mesh geometry.
                for (int n = 0; n < 1000; n++) {
                    double scale = boundary * (n % 2 == 0 ? 1.04 : 0.96);
                    expect(Relief.stableStep(scale, lowQuality, false, 0, finer) == finer, "Finer mesh stays until below hysteresis: " + boundary);
                    expect(Relief.stableStep(scale, lowQuality, false, 0, coarser) == coarser, "Coarser mesh stays until above hysteresis: " + boundary);
                }
                expect(Relief.stableStep(boundary * 0.84, lowQuality, false, 0, finer) == coarser, "Zoom out selects next LOD at sustained change " + boundary);
                expect(Relief.stableStep(boundary * 1.16, lowQuality, false, 0, coarser) == finer, "Zoom in selects next LOD at sustained change " + boundary);
            }
        }
        // The leaves remain in their own layer even as their visibility goes through exactly 1.0.
        expect(Relief.stableStep(1.7, false, true, 0, 3) == 3, "Normal map uses the separated-leaf mesh even before fading starts");
        expect(Relief.stableStep(4.2, true, true, 0, 3) == 3, "Simple map does not switch topology at a leaf-opacity boundary");
        for (boolean lowQuality : new boolean[]{false,true}) {
            for (double scale : new double[]{0.2,0.28,0.6,1.1,1.9,2.8,4.15,6,9,24}) {
                for (int previous : new int[]{-1,0,3,1,2,4,8}) {
                    expect(Relief.stableStep(scale, lowQuality, true, 2, previous) ==
                            Relief.stableStep(scale, lowQuality, true, 0, previous),
                            "Runtime frame pacing must not switch geometry detail at " + scale);
                }
            }
        }
        expect(Relief.veilStep(0) && Relief.veilStep(3) && !Relief.veilStep(1) && !Relief.veilStep(8), "A fixed leaf pipeline for each mesh format");
        // While workers prepare more detailed geometry, an entire existing render remains visible.
        expect(Relief.completeStep(0, 8, s -> s == 8) == 8, "Zoom must keep the complete fallback");
        expect(Relief.completeStep(0, 8, s -> s == 0 || s == 8) == 0, "Switch only when requested mesh is completely uploaded");
        expect(Relief.completeStep(0, 8, s -> s == 2 || s == 8) == 8, "Do not replace complete geometry with other intermediate LODs");
        expect(Relief.completeStep(4, 0, s -> s == 2 || s == 8) == 8, "Use the nearest complete mesh when the previous one is unavailable");
        expect(Relief.completeStep(0, 8, s -> false) == -1, "Never draw a partial mesh with holes");
        // Motion can demote when outer parts of a mesh are not ready, but cannot flap back until idle.
        expect(Relief.movingStep(0,3,s -> true) == 3, "During motion do not promote to a finer level");
        expect(Relief.movingStep(0,0,s -> s==3 || s==8) == 3, "If current view loses coverage, use complete nearest coarser mesh");
        expect(Relief.movingStep(0,3,s -> s==0 || s==8) == 8, "Do not promote to finer even when current mesh becomes incomplete");
        expect(Relief.movingStep(2,0,s -> true) == 2, "A sustained outward zoom may select its requested coarser level");
        expect(Relief.movingStep(0,-1,s -> s==8)==8, "Initial motion can show complete baseline");
        int shown=0;
        for(int sample=0;sample<3000;sample++){
            boolean ready=sample%2==0;
            shown=Relief.movingStep(0,shown,s -> (s==0 && ready) || s==3 || s==8);
            if(sample>=1) expect(shown==3, "Fine strips arriving mid-zoom cannot promote/demote each frame");
        }
        expect(Relief.completeStep(0,shown,s -> true)==0, "A finished camera may restore the fully ready detail");
    }

    public static void main(String[] args) {
        leafOpacity();
        camera();
        angleWrap();
        detail();
        System.out.println("PASS continuous static-map projection and leaf opacity");
    }
}





