// Copyright (c) 2026 joa-no (original CodeLove contributions)
// SPDX-License-Identifier: GPL-3.0-only

package org.love2d.android;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.CharBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** Never silently replace malformed bytes or unpaired UTF-16 surrogates. */
final class EditorTextCodec {
    private EditorTextCodec() {}

    // Known non-text formats remain ordinary files in the explorer. Unknown
    // suffixes still use the existing content and UTF-8 checks.
    private static final Set<String> NON_TEXT_EXTENSIONS = new HashSet<>(Arrays.asList(
            "png", "jpg", "jpeg", "jpe", "webp", "bmp", "gif", "ico", "tif", "tiff",
            "avif", "heic", "heif", "dds", "ktx", "ktx2", "pvr", "tga", "psd",
            "ogg", "oga", "opus", "wav", "mp3", "flac", "aac", "m4a", "aiff",
            "aif", "mid", "midi", "wma", "mp4", "m4v", "webm", "ogv", "mov",
            "avi", "mkv", "3gp", "mpeg", "mpg", "wmv",
            "apk", "aab", "apks", "xapk", "zip", "love", "rar", "7z", "tar",
            "gz", "tgz", "bz2", "xz", "zst", "jar", "war", "aar",
            "ttf", "otf", "ttc", "woff", "woff2", "eot",
            "so", "dll", "exe", "dylib", "o", "a", "class", "dex",
            "luac", "wasm", "bin", "elf", "lib",
            "p12", "pfx", "jks", "keystore", "bks", "pkcs12",
            "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx",
            "odt", "ods", "odp", "sqlite", "sqlite3", "db"));

    static boolean isNonTextFilename(String name) {
        if (name == null) return false;
        int dot = name.lastIndexOf('.');
        return dot >= 0 && NON_TEXT_EXTENSIONS.contains(
                name.substring(dot + 1).toLowerCase(Locale.ROOT));
    }

    static final class InvalidEncodingException extends IOException {
        InvalidEncodingException(CharacterCodingException cause) {
            super("Invalid UTF-8 text", cause);
        }
    }

    static String decode(byte[] data, int length) throws InvalidEncodingException {
        try {
            return StandardCharsets.UTF_8.newDecoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(data, 0, length)).toString();
        } catch (CharacterCodingException e) {
            throw new InvalidEncodingException(e);
        }
    }

    static byte[] encode(String text) throws InvalidEncodingException {
        try {
            ByteBuffer encoded = StandardCharsets.UTF_8.newEncoder()
                    .onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .encode(CharBuffer.wrap(text));
            byte[] result = new byte[encoded.remaining()];
            encoded.get(result);
            return result;
        } catch (CharacterCodingException e) {
            throw new InvalidEncodingException(e);
        }
    }
}
