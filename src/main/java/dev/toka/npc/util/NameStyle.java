package dev.toka.npc.util;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * How a title and a name are written, in the form of the name tags of players: tokaDisplay's format and the separator tokaProfiles puts
 * after a title, with a mode colour of the roles' own.
 *
 * @param format with ${title}, ${name} and ${mode}; any other part of a player's tag is empty for a role
 */
public record NameStyle(String format, String suffix, String colour) {
    /** What the two plugins write when nobody changed their settings. */
    public static final NameStyle DEFAULT = new NameStyle("${prefix}§r${affiliation}§r${mode}[${title}${mode}${name}${mode}]", "§6-", "§f");
    private static final Pattern PART = Pattern.compile("\\$\\{([a-z-]+)}");

    public String compose(String title, String name) {
        return PART.matcher(format).replaceAll(part -> Matcher.quoteReplacement(switch (part.group(1)) {
            case "name" -> name;
            case "title" -> title.isEmpty() ? "" : title + suffix;
            case "mode" -> colour;
            default -> "";
        }));
    }
}
