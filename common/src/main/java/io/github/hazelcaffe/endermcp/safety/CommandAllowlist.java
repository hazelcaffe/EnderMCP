package io.github.hazelcaffe.endermcp.safety;

import java.util.ArrayList;
import java.util.List;

/**
 * Decides which commands run without asking. A command is allowed only if it matches a pattern completely, so
 * {@code /execute run ...} and other wrappers never slip through.
 *
 * <p>A pattern is a list of words. {@code *} stands for exactly one word and {@code a|b} for one of several. A final
 * {@code **} stands for any remaining words. That form is for people who edit the config: the defaults don't use it.
 */
public final class CommandAllowlist {
    public static final List<String> DEFAULTS = List.of(
            "help", "help *", "list", "seed",
            "time set day|noon|night|midnight", "time query daytime|gametime|day",
            "weather clear|rain|thunder",
            "difficulty",
            "locate structure|biome|poi *");
    public static final int MAX_LENGTH = 256;

    private final List<String[]> patterns = new ArrayList<>();

    public CommandAllowlist(List<String> entries) {
        for (String entry : entries) {
            String clean = entry == null ? "" : entry.strip();
            if (clean.startsWith("/")) clean = clean.substring(1);
            // A lone wildcard would allow everything. Ignore it rather than guess that this was intended.
            if (clean.isEmpty() || clean.startsWith("*")) continue;
            patterns.add(clean.split(" +"));
        }
    }

    /**
     * Returns the one form of the command that is checked, shown to the player and sent: no leading slash and single
     * spaces. Throws if it contains anything that could make those three differ.
     */
    public static String normalize(String raw) {
        String s = raw.strip();
        if (s.startsWith("/")) s = s.substring(1);
        if (s.isBlank()) throw new IllegalArgumentException("The command is empty.");
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            int type = Character.getType(c);
            boolean invisible = Character.isISOControl(c) || c == '\u00A7' || type == Character.FORMAT
                    || type == Character.LINE_SEPARATOR || type == Character.PARAGRAPH_SEPARATOR
                    // Resource packs use these for symbols with any width, also a negative one that would cover other text.
                    || type == Character.PRIVATE_USE || type == Character.SURROGATE || type == Character.UNASSIGNED
                    || (Character.isSpaceChar(c) && c != ' ');
            if (invisible) throw new IllegalArgumentException(
                    "The command contains a character at position " + (i + 1) + " that is invisible or may be shown wrong. Use plain text.");
        }
        if (s.startsWith("/") || s.startsWith(" "))
            throw new IllegalArgumentException("The command must start with its name, with at most one slash.");
        if (s.length() > MAX_LENGTH)
            throw new IllegalArgumentException("The command is longer than " + MAX_LENGTH + " characters.");
        return s.stripTrailing();
    }

    /** @param command a command that went through {@link #normalize} */
    public boolean allows(String command) {
        // Splitting on every single space means "time  set day" has an empty word and matches nothing.
        String[] words = command.split(" ", -1);
        for (String[] pattern : patterns) if (matches(pattern, words)) return true;
        return false;
    }

    private static boolean matches(String[] pattern, String[] words) {
        for (int i = 0; i < pattern.length; i++) {
            if (pattern[i].equals("**") && i == pattern.length - 1) return words.length > i;
            if (i >= words.length || words[i].isEmpty() || !matchesWord(pattern[i], words[i])) return false;
        }
        return words.length == pattern.length;
    }

    private static boolean matchesWord(String pattern, String word) {
        if (pattern.equals("*")) return true;
        for (String option : pattern.split("\\|")) if (option.equals(word)) return true;
        return false;
    }
}
