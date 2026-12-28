package com.aotr.launcher.core;

import java.util.Locale;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Answers a condition from an installer made with Inno Setup, such as "main and not (music or extras)".
 * Names without a word in between mean that one of them is enough.
 */
final class Condition {
    private static final Pattern WORD = Pattern.compile("\\s*([()]|[^\\s()]+)");
    private final Matcher words;
    private final Predicate<String> isTrue;
    private String word;

    private Condition(String text, Predicate<String> isTrue) {
        words = WORD.matcher(text.toLowerCase(Locale.ENGLISH));
        this.isTrue = isTrue;
        next();
    }

    /** The names are given in lower case. A condition that can't be read counts as met. */
    static boolean isMet(String text, Predicate<String> isTrue) {
        if (text.trim().isEmpty()) return true;
        Condition condition = new Condition(text, isTrue);
        boolean result = condition.any();
        return result || condition.word != null;
    }

    private void next() {
        word = words.lookingAt() ? words.group(1) : null;
        if (word != null) words.region(words.end(), words.regionEnd());
    }

    private boolean any() {
        boolean result = all();
        while (word != null && !word.equals(")")) {
            if (word.equals("or")) next();
            result |= all();
        }
        return result;
    }

    private boolean all() {
        boolean result = one();
        while ("and".equals(word)) {
            next();
            result &= one();
        }
        return result;
    }

    private boolean one() {
        String current = word;
        next();
        if (current == null) return true;
        if (current.equals("not")) return !one();
        if (!current.equals("(")) return isTrue.test(current);
        boolean result = any();
        if (")".equals(word)) next();
        return result;
    }
}
