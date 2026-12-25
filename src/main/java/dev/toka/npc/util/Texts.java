package dev.toka.npc.util;

import dev.toka.i18n.Messages;

import java.util.Arrays;
import java.util.List;

/** The language files, which also translate a {@link Note} and the notes among its arguments. */
public final class Texts {
    private final Messages messages;

    public Texts(Messages messages) { this.messages = messages; }

    public String text(String key, Object... args) {
        return messages.text(key, Arrays.stream(args).map(arg -> arg instanceof Note note ? text(note) : arg).toArray());
    }

    public String text(Note note) { return text(note.key(), note.args()); }

    public List<String> lines(String key) { return messages.lines(key); }

    public void language(String language) { messages.language(language); }
}
