package com.laraforge;

import android.graphics.Color;
import android.os.Handler;
import android.os.Looper;
import android.text.Editable;
import android.text.Spannable;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.widget.EditText;
import java.util.ArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Debounced, background C/C++ syntax highlighter.
 * It never edits source text and does not run a full regular-expression pass
 * on the UI thread for every typed character.
 */
public final class CppSyntaxHighlighter implements TextWatcher {
    private static final int KEYWORD = 0xFFC586C0;
    private static final int TYPE = 0xFF4EC9B0;
    private static final int STRING = 0xFFCE9178;
    private static final int COMMENT = 0xFF6A9955;
    private static final int NUMBER = 0xFFB5CEA8;
    private static final int PREPROCESSOR = 0xFF9CDCFE;
    private static final int FUNCTION = 0xFFDCDCAA;
    private static final int MAX_HIGHLIGHT_LENGTH = 384 * 1024;
    private static final long DEBOUNCE_MS = 170L;

    private static final Pattern TOKENS = Pattern.compile(
        "(?m)(//[^\\n]*|/\\*[\\s\\S]*?\\*/)"
        + "|(\"(?:\\\\.|[^\"\\\\])*\"|'(?:\\\\.|[^'\\\\])*')"
        + "|(^[ \\t]*#.*$)"
        + "|\\b(alignas|alignof|asm|auto|break|case|catch|class|co_await|co_return|co_yield|const|consteval|constexpr|constinit|continue|default|delete|do|else|enum|explicit|extern|for|friend|goto|if|inline|mutable|namespace|new|noexcept|operator|private|protected|public|register|reinterpret_cast|return|sizeof|static|static_assert|struct|switch|template|this|throw|try|typedef|typename|union|using|virtual|volatile|while|override|nullptr|true|false)\\b"
        + "|\\b(void|bool|char|char8_t|char16_t|char32_t|short|int|long|float|double|signed|unsigned|wchar_t|string|size_t|ptrdiff_t|auto_ptr|uint8_t|uint16_t|uint32_t|uint64_t|int8_t|int16_t|int32_t|int64_t|intmax_t|uintmax_t)\\b"
        + "|\\b((?:0[xX][0-9A-Fa-f']+|0[bB][01']+|(?:[0-9][0-9']*(?:\\.[0-9']*)?|\\.[0-9][0-9']*)(?:[eE][+-]?[0-9']+)?)(?:[uUlLfF]{0,3}))\\b"
        + "|\\b([A-Za-z_][A-Za-z0-9_]*)(?=\\s*\\()"
    );

    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static final ExecutorService WORKER = Executors.newSingleThreadExecutor(r -> {
        Thread thread = new Thread(r, "LaraForge-syntax-highlighter");
        thread.setDaemon(true);
        return thread;
    });

    private final EditText editor;
    private long revision;
    private Runnable pending;

    private CppSyntaxHighlighter(EditText editor) {
        this.editor = editor;
    }

    public static void attach(EditText editor) {
        editor.addTextChangedListener(new CppSyntaxHighlighter(editor));
    }

    @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}

    @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}

    @Override public void afterTextChanged(Editable editable) {
        final long ticket = ++revision;
        if (pending != null) MAIN.removeCallbacks(pending);
        pending = () -> {
            final String snapshot = editor.getText().toString();
            if (snapshot.length() > MAX_HIGHLIGHT_LENGTH) {
                clearColors(editor.getText());
                return;
            }
            WORKER.execute(() -> {
                ArrayList<TokenRange> ranges = scan(snapshot);
                MAIN.post(() -> {
                    if (ticket != revision) return;
                    apply(editor.getText(), ranges);
                });
            });
        };
        MAIN.postDelayed(pending, DEBOUNCE_MS);
    }

    private static ArrayList<TokenRange> scan(String source) {
        ArrayList<TokenRange> ranges = new ArrayList<>();
        Matcher matcher = TOKENS.matcher(source);
        while (matcher.find()) {
            int color;
            if (matcher.group(1) != null) color = COMMENT;
            else if (matcher.group(2) != null) color = STRING;
            else if (matcher.group(3) != null) color = PREPROCESSOR;
            else if (matcher.group(4) != null) color = KEYWORD;
            else if (matcher.group(5) != null) color = TYPE;
            else if (matcher.group(6) != null) color = NUMBER;
            else if (matcher.group(7) != null) color = FUNCTION;
            else continue;
            ranges.add(new TokenRange(matcher.start(), matcher.end(), color));
        }
        return ranges;
    }

    private static void apply(Editable editable, ArrayList<TokenRange> ranges) {
        clearColors(editable);
        for (TokenRange range : ranges) {
            if (range.start >= 0 && range.end <= editable.length() && range.end > range.start) {
                editable.setSpan(new ForegroundColorSpan(range.color), range.start, range.end,
                    Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        }
    }

    private static void clearColors(Editable editable) {
        ForegroundColorSpan[] old = editable.getSpans(0, editable.length(), ForegroundColorSpan.class);
        for (ForegroundColorSpan span : old) editable.removeSpan(span);
    }

    private static final class TokenRange {
        final int start;
        final int end;
        final int color;
        TokenRange(int start, int end, int color) {
            this.start = start;
            this.end = end;
            this.color = color;
        }
    }
}
