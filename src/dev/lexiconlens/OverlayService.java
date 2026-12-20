package dev.lexiconlens;

import android.app.Activity;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.Build;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.IBinder;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Display;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.WindowMetrics;
import android.widget.FrameLayout;
import android.widget.GridLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

public class OverlayService extends Service {
    public static final String ACTION_START = "dev.lexiconlens.action.START";
    public static final String ACTION_START_MANUAL = "dev.lexiconlens.action.START_MANUAL";
    public static final String ACTION_STOP = "dev.lexiconlens.action.STOP";
    public static final String EXTRA_RESULT_CODE = "result_code";
    public static final String EXTRA_DATA = "data";

    private static final String CHANNEL_ID = "lexicon_lens_overlay";
    private static final int NOTIF_ID = 1001;

    private static volatile boolean running = false;
    private static volatile boolean captureActive = false;

    private WindowManager windowManager;
    private DisplayManager displayManager;
    private DisplayManager.DisplayListener displayListener;
    private MediaProjectionManager projectionManager;
    private MediaProjection mediaProjection;
    private MediaProjection.Callback projectionCallback;
    private VirtualDisplay virtualDisplay;
    private ImageReader imageReader;

    private Handler mainHandler;
    private HandlerThread captureThread;
    private Handler captureHandler;
    private ExecutorService networkExecutor;

    private View bubbleView;
    private WindowManager.LayoutParams bubbleParams;
    private ImageView bubbleIcon;
    private GradientDrawable bubbleBg;

    private View dismissView;
    private WindowManager.LayoutParams dismissParams;
    private TextView dismissIcon;
    private GradientDrawable dismissBg;
    private boolean overDismissTarget = false;

    private static final int MAX_LOG_ENTRIES = 10;

    private static final class CaptureResult {
        final byte[] jpeg;
        final int rawW;
        final int rawH;
        final int sentW;
        final int sentH;
        final boolean trimmed;

        CaptureResult(byte[] jpeg, int rawW, int rawH, int sentW, int sentH, boolean trimmed) {
            this.jpeg = jpeg;
            this.rawW = rawW;
            this.rawH = rawH;
            this.sentW = sentW;
            this.sentH = sentH;
            this.trimmed = trimmed;
        }

        String summary() {
            String base = rawW + "×" + rawH;
            if (sentW != rawW || sentH != rawH) {
                base += " → " + sentW + "×" + sentH;
            }
            if (trimmed) {
                base += " trimmed";
            }
            return base + " · " + (jpeg.length / 1024) + " KB";
        }
    }

    private static final class ScanEntry {
        final String timeLabel;
        final String statusLine;
        final String rawReply;
        final BoardResponse board; // may be null for plain text/error
        final boolean isError;
        final byte[] sentJpeg;     // exact JPEG bytes sent to the LLM (may be null)
        final String imageSummary; // e.g. "2400×1080 → 1280×960 trimmed · 94 KB"

        ScanEntry(
                String timeLabel,
                String statusLine,
                String rawReply,
                BoardResponse board,
                boolean isError,
                byte[] sentJpeg,
                String imageSummary
        ) {
            this.timeLabel = timeLabel;
            this.statusLine = statusLine;
            this.rawReply = rawReply;
            this.board = board;
            this.isError = isError;
            this.sentJpeg = sentJpeg;
            this.imageSummary = imageSummary == null ? "" : imageSummary;
        }
    }

    private View panelView;
    private ScrollView panelScroll;
    private WindowManager.LayoutParams panelParams;
    private TextView panelTitle;
    private TextView panelStatus;
    private TextView panelBody;
    private LinearLayout structuredContainer;
    private LinearLayout sentImageSection;
    private TextView sentImageToggle;
    private ImageView sentImageView;
    private TextView toggleRawBtn;
    private TextView manualBtn;
    private TextView logBtn;
    private TextView scanBtn;
    private TextView copyBtn;

    private final List<ScanEntry> scanHistory = new ArrayList<>();
    private BoardResponse lastBoard;
    private byte[] lastSentJpeg;
    private String lastImageSummary = "";
    private boolean showSentImage = false;
    private Bitmap currentPreviewBitmap;
    private byte[] currentPreviewSource;
    private boolean showRawMode = false;
    private boolean showLogMode = false;
    private boolean showManualMode = false;
    private boolean manualSolving = false;
    private int selectedPlayIndex = 0;
    private int selectedManualWordIndex = -1;
    private final List<String> manualTiles = new ArrayList<>();
    private AnagramSolver.Result lastManualResult = null;
    private String lastManualGameLabel = "";
    private String manualStatusNote = "";

    private final AtomicBoolean busy = new AtomicBoolean(false);
    private volatile int screenWidth;
    private volatile int screenHeight;
    private volatile int screenDpi;
    private volatile int insetLeft;
    private volatile int insetTop;
    private volatile int insetRight;
    private volatile int insetBottom;
    private volatile int lastCapturedContentW;
    private volatile int lastCapturedContentH;
    private volatile long lastCapturedResizeAtMs;
    private String lastResultText = "";
    private String lastRawReply = "";
    private String lastStatusText = "";
    private boolean hasAnyResult = false;

    public static boolean isRunning() {
        return running;
    }

    public static boolean hasCapture() {
        return running && captureActive;
    }

    @Override
    public void onCreate() {
        super.onCreate();
        windowManager = (WindowManager) getSystemService(Context.WINDOW_SERVICE);
        displayManager = (DisplayManager) getSystemService(Context.DISPLAY_SERVICE);
        projectionManager = (MediaProjectionManager) getSystemService(Context.MEDIA_PROJECTION_SERVICE);
        mainHandler = new Handler(Looper.getMainLooper());
        captureThread = new HandlerThread("LexiconCapture");
        captureThread.start();
        captureHandler = new Handler(captureThread.getLooper());
        networkExecutor = Executors.newSingleThreadExecutor();
        createNotificationChannel();
        loadManualDraftIntoTiles();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null) {
            stopSelf();
            return START_NOT_STICKY;
        }
        String action = intent.getAction();
        if (ACTION_STOP.equals(action)) {
            stopSelf();
            return START_NOT_STICKY;
        }

        if (ACTION_START_MANUAL.equals(action)) {
            teardownProjection();
            captureActive = false;
            startForegroundWithType(false);
            registerDisplayListener();
            updateDisplayMetrics();
            if (bubbleView == null) {
                createOverlayViews();
            }
            updateScanButtonState();
            running = true;
            openManualMode();
            if (panelView != null) {
                panelView.setVisibility(View.VISIBLE);
            }
            return START_NOT_STICKY;
        }

        if (ACTION_START.equals(action)) {
            int resultCode = intent.getIntExtra(EXTRA_RESULT_CODE, Activity.RESULT_CANCELED);
            Intent data = getParcelableIntent(intent, EXTRA_DATA);
            if (resultCode != Activity.RESULT_OK || data == null) {
                toast("Screen capture permission missing.");
                stopSelf();
                return START_NOT_STICKY;
            }

            startForegroundWithType(true);
            teardownProjection();
            try {
                mediaProjection = projectionManager.getMediaProjection(resultCode, data);
                if (mediaProjection == null) {
                    toast("Failed to obtain MediaProjection.");
                    stopSelf();
                    return START_NOT_STICKY;
                }
                projectionCallback = new MediaProjection.Callback() {
                    @Override
                    public void onStop() {
                        mainHandler.post(() -> {
                            captureActive = false;
                            updateScanButtonState();
                            toast("Screen capture stopped — manual mode still available.");
                        });
                    }

                    @Override
                    public void onCapturedContentResize(int width, int height) {
                        if (width > 0 && height > 0) {
                            lastCapturedContentW = width;
                            lastCapturedContentH = height;
                            lastCapturedResizeAtMs = System.currentTimeMillis();
                            int dpi = Math.max(120, getResources().getConfiguration().densityDpi);
                            screenDpi = dpi;
                            resizeVirtualDisplay(width, height, dpi);
                        }
                    }
                };
                // Run MediaProjection callbacks directly on captureHandler so resize updates
                // stay serialized with capture reads and ImageReader ownership.
                mediaProjection.registerCallback(projectionCallback, captureHandler);
                registerDisplayListener();
                recreateVirtualDisplay();
                if (bubbleView == null) {
                    createOverlayViews();
                }
                captureActive = true;
                showManualMode = false;
                updateScanButtonState();
                running = true;
            } catch (Throwable t) {
                captureActive = false;
                toast("Start error: " + t.getMessage());
                stopSelf();
                return START_NOT_STICKY;
            }
        }
        return START_NOT_STICKY;
    }

    @SuppressWarnings("deprecation")
    private static Intent getParcelableIntent(Intent src, String key) {
        if (Build.VERSION.SDK_INT >= 33) {
            return src.getParcelableExtra(key, Intent.class);
        }
        return src.getParcelableExtra(key);
    }

    private void startForegroundWithType(boolean withMediaProjection) {
        Notification notification = buildNotification(withMediaProjection);
        if (Build.VERSION.SDK_INT >= 34) {
            int fgsType = withMediaProjection
                    ? ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
                    : ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE;
            startForeground(NOTIF_ID, notification, fgsType);
        } else if (Build.VERSION.SDK_INT >= 29 && withMediaProjection) {
            startForeground(NOTIF_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
        } else {
            startForeground(NOTIF_ID, notification);
        }
    }

    private void createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel channel = new NotificationChannel(
                    CHANNEL_ID,
                    "Lexicon Lens Overlay",
                    NotificationManager.IMPORTANCE_LOW
            );
            channel.setDescription("Floating overlay for offline anagram solving and optional AI vision scans.");
            NotificationManager nm = (NotificationManager) getSystemService(Context.NOTIFICATION_SERVICE);
            if (nm != null) {
                nm.createNotificationChannel(channel);
            }
        }
    }

    private Notification buildNotification(boolean withMediaProjection) {
        Intent openIntent = new Intent(this, MainActivity.class);
        int piFlags = PendingIntent.FLAG_UPDATE_CURRENT;
        if (Build.VERSION.SDK_INT >= 23) piFlags |= PendingIntent.FLAG_IMMUTABLE;
        PendingIntent openPi = PendingIntent.getActivity(this, 0, openIntent, piFlags);

        Intent stopIntent = new Intent(this, OverlayService.class).setAction(ACTION_STOP);
        PendingIntent stopPi = PendingIntent.getService(this, 1, stopIntent, piFlags);

        Notification.Builder b = (Build.VERSION.SDK_INT >= 26)
                ? new Notification.Builder(this, CHANNEL_ID)
                : new Notification.Builder(this);

        b.setContentTitle(withMediaProjection ? "Lexicon Lens active (AI + Manual)" : "Lexicon Lens active (Manual · No API)")
                .setContentText(withMediaProjection
                        ? "Tap the floating icon to scan or type tiles."
                        : "Tap the floating icon to type tiles with the built-in keypad.")
                .setSmallIcon(R.drawable.ic_search)
                .setContentIntent(openPi)
                .setOngoing(true)
                .addAction(new Notification.Action.Builder(
                        null, "Stop", stopPi
                ).build());

        return b.build();
    }

    @SuppressWarnings("deprecation")
    private void updateDisplayMetrics() {
        int dpi = getResources().getConfiguration().densityDpi;
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            WindowMetrics metrics = windowManager.getMaximumWindowMetrics();
            Rect bounds = metrics.getBounds();
            screenWidth = Math.max(1, bounds.width());
            screenHeight = Math.max(1, bounds.height());
            screenDpi = Math.max(120, dpi > 0 ? dpi : getResources().getDisplayMetrics().densityDpi);
            Insets safe = metrics.getWindowInsets().getInsetsIgnoringVisibility(
                    WindowInsets.Type.navigationBars() | WindowInsets.Type.displayCutout());
            insetLeft = safe.left;
            insetTop = safe.top;
            insetRight = safe.right;
            insetBottom = safe.bottom;
        } else {
            DisplayMetrics dm = new DisplayMetrics();
            windowManager.getDefaultDisplay().getRealMetrics(dm);
            DisplayMetrics appDm = new DisplayMetrics();
            windowManager.getDefaultDisplay().getMetrics(appDm);
            screenWidth = Math.max(1, dm.widthPixels);
            screenHeight = Math.max(1, dm.heightPixels);
            screenDpi = Math.max(120, dpi > 0 ? dpi : dm.densityDpi);
            insetLeft = 0;
            insetTop = 0;
            insetRight = Math.max(0, screenWidth - appDm.widthPixels);
            insetBottom = Math.max(0, screenHeight - appDm.heightPixels);
        }
    }

    private void registerDisplayListener() {
        if (displayManager == null || displayListener != null) return;
        displayListener = new DisplayManager.DisplayListener() {
            @Override
            public void onDisplayAdded(int displayId) {}

            @Override
            public void onDisplayRemoved(int displayId) {}

            @Override
            public void onDisplayChanged(int displayId) {
                if (displayId == Display.DEFAULT_DISPLAY) {
                    handleDisplayGeometryChange();
                }
            }
        };
        displayManager.registerDisplayListener(displayListener, mainHandler);
    }

    private void unregisterDisplayListener() {
        if (displayManager != null && displayListener != null) {
            try { displayManager.unregisterDisplayListener(displayListener); } catch (Throwable ignored) {}
            displayListener = null;
        }
    }

    private void handleDisplayGeometryChange() {
        int oldW = screenWidth;
        int oldH = screenHeight;
        int oldDpi = screenDpi;
        updateDisplayMetrics();
        if (oldW != screenWidth || oldH != screenHeight || oldDpi != screenDpi) {
            boolean recentContentResize = (System.currentTimeMillis() - lastCapturedResizeAtMs) < 750L
                    && lastCapturedContentW > 0 && lastCapturedContentH > 0;
            // Clear stale captured-region size when display bounds change unless
            // onCapturedContentResize just reported the fresh size for this rotation.
            if ((oldW != screenWidth || oldH != screenHeight) && !recentContentResize) {
                lastCapturedContentW = 0;
                lastCapturedContentH = 0;
            }
            final int w = lastCapturedContentW > 0 ? lastCapturedContentW : screenWidth;
            final int h = lastCapturedContentH > 0 ? lastCapturedContentH : screenHeight;
            final int dpi = screenDpi;
            captureHandler.post(() -> resizeVirtualDisplay(w, h, dpi));
            if (bubbleView != null && bubbleParams != null) {
                bubbleParams.x = clamp(bubbleParams.x, insetLeft,
                        Math.max(insetLeft, screenWidth - insetRight - dp(56)));
                bubbleParams.y = clamp(bubbleParams.y, Math.max(dp(24), insetTop),
                        Math.max(Math.max(dp(24), insetTop), screenHeight - insetBottom - dp(56) - dp(12)));
                try { windowManager.updateViewLayout(bubbleView, bubbleParams); } catch (Throwable ignored) {}
            }
            if (panelView != null && panelParams != null) {
                int availW = Math.max(dp(180), screenWidth - insetLeft - insetRight - dp(24));
                int safeH = Math.max(dp(180), screenHeight - insetTop - insetBottom);
                if (panelScroll != null) {
                    LinearLayout.LayoutParams slp = (LinearLayout.LayoutParams) panelScroll.getLayoutParams();
                    int newH = showManualMode
                            ? Math.min(dp(380), Math.max(dp(180), safeH - dp(84)))
                            : Math.min(dp(300), Math.max(dp(120), (safeH * 3) / 5));
                    if (slp != null && slp.height != newH) {
                        slp.height = newH;
                        panelScroll.setLayoutParams(slp);
                    }
                }
                panelParams.width = Math.min(dp(390), availW);
                panelParams.x = clamp(panelParams.x, insetLeft,
                        Math.max(insetLeft, screenWidth - insetRight - panelParams.width));
                panelParams.y = clamp(panelParams.y, Math.max(dp(8), insetTop),
                        Math.max(Math.max(dp(8), insetTop), screenHeight - insetBottom - dp(80)));
                try { windowManager.updateViewLayout(panelView, panelParams); } catch (Throwable ignored) {}
                if (showManualMode) {
                    renderManualView();
                }
            }
            updateDismissPosition();
        }
    }

    private void recreateVirtualDisplay() {
        updateDisplayMetrics();
        lastCapturedContentW = 0;
        lastCapturedContentH = 0;
        lastCapturedResizeAtMs = 0L;
        final int w = screenWidth;
        final int h = screenHeight;
        final int dpi = screenDpi;
        captureHandler.post(() -> resizeVirtualDisplay(w, h, dpi));
    }

    private void releaseVirtualDisplayOnly() {
        if (virtualDisplay != null) {
            try { virtualDisplay.release(); } catch (Throwable ignored) {}
            virtualDisplay = null;
        }
        if (imageReader != null) {
            try { imageReader.close(); } catch (Throwable ignored) {}
            imageReader = null;
        }
    }

    private void teardownProjection() {
        unregisterDisplayListener();
        captureActive = false;
        lastCapturedContentW = 0;
        lastCapturedContentH = 0;
        lastCapturedResizeAtMs = 0L;
        releaseVirtualDisplayOnly();
        if (mediaProjection != null) {
            if (projectionCallback != null) {
                try { mediaProjection.unregisterCallback(projectionCallback); } catch (Throwable ignored) {}
                projectionCallback = null;
            }
            try { mediaProjection.stop(); } catch (Throwable ignored) {}
            mediaProjection = null;
        }
    }

    @Override
    public void onConfigurationChanged(Configuration newConfig) {
        super.onConfigurationChanged(newConfig);
        handleDisplayGeometryChange();
    }

    private void resizeVirtualDisplay(int width, int height, int dpi) {
        if (mediaProjection == null || width <= 0 || height <= 0) return;
        if (virtualDisplay != null && imageReader != null
                && imageReader.getWidth() == width && imageReader.getHeight() == height) {
            return;
        }
        ImageReader oldReader = imageReader;
        ImageReader newReader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2);
        if (virtualDisplay == null) {
            imageReader = newReader;
            virtualDisplay = mediaProjection.createVirtualDisplay(
                    "LexiconLensCapture",
                    width,
                    height,
                    dpi,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                    imageReader.getSurface(),
                    null,
                    captureHandler
            );
        } else {
            // Detach old surface while resizing, then attach the matching-size surface cleanly.
            virtualDisplay.setSurface(null);
            virtualDisplay.resize(width, height, dpi);
            virtualDisplay.setSurface(newReader.getSurface());
            imageReader = newReader;
            if (oldReader != null) {
                try { oldReader.close(); } catch (Throwable ignored) {}
            }
        }
    }

    private void createOverlayViews() {
        updateDisplayMetrics();
        int windowType = (Build.VERSION.SDK_INT >= 26)
                ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                : WindowManager.LayoutParams.TYPE_PHONE;

        // Floating search button
        int size = dp(56);
        FrameLayout bubble = new FrameLayout(this);
        bubbleBg = new GradientDrawable();
        bubbleBg.setShape(GradientDrawable.OVAL);
        bubbleBg.setColor(0xE61F1A14);
        bubbleBg.setStroke(dp(2), 0xFFF0B849);
        bubble.setBackground(bubbleBg);
        bubble.setElevation(dp(8));

        bubbleIcon = new ImageView(this);
        bubbleIcon.setImageResource(R.drawable.ic_search);
        int pad = dp(14);
        bubbleIcon.setPadding(pad, pad, pad, pad);
        bubble.addView(bubbleIcon, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
        ));

        bubbleParams = new WindowManager.LayoutParams(
                size,
                size,
                windowType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
        );
        bubbleParams.gravity = Gravity.TOP | Gravity.START;
        bubbleParams.x = Math.max(insetLeft, screenWidth - insetRight - size - dp(16));
        bubbleParams.y = Math.max(Math.max(dp(40), insetTop),
                Math.min(screenHeight / 3, screenHeight - insetBottom - size - dp(16)));

        // Bottom dismiss target (Messenger-style drag-to-close)
        int dismissSize = dp(64);
        FrameLayout dismissWrap = new FrameLayout(this);
        dismissBg = new GradientDrawable();
        dismissBg.setShape(GradientDrawable.OVAL);
        dismissBg.setColor(0xD9241818);
        dismissBg.setStroke(dp(2), 0xFFE84855);
        dismissWrap.setBackground(dismissBg);
        dismissWrap.setElevation(dp(9));

        dismissIcon = new TextView(this);
        dismissIcon.setText("✕");
        dismissIcon.setTextColor(0xFFFFD8DC);
        dismissIcon.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        dismissIcon.setGravity(Gravity.CENTER);
        dismissWrap.addView(dismissIcon, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
        ));

        dismissParams = new WindowManager.LayoutParams(
                dismissSize,
                dismissSize,
                windowType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
        );
        dismissParams.gravity = Gravity.TOP | Gravity.START;
        dismissParams.x = Math.max(insetLeft,
                insetLeft + (screenWidth - insetLeft - insetRight - dismissSize) / 2);
        dismissParams.y = Math.max(insetTop, screenHeight - insetBottom - dismissSize - dp(24));
        dismissView = dismissWrap;
        dismissView.setVisibility(View.GONE);
        windowManager.addView(dismissView, dismissParams);

        bubble.setOnTouchListener(new View.OnTouchListener() {
            private int startX, startY;
            private float touchX, touchY;
            private boolean dragged;
            private boolean longPressed;
            private final Runnable longPressRunnable = () -> {
                if (!dragged) {
                    longPressed = true;
                    bubble.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS);
                    if (captureActive) {
                        triggerScan();
                    } else {
                        openManualMode();
                        if (panelView != null) panelView.setVisibility(View.VISIBLE);
                    }
                }
            };

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        startX = bubbleParams.x;
                        startY = bubbleParams.y;
                        touchX = event.getRawX();
                        touchY = event.getRawY();
                        dragged = false;
                        longPressed = false;
                        overDismissTarget = false;
                        mainHandler.postDelayed(longPressRunnable, 480);
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        int dx = Math.round(event.getRawX() - touchX);
                        int dy = Math.round(event.getRawY() - touchY);
                        if (Math.abs(dx) > dp(6) || Math.abs(dy) > dp(6)) {
                            if (!dragged) {
                                dragged = true;
                                mainHandler.removeCallbacks(longPressRunnable);
                                showDismissTarget();
                            }
                        }
                        if (dragged) {
                            bubbleParams.x = clamp(startX + dx, insetLeft,
                                    Math.max(insetLeft, screenWidth - insetRight - size));
                            bubbleParams.y = clamp(startY + dy, insetTop,
                                    Math.max(insetTop, screenHeight - insetBottom - size));
                            boolean isOver = isBubbleOverDismissTarget(size);
                            if (isOver != overDismissTarget) {
                                overDismissTarget = isOver;
                                updateDismissTargetState(isOver);
                                if (isOver) {
                                    bubble.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY);
                                }
                            }
                            if (isOver && dismissParams != null) {
                                // Subtle magnetic snap to the center of the dismiss circle
                                int dSize = dismissParams.width;
                                bubbleParams.x = dismissParams.x + (dSize - size) / 2;
                                bubbleParams.y = dismissParams.y + (dSize - size) / 2;
                            }
                            try { windowManager.updateViewLayout(bubbleView, bubbleParams); } catch (Throwable ignored) {}
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        mainHandler.removeCallbacks(longPressRunnable);
                        if (dragged) {
                            boolean shouldClose = overDismissTarget;
                            hideDismissTarget();
                            if (shouldClose) {
                                toast("Overlay closed");
                                stopSelf();
                                return true;
                            }
                        } else if (!longPressed) {
                            onBubbleTapped();
                        }
                        return true;
                    case MotionEvent.ACTION_CANCEL:
                        mainHandler.removeCallbacks(longPressRunnable);
                        hideDismissTarget();
                        return true;
                }
                return false;
            }
        });

        bubbleView = bubble;
        windowManager.addView(bubbleView, bubbleParams);

        // Result overlay panel (initially hidden)
        LinearLayout panel = new LinearLayout(this);
        panel.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable panelBg = new GradientDrawable();
        panelBg.setColor(0xF01B1611);
        panelBg.setCornerRadius(dp(14));
        panelBg.setStroke(dp(1), 0xFF8E6C31);
        panel.setBackground(panelBg);
        panel.setPadding(dp(14), dp(12), dp(14), dp(12));
        panel.setElevation(dp(10));

        LinearLayout header = new LinearLayout(this);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);

        panelTitle = new TextView(this);
        panelTitle.setText("Lex");
        panelTitle.setTextColor(0xFFF7D694);
        panelTitle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        panelTitle.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        header.addView(panelTitle, titleLp);

        scanBtn = makeHeaderChip("Scan");
        scanBtn.setTextColor(0xFF1A140E);
        GradientDrawable scanBg = new GradientDrawable();
        scanBg.setColor(0xFFF0B849);
        scanBg.setCornerRadius(dp(8));
        scanBg.setStroke(dp(1), 0xFFF7D694);
        scanBtn.setBackground(scanBg);
        scanBtn.setTypeface(Typeface.DEFAULT_BOLD);
        scanBtn.setOnClickListener(v -> triggerScan());
        LinearLayout.LayoutParams scanLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        scanLp.rightMargin = dp(6);
        header.addView(scanBtn, scanLp);

        manualBtn = makeHeaderChip("Manual");
        manualBtn.setOnClickListener(v -> {
            if (showManualMode) {
                showManualMode = false;
                updatePanelScrollHeight();
                if (hasAnyResult || !scanHistory.isEmpty()) {
                    restoreActiveEntry();
                } else {
                    renderManualEmptyHint();
                }
            } else {
                openManualMode();
            }
        });
        LinearLayout.LayoutParams manBtnLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        manBtnLp.rightMargin = dp(6);
        header.addView(manualBtn, manBtnLp);

        logBtn = makeHeaderChip("Log");
        logBtn.setVisibility(View.GONE);
        logBtn.setOnClickListener(v -> {
            if (scanHistory.isEmpty()) return;
            showManualMode = false;
            updatePanelScrollHeight();
            showLogMode = !showLogMode;
            if (showLogMode) {
                renderLogView();
            } else {
                restoreActiveEntry();
            }
        });
        LinearLayout.LayoutParams logLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        logLp.rightMargin = dp(6);
        header.addView(logBtn, logLp);

        toggleRawBtn = makeHeaderChip("Raw");
        toggleRawBtn.setVisibility(View.GONE);
        toggleRawBtn.setOnClickListener(v -> {
            if (lastBoard == null) return;
            showManualMode = false;
            updatePanelScrollHeight();
            showLogMode = false;
            showRawMode = !showRawMode;
            renderBoardView();
        });
        LinearLayout.LayoutParams rawLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rawLp.rightMargin = dp(6);
        header.addView(toggleRawBtn, rawLp);

        copyBtn = makeHeaderChip("Copy");
        copyBtn.setOnClickListener(v -> {
            if (!lastResultText.isEmpty()) {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) {
                    cm.setPrimaryClip(ClipData.newPlainText("Lexicon Lens", lastResultText));
                    toast("Copied reply.");
                }
            }
        });
        LinearLayout.LayoutParams copyLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        copyLp.rightMargin = dp(6);
        header.addView(copyBtn, copyLp);

        TextView closeBtn = makeHeaderChip("Close");
        closeBtn.setOnClickListener(v -> hidePanel());
        header.addView(closeBtn);

        // Allow dragging the result panel by its header bar
        header.setOnTouchListener(new View.OnTouchListener() {
            private int startX, startY;
            private float touchX, touchY;

            @Override
            public boolean onTouch(View v, MotionEvent event) {
                switch (event.getActionMasked()) {
                    case MotionEvent.ACTION_DOWN:
                        startX = panelParams.x;
                        startY = panelParams.y;
                        touchX = event.getRawX();
                        touchY = event.getRawY();
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        panelParams.x = clamp(startX + Math.round(event.getRawX() - touchX),
                                insetLeft, Math.max(insetLeft, screenWidth - insetRight - dp(120)));
                        panelParams.y = clamp(startY + Math.round(event.getRawY() - touchY),
                                insetTop, Math.max(insetTop, screenHeight - insetBottom - dp(80)));
                        try { windowManager.updateViewLayout(panelView, panelParams); } catch (Throwable ignored) {}
                        return true;
                }
                return false;
            }
        });

        panel.addView(header);

        panelStatus = new TextView(this);
        panelStatus.setTextColor(0xFFCBB68E);
        panelStatus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        panelStatus.setPadding(0, dp(4), 0, dp(6));
        panel.addView(panelStatus);

        ScrollView scroll = new ScrollView(this);
        LinearLayout scrollContent = new LinearLayout(this);
        scrollContent.setOrientation(LinearLayout.VERTICAL);

        // Collapsible "Sent image" preview section showing the exact JPEG sent to the LLM.
        sentImageSection = new LinearLayout(this);
        sentImageSection.setOrientation(LinearLayout.VERTICAL);
        sentImageSection.setVisibility(View.GONE);
        GradientDrawable imgSecBg = new GradientDrawable();
        imgSecBg.setColor(0xFF211B14);
        imgSecBg.setCornerRadius(dp(8));
        imgSecBg.setStroke(dp(1), 0xFF56442A);
        sentImageSection.setBackground(imgSecBg);
        sentImageSection.setPadding(dp(8), dp(6), dp(8), dp(6));

        sentImageToggle = new TextView(this);
        sentImageToggle.setTextColor(0xFFE7D3AA);
        sentImageToggle.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        sentImageToggle.setTypeface(Typeface.DEFAULT_BOLD);
        sentImageToggle.setOnClickListener(v -> {
            showSentImage = !showSentImage;
            updateSentImageSection();
        });
        sentImageSection.addView(sentImageToggle, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        sentImageView = new ImageView(this);
        sentImageView.setAdjustViewBounds(true);
        sentImageView.setScaleType(ImageView.ScaleType.FIT_CENTER);
        sentImageView.setVisibility(View.GONE);
        sentImageView.setBackgroundColor(0xFF120E0A);
        sentImageView.setOnClickListener(v -> {
            showSentImage = false;
            updateSentImageSection();
        });
        LinearLayout.LayoutParams ivLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        ivLp.topMargin = dp(6);
        sentImageSection.addView(sentImageView, ivLp);

        LinearLayout.LayoutParams secLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        secLp.bottomMargin = dp(8);
        scrollContent.addView(sentImageSection, secLp);

        structuredContainer = new LinearLayout(this);
        structuredContainer.setOrientation(LinearLayout.VERTICAL);
        structuredContainer.setVisibility(View.GONE);
        scrollContent.addView(structuredContainer, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        panelBody = new TextView(this);
        panelBody.setTextColor(0xFFF6EFE2);
        panelBody.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        panelBody.setTypeface(Typeface.MONOSPACE);
        panelBody.setLineSpacing(dp(2), 1.08f);
        panelBody.setTextIsSelectable(true);
        scrollContent.addView(panelBody, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        scroll.addView(scrollContent);

        panelScroll = scroll;
        int safeH = Math.max(dp(180), screenHeight - insetTop - insetBottom);
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                Math.min(dp(300), Math.max(dp(120), (safeH * 3) / 5))
        );
        panel.addView(scroll, scrollLp);

        int availW = Math.max(dp(180), screenWidth - insetLeft - insetRight - dp(24));
        int panelW = Math.min(dp(390), availW);
        panelParams = new WindowManager.LayoutParams(
                panelW,
                WindowManager.LayoutParams.WRAP_CONTENT,
                windowType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
        );
        panelParams.gravity = Gravity.TOP | Gravity.START;
        panelParams.x = insetLeft + dp(12);
        panelParams.y = Math.max(dp(12), insetTop + dp(8));

        panelView = panel;
        panelView.setVisibility(View.GONE);
        windowManager.addView(panelView, panelParams);
    }

    private TextView makeHeaderChip(String label) {
        TextView tv = new TextView(this);
        tv.setText(label);
        tv.setTextColor(0xFFF7D694);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        tv.setPadding(dp(10), dp(4), dp(10), dp(4));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(0xFF332A1F);
        bg.setCornerRadius(dp(8));
        bg.setStroke(dp(1), 0xFF7B5E2C);
        tv.setBackground(bg);
        return tv;
    }

    private void onBubbleTapped() {
        // Always let the user reopen/hide the last result & scan log without sending a new screenshot.
        // To scan again, press the "Scan" chip inside the panel (or long-press the floating icon).
        if (panelView != null && panelView.getVisibility() == View.VISIBLE) {
            hidePanel();
            return;
        }
        if (busy.get()) {
            if (panelView != null) panelView.setVisibility(View.VISIBLE);
            return;
        }
        if (showManualMode) {
            openManualMode();
            if (panelView != null) panelView.setVisibility(View.VISIBLE);
            return;
        }
        if (hasAnyResult || !scanHistory.isEmpty()) {
            showLogMode = false;
            restoreActiveEntry();
            if (panelView != null) panelView.setVisibility(View.VISIBLE);
            return;
        }
        if (!captureActive) {
            openManualMode();
            if (panelView != null) panelView.setVisibility(View.VISIBLE);
            return;
        }
        // First tap ever in AI mode (empty log): show a lightweight menu panel instead of burning a request immediately,
        // or tap "Scan" / "Manual" right there (long-press the bubble anytime for instant scan).
        lastSentJpeg = null;
        lastImageSummary = "";
        showSentImage = false;
        renderManualEmptyHint();
    }

    private void renderManualEmptyHint() {
        showPanel(
                "Tap Scan to capture · or Manual for offline keypad",
                "No scans in this session yet.\n\n• Tap \"Scan\" above to snapshot the screen.\n• Tap \"Manual\" to enter the 4×4 grid with the built-in keypad (No API).\n• Long-press the floating search icon for a 1-step quick scan."
        );
    }

    private void updateScanButtonState() {
        if (scanBtn != null) {
            scanBtn.setVisibility(captureActive ? View.VISIBLE : View.GONE);
        }
        if (manualBtn != null) {
            if (!captureActive) {
                manualBtn.setVisibility(View.GONE);
            } else {
                manualBtn.setVisibility(View.VISIBLE);
                manualBtn.setText(showManualMode ? "Results" : "Manual");
            }
        }
    }

    private void updatePanelScrollHeight() {
        if (panelScroll == null) return;
        int safeH = Math.max(dp(180), screenHeight - insetTop - insetBottom);
        LinearLayout.LayoutParams slp = (LinearLayout.LayoutParams) panelScroll.getLayoutParams();
        int newH = showManualMode
                ? Math.min(dp(380), Math.max(dp(180), safeH - dp(84)))
                : Math.min(dp(300), Math.max(dp(120), (safeH * 3) / 5));
        if (slp != null && slp.height != newH) {
            slp.height = newH;
            panelScroll.setLayoutParams(slp);
        }
    }

    private void loadManualDraftIntoTiles() {
        manualTiles.clear();
        List<String> parsed = AnagramSolver.parseBoardTiles(Prefs.getManualDraft(this));
        for (int i = 0; i < parsed.size() && i < 16; i++) {
            manualTiles.add(parsed.get(i));
        }
    }

    private void persistManualTiles() {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < manualTiles.size(); i++) {
            if (i > 0) sb.append(i % 4 == 0 ? '\n' : ' ');
            sb.append(manualTiles.get(i));
        }
        Prefs.setManualDraft(this, sb.toString());
    }

    private void openManualMode() {
        showManualMode = true;
        showLogMode = false;
        showRawMode = false;
        updateScanButtonState();
        updatePanelScrollHeight();
        if (toggleRawBtn != null) toggleRawBtn.setVisibility(View.GONE);
        if (sentImageSection != null) sentImageSection.setVisibility(View.GONE);
        renderManualView();
    }

    private void onManualKeyPress(String key) {
        if (manualTiles.size() >= 16) {
            toast("4×4 grid full (16/16) — tap ⌫ or Clr.");
            return;
        }
        manualTiles.add(key);
        selectedManualWordIndex = -1;
        manualStatusNote = "";
        persistManualTiles();
        renderManualView();
    }

    private void onManualBackspace() {
        if (manualTiles.isEmpty()) return;
        manualTiles.remove(manualTiles.size() - 1);
        selectedManualWordIndex = -1;
        manualStatusNote = "";
        persistManualTiles();
        renderManualView();
    }

    private void onManualClear() {
        manualTiles.clear();
        lastManualResult = null;
        selectedManualWordIndex = -1;
        manualStatusNote = "";
        lastResultText = "";
        persistManualTiles();
        renderManualView();
    }

    private void runOverlayManualSolver() {
        if (manualSolving) return;
        if (manualTiles.size() < 3) {
            manualStatusNote = "Enter at least 3 tiles first.";
            renderManualView();
            return;
        }
        final StringBuilder rawSb = new StringBuilder();
        for (int i = 0; i < manualTiles.size(); i++) {
            if (i > 0) rawSb.append(' ');
            rawSb.append(manualTiles.get(i));
        }
        final String raw = rawSb.toString();
        final String gameVer = Prefs.getGameVersion(this);
        final String verLabel = AnagramSolver.displayLabelFor(gameVer);
        manualSolving = true;
        manualStatusNote = "Searching " + verLabel + " dictionary...";
        renderManualView();

        networkExecutor.execute(() -> {
            AnagramSolver.Result res = null;
            String err = null;
            try {
                String asset = AnagramSolver.assetNameFor(gameVer);
                AnagramSolver.WordList wl = AnagramSolver.loadWordList(gameVer, getAssets().open(asset));
                res = AnagramSolver.solve(raw, wl.words, 40);
            } catch (Throwable t) {
                err = t.getMessage() != null ? t.getMessage() : t.toString();
            }
            final AnagramSolver.Result fRes = res;
            final String fErr = err;
            mainHandler.post(() -> {
                manualSolving = false;
                if (fErr != null) {
                    manualStatusNote = "Solver error: " + fErr;
                } else {
                    lastManualResult = fRes;
                    lastManualGameLabel = verLabel;
                    selectedManualWordIndex = (fRes != null && !fRes.words.isEmpty()) ? 0 : -1;
                    manualStatusNote = "";
                    updateManualCopyText();
                }
                if (showManualMode) {
                    renderManualView();
                }
            });
        });
    }

    private void updateManualCopyText() {
        if (lastManualResult == null || lastManualResult.words.isEmpty()) {
            lastResultText = "";
            return;
        }
        StringBuilder sb = new StringBuilder();
        sb.append("Manual (No API · ").append(lastManualGameLabel).append(")\n");
        for (int i = 0; i < lastManualResult.words.size(); i++) {
            String w = lastManualResult.words.get(i);
            sb.append(i + 1).append(". ").append(w).append(" (").append(w.length()).append("L)\n");
        }
        lastResultText = sb.toString().trim();
    }

    private void renderManualView() {
        if (panelView == null) return;
        updateScanButtonState();
        updateLogButtonVisibility();
        if (toggleRawBtn != null) toggleRawBtn.setVisibility(View.GONE);
        if (sentImageSection != null) sentImageSection.setVisibility(View.GONE);
        panelBody.setVisibility(View.GONE);
        structuredContainer.setVisibility(View.VISIBLE);
        structuredContainer.removeAllViews();

        String gameVer = Prefs.getGameVersion(this);
        String verLabel = AnagramSolver.displayLabelFor(gameVer);
        panelStatus.setText("Manual Anagrams · " + verLabel + " · " + manualTiles.size() + "/16 tiles");

        // Translucent backdrop in Manual mode so you can read the game grid underneath while typing.
        if (panelView.getBackground() instanceof GradientDrawable) {
            ((GradientDrawable) panelView.getBackground()).setColor(0x521B1611);
        }

        // Persistent "No API" warning banner inside the overlay manual view.
        TextView noApiWarn = new TextView(this);
        noApiWarn.setText("⚠ No API · Basic offline anagrams only (no damage math, gems, hazards, potions, or boss debuffs).");
        noApiWarn.setTextColor(0xFFFFE0B8);
        noApiWarn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        noApiWarn.setPadding(dp(8), dp(5), dp(8), dp(5));
        noApiWarn.setShadowLayer(dp(2), 0, dp(1), 0xDD000000);
        GradientDrawable warnBg = new GradientDrawable();
        warnBg.setColor(0x6E332316);
        warnBg.setCornerRadius(dp(7));
        warnBg.setStroke(dp(1), 0xAA9A6628);
        noApiWarn.setBackground(warnBg);
        LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        wlp.bottomMargin = dp(6);
        structuredContainer.addView(noApiWarn, wlp);

        // Live 4×4 tile preview highlighting the currently selected solved word.
        Set<Integer> highlight = Collections.emptySet();
        if (lastManualResult != null && selectedManualWordIndex >= 0
                && selectedManualWordIndex < lastManualResult.words.size()) {
            highlight = AnagramSolver.matchWordToTiles(
                    lastManualResult.words.get(selectedManualWordIndex), manualTiles);
        }

        GridLayout grid = new GridLayout(this);
        grid.setColumnCount(4);
        int availW = (panelParams != null ? panelParams.width : dp(340)) - dp(32);
        int cellW = clamp(availW / 4 - dp(4), dp(30), dp(42));
        int cellH = clamp(dp(30), dp(26), dp(36));
        for (int i = 0; i < 16; i++) {
            String letter = i < manualTiles.size() ? manualTiles.get(i) : "";
            boolean filled = !letter.isEmpty();
            boolean isHit = filled && highlight.contains(i);
            TextView cell = new TextView(this);
            cell.setText(filled ? letter : "·");
            cell.setGravity(Gravity.CENTER);
            cell.setTextSize(TypedValue.COMPLEX_UNIT_SP, letter.length() > 1 ? 11 : 13);
            cell.setTypeface(Typeface.DEFAULT_BOLD);
            cell.setTextColor(isHit ? 0xFF1A140D : (filled ? 0xFFF6EFE2 : 0xB8CBB68E));
            if (!isHit) {
                cell.setShadowLayer(dp(2), 0, dp(1), 0xEE000000);
            }

            GradientDrawable cellBg = new GradientDrawable();
            cellBg.setCornerRadius(dp(6));
            if (isHit) {
                cellBg.setColor(0xCCF0B849);
                cellBg.setStroke(dp(2), 0xFFFFFFFF);
            } else if (filled) {
                cellBg.setColor(0x702E251B);
                cellBg.setStroke(dp(1), 0xB08E6C31);
            } else {
                cellBg.setColor(0x281A1510);
                cellBg.setStroke(dp(1), 0x806B5535);
            }
            cell.setBackground(cellBg);

            GridLayout.LayoutParams glp = new GridLayout.LayoutParams();
            glp.width = cellW;
            glp.height = cellH;
            glp.setMargins(dp(2), dp(2), dp(2), dp(2));
            grid.addView(cell, glp);
        }
        LinearLayout gridWrap = new LinearLayout(this);
        gridWrap.setGravity(Gravity.CENTER_HORIZONTAL);
        LinearLayout.LayoutParams gwrapLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        gwrapLp.bottomMargin = dp(6);
        gridWrap.addView(grid);
        structuredContainer.addView(gridWrap, gwrapLp);

        // Built-in semi-transparent keypad so underlying game tiles remain visible while typing.
        LinearLayout keypad = new LinearLayout(this);
        keypad.setOrientation(LinearLayout.VERTICAL);
        keypad.setPadding(dp(5), dp(5), dp(5), dp(5));
        GradientDrawable padBg = new GradientDrawable();
        padBg.setColor(0x45120F0B);
        padBg.setCornerRadius(dp(8));
        padBg.setStroke(dp(1), 0x908E6C31);
        keypad.setBackground(padBg);

        String[][] rows = new String[][]{
                {"Q", "W", "E", "R", "T", "Y", "U", "I", "O", "P"},
                {"A", "S", "D", "F", "G", "H", "J", "K", "L"},
                {"Z", "X", "C", "V", "B", "N", "M", "⌫"}
        };
        for (int r = 0; r < rows.length; r++) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_HORIZONTAL);
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            if (r > 0) rlp.topMargin = dp(4);
            for (String label : rows[r]) {
                final boolean isBksp = "⌫".equals(label);
                final String emit = "Q".equals(label) ? "QU" : label;
                TextView key = new TextView(this);
                key.setText("Q".equals(label) ? "QU" : label);
                key.setGravity(Gravity.CENTER);
                key.setTextSize(TypedValue.COMPLEX_UNIT_SP, "Q".equals(label) ? 10 : 12);
                key.setTypeface(Typeface.DEFAULT_BOLD);
                key.setTextColor(isBksp ? 0xFFFFC2BA : 0xFFFFFFFF);
                key.setShadowLayer(dp(2), 0, dp(1), 0xEE000000);
                key.setPadding(dp(2), dp(7), dp(2), dp(7));
                GradientDrawable kBg = new GradientDrawable();
                kBg.setColor(isBksp ? 0x7A3A1F1B : 0x622D251C);
                kBg.setCornerRadius(dp(6));
                kBg.setStroke(dp(1), isBksp ? 0xB88C3B32 : 0xA88E6C31);
                key.setBackground(kBg);
                key.setOnClickListener(v -> {
                    v.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                    if (isBksp) {
                        onManualBackspace();
                    } else {
                        onManualKeyPress(emit);
                    }
                });
                LinearLayout.LayoutParams klp = new LinearLayout.LayoutParams(
                        0, LinearLayout.LayoutParams.WRAP_CONTENT, isBksp ? 1.5f : 1f);
                klp.leftMargin = dp(1);
                klp.rightMargin = dp(1);
                row.addView(key, klp);
            }
            keypad.addView(row, rlp);
        }

        // Bottom action row: Solve + Clr
        LinearLayout actRow = new LinearLayout(this);
        actRow.setOrientation(LinearLayout.HORIZONTAL);
        LinearLayout.LayoutParams actLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        actLp.topMargin = dp(5);

        TextView solveBtn = new TextView(this);
        solveBtn.setText(manualSolving ? "Solving..." : "Solve (" + verLabel + ")");
        solveBtn.setGravity(Gravity.CENTER);
        solveBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        solveBtn.setTypeface(Typeface.DEFAULT_BOLD);
        solveBtn.setTextColor(0xFF1A140E);
        solveBtn.setPadding(dp(10), dp(7), dp(10), dp(7));
        GradientDrawable solveBg = new GradientDrawable();
        solveBg.setColor(manualSolving ? 0x999C7B3B : 0xCCF0B849);
        solveBg.setCornerRadius(dp(7));
        solveBg.setStroke(dp(1), 0xFFF7D694);
        solveBtn.setBackground(solveBg);
        solveBtn.setOnClickListener(v -> runOverlayManualSolver());
        LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 2.2f);
        slp.rightMargin = dp(5);
        actRow.addView(solveBtn, slp);

        TextView clrBtn = new TextView(this);
        clrBtn.setText("Clr");
        clrBtn.setGravity(Gravity.CENTER);
        clrBtn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        clrBtn.setTypeface(Typeface.DEFAULT_BOLD);
        clrBtn.setTextColor(0xFFF6E7C8);
        clrBtn.setShadowLayer(dp(2), 0, dp(1), 0xEE000000);
        clrBtn.setPadding(dp(8), dp(7), dp(8), dp(7));
        GradientDrawable clrBg = new GradientDrawable();
        clrBg.setColor(0x702B2218);
        clrBg.setCornerRadius(dp(7));
        clrBg.setStroke(dp(1), 0xB08E6C31);
        clrBtn.setBackground(clrBg);
        clrBtn.setOnClickListener(v -> onManualClear());
        actRow.addView(clrBtn, new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        keypad.addView(actRow, actLp);
        LinearLayout.LayoutParams padLp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        padLp.bottomMargin = dp(6);
        structuredContainer.addView(keypad, padLp);

        if (!manualStatusNote.isEmpty()) {
            TextView note = new TextView(this);
            note.setText(manualStatusNote);
            note.setTextColor(0xFFF3BA73);
            note.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            note.setGravity(Gravity.CENTER_HORIZONTAL);
            note.setPadding(dp(4), dp(2), dp(4), dp(4));
            structuredContainer.addView(note);
        }

        if (lastManualResult != null) {
            if (lastManualResult.words.isEmpty()) {
                TextView empty = new TextView(this);
                empty.setText("No 3+ letter words found in " + lastManualGameLabel + ".");
                empty.setTextColor(0xFFF3BA73);
                empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
                empty.setGravity(Gravity.CENTER_HORIZONTAL);
                empty.setPadding(dp(4), dp(4), dp(4), dp(4));
                structuredContainer.addView(empty);
            } else {
                TextView resHdr = new TextView(this);
                resHdr.setText(lastManualResult.totalMatches + " found · top "
                        + lastManualResult.words.size() + " longest · tap to highlight, hold to copy");
                resHdr.setTextColor(0xFFB5A27D);
                resHdr.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
                resHdr.setPadding(dp(2), 0, dp(2), dp(4));
                structuredContainer.addView(resHdr);

                for (int i = 0; i < lastManualResult.words.size(); i++) {
                    final int idx = i;
                    final String w = lastManualResult.words.get(i);
                    boolean selected = (i == selectedManualWordIndex);
                    LinearLayout rowCard = new LinearLayout(this);
                    rowCard.setOrientation(LinearLayout.HORIZONTAL);
                    rowCard.setGravity(Gravity.CENTER_VERTICAL);
                    rowCard.setPadding(dp(9), dp(5), dp(9), dp(5));
                    GradientDrawable rBg = new GradientDrawable();
                    rBg.setCornerRadius(dp(7));
                    rBg.setColor(selected ? 0xAA33281A : 0x7A231D16);
                    rBg.setStroke(dp(selected ? 2 : 1), selected ? 0xFFF0B849 : 0xA88E6C31);
                    rowCard.setBackground(rBg);

                    TextView wt = new TextView(this);
                    wt.setText((i + 1) + ". " + w);
                    wt.setTextColor(selected ? 0xFFFFE5A3 : 0xFFF6EFE2);
                    wt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                    wt.setTypeface(Typeface.DEFAULT_BOLD);
                    wt.setShadowLayer(dp(2), 0, dp(1), 0xEE000000);
                    rowCard.addView(wt, new LinearLayout.LayoutParams(
                            0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));
                    rowCard.addView(makeBadge(w.length() + "L", 0xFF3A3125, 0xFFE4D2AD));

                    rowCard.setOnClickListener(v -> {
                        selectedManualWordIndex = idx;
                        renderManualView();
                    });
                    rowCard.setOnLongClickListener(v -> {
                        ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                        if (cm != null) {
                            cm.setPrimaryClip(ClipData.newPlainText("Word", w));
                            toast("Copied " + w);
                        }
                        return true;
                    });
                    LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                    clp.bottomMargin = dp(4);
                    structuredContainer.addView(rowCard, clp);
                }
            }
        }
    }

    private void triggerScan() {
        if (!captureActive) {
            openManualMode();
            if (panelView != null) panelView.setVisibility(View.VISIBLE);
            toast("Screen capture off — use the manual keypad or restart with AI Vision.");
            return;
        }
        if (!busy.compareAndSet(false, true)) {
            toast("Already scanning...");
            return;
        }

        String baseUrl = Prefs.getBaseUrl(this);
        String apiKey = Prefs.getApiKey(this);
        String model = Prefs.getModel(this);
        String prompt = Prefs.getPrompt(this);
        String gameVer = Prefs.getGameVersion(this);
        String gameLabel = AnagramSolver.displayLabelFor(gameVer);
        int maxWidth = Prefs.getMaxWidth(this);
        int maxTokens = Prefs.getMaxTokens(this);
        float temperature = Prefs.getTemperature(this);

        if (baseUrl.isEmpty() || model.isEmpty()) {
            busy.set(false);
            showPanel("Missing config", "Open Lexicon Lens to set endpoint URL and model.");
            return;
        }

        setBubbleBusy(true);
        showLogMode = false;
        showManualMode = false;
        updateScanButtonState();
        updatePanelScrollHeight();
        // Hide our overlay windows briefly so they don't cover tiles in the screenshot.
        hideDismissTarget();
        if (bubbleView != null) bubbleView.setVisibility(View.INVISIBLE);
        if (panelView != null) panelView.setVisibility(View.GONE);

        mainHandler.postDelayed(() -> captureHandler.post(() -> {
            // Keep a short delay so WindowManager finishes hiding both overlay windows before grabbing a frame.
            CaptureResult cap = null;
            String captureErr = null;
            try {
                cap = captureCurrentFrameJpeg(maxWidth);
            } catch (Throwable t) {
                captureErr = t.getMessage();
            }

            final String errCopy = captureErr;
            final CaptureResult capCopy = cap;
            mainHandler.post(() -> {
                if (bubbleView != null) bubbleView.setVisibility(View.VISIBLE);
                if (capCopy == null) {
                    setBubbleBusy(false);
                    busy.set(false);
                    lastSentJpeg = null;
                    lastImageSummary = "";
                    showSentImage = false;
                    String errMsg = errCopy != null ? errCopy : "No frame available yet. Try tapping Scan again.";
                    recordEntry("Capture failed", errMsg, null, true, null, "");
                    showPanel("Capture failed", errMsg);
                    return;
                }
                final byte[] jpegCopy = capCopy.jpeg;
                final String imgSummary = capCopy.summary();
                lastSentJpeg = jpegCopy;
                lastImageSummary = imgSummary;
                showSentImage = false;
                lastStatusText = "Asking " + model + "...";
                showPanel(lastStatusText, "Sent screenshot (" + imgSummary + "). Waiting for reply...");

                networkExecutor.execute(() -> {
                    long t0 = System.currentTimeMillis();
                    try {
                        String reply = OpenAiClient.askWithImage(
                                baseUrl, apiKey, model, prompt, jpegCopy, maxTokens, temperature);
                        Set<String> dictSet = null;
                        try {
                            String asset = AnagramSolver.assetNameFor(gameVer);
                            dictSet = AnagramSolver.loadWordList(gameVer, getAssets().open(asset)).wordSet;
                        } catch (Throwable ignored) {}
                        BoardResponse parsed = BoardResponse.parse(reply, dictSet, gameLabel);
                        long dt = System.currentTimeMillis() - t0;
                        mainHandler.post(() -> {
                            lastRawReply = reply;
                            lastBoard = parsed;
                            lastSentJpeg = jpegCopy;
                            lastImageSummary = imgSummary;
                            showRawMode = false;
                            showLogMode = false;
                            selectedPlayIndex = 0;
                            hasAnyResult = true;
                            setBubbleBusy(false);
                            busy.set(false);
                            String statusPrefix = model + " · " + gameLabel + " · " + String.format(Locale.US, "%.1fs", dt / 1000.0);
                            if (parsed != null && parsed.isBlocked()) {
                                lastStatusText = statusPrefix + " · grid blocked";
                                lastResultText = parsed.toCopyText();
                                recordEntry(lastStatusText, reply, parsed, true, jpegCopy, imgSummary);
                                toggleRawBtn.setVisibility(View.VISIBLE);
                                panelStatus.setText(lastStatusText);
                                renderBoardView();
                                panelView.setVisibility(View.VISIBLE);
                            } else if (parsed != null && (!parsed.validPlays.isEmpty() || !parsed.tiles.isEmpty())) {
                                int rej = parsed.invalidPlays.size();
                                String suffix = rej > 0 ? (" · " + rej + " dropped") : "";
                                lastStatusText = statusPrefix + " · " + parsed.validPlays.size() + " valid" + suffix;
                                lastResultText = parsed.toCopyText();
                                recordEntry(lastStatusText, reply, parsed, false, jpegCopy, imgSummary);
                                toggleRawBtn.setVisibility(View.VISIBLE);
                                panelStatus.setText(lastStatusText);
                                renderBoardView();
                                panelView.setVisibility(View.VISIBLE);
                            } else {
                                lastStatusText = statusPrefix + " · text";
                                lastResultText = reply;
                                recordEntry(lastStatusText, reply, null, false, jpegCopy, imgSummary);
                                toggleRawBtn.setVisibility(View.GONE);
                                showPanel(lastStatusText, reply);
                            }
                            updateLogButtonVisibility();
                        });
                    } catch (Throwable t) {
                        String msg = t.getMessage() != null ? t.getMessage() : t.toString();
                        mainHandler.post(() -> {
                            lastBoard = null;
                            lastRawReply = msg;
                            lastResultText = msg;
                            lastSentJpeg = jpegCopy;
                            lastImageSummary = imgSummary;
                            lastStatusText = "Request error";
                            hasAnyResult = true;
                            recordEntry(lastStatusText, msg, null, true, jpegCopy, imgSummary);
                            toggleRawBtn.setVisibility(View.GONE);
                            setBubbleBusy(false);
                            busy.set(false);
                            showPanel(lastStatusText, msg);
                            updateLogButtonVisibility();
                        });
                    }
                });
            });
        }), 260);
    }

    private void recordEntry(
            String statusLine,
            String rawReply,
            BoardResponse board,
            boolean isError,
            byte[] sentJpeg,
            String imageSummary
    ) {
        String time = new java.text.SimpleDateFormat("HH:mm:ss", Locale.US).format(new java.util.Date());
        scanHistory.add(0, new ScanEntry(time, statusLine, rawReply, board, isError, sentJpeg, imageSummary));
        while (scanHistory.size() > MAX_LOG_ENTRIES) {
            scanHistory.remove(scanHistory.size() - 1);
        }
        updateLogButtonVisibility();
    }

    private void updateLogButtonVisibility() {
        if (logBtn == null) return;
        if (scanHistory.isEmpty()) {
            logBtn.setVisibility(View.GONE);
        } else {
            logBtn.setVisibility(View.VISIBLE);
            logBtn.setText(showLogMode ? "Back" : "Log(" + scanHistory.size() + ")");
        }
    }

    private void restoreActiveEntry() {
        showManualMode = false;
        updateScanButtonState();
        updatePanelScrollHeight();
        updateLogButtonVisibility();
        if (lastBoard != null && (lastBoard.isBlocked() || !lastBoard.validPlays.isEmpty() || !lastBoard.tiles.isEmpty())) {
            toggleRawBtn.setVisibility(View.VISIBLE);
            panelStatus.setText(lastStatusText);
            renderBoardView();
        } else if (hasAnyResult) {
            toggleRawBtn.setVisibility(View.GONE);
            showPanel(lastStatusText, lastRawReply);
        } else if (!scanHistory.isEmpty()) {
            openEntry(scanHistory.get(0));
        }
    }

    private void openEntry(ScanEntry entry) {
        showManualMode = false;
        showLogMode = false;
        showRawMode = false;
        showSentImage = false;
        updateScanButtonState();
        updatePanelScrollHeight();
        selectedPlayIndex = 0;
        lastBoard = entry.board;
        lastRawReply = entry.rawReply;
        lastSentJpeg = entry.sentJpeg;
        lastImageSummary = entry.imageSummary;
        lastStatusText = "[" + entry.timeLabel + "] " + entry.statusLine;
        hasAnyResult = true;
        updateLogButtonVisibility();
        if (lastBoard != null && (lastBoard.isBlocked() || !lastBoard.validPlays.isEmpty() || !lastBoard.tiles.isEmpty())) {
            toggleRawBtn.setVisibility(View.VISIBLE);
            panelStatus.setText(lastStatusText);
            renderBoardView();
        } else {
            lastResultText = entry.rawReply;
            toggleRawBtn.setVisibility(View.GONE);
            showPanel(lastStatusText, entry.rawReply);
        }
        if (panelView != null) panelView.setVisibility(View.VISIBLE);
    }

    private void renderLogView() {
        if (panelView == null) return;
        updateLogButtonVisibility();
        toggleRawBtn.setVisibility(View.GONE);
        if (sentImageSection != null) sentImageSection.setVisibility(View.GONE);
        panelStatus.setText("Scan Log (" + scanHistory.size() + "/" + MAX_LOG_ENTRIES + ") · tap an entry to reopen");
        panelBody.setVisibility(View.GONE);
        structuredContainer.setVisibility(View.VISIBLE);
        structuredContainer.removeAllViews();

        for (ScanEntry entry : scanHistory) {
            LinearLayout row = new LinearLayout(this);
            row.setOrientation(LinearLayout.VERTICAL);
            row.setPadding(dp(10), dp(7), dp(10), dp(7));
            GradientDrawable bg = new GradientDrawable();
            bg.setCornerRadius(dp(8));
            bg.setColor(entry.isError ? 0xFF2E1A18 : 0xFF231D16);
            bg.setStroke(dp(1), entry.isError ? 0xFF8C3B32 : 0xFF56442A);
            row.setBackground(bg);

            String headline;
            if (entry.board != null && !entry.board.validPlays.isEmpty()) {
                BoardResponse.Play top = entry.board.validPlays.get(0);
                headline = entry.timeLabel + "  ·  #1 " + top.word + " (" + top.word.length() + "L)";
                String hStr = BoardResponse.formatHearts(top.heartsInQuarters());
                if (!hStr.isEmpty()) headline += " [" + (top.heartsEstimated ? "~" : "") + hStr + " HP]";
                else if (!top.dmg.isEmpty()) headline += " [" + top.dmg + "]";
            } else if (entry.board != null && entry.board.isBlocked()) {
                headline = entry.timeLabel + "  ·  BLOCKED";
            } else if (entry.isError) {
                headline = entry.timeLabel + "  ·  ERROR";
            } else {
                String snippet = entry.rawReply.replace('\n', ' ').trim();
                if (snippet.length() > 36) snippet = snippet.substring(0, 36) + "...";
                headline = entry.timeLabel + "  ·  " + snippet;
            }

            TextView h = new TextView(this);
            h.setText(headline);
            h.setTextColor(entry.isError ? 0xFFFFB2A8 : 0xFFFFE5A3);
            h.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            h.setTypeface(Typeface.DEFAULT_BOLD);
            row.addView(h);

            TextView sub = new TextView(this);
            sub.setText(entry.imageSummary.isEmpty()
                    ? entry.statusLine
                    : entry.statusLine + "\n" + entry.imageSummary);
            sub.setTextColor(0xFFCBB68E);
            sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
            sub.setPadding(0, dp(2), 0, 0);
            row.addView(sub);

            row.setOnClickListener(v -> openEntry(entry));
            LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            rlp.bottomMargin = dp(6);
            structuredContainer.addView(row, rlp);
        }

        if (!scanHistory.isEmpty()) {
            TextView clearBtn = makeHeaderChip("Clear Log");
            clearBtn.setGravity(Gravity.CENTER);
            clearBtn.setOnClickListener(v -> {
                scanHistory.clear();
                lastBoard = null;
                lastRawReply = "";
                lastResultText = "";
                lastSentJpeg = null;
                lastImageSummary = "";
                showSentImage = false;
                releasePreviewBitmap();
                hasAnyResult = false;
                showLogMode = false;
                updateLogButtonVisibility();
                toggleRawBtn.setVisibility(View.GONE);
                showPanel("Log cleared", "Tap \"Scan\" to capture the screen.");
            });
            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            clp.topMargin = dp(4);
            clp.gravity = Gravity.END;
            structuredContainer.addView(clearBtn, clp);
        }
    }

    private CaptureResult captureCurrentFrameJpeg(int maxWidth) throws Exception {
        // Always sync virtual display dimensions with the current display right before capture
        // (covers OEM rotation/fold events where config/display callbacks arrived early or missed).
        // Prefer onCapturedContentResize dimensions when sharing a single app window.
        updateDisplayMetrics();
        int capW = lastCapturedContentW > 0 ? lastCapturedContentW : screenWidth;
        int capH = lastCapturedContentH > 0 ? lastCapturedContentH : screenHeight;
        int capDpi = screenDpi;
        if (imageReader == null || virtualDisplay == null
                || imageReader.getWidth() != capW || imageReader.getHeight() != capH) {
            resizeVirtualDisplay(capW, capH, capDpi);
            Thread.sleep(120);
        }
        if (imageReader == null) {
            throw new IllegalStateException("ImageReader not ready.");
        }

        // Discard stale frames queued before the overlay hid so we don't snap our own panel or bubble.
        Image stale;
        while ((stale = imageReader.acquireLatestImage()) != null) {
            stale.close();
        }
        Thread.sleep(80);

        // Grab latest fresh frame; retry briefly in case the surface just refreshed
        Image image = null;
        for (int i = 0; i < 10; i++) {
            image = imageReader.acquireLatestImage();
            if (image != null) break;
            Thread.sleep(60);
        }
        if (image == null) {
            throw new IllegalStateException("Screen buffer returned null (try moving on screen or granting capture again).");
        }

        Bitmap fullBitmap = null;
        Bitmap scaledBitmap = null;
        try {
            int width = image.getWidth();
            int height = image.getHeight();
            Image.Plane plane = image.getPlanes()[0];
            ByteBuffer buffer = plane.getBuffer();
            buffer.rewind();
            int pixelStride = plane.getPixelStride();
            int rowStride = plane.getRowStride();
            int rowPadding = rowStride - pixelStride * width;

            // Safely handle row padding by copying row-by-row when rowPadding > 0,
            // avoiding Bitmap buffer stride quirks across Android GPUs/drivers.
            fullBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888);
            if (rowPadding == 0) {
                fullBitmap.copyPixelsFromBuffer(buffer);
            } else {
                int[] rowPixels = new int[width];
                int cap = buffer.remaining();
                for (int y = 0; y < height; y++) {
                    int rowStart = y * rowStride;
                    if (rowStart + width * pixelStride > cap) break;
                    for (int x = 0; x < width; x++) {
                        int off = rowStart + x * pixelStride;
                        int r = buffer.get(off) & 0xFF;
                        int g = buffer.get(off + 1) & 0xFF;
                        int b = buffer.get(off + 2) & 0xFF;
                        int a = (pixelStride >= 4) ? (buffer.get(off + 3) & 0xFF) : 0xFF;
                        rowPixels[x] = (a << 24) | (r << 16) | (g << 8) | b;
                    }
                    fullBitmap.setPixels(rowPixels, 0, width, 0, y, width, 1);
                }
            }

            // Only trim black bars on the left/right edges (or top/bottom) when the image is actually intact.
            // Never shrink a frame whose top/left is mostly black due to a GPU/compositor partial buffer.
            Bitmap trimmed = trimBlackBars(fullBitmap);
            boolean wasTrimmed = (trimmed != fullBitmap);
            if (wasTrimmed) {
                fullBitmap.recycle();
                fullBitmap = trimmed;
            }

            int trimmedW = fullBitmap.getWidth();
            int trimmedH = fullBitmap.getHeight();
            if (trimmedW > maxWidth) {
                int newH = Math.max(1, Math.round((float) trimmedH * maxWidth / trimmedW));
                scaledBitmap = Bitmap.createScaledBitmap(fullBitmap, maxWidth, newH, true);
            } else {
                scaledBitmap = fullBitmap;
            }

            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            scaledBitmap.compress(Bitmap.CompressFormat.JPEG, 90, bos);
            return new CaptureResult(
                    bos.toByteArray(),
                    width,
                    height,
                    scaledBitmap.getWidth(),
                    scaledBitmap.getHeight(),
                    wasTrimmed
            );
        } finally {
            image.close();
            if (scaledBitmap != null && scaledBitmap != fullBitmap) {
                scaledBitmap.recycle();
            }
            if (fullBitmap != null) {
                fullBitmap.recycle();
            }
        }
    }

    private Bitmap trimBlackBars(Bitmap bmp) {
        int w = bmp.getWidth();
        int h = bmp.getHeight();
        if (w < 64 || h < 64) return bmp;

        int left = 0;
        int right = w - 1;
        int top = 0;
        int bottom = h - 1;

        while (left < w / 3 && isDarkColumn(bmp, left, h)) left += 2;
        while (right > (w * 2) / 3 && isDarkColumn(bmp, right, h)) right -= 2;
        while (top < h / 4 && isDarkRow(bmp, top, w)) top += 2;
        while (bottom > (h * 3) / 4 && isDarkRow(bmp, bottom, w)) bottom -= 2;

        left = Math.max(0, left - 2);
        right = Math.min(w - 1, right + 2);
        top = Math.max(0, top - 2);
        bottom = Math.min(h - 1, bottom + 2);

        int newW = right - left + 1;
        int newH = bottom - top + 1;
        boolean meaningful = (newW < (int) (w * 0.97f)) || (newH < (int) (h * 0.97f));
        if (!meaningful || newW < w / 3 || newH < h / 3) {
            return bmp;
        }
        return Bitmap.createBitmap(bmp, left, top, newW, newH);
    }

    private static boolean isDarkColumn(Bitmap bmp, int x, int h) {
        int step = Math.max(2, h / 80);
        int total = 0;
        int dark = 0;
        for (int y = 0; y < h; y += step) {
            total++;
            int c = bmp.getPixel(x, y);
            int r = (c >> 16) & 0xFF;
            int g = (c >> 8) & 0xFF;
            int b = c & 0xFF;
            if (r <= 14 && g <= 14 && b <= 14) dark++;
        }
        return total > 0 && (dark * 100 >= total * 98);
    }

    private static boolean isDarkRow(Bitmap bmp, int y, int w) {
        int step = Math.max(2, w / 80);
        int total = 0;
        int dark = 0;
        for (int x = 0; x < w; x += step) {
            total++;
            int c = bmp.getPixel(x, y);
            int r = (c >> 16) & 0xFF;
            int g = (c >> 8) & 0xFF;
            int b = c & 0xFF;
            if (r <= 14 && g <= 14 && b <= 14) dark++;
        }
        return total > 0 && (dark * 100 >= total * 98);
    }

    private void setBubbleBusy(boolean isBusy) {
        if (bubbleBg != null) {
            bubbleBg.setColor(isBusy ? 0xE64B3510 : 0xE61F1A14);
            bubbleBg.setStroke(dp(2), isBusy ? 0xFFFFE082 : 0xFFF0B849);
        }
        if (bubbleIcon != null) {
            bubbleIcon.setAlpha(isBusy ? 0.55f : 1.0f);
        }
    }

    private void showPanel(String status, String body) {
        if (panelView == null) return;
        if (panelView.getBackground() instanceof GradientDrawable) {
            ((GradientDrawable) panelView.getBackground()).setColor(0xF01B1611);
        }
        panelStatus.setText(status);
        updateSentImageSection();
        structuredContainer.setVisibility(View.GONE);
        panelBody.setVisibility(View.VISIBLE);
        panelBody.setText(body);
        if (lastBoard == null && toggleRawBtn != null) {
            toggleRawBtn.setVisibility(View.GONE);
        }
        panelView.setVisibility(View.VISIBLE);
    }

    private void updateSentImageSection() {
        if (sentImageSection == null || sentImageToggle == null || sentImageView == null) return;
        if (lastSentJpeg == null || lastSentJpeg.length == 0 || showLogMode) {
            sentImageSection.setVisibility(View.GONE);
            sentImageView.setVisibility(View.GONE);
            return;
        }
        sentImageSection.setVisibility(View.VISIBLE);
        String label = (showSentImage ? "▼ Hide sent image" : "▶ View sent image")
                + (lastImageSummary.isEmpty() ? "" : "  (" + lastImageSummary + ")");
        sentImageToggle.setText(label);
        if (showSentImage) {
            if (currentPreviewSource != lastSentJpeg || currentPreviewBitmap == null || currentPreviewBitmap.isRecycled()) {
                releasePreviewBitmap();
                currentPreviewBitmap = BitmapFactory.decodeByteArray(lastSentJpeg, 0, lastSentJpeg.length);
                currentPreviewSource = lastSentJpeg;
            }
            if (currentPreviewBitmap != null) {
                sentImageView.setImageBitmap(currentPreviewBitmap);
                sentImageView.setVisibility(View.VISIBLE);
            } else {
                sentImageView.setVisibility(View.GONE);
            }
        } else {
            sentImageView.setVisibility(View.GONE);
        }
    }

    private void releasePreviewBitmap() {
        if (sentImageView != null) {
            sentImageView.setImageDrawable(null);
        }
        if (currentPreviewBitmap != null && !currentPreviewBitmap.isRecycled()) {
            currentPreviewBitmap.recycle();
        }
        currentPreviewBitmap = null;
        currentPreviewSource = null;
    }

    private void renderBoardView() {
        if (panelView == null || lastBoard == null) return;
        if (panelView.getBackground() instanceof GradientDrawable) {
            ((GradientDrawable) panelView.getBackground()).setColor(0xF01B1611);
        }
        updateSentImageSection();
        if (showRawMode) {
            toggleRawBtn.setText("Cards");
            lastResultText = lastRawReply;
            structuredContainer.setVisibility(View.GONE);
            panelBody.setVisibility(View.VISIBLE);
            panelBody.setText(lastRawReply);
            return;
        }

        toggleRawBtn.setText("Raw");
        lastResultText = lastBoard.toCopyText();
        panelBody.setVisibility(View.GONE);
        structuredContainer.setVisibility(View.VISIBLE);
        structuredContainer.removeAllViews();

        if (lastBoard.isBlocked()) {
            LinearLayout warnCard = new LinearLayout(this);
            warnCard.setOrientation(LinearLayout.VERTICAL);
            warnCard.setPadding(dp(12), dp(10), dp(12), dp(10));
            GradientDrawable warnBg = new GradientDrawable();
            warnBg.setCornerRadius(dp(9));
            warnBg.setColor(0xFF332018);
            warnBg.setStroke(dp(1), 0xFFD98245);
            warnCard.setBackground(warnBg);

            TextView title = new TextView(this);
            title.setText("Grid Blocked / Incomplete");
            title.setTextColor(0xFFFFC285);
            title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            title.setTypeface(Typeface.DEFAULT_BOLD);
            warnCard.addView(title);

            if (!lastBoard.errorReason.isEmpty()) {
                TextView reason = new TextView(this);
                reason.setText(lastBoard.errorReason);
                reason.setTextColor(0xFFF6E3CE);
                reason.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                reason.setPadding(0, dp(4), 0, 0);
                warnCard.addView(reason);
            }

            TextView tip = new TextView(this);
            tip.setText("Close any hint/tutorial popup or dialog covering the 4×4 board, then tap Scan again.");
            tip.setTextColor(0xFFD8BFA3);
            tip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            tip.setPadding(0, dp(6), 0, 0);
            warnCard.addView(tip);

            LinearLayout.LayoutParams wlp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            wlp.bottomMargin = dp(6);
            structuredContainer.addView(warnCard, wlp);
            return;
        }

        if (!lastBoard.context.isEmpty()) {
            TextView ctx = new TextView(this);
            ctx.setText(lastBoard.context);
            ctx.setTextColor(0xFFD8C6A0);
            ctx.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            ctx.setPadding(dp(8), dp(5), dp(8), dp(5));
            GradientDrawable ctxBg = new GradientDrawable();
            ctxBg.setColor(0xFF241E17);
            ctxBg.setCornerRadius(dp(6));
            ctx.setBackground(ctxBg);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.bottomMargin = dp(8);
            structuredContainer.addView(ctx, lp);
        }

            if (lastBoard.modifiers != null && lastBoard.modifiers.hasAnyModifier()) {
                String modText = lastBoard.modifiers.compactLabel();
                if (!modText.isEmpty()) {
                    TextView modChip = new TextView(this);
                    modChip.setText("FX: " + modText);
                    modChip.setTextColor(lastBoard.modifiers.uncertain ? 0xFFFFCC80 : 0xFFAED581);
                    modChip.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
                    modChip.setPadding(dp(8), dp(3), dp(8), dp(3));
                    GradientDrawable modBg = new GradientDrawable();
                    modBg.setColor(lastBoard.modifiers.uncertain ? 0xFF332614 : 0xFF1F2B1C);
                    modBg.setCornerRadius(dp(6));
                    modBg.setStroke(dp(1), lastBoard.modifiers.uncertain ? 0xFF8C6226 : 0xFF4F7A3E);
                    modChip.setBackground(modBg);
                    LinearLayout.LayoutParams mlp = new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
                    mlp.bottomMargin = dp(8);
                    structuredContainer.addView(modChip, mlp);
                }
            }

            // Mini tile grid highlighting the selected play's exact tiles.
        Set<Integer> highlight = Collections.emptySet();
        if (!lastBoard.validPlays.isEmpty()) {
            if (selectedPlayIndex < 0 || selectedPlayIndex >= lastBoard.validPlays.size()) {
                selectedPlayIndex = 0;
            }
            highlight = lastBoard.validPlays.get(selectedPlayIndex).matchedTileIndices;
        }

        if (!lastBoard.tiles.isEmpty() && lastBoard.cols > 0) {
            GridLayout grid = new GridLayout(this);
            grid.setColumnCount(lastBoard.cols);
            int availW = (panelParams != null ? panelParams.width : dp(340)) - dp(32);
            int cellSize = clamp(availW / lastBoard.cols - dp(4), dp(28), dp(42));
            for (int i = 0; i < lastBoard.tiles.size(); i++) {
                BoardResponse.Tile t = lastBoard.tiles.get(i);
                boolean isHit = highlight.contains(i);
                TextView cell = new TextView(this);
                cell.setText(t.letter);
                cell.setGravity(Gravity.CENTER);
                cell.setTextSize(TypedValue.COMPLEX_UNIT_SP, t.letter.length() > 1 ? 12 : 14);
                cell.setTypeface(Typeface.DEFAULT_BOLD);
                cell.setTextColor(isHit ? 0xFF1A140D : (t.isSpecial() ? 0xFFFFF5DC : 0xFFEAE0CE));

                GradientDrawable cellBg = new GradientDrawable();
                cellBg.setCornerRadius(dp(6));
                int border = BoardResponse.tileBorderColor(t);
                if (isHit) {
                    cellBg.setColor(t.isHazard() ? 0xFFFF9B54 : (t.isGemOrPower() ? border : 0xFFF0B849));
                    cellBg.setStroke(dp(2), 0xFFFFFFFF);
                } else {
                    cellBg.setColor(BoardResponse.tileFillColor(t));
                    cellBg.setStroke(dp(t.isSpecial() ? 2 : 1), border);
                }
                cell.setBackground(cellBg);

                GridLayout.LayoutParams glp = new GridLayout.LayoutParams();
                glp.width = cellSize;
                glp.height = cellSize;
                glp.setMargins(dp(2), dp(2), dp(2), dp(2));
                grid.addView(cell, glp);
            }
            LinearLayout gridWrap = new LinearLayout(this);
            gridWrap.setGravity(Gravity.CENTER_HORIZONTAL);
            LinearLayout.LayoutParams wrapLp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            wrapLp.bottomMargin = dp(8);
            gridWrap.addView(grid);
            structuredContainer.addView(gridWrap, wrapLp);

            TextView hint = new TextView(this);
            hint.setText("Tap a word card to highlight its tiles · hold to copy word");
            hint.setTextColor(0xFF9C8B6E);
            hint.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
            hint.setGravity(Gravity.CENTER_HORIZONTAL);
            hint.setPadding(0, 0, 0, dp(6));
            structuredContainer.addView(hint);
        }

        // Ranked valid play cards
        for (int i = 0; i < lastBoard.validPlays.size(); i++) {
            final int idx = i;
            final BoardResponse.Play p = lastBoard.validPlays.get(i);
            boolean selected = (i == selectedPlayIndex);

            LinearLayout card = new LinearLayout(this);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setPadding(dp(10), dp(7), dp(10), dp(7));
            GradientDrawable cardBg = new GradientDrawable();
            cardBg.setCornerRadius(dp(9));
            cardBg.setColor(selected ? 0xFF33281A : 0xFF231D16);
            cardBg.setStroke(dp(selected ? 2 : 1), selected ? 0xFFF0B849 : 0xFF56442A);
            card.setBackground(cardBg);

            LinearLayout topRow = new LinearLayout(this);
            topRow.setOrientation(LinearLayout.HORIZONTAL);
            topRow.setGravity(Gravity.CENTER_VERTICAL);

            TextView wordTv = new TextView(this);
            wordTv.setText((i + 1) + ". " + p.word);
            wordTv.setTextColor(selected ? 0xFFFFE5A3 : 0xFFF6EFE2);
            wordTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            wordTv.setTypeface(Typeface.DEFAULT_BOLD);
            topRow.addView(wordTv, new LinearLayout.LayoutParams(
                    0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

            topRow.addView(makeBadge(p.word.length() + "L", 0xFF3A3125, 0xFFE4D2AD));
            if (p.word.length() == lastBoard.maxValidLength && lastBoard.maxValidLength > 0) {
                topRow.addView(makeBadge("LONG", 0xFF26402B, 0xFF9BE7A8));
            }
            if (p.usesGem) {
                topRow.addView(makeBadge("GEM", 0xFF4A1F28, 0xFFFF9AAD));
            }
            if (p.usesHazard) {
                topRow.addView(makeBadge("HAZ", 0xFF4A2B14, 0xFFFFB27A));
            }
            if (!p.dmg.isEmpty() && !isPureHeartLabel(p.dmg)) {
                topRow.addView(makeBadge(p.dmg, 0xFF3B2F15, 0xFFF7D694));
            }
            card.addView(topRow);

            int quarters = p.heartsInQuarters();
            if (quarters > 0) {
                card.addView(buildHeartMeterRow(p, quarters, p.heartsEstimated));
            } else if (p.hearts == 0.0 && lastBoard.modifiers != null && lastBoard.modifiers.hasAnyModifier()) {
                card.addView(buildHeartMeterRow(p, 0, true));
            }
            if (!p.heartsBreakdown.isEmpty()) {
                TextView fxTv = new TextView(this);
                fxTv.setText(p.heartsBreakdown);
                fxTv.setTextColor(0xFFAEC8A2);
                fxTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
                fxTv.setPadding(0, dp(1), 0, 0);
                card.addView(fxTv);
            }

            if (!p.note.isEmpty()) {
                TextView noteTv = new TextView(this);
                noteTv.setText(p.note);
                noteTv.setTextColor(0xFFCBB68E);
                noteTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
                noteTv.setPadding(0, dp(2), 0, 0);
                card.addView(noteTv);
            }

            card.setOnClickListener(v -> {
                selectedPlayIndex = idx;
                renderBoardView();
            });
            card.setOnLongClickListener(v -> {
                ClipboardManager cm = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                if (cm != null) {
                    cm.setPrimaryClip(ClipData.newPlainText("Word", p.word));
                    toast("Copied " + p.word);
                }
                return true;
            });

            LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            clp.bottomMargin = dp(6);
            structuredContainer.addView(card, clp);
        }

        if (lastBoard.validPlays.isEmpty()) {
            TextView empty = new TextView(this);
            empty.setText("No valid words matched the tile grid. Tap Raw to inspect.");
            empty.setTextColor(0xFFF3BA73);
            empty.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            empty.setPadding(dp(4), dp(6), dp(4), dp(6));
            structuredContainer.addView(empty);
        }

        // Compact footer for AI words that failed local board validation
        if (!lastBoard.invalidPlays.isEmpty()) {
            StringBuilder drop = new StringBuilder("Dropped invalid: ");
            for (int i = 0; i < lastBoard.invalidPlays.size(); i++) {
                BoardResponse.Play bad = lastBoard.invalidPlays.get(i);
                if (i > 0) drop.append(", ");
                drop.append(bad.word);
                if (!bad.invalidReason.isEmpty()) {
                    drop.append(" (").append(bad.invalidReason).append(')');
                }
            }
            TextView dropTv = new TextView(this);
            dropTv.setText(drop.toString());
            dropTv.setTextColor(0xFFD98880);
            dropTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
            dropTv.setPadding(dp(4), dp(4), dp(4), dp(2));
            structuredContainer.addView(dropTv);
        }
    }

    private static boolean isPureHeartLabel(String dmg) {
        if (dmg == null) return false;
        String s = dmg.trim().toLowerCase(Locale.US);
        // Hide only explicit heart/fraction labels so bare letter counts (e.g. "8") are not swallowed.
        if (s.matches("^[~≈]?\\s*(?:\\d+(?:\\.\\d+)?(?:\\s+(?:and\\s+)?[1-3]\\s*/\\s*[24])?|[1-3]\\s*/\\s*[24]|[¼½¾]|\\d+\\s*[¼½¾])\\s*(?:hearts?|hp|❤|♥)$")) {
            return true;
        }
        return s.matches("^[~≈]?\\s*(?:\\d+\\s+(?:and\\s+)?[1-3]\\s*/\\s*[24]|[1-3]\\s*/\\s*[24]|[¼½¾]|\\d+\\s*[¼½¾])$");
    }

    private LinearLayout buildHeartMeterRow(BoardResponse.Play play, int quarters, boolean estimated) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        rlp.topMargin = dp(4);
        rlp.bottomMargin = dp(1);
        row.setLayoutParams(rlp);

        int fullCount = quarters / 4;
        int rem = quarters % 4;
        int maxIcons = 8;
        int drawnFull = Math.min(fullCount, maxIcons);
        int iconSize = dp(14);

        for (int i = 0; i < drawnFull; i++) {
            row.addView(makeHeartIcon(R.drawable.ic_heart_full, iconSize, i > 0 ? dp(2) : 0));
        }

        if (fullCount < maxIcons && rem > 0) {
            int resId;
            if (rem == 1) resId = R.drawable.ic_heart_quarter;
            else if (rem == 2) resId = R.drawable.ic_heart_half;
            else resId = R.drawable.ic_heart_three_quarter;
            row.addView(makeHeartIcon(resId, iconSize, drawnFull > 0 ? dp(2) : 0));
        } else if (fullCount == 0 && rem == 0) {
            row.addView(makeHeartIcon(R.drawable.ic_heart_empty, iconSize, 0));
        }
        boolean capped = fullCount > maxIcons || (fullCount == maxIcons && rem > 0);

        // Keep a single compact label (e.g. "~1 1/2", "~0" when armor blocks all dmg,
        // "~2 (1 1/2-2 1/2)" for uncertain modifiers, or "9 1/4 total" when capped at 8 icons).
        TextView label = new TextView(this);
        String qText = quarters > 0 ? BoardResponse.formatHearts(quarters) : "0";
        String text = (estimated ? "~" : "") + qText + (capped ? " total" : "");
        if (play != null && play.hasDamageRange()) {
            text += " (" + BoardResponse.formatHearts(play.heartsMinInQuarters())
                    + "-" + BoardResponse.formatHearts(play.heartsMaxInQuarters()) + ")";
        }
        label.setText(text);
        label.setTextColor(0xFFFFC4C9);
        label.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        label.setTypeface(Typeface.DEFAULT_BOLD);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(5);
        row.addView(label, lp);
        return row;
    }

    private ImageView makeHeartIcon(int resId, int sizePx, int leftMarginPx) {
        ImageView iv = new ImageView(this);
        iv.setImageResource(resId);
        iv.setScaleType(ImageView.ScaleType.FIT_CENTER);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(sizePx, sizePx);
        lp.leftMargin = leftMarginPx;
        iv.setLayoutParams(lp);
        return iv;
    }

    private TextView makeBadge(String text, int bgColor, int fgColor) {
        TextView tv = new TextView(this);
        tv.setText(text);
        tv.setTextColor(fgColor);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setPadding(dp(5), dp(1), dp(5), dp(1));
        GradientDrawable bg = new GradientDrawable();
        bg.setColor(bgColor);
        bg.setCornerRadius(dp(5));
        tv.setBackground(bg);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.leftMargin = dp(4);
        tv.setLayoutParams(lp);
        return tv;
    }

    private void showDismissTarget() {
        if (dismissView == null || dismissParams == null) return;
        updateDismissPosition();
        updateDismissTargetState(false);
        dismissView.setVisibility(View.VISIBLE);
        dismissView.setAlpha(0f);
        dismissView.setScaleX(0.75f);
        dismissView.setScaleY(0.75f);
        dismissView.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(140).start();
    }

    private void hideDismissTarget() {
        overDismissTarget = false;
        if (dismissView == null) return;
        dismissView.animate().cancel();
        dismissView.setScaleX(1f);
        dismissView.setScaleY(1f);
        dismissView.setAlpha(1f);
        dismissView.setVisibility(View.GONE);
    }

    private void updateDismissPosition() {
        if (dismissView == null || dismissParams == null) return;
        int dSize = dismissParams.width;
        dismissParams.x = Math.max(insetLeft,
                insetLeft + (screenWidth - insetLeft - insetRight - dSize) / 2);
        dismissParams.y = Math.max(insetTop, screenHeight - insetBottom - dSize - dp(24));
        try { windowManager.updateViewLayout(dismissView, dismissParams); } catch (Throwable ignored) {}
    }

    private boolean isBubbleOverDismissTarget(int bubbleSize) {
        if (dismissParams == null || bubbleParams == null) return false;
        float bx = bubbleParams.x + bubbleSize / 2f;
        float by = bubbleParams.y + bubbleSize / 2f;
        float dx = dismissParams.x + dismissParams.width / 2f;
        float dy = dismissParams.y + dismissParams.height / 2f;
        float dist = (float) Math.hypot(bx - dx, by - dy);
        return dist <= dp(60);
    }

    private void updateDismissTargetState(boolean active) {
        if (dismissBg == null || dismissIcon == null || dismissView == null) return;
        dismissBg.setColor(active ? 0xF0C92A37 : 0xD9241818);
        dismissBg.setStroke(dp(active ? 3 : 2), active ? 0xFFFFFFFF : 0xFFE84855);
        dismissIcon.setTextColor(active ? 0xFFFFFFFF : 0xFFFFD8DC);
        float scale = active ? 1.18f : 1.0f;
        dismissView.animate().scaleX(scale).scaleY(scale).setDuration(90).start();
    }

    private void hidePanel() {
        if (panelView != null) {
            panelView.setVisibility(View.GONE);
        }
    }

    private void toast(String msg) {
        mainHandler.post(() -> Toast.makeText(getApplicationContext(), msg, Toast.LENGTH_SHORT).show());
    }

    private int dp(int v) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, v, getResources().getDisplayMetrics()));
    }

    private static int clamp(int val, int min, int max) {
        return Math.max(min, Math.min(max, val));
    }

    @Override
    public void onDestroy() {
        running = false;
        captureActive = false;
        teardownProjection();
        if (windowManager != null) {
            if (dismissView != null) {
                try { windowManager.removeView(dismissView); } catch (Throwable ignored) {}
                dismissView = null;
            }
            if (bubbleView != null) {
                try { windowManager.removeView(bubbleView); } catch (Throwable ignored) {}
                bubbleView = null;
            }
            if (panelView != null) {
                try { windowManager.removeView(panelView); } catch (Throwable ignored) {}
                panelView = null;
            }
        }
        releasePreviewBitmap();
        scanHistory.clear();
        lastSentJpeg = null;
        if (networkExecutor != null) {
            networkExecutor.shutdownNow();
        }
        if (captureThread != null) {
            captureThread.quitSafely();
        }
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
