package dev.uminory.orbit;

import android.content.Context;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.webkit.WebView;
import android.widget.*;

// Keep queries in the foreground UI only. WebView performs the match and highlighting.
final class PageFind extends LinearLayout {
    private final WebView page;
    private final EditText field;
    private final TextView count;
    private final Button previous, next;
    private boolean searching;
    private final Runnable submit = this::search;

    PageFind(WebView page) {
        super(page.getContext());
        this.page = page;
        setGravity(Gravity.CENTER_VERTICAL);
        setVisibility(GONE);
        int dp = Math.round(48 * getResources().getDisplayMetrics().density);
        field = new EditText(getContext());
        field.setSingleLine();
        field.setHint("页内查找");
        field.setSaveEnabled(false);
        field.setImportantForAutofill(IMPORTANT_FOR_AUTOFILL_NO);
        if (android.os.Build.VERSION.SDK_INT >= 30)
            field.setImportantForContentCapture(IMPORTANT_FOR_CONTENT_CAPTURE_NO);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        field.setImeOptions(EditorInfo.IME_ACTION_SEARCH | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        field.setOnEditorActionListener((v, action, event) -> {
            if (event != null && event.getAction() != KeyEvent.ACTION_DOWN) return true;
            step(event == null || !event.isShiftPressed());
            return true;
        });
        addView(field, new LayoutParams(0, -2, 1));
        count = new TextView(getContext());
        count.setTextSize(13);
        count.setAccessibilityLiveRegion(ACCESSIBILITY_LIVE_REGION_POLITE);
        addView(count);
        previous = button("↑", "上一处", () -> step(false), dp);
        next = button("↓", "下一处", () -> step(true), dp);
        button("×", "关闭查找", this::close, dp);
        matches(0, 0);
        field.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int removed, int added) {}
            public void onTextChanged(CharSequence s, int start, int before, int added) {}
            public void afterTextChanged(Editable s) {
                removeCallbacks(submit);
                if (searching) page.clearMatches();
                searching = false;
                matches(0, 0);
                if (s.length() > 0) {
                    count.setText("…");
                    postDelayed(submit, 180);
                }
            }
        });
        page.setFindListener((index, total, done) -> {
            if (done && searching && visible()) matches(index, total);
        });
    }

    private Button button(String text, String label, Runnable action, int size) {
        Button b = new Button(getContext(), null, android.R.attr.borderlessButtonStyle);
        b.setText(text);
        b.setTextSize(22);
        b.setPadding(0, 0, 0, 0);
        b.setContentDescription(label);
        b.setOnClickListener(v -> action.run());
        addView(b, size, size);
        return b;
    }

    private void matches(int index, int total) {
        count.setText(field.length() == 0 ? "" : total == 0 ? "无匹配" : (index + 1) + "/" + total);
        previous.setEnabled(total > 1);
        next.setEnabled(total > 1);
    }

    private void search() {
        if (!visible() || field.length() == 0 || !Policy.workspace(page.getUrl())) return;
        searching = true;
        page.findAllAsync(field.getText().toString());
    }

    void step(boolean forward) {
        if (!visible() || !Policy.workspace(page.getUrl())) return;
        if (!searching) { removeCallbacks(submit); search(); }
        else if (next.isEnabled()) page.findNext(forward);
    }

    boolean visible() { return getVisibility() == VISIBLE; }

    void show() {
        if (!page.isAttachedToWindow() || !Policy.workspace(page.getUrl())) return;
        setVisibility(VISIBLE);
        field.requestFocus();
        field.selectAll();
        field.post(() -> {
            if (visible()) keyboard().showSoftInput(field, InputMethodManager.SHOW_IMPLICIT);
        });
    }

    private InputMethodManager keyboard() {
        return (InputMethodManager) getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
    }

    void close() {
        if (!visible()) return;
        if (field.hasFocus()) keyboard().hideSoftInputFromWindow(field.getWindowToken(), 0);
        setVisibility(GONE);
        field.setText("");
        page.requestFocus();
    }
}
