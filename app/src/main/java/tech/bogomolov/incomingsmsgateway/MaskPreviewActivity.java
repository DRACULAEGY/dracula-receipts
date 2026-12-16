package tech.bogomolov.incomingsmsgateway;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.os.Bundle;
import android.text.Editable;
import android.text.Spanned;
import android.text.TextWatcher;
import android.text.style.BackgroundColorSpan;
import android.widget.Button;
import android.widget.EditText;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The step between «نسخ نموذج مموّه» and the clipboard.
 *
 * It shows exactly what will be copied, with every digit the masker could not
 * remove highlighted, and the text is editable so he can delete or retype anything
 * that is still his before it leaves the phone. Nothing is copied until he presses
 * «انسخ النموذج».
 *
 * The digits still visible fall into these groups, and they are why this screen
 * exists:
 *   - numbers written as words (ألفين, مية)
 *   - a short number with no amount or reference word near it
 *   - digits inside a word that also has letters (TRX88A9), where the masker only
 *     touches runs of four or more
 *   - the first digit of an amount, kept on purpose so the decimal shape survives
 *   - a sender label that carries letters, kept on purpose because it names the format
 */
public class MaskPreviewActivity extends AppCompatActivity {

    public static final String EXTRA_SENDER = "sender";
    public static final String EXTRA_BODY = "body";

    private static final Pattern DIGIT_RUN = Pattern.compile("[\\p{Nd}]+");

    private EditText editor;

    @Override
    protected void attachBaseContext(Context newBase) {
        super.attachBaseContext(ArabicLocale.wrap(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_mask_preview);
        AppLock.applyTo(this);

        String sender = getIntent().getStringExtra(EXTRA_SENDER);
        String body = getIntent().getStringExtra(EXTRA_BODY);
        String masked = SmsMasker.maskedModel(sender, body);

        editor = findViewById(R.id.mask_editor);
        editor.setText(masked);
        editor.setSelection(masked.length());
        highlightDigits(editor.getText());

        editor.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                highlightDigits(s);
            }
        });

        TextView limits = findViewById(R.id.mask_limits);
        limits.setText(R.string.mask_limits);

        Button copy = findViewById(R.id.mask_copy);
        copy.setOnClickListener(v -> {
            String text = editor.getText().toString();
            ClipboardManager clipboard =
                    (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (clipboard != null) {
                clipboard.setPrimaryClip(ClipData.newPlainText("sms", text));
                Toast.makeText(this, R.string.inbox_masked_copied, Toast.LENGTH_SHORT).show();
                finish();
            }
        });

        Button cancel = findViewById(R.id.mask_cancel);
        cancel.setOnClickListener(v -> finish());
    }

    /** Marks every digit the masker left behind, so he can see what is still his. */
    private void highlightDigits(Editable text) {
        BackgroundColorSpan[] existing = text.getSpans(0, text.length(), BackgroundColorSpan.class);
        for (BackgroundColorSpan span : existing) {
            text.removeSpan(span);
        }
        Matcher matcher = DIGIT_RUN.matcher(text.toString());
        while (matcher.find()) {
            text.setSpan(new BackgroundColorSpan(0x66FF3B30),
                    matcher.start(), matcher.end(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
    }
}
