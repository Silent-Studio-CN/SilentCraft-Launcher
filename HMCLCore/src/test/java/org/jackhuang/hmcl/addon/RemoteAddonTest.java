// SPDX-FileCopyrightText: Copyright (C) 2026 The HMCL Authors
// SPDX-License-Identifier: GPL-3.0-or-later WITH AdditionRef-HMCL
package org.jackhuang.hmcl.addon;

import org.jetbrains.annotations.NotNullByDefault;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/// Tests dependency metadata handling.
@NotNullByDefault
public final class RemoteAddonTest {
    /// Keeps the pinned version ID without changing dependency identity.
    @Test
    public void keepsPinnedVersionIdOutOfDependencyIdentity() {
        RemoteAddon.Dependency pinned = RemoteAddon.Dependency.ofGeneral(
                RemoteAddon.DependencyType.REQUIRED, RemoteAddon.Source.MODRINTH, "AANobbMI", "xJZxADzI");
        RemoteAddon.Dependency unpinned = RemoteAddon.Dependency.ofGeneral(
                RemoteAddon.DependencyType.REQUIRED, RemoteAddon.Source.MODRINTH, "AANobbMI", "aVersionId");

        assertEquals("xJZxADzI", pinned.getVersionId());
        assertNull(RemoteAddon.Dependency.ofGeneral(
                RemoteAddon.DependencyType.REQUIRED, RemoteAddon.Source.MODRINTH, "AANobbMI").getVersionId());
        assertEquals(pinned, unpinned);
        assertEquals(pinned.hashCode(), unpinned.hashCode());
    }
}
