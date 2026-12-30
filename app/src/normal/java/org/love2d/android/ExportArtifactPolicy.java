// Copyright (c) 2026 joa-no (original CodeLove contributions)
// SPDX-License-Identifier: GPL-3.0-only

package org.love2d.android;

import java.util.Locale;

/** A per-export, explicit policy; never changes source files. */
final class ExportArtifactPolicy {
    private ExportArtifactPolicy() {}

    /** The root editor metadata folder is not a game asset. */
    static boolean editorMetadata(String name, boolean directory, int depth) {
        return depth == 0 && directory && ".codelove".equals(name);
    }

    /** Dedicated signing-container suffixes, not generic .key or .pem game assets. */
    static boolean signingContainer(String name, boolean directory) {
        if (directory || name == null) return false;
        String lower = name.toLowerCase(Locale.ROOT);
        return lower.endsWith(".p12") || lower.endsWith(".pfx") || lower.endsWith(".pkcs12")
                || lower.endsWith(".jks") || lower.endsWith(".keystore") || lower.endsWith(".bks");
    }

    static boolean skip(String name, boolean directory, boolean includeExportArtifacts) {
        if (directory || includeExportArtifacts) return false;
        String lower = name.toLowerCase(Locale.ROOT);
        return lower.endsWith(".apk") || lower.endsWith(".aab") || lower.endsWith(".love");
    }
}
