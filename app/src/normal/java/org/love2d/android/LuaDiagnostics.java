/*
 * horizons-lite — lightweight Lua diagnostics for the status row.
 *
 * Roadmap "code data tools": the editor shows a live chip that reports the
 * first structural problem found in the open Lua file (unbalanced brackets,
 * unterminated strings or comments, missing end/until) with its line number;
 * tapping the chip jumps to the line.
 *
 * This is a balance scanner, not a full parser: it recognizes the same lexical
 * rules the colorizer uses (long brackets, comments, quoted strings) so its
 * verdict never disagrees with what the editor colors. It only reports
 * problems a reader can see from structure alone; semantic errors stay with
 * the console's `diag` command and the runtime.
 *
 * Based on the CodeLove editor (GPL-3.0), part of horizons-lite.
 */

package org.love2d.android;

import java.util.ArrayDeque;
import java.util.Deque;

final class LuaDiagnostics {
    static final class Problem {
        final int line;
        final String message;

        Problem(int line, String message) {
            this.line = line;
            this.message = message;
        }
    }

    /** One open block: opcode 1 do/for/while · 2 function/if · 3 repeat. */
    private static final class Block {
        final int opcode;
        final int line;
        final String word;
        boolean pendingDo;

        Block(int opcode, int line, String word) {
            this.opcode = opcode;
            this.line = line;
            this.word = word;
        }
    }

    private static final int DO = 1;
    private static final int SCOPE = 2;
    private static final int REPEAT = 3;

    private LuaDiagnostics() { }

    /** Returns the first structural problem, or null when the text is sound. */
    static Problem scan(String text) {
        if (text == null || text.isEmpty()) return null;
        int n = text.length();
        int line = 1;
        int i = 0;
        Deque<int[]> brackets = new ArrayDeque<>(); // {char, line}
        Deque<Block> blocks = new ArrayDeque<>();
        while (i < n) {
            char c = text.charAt(i);
            if (c == '\n') {
                line++;
                i++;
                continue;
            }
            if (c == '-' && i + 1 < n && text.charAt(i + 1) == '-') {
                int level = longBracketLevel(text, i + 2);
                if (level >= 0) {
                    int closing = longBracketClose(text, i + 2, level);
                    if (closing < 0) return new Problem(line, "unterminated long comment");
                    line += newlinesBetween(text, i, closing);
                    i = closing;
                    continue;
                }
                int eol = text.indexOf('\n', i);
                if (eol < 0) break; // line comment until EOF
                i = eol; // the newline is counted on the next pass
                continue;
            }
            if (c == '"' || c == '\'') {
                int end = skipString(text, i, c);
                if (end < 0) return new Problem(line, "unterminated string");
                i = end;
                continue;
            }
            if (c == '[') {
                int level = longBracketLevel(text, i);
                if (level >= 0) {
                    int closing = longBracketClose(text, i, level);
                    if (closing < 0) return new Problem(line, "unterminated long string");
                    line += newlinesBetween(text, i, closing);
                    i = closing;
                    continue;
                }
            }
            if (c == '(' || c == '{' || c == '[') {
                brackets.push(new int[]{c, line});
                i++;
                continue;
            }
            if (c == ')' || c == '}' || c == ']') {
                char expected = c == ')' ? '(' : c == '}' ? '{' : '[';
                if (brackets.isEmpty() || brackets.peek()[0] != expected)
                    return new Problem(line, "'" + c + "' without a matching '" + expected + "'");
                brackets.pop();
                i++;
                continue;
            }
            if (Character.isLetter(c) || c == '_') {
                int start = i;
                while (i < n && (Character.isLetterOrDigit(text.charAt(i)) || text.charAt(i) == '_')) i++;
                String word = text.substring(start, i);
                // `then` never opens a block; `do` only does when it is bare.
                if (word.equals("then")) continue;
                if (word.equals("do")) {
                    Block top = blocks.peek();
                    if (top != null && top.pendingDo) {
                        top.pendingDo = false; // while/for body: belongs to the header
                        continue;
                    }
                    blocks.push(new Block(DO, line, word));
                    continue;
                }
                if (word.equals("while") || word.equals("for")) {
                    Block opened = new Block(DO, line, word);
                    opened.pendingDo = true;
                    blocks.push(opened);
                    continue;
                }
                if (word.equals("function") || word.equals("if")) {
                    blocks.push(new Block(SCOPE, line, word));
                    continue;
                }
                if (word.equals("repeat")) {
                    blocks.push(new Block(REPEAT, line, word));
                    continue;
                }
                if (word.equals("end")) {
                    Block top = blocks.peek();
                    if (top == null) return new Problem(line, "'end' without a block to close");
                    if (top.opcode == REPEAT)
                        return new Problem(line, "'end' cannot close 'repeat' (use until)");
                    blocks.pop();
                    continue;
                }
                if (word.equals("until")) {
                    Block top = blocks.peek();
                    if (top == null || top.opcode != REPEAT)
                        return new Problem(line, "'until' without 'repeat'");
                    blocks.pop();
                    continue;
                }
                if (word.equals("elseif") || word.equals("else")) {
                    Block top = blocks.peek();
                    if (top == null || top.opcode != SCOPE)
                        return new Problem(line, "'" + word + "' without 'if'");
                    continue;
                }
                continue;
            }
            i++;
        }
        if (!brackets.isEmpty())
            return new Problem(brackets.peek()[1],
                "'" + (char) brackets.peek()[0] + "' was never closed");
        if (!blocks.isEmpty()) {
            Block top = blocks.peek();
            return new Problem(top.line, top.opcode == REPEAT
                ? "'repeat' is missing its until" : "'" + top.word + "' is missing its end");
        }
        return null;
    }

    /** Level of a long bracket at pos, or -1 when pos does not open one. */
    private static int longBracketLevel(String text, int pos) {
        int n = text.length();
        if (pos >= n || text.charAt(pos) != '[') return -1;
        int j = pos + 1;
        int level = 0;
        while (j < n && text.charAt(j) == '=') {
            level++;
            j++;
        }
        return (j < n && text.charAt(j) == '[') ? level : -1;
    }

    /** Index just after the matching ]=*] (content starts at contentPos), or -1. */
    private static int longBracketClose(String text, int contentPos, int level) {
        StringBuilder closer = new StringBuilder("]");
        for (int k = 0; k < level; k++) closer.append('=');
        closer.append(']');
        int idx = text.indexOf(closer.toString(), contentPos);
        return idx < 0 ? -1 : idx + closer.length();
    }

    private static int newlinesBetween(String text, int from, int to) {
        int count = 0;
        for (int k = from; k < to && k < text.length(); k++)
            if (text.charAt(k) == '\n') count++;
        return count;
    }

    /** Index just after the closing quote, or -1 when the string is unterminated. */
    private static int skipString(String text, int start, char quote) {
        int n = text.length();
        int i = start + 1;
        while (i < n) {
            char c = text.charAt(i);
            if (c == '\\') {
                i += 2;
                continue;
            }
            if (c == '\n') return -1;
            if (c == quote) return i + 1;
            i++;
        }
        return -1;
    }
}
