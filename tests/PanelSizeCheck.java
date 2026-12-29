package exiles.timers;

public final class PanelSizeCheck {
    private static void expect(String what, int actual, int wanted) {
        if (actual != wanted) throw new AssertionError(what + ": " + actual + " differs from " + wanted);
    }
    public static void main(String[] args) {
        expect("steps of five", PanelSize.of(113), 115);
        expect("smallest", PanelSize.of(-40), 50);
        expect("largest", PanelSize.of(900), 200);
        expect("nothing saved", PanelSize.parse(null), 100);
        expect("damaged", PanelSize.parse("big"), 100);
        expect("saved", PanelSize.parse("150"), 150);
        expect("saved too large", PanelSize.parse("5000"), 200);

        // Dragging the corner twice as far from the fixed corner doubles the size, on either side.
        expect("double", PanelSize.dragged(100, 180, 30, 360, 60), 200);
        expect("half", PanelSize.dragged(100, 180, 30, 90, 15), 50);
        expect("not moved", PanelSize.dragged(120, 180, 30, 180, 30), 120);
        expect("to the top left", PanelSize.dragged(100, -100, -50, -150, -75), 150);
        expect("past the fixed corner", PanelSize.dragged(100, 100, 50, -80, -40), 50);
        expect("no distance", PanelSize.dragged(100, 0, 0, 50, 50), 100);

        // A panel never becomes larger than the screen.
        expect("fits", PanelSize.fit(200, 180, 29, 958, 520), 200);
        expect("too wide", PanelSize.fit(200, 300, 29, 427, 240), 142);
        expect("too tall", PanelSize.fit(200, 100, 200, 427, 240), 120);
        expect("rounds up", PanelSize.scaled(29, 105), 31);

        // It keeps its gap to the corner at every size.
        for (int size = 50; size <= 200; size += 5) {
            int width = PanelSize.scaled(180, size), height = PanelSize.scaled(89, size);
            var place = new TimerPlace("bottom-right", 8, 11);
            expect("right gap at " + size, 958 - place.left(width, 958) - width, 8);
            expect("bottom gap at " + size, 520 - place.top(height, 520) - height, 11);
        }
        var panel = new TimerHud.Panel(10, 20, 180, 89, 150);
        expect("width on screen", panel.width(), 270);
        expect("height on screen", panel.height(), 134);
        if (!panel.contains(279, 153) || panel.contains(280, 100)) throw new AssertionError("Wrong area to click");
        System.out.println("Panel size check passed.");
    }
}
