package com.laraforge;

import android.graphics.Color;
import android.text.Editable;
import android.text.Spannable;
import android.text.TextWatcher;
import android.text.style.ForegroundColorSpan;
import android.widget.EditText;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Lightweight C/C++ lexical highlighter. It changes spans only, never editor text. */
public final class CppSyntaxHighlighter implements TextWatcher {
    private static final int KEYWORD = Color.rgb(197, 134, 192);
    private static final int TYPE = Color.rgb(78, 201, 176);
    private static final int STRING = Color.rgb(206, 145, 120);
    private static final int COMMENT = Color.rgb(106, 153, 85);
    private static final int NUMBER = Color.rgb(181, 206, 168);
    private static final int PREPROCESSOR = Color.rgb(155, 190, 230);
    private static final int FUNCTION = Color.rgb(220, 220, 170);
    private static final int PLAIN = Color.rgb(225, 229, 235);

    private static final Pattern TOKENS = Pattern.compile(
        "(?m)//[^\\n]*|/\\*[\\s\\S]*?\\*/|\\\"(?:\\\\.|[^\\\"\\\\])*\\\"|'(?:\\\\.|[^'\\\\])*'|^\\s*#.*$|\\b(?:alignas|alignof|asm|auto|break|case|catch|class|const|constexpr|continue|default|delete|do|else|enum|explicit|extern|for|friend|goto|if|inline|mutable|namespace|new|noexcept|operator|private|protected|public|register|reinterpret_cast|return|sizeof|static|static_assert|struct|switch|template|this|throw|try|typedef|typename|union|using|virtual|volatile|while|override|nullptr|true|false)\\b|\\b(?:void|bool|char|short|int|long|float|double|signed|unsigned|wchar_t|string|size_t|uint8_t|uint16_t|uint32_t|uint64_t|int8_t|int16_t|int32_t|int64_t)\\b|\\b\\d+(?:\\.\\d+)?(?:[uUlLfF]{0,3})\\b|\\b[A-Za-z_][A-Za-z0-9_]*(?=\\s*\\()"
    );

    private final EditText editor;
    private boolean enabled = true;

    private CppSyntaxHighlighter(EditText editor) { this.editor = editor; }

    public static void attach(EditText editor) {
        editor.addTextChangedListener(new CppSyntaxHighlighter(editor));
    }

    public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
    public void onTextChanged(CharSequence s, int start, int before, int count) {}
    public void afterTextChanged(Editable editable) {
        if (!enabled) return;
        enabled = false;
        try {
            // Large native source files remain editable without forcing a full
            // regex pass on every keystroke, which can freeze low-memory phones.
            if (editable.length() > 512 * 1024) {
                ForegroundColorSpan[] stale = editable.getSpans(0, editable.length(), ForegroundColorSpan.class);
                for (ForegroundColorSpan span : stale) editable.removeSpan(span);
                return;
            }
            ForegroundColorSpan[] old = editable.getSpans(0, editable.length(), ForegroundColorSpan.class);
            for (ForegroundColorSpan span : old) editable.removeSpan(span);
            Matcher matcher = TOKENS.matcher(editable);
            while (matcher.find()) {
                String token = matcher.group();
                int color = PLAIN;
                if (token.startsWith("//") || token.startsWith("/*")) color = COMMENT;
                else if (token.startsWith("\"") || token.startsWith("'")) color = STRING;
                else if (token.trim().startsWith("#")) color = PREPROCESSOR;
                else if (token.matches("(?s).*\\d.*") && Character.isDigit(token.charAt(0))) color = NUMBER;
                else if (token.matches("\\b(?:void|bool|char|short|int|long|float|double|signed|unsigned|wchar_t|string|size_t|uint8_t|uint16_t|uint32_t|uint64_t|int8_t|int16_t|int32_t|int64_t)\\b")) color = TYPE;
                else if (token.matches("[A-Za-z_][A-Za-z0-9_]*") && editable.subSequence(matcher.end(), Math.min(editable.length(), matcher.end()+1)).toString().equals("(")) color = FUNCTION;
                else color = KEYWORD;
                editable.setSpan(new ForegroundColorSpan(color), matcher.start(), matcher.end(), Spannable.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
        } finally { enabled = true; }
    }
}
