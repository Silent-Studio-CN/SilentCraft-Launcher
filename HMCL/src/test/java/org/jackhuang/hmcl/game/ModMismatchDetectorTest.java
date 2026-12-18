// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.game;

import org.jetbrains.annotations.NotNullByDefault;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

@NotNullByDefault
public class ModMismatchDetectorTest {
    @Test
    public void fabricBreakDependency() {
        String text = "Immediate reason: [HARD_DEP iris 1.11.4+mc26.2 {depends sodium @ [0.9.x]}, "
                + "NEG_HARD_DEP sodium 0.9.4+mc26.2 {breaks iris @ [<=1.11.4]}, "
                + "ROOT_FORCELOAD_SINGLE iris 1.11.4+mc26.2]\n"
                + "Fix: add [], remove [iris 1.11.4+mc26.2], replace []";
        ModMismatchDetector.Mismatch mismatch = ModMismatchDetector.detect(text);
        assertNotNull(mismatch);
        assertTrue(mismatch.conflicts());
        assertEquals("sodium", mismatch.mod());
        assertEquals("iris", mismatch.dependency());
        assertEquals("1.11.4+mc26.2", mismatch.current());
        assertEquals("iris", mismatch.fixTarget());
    }
}
