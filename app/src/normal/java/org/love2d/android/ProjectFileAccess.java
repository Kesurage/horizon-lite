// Copyright (c) 2026 joa-no (original CodeLove contributions)
// SPDX-License-Identifier: GPL-3.0-only

package org.love2d.android;

import android.net.Uri;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.util.List;

/** Low-level access to project files. Recovery, metadata and UI state belong to ProjectStorage. */
interface ProjectFileAccess {
    List<ProjectStorage.Entry> list(ProjectStorage.Entry directory) throws IOException;
    long size(ProjectStorage.Entry file) throws IOException;
    InputStream openRead(ProjectStorage.Entry file) throws IOException;
    void write(ProjectStorage.Entry file, byte[] bytes) throws IOException;
    ProjectStorage.Entry create(ProjectStorage.Entry parent, String name, String mimeType,
                                boolean directory) throws IOException;
    boolean delete(ProjectStorage.Entry file) throws IOException;
    ProjectStorage.Entry rename(ProjectStorage.Entry file, String name) throws IOException;
    ProjectStorage.Entry move(ProjectStorage.Entry file, ProjectStorage.Entry from,
                              ProjectStorage.Entry to) throws IOException;
    Uri externalUri(ProjectStorage.Entry file) throws IOException;
}
