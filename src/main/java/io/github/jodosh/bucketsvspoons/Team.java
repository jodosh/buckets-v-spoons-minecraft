package io.github.jodosh.bucketsvspoons;

import java.util.Locale;
import java.util.Optional;

/** The two teams. The id is used in config, data files and commands. */
public enum Team {
    BUCKETS("buckets"),
    SPOONS("spoons");

    private final String id;

    Team(String id) {
        this.id = id;
    }

    public String id() {
        return id;
    }

    public static Optional<Team> parse(String s) {
        if (s == null) return Optional.empty();
        String k = s.toLowerCase(Locale.ROOT);
        for (Team t : values()) {
            if (t.id.equals(k)) return Optional.of(t);
        }
        // Allow singulars too: "bucket", "spoon".
        for (Team t : values()) {
            if (t.id.equals(k + "s")) return Optional.of(t);
        }
        return Optional.empty();
    }
}
