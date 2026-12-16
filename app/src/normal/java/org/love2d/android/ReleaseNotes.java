package org.love2d.android;

import android.graphics.Typeface;
import android.text.Spannable;
import android.text.SpannableStringBuilder;
import android.text.style.RelativeSizeSpan;
import android.text.style.StyleSpan;
import android.text.style.TypefaceSpan;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Small, non-interactive Markdown subset for GitHub release notes. No HTML or remote content. */
final class ReleaseNotes {
    private static final Pattern HEADING = Pattern.compile("^\\s*#{1,6}\\s+(.+?)\\s*#*\\s*$");
    private static final Pattern BULLET = Pattern.compile("^\\s*[-*+]\\s+(.+)$");
    private static final Pattern RULE = Pattern.compile("^\\s*(?:-{3,}|\\*{3,}|_{3,})\\s*$");
    private static final Pattern INLINE = Pattern.compile(
        "(\u0060[^\u0060\\n]+\u0060)|(\\*\\*[^\\n]+?\\*\\*)|(__[^\\n]+?__)|(\\*[^*\\n]+\\*)|(?<!\\w)(_[^_\\n]+_)(?!\\w)");

    private ReleaseNotes() {}

    static CharSequence format(String markdown) {
        SpannableStringBuilder out = new SpannableStringBuilder();
        String[] lines = markdown.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
        for (int i = 0; i < lines.length; i++) {
            if (i > 0) out.append('\n');
            String line = lines[i];
            Matcher heading = HEADING.matcher(line);
            Matcher bullet = BULLET.matcher(line);
            if (heading.matches()) {
                int start = out.length();
                inline(out, heading.group(1));
                span(out, new StyleSpan(Typeface.BOLD), start);
                span(out, new RelativeSizeSpan(1.14f), start);
            } else if (bullet.matches()) {
                out.append("• ");
                inline(out, bullet.group(1));
            } else if (RULE.matcher(line).matches()) {
                out.append("────────");
            } else {
                inline(out, line);
            }
        }
        return out;
    }

    private static void inline(SpannableStringBuilder out, String line) {
        Matcher matcher = INLINE.matcher(line);
        int previous = 0;
        while (matcher.find()) {
            out.append(line.substring(previous, matcher.start()));
            String token = matcher.group();
            int start = out.length();
            if (matcher.group(1) != null) {
                out.append(token.substring(1, token.length() - 1));
                span(out, new TypefaceSpan("monospace"), start);
            } else if (matcher.group(2) != null || matcher.group(3) != null) {
                out.append(token.substring(2, token.length() - 2));
                span(out, new StyleSpan(Typeface.BOLD), start);
            } else {
                out.append(token.substring(1, token.length() - 1));
                span(out, new StyleSpan(Typeface.ITALIC), start);
            }
            previous = matcher.end();
        }
        out.append(line.substring(previous));
    }

    private static void span(SpannableStringBuilder out, Object style, int start) {
        if (start < out.length()) {
            out.setSpan(style, start, out.length(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
    }
}
