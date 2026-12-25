package dev.toka.npc;

/** A text key of the language files with its arguments; translated only where it is shown. */
record Note(String key, Object... args) {
    /** A refusal that carries the text to show. */
    static final class Refused extends IllegalArgumentException {
        private final transient Note note;

        Refused(String key, Object... args) {
            super(key + " " + java.util.Arrays.toString(args));
            this.note = new Note(key, args);
        }

        Note note() { return note; }
    }

    /** The note of a refusal, or the plain message of any other failure. */
    static Note of(Throwable failure) {
        if (failure instanceof Refused refused) return refused.note();
        return new Note("err.other", failure.getClass().getSimpleName() + ": " + failure.getMessage());
    }

    @Override public String toString() { return key + java.util.Arrays.toString(args); }
}
