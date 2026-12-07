package engine.story.command;

import java.util.HashMap;
import java.util.Map;

/**
 * The words a game understands as objects, and their synonyms: "toe" and
 * "frog" can be one object, and so can "eye" and "eye of newt". Words are
 * matched in lower case with single spaces.
 */
public final class Vocabulary {

    private final Map<String, String> canonical = new HashMap<>();

    /**
     * Makes {@code canonical} and every one of {@code words} mean {@code canonical}.
     */
    public void addSynonyms(String canonicalWord, String... words) {
        String c = CommandParser.normalize(canonicalWord);
        if (c.isEmpty()) return;
        canonical.put(c, c);
        for (String w : words) {
            String n = CommandParser.normalize(w);
            if (!n.isEmpty()) canonical.put(n, c);
        }
    }

    /** @return the canonical word for {@code word}, or {@code null} if unknown */
    public String canonical(String word) {
        return word == null ? null : canonical.get(CommandParser.normalize(word));
    }

    /** @return {@code true} if {@code word} is a known word or synonym */
    public boolean knows(String word) {
        return canonical(word) != null;
    }

    /** @return the canonical words, each once */
    public java.util.Set<String> canonicalWords() {
        return new java.util.TreeSet<>(canonical.values());
    }
}
