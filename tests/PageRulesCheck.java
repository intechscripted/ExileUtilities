package exiles.pagehost;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;

/** What the embedded browser may open and pass on. */
public final class PageRulesCheck {
    private static void expect(Object actual, Object wanted, String what) {
        if (!java.util.Objects.equals(actual, wanted)) throw new AssertionError(what + ": " + actual + " instead of " + wanted);
    }
    private static String waypoint(String text) {
        return PageRules.waypoint(PageRules.WAYPOINT + URLEncoder.encode(text, StandardCharsets.UTF_8).replace("+", "%20"));
    }
    public static void main(String[] args) {
        for (String good : new String[]{"https://minebounds.com/worldmap", "https://minebounds.com/worldmap/", "https://minebounds.com/worldmap?x=1#pin",
                "https://www.minebounds.com/wiki", "https://minebounds.com/wiki/items/heavy_bow", "https://minebounds.com/wiki/items#eu-item=a&model=b"})
            expect(PageRules.allowed(good), true, good);
        for (String bad : new String[]{"", "about:blank", "http://minebounds.com/wiki", "https://minebounds.com", "https://minebounds.com/", "https://minebounds.com/shop",
                "https://minebounds.com/login", "https://minebounds.com/wikipedia", "https://minebounds.com/worldmap2", "https://minebounds.com/shop?/wiki/", "https://minebounds.com/shop#/wiki/",
                "https://minebounds.com/wiki/../shop", "https://minebounds.com/wiki\\..\\shop", "https://minebounds.com.example.org/wiki", "https://minebounds.com@example.org/wiki",
                "https://user@minebounds.com/wiki", "https://minebounds.com:8443/wiki", "https://example.org/wiki", "https://evil.minebounds.com/wiki",
                "javascript:alert(1)//https://minebounds.com/wiki", "file:///C:/wiki", "data:text/html,https://minebounds.com/wiki"})
            expect(PageRules.allowed(bad), false, bad);
        expect(PageRules.mapPage("https://minebounds.com/wiki"), false, "the wiki is not the map");
        expect(PageRules.wikiPage("https://minebounds.com/worldmap"), false, "the map is not the wiki");

        for (String good : new String[]{"worldmap", "wiki", "wiki/events", "wiki/items/heavy_bow", "wiki/items#eu-item=Heavy+Bow&model=nexo%3Aheavy_bow", "wiki/mobs/sewer-rat", "wiki/basilisk"})
            expect(PageRules.start(good), true, good);
        for (String bad : new String[]{"", "shop", "wiki/items/../shop", "worldmap\n", "wiki/items/a?b", "https://example.org", "wiki/mobs/A", "wiki/items/" + "a".repeat(4096)})
            expect(PageRules.start(bad), false, bad);

        for (String good : new String[]{"hide", "self:0,0", "self:500000,1000000"}) expect(PageRules.location(good), true, good);
        for (String bad : new String[]{"", "self:", "self:1", "self:1,2,3", "self:-1,2", "self:1000001,2", "self:01,2", "self:1,2 ", "back:yes"}) expect(PageRules.location(bad), false, bad);

        expect(waypoint("290\t130\t937\tLakeside Grotto"), "290\t130\t937\tLakeside Grotto", "waypoint");
        expect(waypoint("-5\t-60\t0\tA+B & 100% Ä"), "-5\t-60\t0\tA+B & 100% Ä", "waypoint with signs");
        for (String bad : new String[]{"", "1\t2\t3", "1\t2\t3\t", "1\t2\t3\tA\tB", "1\t2\t3\t A", "1\t2\t3\tA\u00A0", "1\t5000\t3\tA", "30000001\t2\t3\tA", "1.5\t2\t3\tA", "+1\t2\t3\tA",
                "1\t2\t3\tA\nB", "1\t2\t3\tA\u202EB", "1\t2\t3\tA\u2028B", "1\t2\t3\t" + "a".repeat(121)}) expect(waypoint(bad), null, bad);
        expect(PageRules.waypoint(PageRules.WAYPOINT + "%zz"), null, "broken address");
        expect(PageRules.waypoint("https://example.org/#1%092%093%09A"), null, "other site");
        System.out.println("Page rules passed");
    }
}
