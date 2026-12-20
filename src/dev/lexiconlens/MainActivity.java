package dev.lexiconlens;

import android.Manifest;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.media.projection.MediaProjectionManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

public class MainActivity extends Activity {
    private static final int REQ_OVERLAY = 101;
    private static final int REQ_CAPTURE = 102;
    private static final int REQ_NOTIF = 103;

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
    private TextView statusText;
    private Button toggleBtn;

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

    private void buildUi() {
        ScrollView scroll = new ScrollView(this);
        scroll.setBackgroundColor(0xFF14110D);
        scroll.setFillViewport(true);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(20), dp(36), dp(20), dp(28));
        scroll.addView(root);

        TextView title = new TextView(this);
        title.setText("Lexicon Lens");
        title.setTextColor(0xFFF7D694);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        root.addView(title);

        TextView subtitle = new TextView(this);
        subtitle.setText("Floating search-button overlay that snaps your screen and asks any OpenAI-compatible vision endpoint for the longest words.");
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

        addLabel(root, "OpenAI-compatible Base URL");
        baseUrlInput = makeInput("https://api.openai.com/v1", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        root.addView(baseUrlInput);

        addLabel(root, "API Key (optional for local endpoints)");
        apiKeyInput = makeInput("sk-...", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        root.addView(apiKeyInput);

        addLabel(root, "Vision Model");
        modelInput = makeInput("gpt-4o-mini", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        root.addView(modelInput);

        addLabel(root, "Max Screenshot Width (px, 512–2400)");
        maxWidthInput = makeInput("1280", InputType.TYPE_CLASS_NUMBER);
        root.addView(maxWidthInput);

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

        root.addView(genRow, genRowLp);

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
        advCardLp.topMargin = dp(16);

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
        warnBanner.setText("⚠ DANGER ZONE: Lexicon Lens expects strict JSON (\"context\", \"tiles\", \"plays\", \"hearts\"). Breaking this schema disables visual cards, tile highlighting, local word validation, and heart damage icons. If anything breaks, tap \"Reset JSON Prompt\" below.");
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
        root.addView(advancedCard, advCardLp);

        LinearLayout btnRow = new LinearLayout(this);
        btnRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams rowLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rowLp.topMargin = dp(16);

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

        root.addView(btnRow, rowLp);

        toggleBtn = makeButton("Start Floating Overlay", 0xFFF0B849, 0xFF1A140E, 0xFFF7D694);
        toggleBtn.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams toggleLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        toggleLp.topMargin = dp(14);
        toggleBtn.setOnClickListener(v -> onToggleClicked());
        root.addView(toggleBtn, toggleLp);

        TextView tip = new TextView(this);
        tip.setText("Tip: Tap the floating search icon to open/hide your last results & scan log. Inside the panel tap Scan (or long-press the icon) to capture a new screenshot. Drag the icon down to the ✕ circle to close the overlay. Tap any word card to highlight its exact tiles on the mini-grid.");
        tip.setTextColor(0xFF9C8B6E);
        tip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tip.setPadding(0, dp(16), 0, 0);
        root.addView(tip);

        setContentView(scroll);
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
        if (Prefs.isUsingLegacyDefaultPrompt(this) && !isRunning && hasOverlay) {
            statusText.setText("Tip: Tap \"Reset JSON Prompt\" to enable visual board cards (your current prompt is kept).");
            statusText.setTextColor(0xFFF3BA73);
            toggleBtn.setText("Start Floating Overlay");
        } else if (isRunning) {
            statusText.setText("Status: Overlay running · tap the floating search icon in-game.");
            statusText.setTextColor(0xFFA7E39F);
            toggleBtn.setText("Stop Floating Overlay");
        } else if (!hasOverlay) {
            statusText.setText("Status: Overlay permission needed (\"Display over other apps\").");
            statusText.setTextColor(0xFFF3BA73);
            toggleBtn.setText("Grant Overlay Permission & Start");
        } else {
            statusText.setText("Status: Ready · tap below to grant screen capture and show the button.");
            statusText.setTextColor(0xFFCBB68E);
            toggleBtn.setText("Start Floating Overlay");
        }
    }

    private boolean canDrawOverlays() {
        return Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(this);
    }

    private void onToggleClicked() {
        if (OverlayService.isRunning()) {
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
            // Proceed even if notifications are denied; overlay still runs as foreground service.
            requestMediaProjection();
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode == REQ_OVERLAY) {
            updateStatus();
            if (canDrawOverlays()) {
                onToggleClicked();
            } else {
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
