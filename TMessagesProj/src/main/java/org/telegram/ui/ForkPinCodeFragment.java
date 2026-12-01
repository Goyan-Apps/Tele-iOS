package org.telegram.ui;

import android.content.Context;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.text.method.PasswordTransformationMethod;
import android.view.Gravity;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.ActionBarMenu;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.EditTextBoldCursor;
import org.telegram.ui.Components.LayoutHelper;

import java.util.function.Consumer;

// Tele iOS: 4-digit PIN entry for hidden chats (b78 fork feature, single-field variant).
public class ForkPinCodeFragment extends BaseFragment {

    public interface Validator {
        boolean check(String code);
    }

    private final CharSequence titleText;
    private final CharSequence infoText;
    private final Validator validator;
    private final Runnable onVerified;
    private final Consumer<String> onSet;

    private EditTextBoldCursor codeField;
    private TextView errorView;
    private String firstCode;
    private int attempts;

    public ForkPinCodeFragment(CharSequence title, CharSequence info, Consumer<String> setCallback) {
        titleText = title;
        infoText = info;
        validator = null;
        onVerified = null;
        onSet = setCallback;
    }

    public ForkPinCodeFragment(CharSequence title, CharSequence info, Validator v, Runnable ok) {
        titleText = title;
        infoText = info;
        validator = v;
        onVerified = ok;
        onSet = null;
    }

    @Override
    public View createView(Context context) {
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setTitle(titleText);
        actionBar.setAllowOverlayTitle(false);
        actionBar.setCastShadows(true);
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override
            public void onItemClick(int id) {
                if (id == -1) {
                    finishFragment();
                }
            }
        });

        ScrollView scrollView = new ScrollView(context);
        scrollView.setFillViewport(true);
        LinearLayout layout = new LinearLayout(context);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setGravity(Gravity.CENTER_HORIZONTAL);
        scrollView.addView(layout, LayoutHelper.createFrame(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        layout.setPadding(AndroidUtilities.dp(24), AndroidUtilities.dp(40), AndroidUtilities.dp(24), 0);

        TextView info = new TextView(context);
        info.setTextSize(15);
        info.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteGrayText2));
        info.setGravity(Gravity.CENTER);
        info.setText(infoText);
        layout.addView(info, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 0, 16, 8, 16));

        codeField = new EditTextBoldCursor(context);
        codeField.setTextSize(24);
        codeField.setInputType(InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_VARIATION_PASSWORD);
        codeField.setFilters(new InputFilter[]{new InputFilter.LengthFilter(4)});
        codeField.setTransformationMethod(PasswordTransformationMethod.getInstance());
        codeField.setMaxLines(1);
        codeField.setGravity(Gravity.CENTER);
        codeField.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlackText));
        codeField.setHintTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteHintText));
        codeField.setBackgroundDrawable(Theme.createEditTextDrawable(context, false));
        codeField.setPadding(AndroidUtilities.dp(16), AndroidUtilities.dp(12), AndroidUtilities.dp(16), AndroidUtilities.dp(12));
        layout.addView(codeField, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL, 24, 24, 24, 0));

        errorView = new TextView(context);
        errorView.setTextSize(14);
        errorView.setTextColor(Theme.getColor(Theme.key_text_RedRegular));
        errorView.setGravity(Gravity.CENTER);
        errorView.setVisibility(View.GONE);
        layout.addView(errorView, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL, 24, 16, 24, 0));

        TextView okButton = new TextView(context);
        okButton.setTextSize(16);
        okButton.setTypeface(AndroidUtilities.bold());
        okButton.setTextColor(Theme.getColor(Theme.key_windowBackgroundWhiteBlueText2));
        okButton.setGravity(Gravity.CENTER);
        okButton.setBackgroundDrawable(Theme.createSimpleSelectorRoundRectDrawable(AndroidUtilities.dp(24), Theme.getColor(Theme.key_windowBackgroundWhiteBlueText2) & 0x14ffffff, Theme.getColor(Theme.key_windowBackgroundWhiteBlueText2) & 0x2effffff));
        okButton.setText(LocaleController.getString(R.string.OK).toUpperCase());
        okButton.setPadding(AndroidUtilities.dp(40), AndroidUtilities.dp(14), AndroidUtilities.dp(40), AndroidUtilities.dp(14));
        okButton.setOnClickListener(v -> submit());
        layout.addView(okButton, LayoutHelper.createLinear(LayoutHelper.WRAP_CONTENT, LayoutHelper.WRAP_CONTENT, Gravity.CENTER_HORIZONTAL, 24, 24, 24, 0));

        codeField.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {
            }

            @Override
            public void onTextChanged(CharSequence s, int start, int before, int count) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                if (s != null && s.length() == 4) {
                    submit();
                }
            }
        });

        fragmentView = scrollView;
        return fragmentView;
    }

    private void submit() {
        if (getParentActivity() == null || codeField == null) {
            return;
        }
        String code = codeField.getText() == null ? "" : codeField.getText().toString();
        if (onSet != null) {
            if (firstCode == null) {
                if (!code.matches("\\d{4}")) {
                    showError(LocaleController.getString(R.string.ForkgramEnterPinText));
                    return;
                }
                firstCode = code;
                codeField.setText("");
                errorView.setVisibility(View.GONE);
                AndroidUtilities.showKeyboard(codeField);
                return;
            }
            if (!firstCode.equals(code)) {
                firstCode = null;
                showError(LocaleController.getString(R.string.ForkSettingsLockCodesDoNotMatch));
                return;
            }
            AndroidUtilities.hideKeyboard(codeField);
            finishFragment(false);
            onSet.accept(code);
            return;
        }
        if (validator != null && validator.check(code)) {
            AndroidUtilities.hideKeyboard(codeField);
            finishFragment(false);
            if (onVerified != null) {
                onVerified.run();
            }
            return;
        }
        attempts++;
        showError(attempts % 5 == 0 && attempts > 0
                ? LocaleController.getString(R.string.ForkHiddenAccountUnlockCooldown).replace("%d", "30")
                : LocaleController.getString(R.string.WrongCode));
    }

    private void showError(CharSequence text) {
        errorView.setText(text);
        errorView.setVisibility(View.VISIBLE);
        codeField.setText("");
        AndroidUtilities.shakeViewSpring(codeField, 10.0f);
    }

    @Override
    public void onBecomeFullyVisible() {
        super.onBecomeFullyVisible();
        if (codeField != null) {
            codeField.requestFocus();
            AndroidUtilities.showKeyboard(codeField);
        }
    }

    @Override
    public boolean isLightStatusBar() {
        return false;
    }
}
