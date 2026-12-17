package tech.bogomolov.incomingsmsgateway;

import android.os.Bundle;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;

import java.util.List;

/**
 * His rules, in the order they are applied. A tap on a rule offers to delete it;
 * adding one asks for the trigger, whether it is a sender number, and the action.
 */
public class RulesActivity extends AppCompatActivity {

    private LinearLayout list;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setTheme(R.style.AppTheme_NoBar);

        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(Ui.SCREEN);
        scroll.setFillViewport(true);
        scroll.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);
        column.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        column.setPadding(Ui.dp(this, 16), Ui.dp(this, 12), Ui.dp(this, 16), Ui.dp(this, 24));
        scroll.addView(column);

        TextView hint = Ui.text(this, getString(R.string.rules_hint), 13f, Ui.TEXT_MUTED, false);
        hint.setGravity(Gravity.RIGHT);
        hint.setPadding(0, 0, 0, Ui.dp(this, 10));
        column.addView(hint);

        TextView add = Ui.text(this, getString(R.string.rule_add), 15f, Ui.VIOLET, true);
        add.setGravity(Gravity.RIGHT);
        add.setPadding(0, Ui.dp(this, 4), 0, Ui.dp(this, 14));
        add.setOnClickListener(v -> ask());
        column.addView(add);

        list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        column.addView(list);

        setContentView(scroll);
        Ui.attachTopBar(this, R.string.rules_title);
        AppLock.applyTo(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        SettingsGate.apply(this);
        render();
    }

    private void render() {
        if (list == null) {
            return;
        }
        list.removeAllViews();
        final List<Rules.Rule> rules = Rules.all(this);
        if (rules.isEmpty()) {
            TextView empty = Ui.text(this, getString(R.string.rules_empty), 14f, Ui.TEXT_MUTED, false);
            empty.setGravity(Gravity.RIGHT);
            list.addView(empty);
            return;
        }
        for (int i = 0; i < rules.size(); i++) {
            final int index = i;
            final Rules.Rule rule = rules.get(i);
            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
            card.setBackground(Ui.rounded(Ui.CARD, Ui.RADIUS_CARD, this));
            card.setPadding(Ui.dp(this, 14), Ui.dp(this, 12), Ui.dp(this, 14), Ui.dp(this, 12));
            LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            params.bottomMargin = Ui.dp(this, 10);
            card.setLayoutParams(params);

            TextView trigger = Ui.text(this, rule.trigger, 15f, Ui.TEXT, true);
            trigger.setGravity(Gravity.RIGHT);
            card.addView(trigger);

            TextView meta = Ui.text(this,
                    getString(rule.sender ? R.string.rule_kind_sender : R.string.rule_kind_word)
                            + " \u00b7 " + rule.actionLabel(this),
                    13f, Ui.TEXT_MUTED, false);
            meta.setGravity(Gravity.RIGHT);
            meta.setPadding(0, Ui.dp(this, 4), 0, 0);
            card.addView(meta);

            card.setOnClickListener(v -> confirmDelete(index, rule));
            card.setClickable(true);
            list.addView(card);
        }
    }

    private void confirmDelete(final int index, final Rules.Rule rule) {
        new AlertDialog.Builder(this, R.style.AppTheme_Dialog)
                .setMessage(getString(R.string.rule_delete_ask, rule.trigger))
                .setNegativeButton(R.string.btn_cancel, null)
                .setPositiveButton(R.string.rule_delete, (dialog, which) -> {
                    Rules.remove(RulesActivity.this, index);
                    ActivityLog.add(RulesActivity.this,
                            getString(R.string.log_rule_removed, rule.trigger));
                    render();
                })
                .show();
    }

    private void ask() {
        LinearLayout body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        body.setPadding(Ui.dp(this, 20), Ui.dp(this, 16), Ui.dp(this, 20), Ui.dp(this, 8));

        final EditText trigger = new EditText(this);
        trigger.setHint(R.string.rule_trigger_hint);
        trigger.setTextSize(14f);
        trigger.setTextColor(Ui.TEXT);
        trigger.setHintTextColor(Ui.TEXT_MUTED);
        trigger.setBackgroundResource(R.drawable.field_box);
        trigger.setPadding(Ui.dp(this, 14), Ui.dp(this, 8), Ui.dp(this, 14), Ui.dp(this, 8));
        trigger.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        body.addView(trigger);

        final Toggle sender = new Toggle(this);
        sender.setText(getString(R.string.rule_kind_sender));
        sender.setTextSize(15f);
        sender.setTextColor(Ui.TEXT);
        LinearLayout.LayoutParams senderParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        senderParams.topMargin = Ui.dp(this, 8);
        body.addView(sender, senderParams);

        final RadioGroup group = new RadioGroup(this);
        group.setLayoutDirection(View.LAYOUT_DIRECTION_RTL);
        final String[] actions = new String[]{
                Rules.IGNORE, Rules.FLAG, Rules.CONFIRM};
        final int[] labels = new int[]{
                R.string.rule_action_ignore, R.string.rule_action_flag, R.string.rule_action_confirm};
        for (int i = 0; i < actions.length; i++) {
            RadioButton button = new RadioButton(this);
            button.setId(i + 1);
            button.setText(getString(labels[i]));
            button.setTextSize(15f);
            button.setTextColor(Ui.TEXT);
            group.addView(button);
        }
        group.check(1);
        body.addView(group);

        new AlertDialog.Builder(this, R.style.AppTheme_Dialog)
                .setView(body)
                .setNegativeButton(R.string.btn_cancel, null)
                .setPositiveButton(R.string.btn_save, (dialog, which) -> {
                    String text = trigger.getText() == null ? "" : trigger.getText().toString().trim();
                    if (text.isEmpty()) {
                        Toast.makeText(this, getString(R.string.rule_needs_trigger),
                                Toast.LENGTH_SHORT).show();
                        return;
                    }
                    Rules.Rule rule = new Rules.Rule();
                    rule.trigger = text;
                    rule.sender = sender.isChecked();
                    int checked = group.getCheckedRadioButtonId();
                    rule.action = actions[Math.max(0, Math.min(2, checked - 1))];
                    Rules.add(this, rule);
                    ActivityLog.add(this, getString(R.string.log_rule_added, text));
                    render();
                })
                .show();
    }
}
