package com.jeevantech.payroll.service.attendance;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * The stretches of time a person was actually at work within one attendance day.
 *
 * <h2>Why a day is not always one pair</h2>
 *
 * <p>A day has been measured as its first arrival to its last departure. That is right for an
 * ordinary day and wrong for anybody who works two stints, because the time between them is
 * counted as work. On 26 September production:
 *
 * <ul>
 *   <li>10535 worked 08:26–17:37 and 22:31–02:50, about 13½ hours, and was shown 08:26 → 02:50 with
 *       564 minutes of overtime — the five-hour gap paid as work.</li>
 *   <li>13176 came in at 05:44 and never punched out, then worked the night 21:46–06:05, and was
 *       shown as one 24-hour day with 980 minutes of overtime.</li>
 * </ul>
 *
 * <h2>How a day is split</h2>
 *
 * <p>Only the readers decide, never the payload, exactly as {@link PunchDirectionResolver} reads a
 * day. A new session starts where the taps leave no doubt that one stint ended and another began:
 *
 * <ol>
 *   <li><b>A return.</b> A tap on an IN reader at least {@value #RETURN_GAP_HOURS} hours after a tap
 *       on an OUT reader: the person left and came back. Lunch and short errands are shorter.</li>
 *   <li><b>A stint never closed.</b> A tap on an IN reader at least {@value #UNCLOSED_GAP_HOURS}
 *       hours after another IN with nothing between: the first stint's punch-out is missing.</li>
 * </ol>
 *
 * <p>Taps from two-way and unregistered readers never split a day, because they cannot say whether
 * they were a departure or an arrival. Each session is then paired with the very same rules as the
 * whole day ({@link PunchDirectionResolver#pair}), so <b>a day that does not split reads exactly as
 * it always has</b>. Nearly every day is one session.
 *
 * <p>A session with no punch-out counts nothing until somebody corrects it. It is not stretched to
 * the next tap, and it is not assumed to run to the shift end: pay is never guessed.
 */
public final class WorkSessions {

    static final int RETURN_GAP_HOURS = 3;
    static final int UNCLOSED_GAP_HOURS = 10;

    private WorkSessions() {
    }

    /** What a tap's reader says it was. */
    public enum Kind { IN, OUT, FREE }

    public record Tap(LocalDateTime at, Kind kind) {
    }

    /** One stint at work. {@code out} is null when it has no punch-out. */
    public record Session(LocalDateTime in, LocalDateTime out) {
        public boolean isClosed() {
            return in != null && out != null;
        }

        public long minutes() {
            return isClosed() ? Duration.between(in, out).toMinutes() : 0;
        }
    }

    /** A day's sessions, in time order. */
    public record Day(List<Session> sessions) {

        public boolean isSplit() {
            return sessions.size() > 1;
        }

        /** Minutes inside closed sessions — the time actually at work. */
        public long workedMinutes() {
            return sessions.stream().mapToLong(Session::minutes).sum();
        }

        public boolean hasOpenSession() {
            return sessions.stream().anyMatch(s -> !s.isClosed());
        }

        /** The day's first arrival and last departure, as a single pair would read them. */
        public LocalDateTime firstIn() {
            return sessions.stream().map(Session::in).filter(t -> t != null)
                    .min(Comparator.naturalOrder()).orElse(null);
        }

        public LocalDateTime lastOut() {
            return sessions.stream().map(Session::out).filter(t -> t != null)
                    .max(Comparator.naturalOrder()).orElse(null);
        }

        public static Day empty() {
            return new Day(List.of());
        }
    }

    /** Splits a day's taps into sessions and pairs each one. */
    public static Day of(List<Tap> taps) {
        if (taps == null || taps.isEmpty()) return Day.empty();

        List<Tap> ordered = taps.stream().filter(t -> t.at() != null)
                .sorted(Comparator.comparing(Tap::at)).toList();

        List<Session> sessions = new ArrayList<>();
        List<Tap> current = new ArrayList<>();
        for (Tap tap : ordered) {
            if (!current.isEmpty() && startsNewSession(current.get(current.size() - 1), tap)) {
                addPaired(sessions, current);
                current = new ArrayList<>();
            }
            current.add(tap);
        }
        addPaired(sessions, current);
        return new Day(sessions);
    }

    static boolean startsNewSession(Tap previous, Tap next) {
        if (next.kind() != Kind.IN) return false;
        long gapMins = Duration.between(previous.at(), next.at()).toMinutes();
        if (previous.kind() == Kind.OUT) return gapMins >= RETURN_GAP_HOURS * 60L;
        if (previous.kind() == Kind.IN) return gapMins >= UNCLOSED_GAP_HOURS * 60L;
        return false;
    }

    private static void addPaired(List<Session> sessions, List<Tap> taps) {
        if (taps.isEmpty()) return;
        List<LocalDateTime> in = new ArrayList<>();
        List<LocalDateTime> out = new ArrayList<>();
        List<LocalDateTime> free = new ArrayList<>();
        for (Tap t : taps) {
            switch (t.kind()) {
                case IN -> in.add(t.at());
                case OUT -> out.add(t.at());
                case FREE -> free.add(t.at());
            }
        }
        PunchDirectionResolver.PunchPair pair = PunchDirectionResolver.pair(in, out, free);
        if (pair.firstIn() != null || pair.lastOut() != null) {
            sessions.add(new Session(pair.firstIn(), pair.lastOut()));
        }
    }
}
