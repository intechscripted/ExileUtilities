package exiles.pages;

import java.util.Collection;
import java.util.Locale;
import java.util.regex.Pattern;

/** Decides whether a disconnect may be retried without asking the player. */
final class RetryRule {
    static final int LEAST = 5, MOST = 3600, NORMAL = 30;

    /** Trying again cannot help with these, or would work around a decision of the server. */
    private static final Pattern NEVER = Pattern.compile("\\b(ban|banned|blacklisted|suspended|afk|idle)\\b|another location|invalid session|verify username|white-?listed|resource pack");
    private static final Pattern CLOSED = Pattern.compile("restarting|server (is |was )?(closed|closing|restart|shut)|no server is available|maintenance|re-?connect");
    private static final Pattern KICKED = Pattern.compile("\\bkicked\\b");
    /** Minecraft's own messages, which are translated on the screen. */
    private static final Pattern NEVER_KEY = Pattern.compile("(multiplayer\\.)?disconnect\\.(banned.*|ip_banned|duplicate_login|idling|kicked|not_whitelisted|name_taken|incompatible|outdated_.*|unverified_username|"
            + "spam|exceeded_packet_rate|flying|illegal_characters|code_of_conduct|expired_public_key|invalid_public_key_signature.*|loginFailedInfo\\.(insufficientPrivileges|invalidSession|userBanned))"
            + "|multiplayer\\.requiredTexturePrompt\\.disconnect");

    private RetryRule() {}

    static boolean allowed(String reason, Collection<String> keys) {
        String text = reason.toLowerCase(Locale.ROOT);
        if (keys.stream().anyMatch(k -> NEVER_KEY.matcher(k).matches()) || NEVER.matcher(text).find()) return false;
        return CLOSED.matcher(text).find() || !KICKED.matcher(text).find();
    }
    /** The seconds that were typed, or 0 when they cannot be used. */
    static int seconds(String typed) {
        try {
            int n = Integer.parseInt(typed.strip());
            return n >= LEAST && n <= MOST ? n : 0;
        } catch (NumberFormatException e) { return 0; }
    }
}
