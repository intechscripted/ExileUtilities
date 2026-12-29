package exiles.pages;

import java.util.List;

/** Which disconnects auto reconnect may retry. The first ones are messages that MineBounds really sends. */
public final class RetryRuleCheck {
    private static void check(boolean wanted, String reason, String... keys) {
        if (RetryRule.allowed(reason, List.of(keys)) != wanted) throw new AssertionError((wanted ? "Should retry: " : "Should not retry: ") + reason + " " + List.of(keys));
    }
    public static void main(String[] args) {
        check(true, "MineBounds - The server is closed right now. Updates: discord.gg/minebounds");
        check(true, "MINEBOUNDS\n\nServer restarting\nThe network is restarting.\n\nRejoin in a minute. Updates: discord.gg/minebounds");
        check(true, "MINEBOUNDS\n\nConnection failed\nNo server is available right now.\n\nTry again in a minute. Updates: discord.gg/minebounds");
        check(true, "§aYour connection has been verified, you may now re-connect.\n§fDDoS protection by §b§nTCPShield.com");
        check(false, "MINEBOUNDS\n\nKicked for Being AFK\nYou were away for 15 minutes, so we freed up your spot.\n\nRejoin any time, or ask on discord.gg/minebounds");

        check(true, "Timed out", "disconnect.timeout");
        check(true, "Server closed", "multiplayer.disconnect.server_shutdown");
        check(true, "The server is full!", "multiplayer.disconnect.server_full");
        check(true, "Kicked whilst connecting to lobby: Server closed");
        check(true, "You are already connected to this proxy!");
        check(false, "Kicked for spamming");
        check(false, "You are banned from this server.\nReason: the server is closed to you");
        check(false, "Du bist gebannt", "multiplayer.disconnect.banned.reason");
        check(false, "Anderer Ort", "multiplayer.disconnect.duplicate_login");
        check(false, "Failed to log in: Invalid session (try restarting your game and the launcher)", "disconnect.loginFailedInfo", "disconnect.loginFailedInfo.invalidSession");
        check(true, "Failed to log in: try again", "disconnect.loginFailedInfo", "disconnect.loginFailedInfo.serversUnavailable");

        for (String bad : List.of("", "4", "3601", "-30", "abc", "1.5", "99999999999")) if (RetryRule.seconds(bad) != 0) throw new AssertionError(bad);
        for (int good : new int[]{5, 30, 3600}) if (RetryRule.seconds(" " + good + " ") != good) throw new AssertionError("" + good);
        System.out.println("Retry rules ok");
    }
}
