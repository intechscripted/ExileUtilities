package exiles.pagehost;

import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.regex.Pattern;

/** What the browser window may open and which waypoints it may pass to the game. */
final class PageRules {
    static final String ROOT = "https://minebounds.com/", WAYPOINT = ROOT + "__exileutilities_waypoint#";
    private static final Pattern START = Pattern.compile("worldmap|wiki|wiki/events"
            + "|wiki/items(?:/[a-zA-Z0-9_-]+|#eu-item=[a-zA-Z0-9%+._*~-]*&model=[a-zA-Z0-9%+._*~-]*)"
            + "|wiki/(?:mobs/[a-z0-9_-]+|giant-sludge|basilisk|gemstone-scorpion|infested-one|devourer)");

    private PageRules() {}

    static boolean start(String page) { return page.length() <= 4096 && START.matcher(page).matches(); }

    /** The path of a MineBounds page, or null for any other address. The browser has already put the address in its standard form. */
    private static String path(String address) {
        for (String site : new String[]{ROOT, "https://www.minebounds.com/"}) {
            if (!address.startsWith(site)) continue;
            String path = address.substring(site.length() - 1).split("[?#]", 2)[0];
            return path.contains("..") || path.contains("\\") ? null : path;
        }
        return null;
    }
    static boolean allowed(String address) {
        String path = path(address);
        return path != null && (map(path) || wiki(path));
    }
    static boolean mapPage(String address) { String path = path(address); return path != null && map(path); }
    static boolean wikiPage(String address) { String path = path(address); return path != null && wiki(path); }
    private static boolean map(String path) { return path.replaceFirst("/+$", "").equals("/worldmap"); }
    private static boolean wiki(String path) { return path.equals("/wiki") || path.startsWith("/wiki/"); }

    static boolean coordinate(String text, int limit) {
        if (text.isEmpty() || text.length() > 9) return false;
        try {
            int value = Integer.parseInt(text);
            return value >= -limit && value <= limit && Integer.toString(value).equals(text);
        } catch (NumberFormatException e) { return false; }
    }
    /** A line with the player's place on the map, or "hide". */
    static boolean location(String line) {
        if (line.equals("hide")) return true;
        if (!line.startsWith("self:") || line.length() > 20) return false;
        String[] at = line.substring(5).split(",", -1);
        return at.length == 2 && coordinate(at[0], 1000000) && coordinate(at[1], 1000000) && at[0].charAt(0) != '-' && at[1].charAt(0) != '-';
    }
    /** The waypoint in the address that the Copy & navigate button opens, or null. */
    static String waypoint(String address) {
        if (address.length() > 2048 || !address.startsWith(WAYPOINT)) return null;
        String text;
        try { text = URLDecoder.decode(address.substring(WAYPOINT.length()).replace("+", "%2B"), StandardCharsets.UTF_8); }
        catch (IllegalArgumentException e) { return null; }
        if (text.length() > 200) return null;
        String[] parts = text.split("\t", -1);
        if (parts.length != 4 || !coordinate(parts[0], 30000000) || !coordinate(parts[1], 4096) || !coordinate(parts[2], 30000000)) return null;
        String name = parts[3];
        if (name.isEmpty() || name.length() > 120 || blank(name.charAt(0)) || blank(name.charAt(name.length() - 1))) return null;
        for (char c : name.toCharArray())
            if (Character.isISOControl(c) || Character.getType(c) == Character.FORMAT || c == 0x2028 || c == 0x2029) return null;
        return text;
    }
    private static boolean blank(char c) { return Character.isWhitespace(c) || Character.isSpaceChar(c); }
}
