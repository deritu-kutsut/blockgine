package dev.deritu.crystaldepths;

import dev.deritu.blockgine.core.FrameTimes;
import dev.deritu.blockgine.net.GameClient;
import dev.deritu.blockgine.net.Message;
import java.util.List;
import java.util.Set;

/** What the {@link Report} says of the last match. It only has numbers, and looks at the others once in a second. */
final class MatchNotes {
    enum Role { ALONE, HOST, GUEST }

    /** Longer than anybody meets in an afternoon. */
    private static final int MOST_NAMES = 500;

    /** What is played, as whoever makes the game would look for it. */
    String what;
    final Role role;
    final FrameTimes times = new FrameTimes();
    /** How it ended, or null while it goes on. */
    String end;
    /** Frames with ray tracing, how many players there were at most, and how often the line broke and came back. */
    int traced, players = 1, cuts;
    /** The delay that the match measures: how many looks, their sum, and the longest one. */
    int looks, slowest;
    long delays;
    private HeroPredictor.Corrections before = HeroPredictor.Corrections.NONE, now = before;
    private float since;

    MatchNotes(String what, Role role) {
        this.what = what;
        this.role = role;
    }

    /** The same match after a cut. */
    void again() {
        cuts++;
        before = corrections();
        now = HeroPredictor.Corrections.NONE;
    }

    /** {@code hero} is null in the games of plugins. Whoever is there is added to {@code met}, so that no name of them gets to a file. */
    void frame(float seconds, boolean rays, GameClient client, HeroPredictor hero, Set<String> met) {
        times.add(seconds);
        if (rays) traced++;
        since += seconds;
        if (since < 1 && looks > 0) return;
        since = 0;
        look(client, hero, met);
    }

    void look(GameClient client, HeroPredictor hero, Set<String> met) {
        if (hero != null) now = hero.corrections();
        List<Message.Member> members = client.members();
        players = Math.max(players, members.size());
        for (Message.Member member : members) {
            if (met.size() < MOST_NAMES) met.add(member.name());
            // The own one of a guest, and for a host those of the others. Less than 0 is somebody who is away.
            if (member.ping() < 0 || member.host() || role == Role.GUEST && member.player() != client.player()) continue;
            looks++;
            delays += member.ping();
            slowest = Math.max(slowest, member.ping());
        }
    }

    HeroPredictor.Corrections corrections() {
        return before.and(now);
    }
}
