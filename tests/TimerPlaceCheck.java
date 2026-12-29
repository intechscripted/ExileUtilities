package exiles.timers;

import java.util.Objects;

public final class TimerPlaceCheck {
    private static void expect(Object actual, Object wanted) {
        if (!Objects.equals(actual, wanted)) throw new AssertionError(actual + " differs from " + wanted);
    }
    public static void main(String[] args) {
        // A 180 by 29 panel on a 958 by 520 screen returns to where it was dropped, in every corner.
        for (int left : new int[]{0, 37, 300, 500, 778}) for (int top : new int[]{0, 41, 200, 300, 491}) {
            var place = TimerPlace.of(left, top, 180, 29, 958, 520);
            expect(place.left(180, 958), left);
            expect(place.top(29, 520), top);
            expect(TimerPlace.parse(place.corner(), place.save()), place);
        }
        // It keeps its distance from the nearest corner when the screen or the panel changes size.
        var place = TimerPlace.of(770, 480, 180, 29, 958, 520);
        expect(place, new TimerPlace("bottom-right", 8, 11));
        expect(place.left(180, 640), 452);
        expect(place.top(44, 360), 305);
        // It stays on screens that are too small for it.
        expect(new TimerPlace("top-left", 600, 400).left(180, 427), 247);
        expect(new TimerPlace("bottom-right", 600, 400).top(29, 240), 0);
        expect(new TimerPlace("top-left", 5, 5).left(500, 427), 0);
        expect(TimerPlace.snap(-20, 180, 958), 4);
        expect(TimerPlace.snap(100, 180, 958), 100);
        expect(TimerPlace.snap(900, 180, 958), 774);
        for (String bad : new String[]{null, "", "5", "5,", "-1,5", "a,b", "1,2,3"}) expect(TimerPlace.parse("top-left", bad), null);
        System.out.println("Timer place check passed.");
    }
}
