package exiles.pages;

/** Reference anchors verified against the official interactive map's pin layer. */
public final class MapProjectionCheck {
    private static void expect(double x, double y, double z, String value) {
        var actual = MapProjection.position(x, y, z);
        if (!actual.equals(value)) throw new AssertionError(actual + " differs from " + value);
    }
    public static void main(String[] args) {
        expect(21.5, 121, 320.5, "self:542307,520284");  // Wardenfall
        expect(290.5, 130, 937.5, "self:695223,581731"); // Lakeside Grotto
        expect(-42.5, 104, 227.5, "self:515210,518445"); // Sewer Rats
        expect(1500, 100, 0, "hide");
        expect(Double.NaN, 100, 0, "hide");
    }
}
