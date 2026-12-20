package dev.lexiconlens;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.method.LinkMovementMethod;
import android.text.style.ClickableSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class MainActivity extends Activity {
    private static final int REQ_OVERLAY = 101;
    private static final int REQ_CAPTURE = 102;
    private static final int REQ_NOTIF = 103;
    private static final String REPO_CHANGELOG_URL =
            "https://github.com/neptalu0/lexicon-app/blob/main/CHANGELOG.md";
    private static final String REPO_CHANGELOG_RAW_URL =
            "https://raw.githubusercontent.com/neptalu0/lexicon-app/main/CHANGELOG.md";
    private static final String REPO_RELEASES_URL =
            "https://github.com/neptalu0/lexicon-app/releases/latest";
    private static final String REPO_ISSUES_URL =
            "https://github.com/neptalu0/lexicon-app/issues/";
    private static final String REPO_BASE_URL =
            "https://github.com/neptalu0/lexicon-app";
    private static final Pattern MD_LINK_PATTERN = Pattern.compile(
            "\\[([^\\]]+)\\]\\((https?://[^)\\s]+)\\)|(https?://[^\\s<>()]+)|(?<![A-Za-z0-9_])#(\\d+)\\b");

    private EditText baseUrlInput;
    private EditText apiKeyInput;
    private EditText modelInput;
    private EditText maxWidthInput;
    private EditText maxTokensInput;
    private EditText temperatureInput;
    private EditText promptInput;
    private LinearLayout advancedContent;
    private TextView advancedHeaderTitle;
    private boolean advancedExpanded = false;
    private boolean advancedAcknowledged = false;
    private LinearLayout updatesContent;
    private TextView updatesHeaderTitle;
    private TextView changelogText;
    private boolean updatesExpanded = false;
    private boolean changelogLoading = false;
    private CharSequence cachedChangelog = null;
    private TextView statusText;
    private Button toggleBtn;
    private Button aiToggleBtn;
    private Button gameVol1Btn;
    private Button gameVol2Btn;
    private TextView gameVersionHint;
    private LinearLayout apiContent;
    private TextView apiHeaderTitle;
    private boolean apiExpanded = false;
    private EditText manualLettersInput;
    private TextView manualResultsText;
    private Button manualCalcBtn;
    private boolean manualSolving = false;
    private boolean pendingManualStart = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        buildUi();
        loadValues();
        updateStatus();
    }

    @Override
    protected void onResume() {
        super.onResume();
        updateStatus();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (manualLettersInput != null) {
            saveManualDraft(manualLettersInput.getText().toString());
        }
    }

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(0xFF14110D);
        scroll.setFillViewport(true);
        scroll.setClipToPadding(false);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        final int padL = dp(20);
        final int padT = dp(24);
        final int padR = dp(20);
        final int padB = dp(28);
        root.setPadding(padL, padT + dp(12), padR, padB);
        scroll.addView(root);
        applySystemBarInsets(scroll, root, padL, padT, padR, padB);

        TextView title = new TextView(this);
        title.setText("Lexicon Lens");
        title.setTextColor(0xFFF7D694);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("Offline floating anagram solver with built-in keypad — no API key required. Expand \"Have API?\" below for live screen scanning and full damage math.");
        subtitle.setTextColor(0xFFCBB68E);
        subtitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        subtitle.setPadding(0, dp(4), 0, dp(16));
        root.addView(subtitle);

        statusText = new TextView(this);
        statusText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        statusText.setPadding(dp(12), dp(10), dp(12), dp(10));
        GradientDrawable statusBg = new GradientDrawable();
        statusBg.setColor(0xFF221C15);
        statusBg.setCornerRadius(dp(10));
        statusBg.setStroke(dp(1), 0xFF5D4826);
        statusText.setBackground(statusBg);
        root.addView(statusText);

        addLabel(root, "Game Version (Dictionary)");
        LinearLayout gameRow = new LinearLayout(this);
        gameRow.setOrientation(LinearLayout.HORIZONTAL);
        gameVol1Btn = makeSmallButton("Vol. 1 (Original)", 0xFF2F261C, 0xFFCBB68E, 0xFF5D4826);
        gameVol1Btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        gameVol1Btn.setPadding(dp(10), dp(9), dp(10), dp(9));
        gameVol1Btn.setOnClickListener(v -> selectGameVersion(Prefs.GAME_VOL1));
        LinearLayout.LayoutParams g1Lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        g1Lp.rightMargin = dp(8);
        gameRow.addView(gameVol1Btn, g1Lp);

        gameVol2Btn = makeSmallButton("Vol. 2", 0xFF2F261C, 0xFFCBB68E, 0xFF5D4826);
        gameVol2Btn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        gameVol2Btn.setPadding(dp(10), dp(9), dp(10), dp(9));
        gameVol2Btn.setOnClickListener(v -> selectGameVersion(Prefs.GAME_VOL2));
        gameRow.addView(gameVol2Btn, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
        root.addView(gameRow);

        gameVersionHint = new TextView(this);
        gameVersionHint.setTextColor(0xFFB5A27D);
        gameVersionHint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        gameVersionHint.setPadding(0, dp(5), 0, 0);
        root.addView(gameVersionHint);

        // Primary mode: Basic offline anagram solver (No API) + floating keypad overlay.
        LinearLayout manualCard = new LinearLayout(this);
        manualCard.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable manBg = new GradientDrawable();
        manBg.setColor(0xFF1D1A15);
        manBg.setCornerRadius(dp(10));
        manBg.setStroke(dp(1), 0xFF8E6C31);
        manualCard.setBackground(manBg);
        manualCard.setPadding(dp(12), dp(11), dp(12), dp(11));
        LinearLayout.LayoutParams manCardLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        manCardLp.topMargin = dp(16);

        TextView manualTitle = new TextView(this);
        manualTitle.setText("Basic Anagram Solver (No API)");
        manualTitle.setTextColor(0xFFF7D694);
        manualTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        manualTitle.setTypeface(Typeface.DEFAULT_BOLD);
        manualCard.addView(manualTitle);

        TextView noApiWarn = new TextView(this);
        noApiWarn.setText("⚠ No API mode: Finds longest dictionary words only — NO damage heart math, gems, hazards, potions, treasures, or boss debuffs.");
        noApiWarn.setTextColor(0xFFFFCF99);
        noApiWarn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        noApiWarn.setPadding(dp(10), dp(7), dp(10), dp(7));
        GradientDrawable noApiBg = new GradientDrawable();
        noApiBg.setColor(0xFF332316);
        noApiBg.setCornerRadius(dp(8));
        noApiBg.setStroke(dp(1), 0xFF9A6628);
        noApiWarn.setBackground(noApiBg);
        LinearLayout.LayoutParams noApiLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        noApiLp.topMargin = dp(8);
        manualCard.addView(noApiWarn, noApiLp);

        toggleBtn = makeButton("Start Manual Overlay (No API)", 0xFFF0B849, 0xFF1A140E, 0xFFF7D694);
        toggleBtn.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams toggleLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        toggleLp.topMargin = dp(10);
        toggleBtn.setOnClickListener(v -> onManualOverlayClicked());
        manualCard.addView(toggleBtn, toggleLp);

        TextView manualHint = new TextView(this);
        manualHint.setText("Use the floating bubble inside the game to tap all 16 letters on the built-in translucent keypad — you can see the game board underneath with no app switching or screen-capture prompt. Or type a board right here:");
        manualHint.setTextColor(0xFFCBB68E);
        manualHint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        manualHint.setPadding(0, dp(10), 0, dp(6));
        manualCard.addView(manualHint);

        manualLettersInput = makeInput("e.g. IEMU KRLG ELDO OOUI (Q = QU)",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS | InputType.TYPE_TEXT_FLAG_MULTI_LINE | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        manualLettersInput.setMinLines(2);
        manualLettersInput.setGravity(Gravity.TOP | Gravity.START);
        manualLettersInput.setTypeface(Typeface.MONOSPACE);
        manualCard.addView(manualLettersInput);

        LinearLayout manBtnRow = new LinearLayout(this);
        manBtnRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams manBtnLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        manBtnLp.topMargin = dp(8);

        manualCalcBtn = makeSmallButton("Calculate Words", 0xFF3A2F1F, 0xFFF7D694, 0xFF8E6C31);
        manualCalcBtn.setTypeface(Typeface.DEFAULT_BOLD);
        manualCalcBtn.setPadding(dp(10), dp(9), dp(10), dp(9));
        manualCalcBtn.setOnClickListener(v -> runManualSolver());
        LinearLayout.LayoutParams calcLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        calcLp.rightMargin = dp(6);
        manBtnRow.addView(manualCalcBtn, calcLp);

        Button manualClearBtn = makeSmallButton("Clear", 0xFF2F261C, 0xFFCBB68E, 0xFF5D4826);
        manualClearBtn.setPadding(dp(14), dp(9), dp(14), dp(9));
        manualClearBtn.setOnClickListener(v -> {
            manualLettersInput.setText("");
            manualResultsText.setText("Type board letters above, then tap Calculate Words.");
            saveManualDraft("");
        });
        manBtnRow.addView(manualClearBtn, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        manualCard.addView(manBtnRow, manBtnLp);

        manualResultsText = new TextView(this);
        manualResultsText.setText("Type board letters above, then tap Calculate Words.");
        manualResultsText.setTextColor(0xFFEAE0CE);
        manualResultsText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        manualResultsText.setTypeface(Typeface.MONOSPACE);
        manualResultsText.setLineSpacing(dp(2), 1.1f);
        manualResultsText.setTextIsSelectable(true);
        manualResultsText.setPadding(dp(10), dp(8), dp(10), dp(8));
        GradientDrawable manResBg = new GradientDrawable();
        manResBg.setColor(0xFF14110D);
        manResBg.setCornerRadius(dp(8));
        manResBg.setStroke(dp(1), 0xFF473A26);
        manualResultsText.setBackground(manResBg);
        LinearLayout.LayoutParams manResLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        manResLp.topMargin = dp(8);
        manualCard.addView(manualResultsText, manResLp);

        root.addView(manualCard, manCardLp);

        // Collapsed AI Vision dropdown for users with an OpenAI-compatible vision API.
        LinearLayout apiCard = new LinearLayout(this);
        apiCard.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable apiBg = new GradientDrawable();
        apiBg.setColor(0xFF1B1813);
        apiBg.setCornerRadius(dp(10));
        apiBg.setStroke(dp(1), 0xFF6B5836);
        apiCard.setBackground(apiBg);
        apiCard.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams apiCardLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        apiCardLp.topMargin = dp(16);

        LinearLayout apiHeader = new LinearLayout(this);
        apiHeader.setOrientation(LinearLayout.VERTICAL);

        apiHeaderTitle = new TextView(this);
        apiHeaderTitle.setText("▸ Have API? Unlock Full AI Vision & Damage Calculator");
        apiHeaderTitle.setTextColor(0xFFF7D694);
        apiHeaderTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        apiHeaderTitle.setTypeface(Typeface.DEFAULT_BOLD);
        apiHeader.addView(apiHeaderTitle);

        TextView apiHeaderSub = new TextView(this);
        apiHeaderSub.setText("Auto-scan screenshots and compute damage from gems, treasures, potions, armor & boss debuffs.");
        apiHeaderSub.setTextColor(0xFFB5A27D);
        apiHeaderSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        apiHeaderSub.setPadding(0, dp(2), 0, 0);
        apiHeader.addView(apiHeaderSub);

        apiHeader.setOnClickListener(v -> toggleApiSection());
        apiCard.addView(apiHeader);

        apiContent = new LinearLayout(this);
        apiContent.setOrientation(LinearLayout.VERTICAL);
        apiContent.setVisibility(View.GONE);
        LinearLayout.LayoutParams apiContentLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        apiContentLp.topMargin = dp(6);

        addLabel(apiContent, "OpenAI-compatible Base URL");
        baseUrlInput = makeInput("https://api.openai.com/v1", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        apiContent.addView(baseUrlInput);

        addLabel(apiContent, "API Key (optional for local endpoints)");
        apiKeyInput = makeInput("sk-...", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        apiContent.addView(apiKeyInput);

        addLabel(apiContent, "Vision Model");
        modelInput = makeInput("gpt-4o-mini", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        apiContent.addView(modelInput);

        addLabel(apiContent, "Max Screenshot Width (px, 512–2400)");
        maxWidthInput = makeInput("1280", InputType.TYPE_CLASS_NUMBER);
        apiContent.addView(maxWidthInput);

        LinearLayout genRow = new LinearLayout(this);
        genRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams genRowLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        genRowLp.topMargin = dp(10);

        LinearLayout tokCol = new LinearLayout(this);
        tokCol.setOrientation(LinearLayout.VERTICAL);
        TextView tokLbl = new TextView(this);
        tokLbl.setText("Max Tokens");
        tokLbl.setTextColor(0xFFE7D3AA);
        tokLbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tokLbl.setPadding(0, dp(4), 0, dp(6));
        tokCol.addView(tokLbl);
        maxTokensInput = makeInput("1600", InputType.TYPE_CLASS_NUMBER);
        tokCol.addView(maxTokensInput);
        LinearLayout.LayoutParams tokLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        tokLp.rightMargin = dp(8);
        genRow.addView(tokCol, tokLp);

        LinearLayout tempCol = new LinearLayout(this);
        tempCol.setOrientation(LinearLayout.VERTICAL);
        TextView tempLbl = new TextView(this);
        tempLbl.setText("Temperature (0–2)");
        tempLbl.setTextColor(0xFFE7D3AA);
        tempLbl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tempLbl.setPadding(0, dp(4), 0, dp(6));
        tempCol.addView(tempLbl);
        temperatureInput = makeInput("0.1", InputType.TYPE_CLASS_NUMBER | InputType.TYPE_NUMBER_FLAG_DECIMAL);
        tempCol.addView(temperatureInput);
        genRow.addView(tempCol, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        apiContent.addView(genRow, genRowLp);

        // Collapsible Advanced section wrapping the raw JSON prompt so casual users don't accidentally break parsing.
        LinearLayout advancedCard = new LinearLayout(this);
        advancedCard.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable advBg = new GradientDrawable();
        advBg.setColor(0xFF211614);
        advBg.setCornerRadius(dp(10));
        advBg.setStroke(dp(1), 0xFF8C3B32);
        advancedCard.setBackground(advBg);
        advancedCard.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams advCardLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        advCardLp.topMargin = dp(14);

        LinearLayout advancedHeader = new LinearLayout(this);
        advancedHeader.setOrientation(LinearLayout.VERTICAL);

        advancedHeaderTitle = new TextView(this);
        advancedHeaderTitle.setText("▸ Advanced — Only touch if you know what you're doing");
        advancedHeaderTitle.setTextColor(0xFFFFB2A8);
        advancedHeaderTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        advancedHeaderTitle.setTypeface(Typeface.DEFAULT_BOLD);
        advancedHeader.addView(advancedHeaderTitle);

        TextView advancedHeaderSub = new TextView(this);
        advancedHeaderSub.setText("Raw prompt & JSON schema. Do not modify unless you understand how parsing works.");
        advancedHeaderSub.setTextColor(0xFFD99A8E);
        advancedHeaderSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        advancedHeaderSub.setPadding(0, dp(2), 0, 0);
        advancedHeader.addView(advancedHeaderSub);

        advancedHeader.setOnClickListener(v -> onAdvancedHeaderClicked());
        advancedCard.addView(advancedHeader);

        advancedContent = new LinearLayout(this);
        advancedContent.setOrientation(LinearLayout.VERTICAL);
        advancedContent.setVisibility(View.GONE);
        LinearLayout.LayoutParams advContentLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        advContentLp.topMargin = dp(10);

        TextView warnBanner = new TextView(this);
        warnBanner.setText("⚠ DANGER ZONE: Lexicon Lens expects strict JSON (\"status\", \"error\", \"context\", \"modifiers\", \"tiles\", \"plays\"). Breaking this schema disables visual cards, blocked-grid protection, modifier damage math, tile highlighting, and local word validation. If anything breaks, tap \"Reset JSON Prompt\" below.");
        warnBanner.setTextColor(0xFFFFD0C7);
        warnBanner.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        warnBanner.setPadding(dp(10), dp(8), dp(10), dp(8));
        GradientDrawable warnBg = new GradientDrawable();
        warnBg.setColor(0xFF331B17);
        warnBg.setCornerRadius(dp(8));
        warnBg.setStroke(dp(1), 0xFFB84739);
        warnBanner.setBackground(warnBg);
        LinearLayout.LayoutParams warnLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        warnLp.bottomMargin = dp(10);
        advancedContent.addView(warnBanner, warnLp);

        TextView promptLabel = new TextView(this);
        promptLabel.setText("Raw Prompt (JSON mode enables visual board & card view)");
        promptLabel.setTextColor(0xFFE7D3AA);
        promptLabel.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        promptLabel.setPadding(0, 0, 0, dp(6));
        advancedContent.addView(promptLabel);

        promptInput = makeInput("Prompt sent with screenshot",
                InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        promptInput.setMinLines(8);
        promptInput.setGravity(Gravity.TOP | Gravity.START);
        advancedContent.addView(promptInput);

        advancedCard.addView(advancedContent, advContentLp);
        apiContent.addView(advancedCard, advCardLp);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rowLp.topMargin = dp(14);

        Button saveBtn = makeButton("Save Settings", 0xFF2F261C, 0xFFF7D694, 0xFF7B5E2C);
        saveBtn.setOnClickListener(v -> {
            saveValues();
            toast("Settings saved.");
        });
        LinearLayout.LayoutParams leftLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        leftLp.rightMargin = dp(8);
        btnRow.addView(saveBtn, leftLp);

        Button resetPromptBtn = makeButton("Reset JSON Prompt", 0xFF2F261C, 0xFFCBB68E, 0xFF5D4826);
        resetPromptBtn.setOnClickListener(v -> {
            promptInput.setText(Prefs.DEFAULT_PROMPT);
            saveValues();
            toast("Strict JSON prompt restored & saved.");
        });
        LinearLayout.LayoutParams rightLp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        btnRow.addView(resetPromptBtn, rightLp);

        apiContent.addView(btnRow, rowLp);

        aiToggleBtn = makeButton("Start AI Vision Overlay", 0xFFF0B849, 0xFF1A140E, 0xFFF7D694);
        aiToggleBtn.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams aiToggleLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        aiToggleLp.topMargin = dp(12);
        aiToggleBtn.setOnClickListener(v -> onToggleClicked());
        apiContent.addView(aiToggleBtn, aiToggleLp);

        apiCard.addView(apiContent, apiContentLp);
        root.addView(apiCard, apiCardLp);

        TextView tip = new TextView(this);
        tip.setText("Tip: In Manual Overlay mode, tap the floating icon over the game to enter all 16 letters on the built-in keypad (no app switching). In AI Vision mode, tap Scan (or long-press the icon) to snapshot the board. Drag the icon down to the ✕ circle to close.");
        tip.setTextColor(0xFF9C8B6E);
        tip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tip.setPadding(0, dp(16), 0, 0);
        root.addView(tip);

        // Collapsible Updates & Changelog dropdown referencing the repo CHANGELOG.md
        LinearLayout updatesCard = new LinearLayout(this);
        updatesCard.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable updBg = new GradientDrawable();
        updBg.setColor(0xFF1D1913);
        updBg.setCornerRadius(dp(10));
        updBg.setStroke(dp(1), 0xFF5D4826);
        updatesCard.setBackground(updBg);
        updatesCard.setPadding(dp(12), dp(10), dp(12), dp(10));
        LinearLayout.LayoutParams updCardLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        updCardLp.topMargin = dp(14);

        LinearLayout updatesHeader = new LinearLayout(this);
        updatesHeader.setOrientation(LinearLayout.VERTICAL);

        updatesHeaderTitle = new TextView(this);
        updatesHeaderTitle.setText("▸ Updates & Changelog (" + getAppVersionLabel() + ")");
        updatesHeaderTitle.setTextColor(0xFFF7D694);
        updatesHeaderTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        updatesHeaderTitle.setTypeface(Typeface.DEFAULT_BOLD);
        updatesHeader.addView(updatesHeaderTitle);

        TextView updatesHeaderSub = new TextView(this);
        updatesHeaderSub.setText("View progress so far from CHANGELOG.md & GitHub Releases.");
        updatesHeaderSub.setTextColor(0xFFB5A27D);
        updatesHeaderSub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        updatesHeaderSub.setPadding(0, dp(2), 0, 0);
        updatesHeader.addView(updatesHeaderSub);

        updatesHeader.setOnClickListener(v -> toggleUpdatesSection());
        updatesCard.addView(updatesHeader);

        updatesContent = new LinearLayout(this);
        updatesContent.setOrientation(LinearLayout.VERTICAL);
        updatesContent.setVisibility(View.GONE);
        LinearLayout.LayoutParams updContentLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        updContentLp.topMargin = dp(10);

        LinearLayout linkRow = new LinearLayout(this);
        linkRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams linkRowLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        linkRowLp.bottomMargin = dp(8);

        Button openChangelogBtn = makeSmallButton("CHANGELOG.md", 0xFF2F261C, 0xFFF7D694, 0xFF7B5E2C);
        openChangelogBtn.setOnClickListener(v -> openUrl(REPO_CHANGELOG_URL));
        LinearLayout.LayoutParams b1Lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        b1Lp.rightMargin = dp(6);
        linkRow.addView(openChangelogBtn, b1Lp);

        Button openReleasesBtn = makeSmallButton("Releases", 0xFF2F261C, 0xFFF7D694, 0xFF7B5E2C);
        openReleasesBtn.setOnClickListener(v -> openUrl(REPO_RELEASES_URL));
        LinearLayout.LayoutParams b2Lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        b2Lp.rightMargin = dp(6);
        linkRow.addView(openReleasesBtn, b2Lp);

        Button refreshBtn = makeSmallButton("Refresh", 0xFF241E17, 0xFFCBB68E, 0xFF5D4826);
        refreshBtn.setOnClickListener(v -> fetchChangelog(true));
        linkRow.addView(refreshBtn, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        updatesContent.addView(linkRow, linkRowLp);

        changelogText = new TextView(this);
        changelogText.setText("Tap Refresh to load CHANGELOG.md from GitHub.");
        changelogText.setTextColor(0xFFEAE0CE);
        changelogText.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        changelogText.setTypeface(Typeface.MONOSPACE);
        changelogText.setLineSpacing(dp(2), 1.08f);
        changelogText.setTextIsSelectable(true);
        changelogText.setMovementMethod(LinkMovementMethod.getInstance());
        changelogText.setLinkTextColor(0xFFF0B849);
        changelogText.setPadding(dp(10), dp(8), dp(10), dp(8));
        GradientDrawable logBg = new GradientDrawable();
        logBg.setColor(0xFF14110D);
        logBg.setCornerRadius(dp(8));
        logBg.setStroke(dp(1), 0xFF473A26);
        changelogText.setBackground(logBg);
        updatesContent.addView(changelogText, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        updatesCard.addView(updatesContent, updContentLp);
        root.addView(updatesCard, updCardLp);

        setContentView(scroll);
        scroll.requestApplyInsets();
    }

    @SuppressWarnings("deprecation")
    private void applySystemBarInsets(View host, View target, int baseL, int baseT, int baseR, int baseB) {
        host.setOnApplyWindowInsetsListener((v, insets) -> {
            int left = 0;
            int top = 0;
            int right = 0;
            int bottom = 0;
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Insets bars = insets.getInsets(
                        WindowInsets.Type.systemBars()
                                | WindowInsets.Type.displayCutout()
                                | WindowInsets.Type.ime());
                left = bars.left;
                top = bars.top;
                right = bars.right;
                bottom = bars.bottom;
            } else {
                left = insets.getSystemWindowInsetLeft();
                top = insets.getSystemWindowInsetTop();
                right = insets.getSystemWindowInsetRight();
                bottom = insets.getSystemWindowInsetBottom();
            }
            target.setPadding(
                    baseL + left,
                    baseT + Math.max(dp(12), top),
                    baseR + right,
                    baseB + bottom);
            return insets;
        });
    }

    private void onAdvancedHeaderClicked() {
        if (advancedExpanded) {
            setAdvancedExpanded(false);
            return;
        }
        if (advancedAcknowledged) {
            setAdvancedExpanded(true);
            return;
        }
        new AlertDialog.Builder(this)
                .setTitle("⚠ Advanced Prompt Settings")
                .setMessage("Only touch this if you know what you are doing.\n\n"
                        + "This prompt controls the strict JSON schema used for visual cards, "
                        + "local tile validation, highlighting, and heart-damage icons. "
                        + "Breaking field names or rules can break the overlay.\n\n"
                        + "(If you mess it up, \"Reset JSON Prompt\" restores the default.)")
                .setNegativeButton("Go Back", null)
                .setPositiveButton("I know what I'm doing", (dialog, which) -> {
                    advancedAcknowledged = true;
                    setAdvancedExpanded(true);
                })
                .show();
    }

    private void setAdvancedExpanded(boolean expanded) {
        advancedExpanded = expanded;
        if (advancedContent != null) {
            advancedContent.setVisibility(expanded ? View.VISIBLE : View.GONE);
        }
        if (advancedHeaderTitle != null) {
            advancedHeaderTitle.setText((expanded ? "▾ " : "▸ ")
                    + "Advanced — Only touch if you know what you're doing");
        }
    }

    private void toggleUpdatesSection() {
        updatesExpanded = !updatesExpanded;
        if (updatesContent != null) {
            updatesContent.setVisibility(updatesExpanded ? View.VISIBLE : View.GONE);
        }
        if (updatesHeaderTitle != null) {
            updatesHeaderTitle.setText((updatesExpanded ? "▾ " : "▸ ")
                    + "Updates & Changelog (" + getAppVersionLabel() + ")");
        }
        if (updatesExpanded && cachedChangelog == null && !changelogLoading) {
            fetchChangelog(false);
        }
    }

    private String getAppVersionLabel() {
        try {
            String name = getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
            if (name != null && !name.isEmpty()) return "v" + name;
        } catch (Throwable ignored) {}
        return "installed";
    }

    private void openUrl(String url) {
        try {
            startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
        } catch (Throwable t) {
            toast("No browser found to open link.");
        }
    }

    private void fetchChangelog(boolean forceRefresh) {
        if (changelogLoading) return;
        if (!forceRefresh && cachedChangelog != null) {
            if (changelogText != null) changelogText.setText(cachedChangelog);
            return;
        }
        changelogLoading = true;
        if (changelogText != null) {
            changelogText.setText("Fetching CHANGELOG.md from GitHub...");
        }
        Thread t = new Thread(() -> {
            CharSequence result;
            boolean ok = false;
            HttpURLConnection conn = null;
            try {
                URL url = new URL(REPO_CHANGELOG_RAW_URL);
                conn = (HttpURLConnection) url.openConnection();
                conn.setRequestMethod("GET");
                conn.setConnectTimeout(6000);
                conn.setReadTimeout(8000);
                conn.setRequestProperty("User-Agent", "LexiconLens");
                int code = conn.getResponseCode();
                if (code >= 200 && code < 300) {
                    InputStream is = conn.getInputStream();
                    ByteArrayOutputStream bos = new ByteArrayOutputStream();
                    byte[] buf = new byte[4096];
                    int n;
                    int maxBytes = 64 * 1024;
                    while ((n = is.read(buf)) != -1 && bos.size() < maxBytes) {
                        bos.write(buf, 0, Math.min(n, maxBytes - bos.size()));
                    }
                    is.close();
                    String md = new String(bos.toByteArray(), StandardCharsets.UTF_8).trim();
                    result = formatChangelogWithLinks(md);
                    ok = result != null && result.length() > 0;
                } else {
                    result = "Couldn't load CHANGELOG.md (HTTP " + code + ").\nTap \"CHANGELOG.md\" or \"Releases\" above to view online.";
                }
            } catch (Throwable err) {
                result = "Offline or GitHub unreachable.\nTap \"CHANGELOG.md\" or \"Releases\" above to view online.";
            } finally {
                if (conn != null) conn.disconnect();
            }
            final CharSequence display = result;
            final boolean fetchedOk = ok;
            runOnUiThread(() -> {
                changelogLoading = false;
                if (isFinishing() || (Build.VERSION.SDK_INT >= 17 && isDestroyed())) {
                    return;
                }
                if (fetchedOk) {
                    cachedChangelog = display;
                }
                if (changelogText != null) {
                    changelogText.setText(display);
                }
            });
        }, "changelog-fetch");
        t.setDaemon(true);
        t.start();
    }

    private void selectGameVersion(String version) {
        Prefs.setGameVersion(this, version);
        updateGameVersionButtons();
    }

    private void updateGameVersionButtons() {
        String ver = Prefs.getGameVersion(this);
        boolean isV2 = Prefs.GAME_VOL2.equals(ver);
        styleSegmentButton(gameVol1Btn, !isV2);
        styleSegmentButton(gameVol2Btn, isV2);
        if (gameVersionHint != null) {
            gameVersionHint.setText(isV2
                    ? "Active wordlist: Vol. 2 (191,700 words) — filters both Vision scans & Manual solver."
                    : "Active wordlist: Vol. 1 (151,381 words) — filters both Vision scans & Manual solver.");
        }
    }

    private void styleSegmentButton(Button btn, boolean active) {
        if (btn == null) return;
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(active ? 0xFFF0B849 : 0xFF241E17);
        bg.setCornerRadius(dp(8));
        bg.setStroke(dp(1), active ? 0xFFF7D694 : 0xFF5D4826);
        btn.setBackground(bg);
        btn.setTextColor(active ? 0xFF1A140E : 0xFFCBB68E);
        btn.setTypeface(active ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
    }

    private CharSequence formatChangelogWithLinks(String md) {
        if (md == null) return "";
        SpannableStringBuilder out = new SpannableStringBuilder();
        String[] lines = md.replace("\r\n", "\n").split("\n");
        for (String raw : lines) {
            String line = raw.trim();
            if (line.isEmpty()) {
                if (out.length() > 0 && out.charAt(out.length() - 1) != '\n') {
                    out.append('\n');
                }
                out.append('\n');
                continue;
            }
            if (line.startsWith("# ")) {
                continue; // omit top-level "# Changelog" heading inside card
            }
            boolean isHeading = false;
            if (line.startsWith("## ")) {
                isHeading = true;
                line = line.substring(3).trim();
                if (out.length() > 0) {
                    int n = out.length();
                    if (out.charAt(n - 1) != '\n') out.append('\n');
                }
            } else if (line.startsWith("### ")) {
                isHeading = true;
                line = line.substring(4).trim();
            } else if (line.startsWith("- ")) {
                line = "• " + line.substring(2);
            }
            line = line.replace("**", "").replace("`", "");
            int startIdx = out.length();
            appendLineWithLinks(out, line);
            if (isHeading && out.length() > startIdx) {
                out.setSpan(new StyleSpan(Typeface.BOLD), startIdx, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.setSpan(new ForegroundColorSpan(0xFFF7D694), startIdx, out.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            out.append('\n');
        }
        // Collapse excessive blank lines by rebuilding trimmed trailing newlines
        while (out.length() > 0 && Character.isWhitespace(out.charAt(out.length() - 1))) {
            out.delete(out.length() - 1, out.length());
        }
        return out;
    }

    private void appendLineWithLinks(SpannableStringBuilder out, String line) {
        Matcher m = MD_LINK_PATTERN.matcher(line);
        int cursor = 0;
        while (m.find()) {
            out.append(line, cursor, m.start());
            String label;
            String targetUrl;
            if (m.group(1) != null && m.group(2) != null) {
                label = m.group(1);
                targetUrl = m.group(2);
            } else if (m.group(3) != null) {
                label = m.group(3);
                targetUrl = m.group(3);
                // Strip trailing sentence punctuation from bare URLs
                while (label.endsWith(".") || label.endsWith(",") || label.endsWith(";") || label.endsWith(")")) {
                    label = label.substring(0, label.length() - 1);
                    targetUrl = label;
                }
            } else {
                String num = m.group(4);
                label = "#" + num;
                targetUrl = REPO_ISSUES_URL + num;
            }
            final String href = targetUrl;
            int spanStart = out.length();
            out.append(label);
            int spanEnd = out.length();
            if (spanEnd > spanStart) {
                out.setSpan(new ClickableSpan() {
                    @Override
                    public void onClick(View widget) {
                        openUrl(href);
                    }
                }, spanStart, spanEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                out.setSpan(new ForegroundColorSpan(0xFFF0B849), spanStart, spanEnd, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            }
            cursor = m.end();
        }
        if (cursor < line.length()) {
            out.append(line, cursor, line.length());
        }
    }

    private Button makeSmallButton(String text, int bgColor, int fgColor, int strokeColor) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(fgColor);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        b.setPadding(dp(8), dp(6), dp(8), dp(6));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(bgColor);
        bg.setCornerRadius(dp(8));
        bg.setStroke(dp(1), strokeColor);
        b.setBackground(bg);
        return b;
    }

    private void addLabel(LinearLayout parent, String text) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(0xFFE7D3AA);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        tv.setPadding(0, dp(14), 0, dp(6));
        parent.addView(tv);
    }

    private EditText makeInput(String hint, int inputType) {
        EditText et = new EditText(this);
        et.setHint(hint);
        et.setHintTextColor(0xFF7B6B52);
        et.setTextColor(0xFFF6EFE2);
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        et.setInputType(inputType);
        et.setPadding(dp(12), dp(10), dp(12), dp(10));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF211B14);
        bg.setCornerRadius(dp(8));
        bg.setStroke(dp(1), 0xFF5D4826);
        et.setBackground(bg);
        return et;
    }

    private Button makeButton(String text, int bgColor, int fgColor, int strokeColor) {
        Button b = new Button(this);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextColor(fgColor);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        b.setPadding(dp(14), dp(12), dp(14), dp(12));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(bgColor);
        bg.setCornerRadius(dp(10));
        bg.setStroke(dp(1), strokeColor);
        b.setBackground(bg);
        return b;
    }

    private void loadValues() {
        baseUrlInput.setText(Prefs.getBaseUrl(this));
        apiKeyInput.setText(Prefs.getApiKey(this));
        modelInput.setText(Prefs.getModel(this));
        maxWidthInput.setText(String.valueOf(Prefs.getMaxWidth(this)));
        maxTokensInput.setText(String.valueOf(Prefs.getMaxTokens(this)));
        temperatureInput.setText(String.valueOf(Prefs.getTemperature(this)));
        promptInput.setText(Prefs.getPrompt(this));
        updateGameVersionButtons();
        if (manualLettersInput != null) {
            String draft = Prefs.of(this).getString("manual_board_draft", "");
            manualLettersInput.setText(draft);
        }
    }

    private void saveManualDraft(String text) {
        Prefs.setManualDraft(this, text);
    }

    private void toggleApiSection() {
        apiExpanded = !apiExpanded;
        if (apiContent != null) {
            apiContent.setVisibility(apiExpanded ? View.VISIBLE : View.GONE);
        }
        if (apiHeaderTitle != null) {
            apiHeaderTitle.setText((apiExpanded ? "▾ " : "▸ ")
                    + "Have API? Unlock Full AI Vision & Damage Calculator");
        }
    }

    private void runManualSolver() {
        if (manualSolving) return;
        final String raw = manualLettersInput != null ? manualLettersInput.getText().toString() : "";
        saveManualDraft(raw);
        if (AnagramSolver.parseBoardTiles(raw).size() < 3) {
            if (manualResultsText != null) {
                manualResultsText.setText("Enter at least 3 letters (e.g. IEMU KRLG ELDO OOUI).");
            }
            return;
        }
        final String gameVer = Prefs.getGameVersion(this);
        final String verLabel = AnagramSolver.displayLabelFor(gameVer);
        manualSolving = true;
        if (manualCalcBtn != null) manualCalcBtn.setEnabled(false);
        if (manualResultsText != null) manualResultsText.setText("Searching " + verLabel + " dictionary...");

        Thread t = new Thread(() -> {
            String output;
            try {
                String asset = AnagramSolver.assetNameFor(gameVer);
                AnagramSolver.WordList wl = AnagramSolver.loadWordList(gameVer, getAssets().open(asset));
                AnagramSolver.Result res = AnagramSolver.solve(raw, wl.words, 40);
                StringBuilder sb = new StringBuilder();
                sb.append(verLabel).append(" · Tiles (").append(res.tiles.size()).append("): ");
                for (int i = 0; i < res.tiles.size(); i++) {
                    if (i > 0) sb.append(' ');
                    sb.append(res.tiles.get(i));
                }
                sb.append('\n');
                if (res.words.isEmpty()) {
                    sb.append("\nNo 3+ letter words found in ").append(verLabel).append('.');
                } else {
                    sb.append("Found ").append(res.totalMatches)
                            .append(" words in ").append(verLabel)
                            .append(" (top ").append(res.words.size())
                            .append(" longest; no dmg/gems/buffs):\n\n");
                    for (int i = 0; i < res.words.size(); i++) {
                        String w = res.words.get(i);
                        sb.append(i + 1).append(". ").append(w)
                                .append(" (").append(w.length()).append("L)\n");
                    }
                }
                output = sb.toString().trim();
            } catch (Throwable err) {
                output = "Solver error: " + (err.getMessage() != null ? err.getMessage() : err.toString());
            }
            final String text = output;
            runOnUiThread(() -> {
                manualSolving = false;
                if (isFinishing() || (Build.VERSION.SDK_INT >= 17 && isDestroyed())) return;
                if (manualCalcBtn != null) manualCalcBtn.setEnabled(true);
                if (manualResultsText != null) manualResultsText.setText(text);
            });
        }, "manual-anagram");
        t.setDaemon(true);
        t.start();
    }

    private void saveValues() {
        int maxW = Prefs.DEFAULT_MAX_WIDTH;
        int maxTok = Prefs.DEFAULT_MAX_TOKENS;
        float temp = Prefs.DEFAULT_TEMPERATURE;
        try {
            maxW = Integer.parseInt(maxWidthInput.getText().toString().trim());
        } catch (Throwable ignored) {}
        try {
            maxTok = Integer.parseInt(maxTokensInput.getText().toString().trim());
        } catch (Throwable ignored) {}
        try {
            temp = Float.parseFloat(temperatureInput.getText().toString().trim());
        } catch (Throwable ignored) {}
        Prefs.save(
                this,
                baseUrlInput.getText().toString(),
                apiKeyInput.getText().toString(),
                modelInput.getText().toString(),
                promptInput.getText().toString(),
                maxW,
                maxTok,
                temp
        );
    }

    private void updateStatus() {
        boolean hasOverlay = canDrawOverlays();
        boolean isRunning = OverlayService.isRunning();
        boolean hasCap = OverlayService.hasCapture();
        if (isRunning) {
            statusText.setText(hasCap
                    ? "Status: AI Vision + Manual overlay running · tap the floating icon in-game."
                    : "Status: Manual overlay (No API) running · tap the floating icon to use the built-in keypad.");
            statusText.setTextColor(0xFFA7E39F);
            toggleBtn.setText("Stop Floating Overlay");
            if (aiToggleBtn != null) {
                aiToggleBtn.setText(hasCap ? "Stop AI Vision Overlay" : "Switch to AI Vision Overlay");
            }
        } else if (!hasOverlay) {
            statusText.setText("Status: Overlay permission needed (\"Display over other apps\").");
            statusText.setTextColor(0xFFF3BA73);
            toggleBtn.setText("Grant Overlay Permission & Start");
            if (aiToggleBtn != null) {
                aiToggleBtn.setText("Grant Overlay Permission & Start AI");
            }
        } else if (Prefs.isUsingLegacyDefaultPrompt(this)) {
            statusText.setText("Tip: Ready for Manual Overlay (No API). Inside \"Have API?\", tap \"Reset JSON Prompt\" to enable blocked-grid protection.");
            statusText.setTextColor(0xFFF3BA73);
            toggleBtn.setText("Start Manual Overlay (No API)");
            if (aiToggleBtn != null) {
                aiToggleBtn.setText("Start AI Vision Overlay");
            }
        } else {
            statusText.setText("Status: Ready · start the Manual Overlay (No API), or expand \"Have API?\" for AI Vision.");
            statusText.setTextColor(0xFFCBB68E);
            toggleBtn.setText("Start Manual Overlay (No API)");
            if (aiToggleBtn != null) {
                aiToggleBtn.setText("Start AI Vision Overlay");
            }
        }
    }

    private boolean canDrawOverlays() {
        return Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(this);
    }

    private void onManualOverlayClicked() {
        if (OverlayService.isRunning()) {
            Intent stop = new Intent(this, OverlayService.class).setAction(OverlayService.ACTION_STOP);
            startService(stop);
            toggleBtn.postDelayed(this::updateStatus, 250);
            return;
        }
        if (manualLettersInput != null) {
            saveManualDraft(manualLettersInput.getText().toString());
        }
        pendingManualStart = true;
        if (!canDrawOverlays()) {
            Intent intent = new Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName())
            );
            startActivityForResult(intent, REQ_OVERLAY);
            return;
        }
        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF);
            return;
        }
        startManualOverlayService();
    }

    private void startManualOverlayService() {
        pendingManualStart = false;
        Intent svc = new Intent(this, OverlayService.class)
                .setAction(OverlayService.ACTION_START_MANUAL);
        if (Build.VERSION.SDK_INT >= 26) {
            startForegroundService(svc);
        } else {
            startService(svc);
        }
        toast("Manual overlay started (No API).");
        toggleBtn.postDelayed(this::updateStatus, 300);
        moveTaskToBack(true);
    }

    private void onToggleClicked() {
        if (OverlayService.isRunning() && OverlayService.hasCapture()) {
            Intent stop = new Intent(this, OverlayService.class).setAction(OverlayService.ACTION_STOP);
            startService(stop);
            toggleBtn.postDelayed(this::updateStatus, 250);
            return;
        }

        saveValues();
        if (Prefs.getBaseUrl(this).isEmpty() || Prefs.getModel(this).isEmpty()) {
            toast("Please set a Base URL and Model first.");
            return;
        }

        pendingManualStart = false;
        if (!canDrawOverlays()) {
            Intent intent = new Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:" + getPackageName())
            );
            startActivityForResult(intent, REQ_OVERLAY);
            return;
        }

        if (Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIF);
            return;
        }

        requestMediaProjection();
    }

    private void requestMediaProjection() {
        MediaProjectionManager mpm = (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
        if (mpm == null) {
            toast("MediaProjection not available on this device.");
            return;
        }
        startActivityForResult(mpm.createScreenCaptureIntent(), REQ_CAPTURE);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == REQ_NOTIF) {
            if (pendingManualStart) {
                startManualOverlayService();
            } else {
                requestMediaProjection();
            }
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_OVERLAY) {
            updateStatus();
            if (canDrawOverlays()) {
                if (pendingManualStart) {
                    onManualOverlayClicked();
                } else {
                    onToggleClicked();
                }
            } else {
                pendingManualStart = false;
                toast("Overlay permission was not granted.");
            }
        } else if (requestCode == REQ_CAPTURE) {
            if (resultCode == Activity.RESULT_OK && data != null) {
                Intent svc = new Intent(this, OverlayService.class)
                        .setAction(OverlayService.ACTION_START)
                        .putExtra(OverlayService.EXTRA_RESULT_CODE, resultCode)
                        .putExtra(OverlayService.EXTRA_DATA, data);
                if (Build.VERSION.SDK_INT >= 26) {
                    startForegroundService(svc);
                } else {
                    startService(svc);
                }
                toast("Floating search button started!");
                toggleBtn.postDelayed(this::updateStatus, 300);
                // Return user straight to previous app / home so they can jump into the game
                moveTaskToBack(true);
            } else {
                toast("Screen capture permission cancelled.");
            }
        }
    }

    private void toast(String msg) {
        Toast.makeText(this, msg, Toast.LENGTH_SHORT).show();
    }

    private int dp(int v) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }
}
