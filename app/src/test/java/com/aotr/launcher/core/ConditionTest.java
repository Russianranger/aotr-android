package com.aotr.launcher.core;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

public class ConditionTest {
    private static boolean isMet(String condition) {
        return Condition.isMet(condition, (name) -> name.equals("yes") || name.equals("main\\yes"));
    }

    @Test
    public void answersNamesAndWords() {
        assertTrue(isMet(""));
        assertTrue(isMet("yes"));
        assertFalse(isMet("no"));
        assertTrue(isMet("no YES"));
        assertTrue(isMet("no or yes"));
        assertFalse(isMet("no and yes"));
        assertTrue(isMet("not no"));
        assertFalse(isMet("not yes"));
        assertTrue(isMet("main\\yes and not main\\no"));
    }

    @Test
    public void answersBrackets() {
        assertFalse(isMet("yes and (no or no)"));
        assertTrue(isMet("yes and not (no or no)"));
        assertTrue(isMet("(no) or ((yes) and yes)"));
        assertFalse(isMet("(yes or yes) and no"));
    }

    @Test
    public void takesFilesAlongIfInDoubt() {
        assertTrue(isMet("no) and (no"));
    }
}
