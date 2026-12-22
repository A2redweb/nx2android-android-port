package unknown.none.nx2android;

import android.app.Activity;
import android.app.Dialog;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManager;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.BufferedReader;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * Fully native application surface. The Python porter remains a local service/API;
 * no web content is rendered in the user interface.
 */
final class NativeUi {
    private int BG, SURFACE, SURFACE_2, TEXT, MUTED, BLUE, CORAL, GREEN;
    private String themeMode = "system", accentName = "blue";
    private boolean compactMode = false, reduceMotion = false, hapticsEnabled = true;
    private android.content.SharedPreferences preferences;
    private final MainActivity activity;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newFixedThreadPool(3);
    private FrameLayout root;
    private LinearLayout pageHost;
    private LinearLayout nav;
    private FrameLayout navContainer;
    private View navIndicator;
    private boolean navIndicatorInitialized;
    private int pageTransition;
    private int navAnimationToken;
    private TextView pageTitle;
    private TextView pageSubtitle;
    private String page = "home";
    private TextView brandView;
    private Button settingsButton;
    private final Runnable doctorPoll = this::refreshDoctor;
    private EditText folder, appName, packageName, jobs, vulkan, output, keys, portOutput, defaultOutputPath;
    private CheckBox customIdentity;
    private CheckBox touch, fps60, experimental, install, replaceSigner, keepWork;
    private TextView buildStage, buildPercent, buildElapsed, buildFiles, buildLog, healthText, setupSummary, setupDetails, outputText, shizukuText, deviceStatus, deviceOutput;
    private ProgressBar setupProgress;
    private EditText pairHost, pairCode, connectHost;
    private ProgressBar buildProgress;
    private View currentTaskCard;
    private boolean polling;
    private boolean setupComplete;
    private Button setupEntry;
    private int since;
    private String lastBuildOutput = "";
    private String lastBuildPrettyOutput = "";
    private boolean showTechnicalBuildLog = false;
    private String apkPath = "", dataPath = "", dataPackage = "";
    private int lastCompletedLogSeq = -1;

    NativeUi(MainActivity activity) {
        this.activity = activity;
        preferences = activity.getSharedPreferences("nx2a_ui_preferences", Activity.MODE_PRIVATE);
        themeMode = preferences.getString("theme", "system");
        accentName = preferences.getString("accent", "blue");
        compactMode = preferences.getBoolean("compact", false);
        reduceMotion = preferences.getBoolean("reduce_motion", false);
        hapticsEnabled = preferences.getBoolean("haptics", true);
        setupComplete = preferences.getBoolean("setup_complete", false);
        resolvePalette();
    }

    private void resolvePalette() {
        boolean dark = isDarkPalette();
        BG = dark ? Color.rgb(0, 0, 0) : Color.rgb(242, 242, 247);
        SURFACE = dark ? Color.rgb(29, 29, 31) : Color.WHITE;
        SURFACE_2 = dark ? Color.rgb(44, 44, 46) : Color.rgb(242, 242, 247);
        TEXT = dark ? Color.rgb(245, 245, 247) : Color.rgb(29, 29, 31);
        MUTED = dark ? Color.rgb(161, 161, 166) : Color.rgb(110, 110, 115);
        GREEN = dark ? Color.rgb(48, 209, 88) : Color.rgb(36, 138, 61);
        if ("purple".equals(accentName)) BLUE = Color.rgb(175, 82, 222);
        else if ("pink".equals(accentName)) BLUE = Color.rgb(255, 55, 95);
        else if ("green".equals(accentName)) BLUE = Color.rgb(48, 209, 88);
        else if ("orange".equals(accentName)) BLUE = Color.rgb(255, 149, 0);
        else if ("teal".equals(accentName)) BLUE = Color.rgb(90, 200, 250);
        else BLUE = Color.rgb(0, 122, 255);
        CORAL = BLUE;
    }

    private boolean isDarkPalette() {
        return "dark".equals(themeMode) || ("system".equals(themeMode) &&
                (activity.getResources().getConfiguration().uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK) == android.content.res.Configuration.UI_MODE_NIGHT_YES);
    }

    private void savePreference(String key, Object value) {
        android.content.SharedPreferences.Editor e = preferences.edit();
        if (value instanceof Boolean) e.putBoolean(key, (Boolean)value);
        else e.putString(key, String.valueOf(value));
        e.apply();
    }

    private void applyAppearance() {
        resolvePalette();
        if (root == null) return;
        root.setBackgroundColor(BG);
        if (brandView != null) brandView.setTextColor(TEXT);
        if (settingsButton != null) {
            settingsButton.setTextColor(TEXT);
            settingsButton.setBackground(round(SURFACE_2, 12, isDarkPalette() ? 0 : 0xFFE2E2E7, 1));
        }
        if (pageTitle != null) pageTitle.setTextColor(TEXT);
        if (pageSubtitle != null) pageSubtitle.setTextColor(MUTED);
        if (navContainer != null) navContainer.setBackground(dockBackground());
        Window w = activity.getWindow();
        w.setStatusBarColor(BG); w.setNavigationBarColor(BG);
        w.getDecorView().setSystemUiVisibility(isDarkPalette() ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        showPage(page);
        updateNav();
    }

    View create() {
        resolvePalette();
        root = new FrameLayout(activity);
        root.setBackgroundColor(BG);
        Window window = activity.getWindow();
        window.setStatusBarColor(BG); window.setNavigationBarColor(BG);
        if (Build.VERSION.SDK_INT >= 26) window.getDecorView().setSystemUiVisibility(isDarkPalette() ? 0 : View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR);
        LinearLayout shell = new LinearLayout(activity);
        shell.setOrientation(LinearLayout.VERTICAL);
        shell.setPadding(dp(20), dp(8), dp(20), dp(0));
        root.addView(shell, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout top = new LinearLayout(activity);
        top.setGravity(Gravity.CENTER_VERTICAL);
        brandView = text("nx2android", 17, TEXT, true);
        brandView.setLetterSpacing(-.02f);
        top.addView(brandView, new LinearLayout.LayoutParams(0, -2, 1));
        settingsButton = new Button(activity);
        settingsButton.setText("Settings");
        settingsButton.setAllCaps(false);
        settingsButton.setTextSize(14);
        settingsButton.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        settingsButton.setTextColor(TEXT);
        settingsButton.setMinHeight(dp(42));
        settingsButton.setPadding(dp(14), dp(7), dp(14), dp(7));
        settingsButton.setBackground(round(SURFACE_2, 12, isDarkPalette() ? 0 : 0xFFE2E2E7, 1));
        settingsButton.setStateListAnimator(null);
        settingsButton.setContentDescription("Open app settings and porting defaults");
        settingsButton.setOnClickListener(v -> showSettings());
        top.addView(settingsButton);
        shell.addView(top);

        pageTitle = text(greeting(), 34, TEXT, true);
        pageTitle.setLetterSpacing(-.035f);
        LinearLayout.LayoutParams titleLp = new LinearLayout.LayoutParams(-1, -2);
        titleLp.topMargin = dp(22);
        shell.addView(pageTitle, titleLp);
        pageSubtitle = text("Your games, ready for Android.", 14, MUTED, false);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(-1, -2);
        subLp.topMargin = dp(4);
        shell.addView(pageSubtitle, subLp);

        ScrollView scroller = new ScrollView(activity);
        scroller.setFillViewport(false);
        scroller.setClipToPadding(false);
        scroller.setVerticalScrollBarEnabled(false);
        pageHost = new LinearLayout(activity);
        pageHost.setOrientation(LinearLayout.VERTICAL);
        pageHost.setPadding(0, dp(20), 0, dp(104));
        scroller.addView(pageHost);
        LinearLayout.LayoutParams scrollLp = new LinearLayout.LayoutParams(-1, 0, 1);
        scrollLp.topMargin = dp(2);
        shell.addView(scroller, scrollLp);

        navContainer = new FrameLayout(activity);
        navContainer.setBackground(dockBackground());
        navContainer.setClipChildren(false);
        navContainer.setClipToPadding(false);
        FrameLayout.LayoutParams navLp = new FrameLayout.LayoutParams(-1, dp(72), Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
        navLp.setMargins(dp(12), 0, dp(12), dp(8));
        root.addView(navContainer, navLp);

        navIndicator = new View(activity);
        navIndicator.setBackground(round(tint(BLUE, 0x2E), 16, 0, 0));
        navIndicator.setElevation(0f);
        FrameLayout.LayoutParams indicatorLp = new FrameLayout.LayoutParams(0, dp(52), Gravity.TOP | Gravity.START);
        indicatorLp.topMargin = dp(10);
        navContainer.addView(navIndicator, indicatorLp);

        nav = new LinearLayout(activity);
        nav.setGravity(Gravity.CENTER);
        nav.setPadding(dp(6), dp(6), dp(6), dp(6));
        nav.setClipChildren(false);
        nav.setClipToPadding(false);
        nav.setBackgroundColor(Color.TRANSPARENT);
        nav.setElevation(0f);
        navContainer.addView(nav, new FrameLayout.LayoutParams(-1, -1));
        addNav("home", "Home");
        addNav("setup", "Setup");
        addNav("port", "New port");
        addNav("activity", "Builds");
        addNav("device", "Devices");
        showPage(setupComplete ? "home" : "setup");
        refreshHome();
        startPolling();
        showStartupAnimation();
        return root;
    }

    private String greeting() {
        int hour = java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY);
        return hour < 12 ? "Good morning" : hour < 18 ? "Good afternoon" : "Good evening";
    }

    private static int tint(int color, int alpha) {
        return Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color));
    }

    private void showStartupAnimation() {
        if (root == null) return;
        FrameLayout splash = new FrameLayout(activity);
        splash.setBackgroundColor(BG);
        LinearLayout content = new LinearLayout(activity);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setGravity(Gravity.CENTER);
        FrameLayout.LayoutParams contentLp = new FrameLayout.LayoutParams(-1, -2, Gravity.CENTER);
        splash.addView(content, contentLp);

        TextView mark = text("nx", 42, Color.WHITE, true);
        mark.setGravity(Gravity.CENTER);
        mark.setBackground(round(BLUE, 24, 0, 0));
        LinearLayout.LayoutParams markLp = new LinearLayout.LayoutParams(dp(88), dp(88));
        content.addView(mark, markLp);

        TextView name = text("nx2android", 24, TEXT, true);
        name.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams nameLp = new LinearLayout.LayoutParams(-2, -2);
        nameLp.topMargin = dp(19);
        content.addView(name, nameLp);
        TextView caption = text("YOUR GAMES, READY FOR ANDROID", 10, MUTED, true);
        caption.setLetterSpacing(.13f);
        caption.setGravity(Gravity.CENTER);
        LinearLayout.LayoutParams captionLp = new LinearLayout.LayoutParams(-2, -2);
        captionLp.topMargin = dp(7);
        content.addView(caption, captionLp);

        root.addView(splash, new FrameLayout.LayoutParams(-1, -1));
        if (reduceMotion) {
            root.removeView(splash);
            return;
        }
        splash.setAlpha(1f);
        content.setAlpha(0f);
        content.setScaleX(.94f);
        content.setScaleY(.94f);
        content.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(420)
                .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
        main.postDelayed(() -> splash.animate().alpha(0f).setDuration(260)
                .setInterpolator(new android.view.animation.AccelerateInterpolator())
                .withEndAction(() -> { if (splash.getParent() == root) root.removeView(splash); }).start(), 650);
    }

    private void addNav(String id, String label) {
        LinearLayout item = new LinearLayout(activity);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER);
        item.setPadding(dp(2), dp(3), dp(2), dp(3));
        item.setBackground(round(Color.TRANSPARENT, 16, 0, 0));
        item.setClickable(true);
        item.setFocusable(true);
        item.setStateListAnimator(null);

        NavIcon glyph = new NavIcon(id);
        TextView caption = text(label, 10, MUTED, true);
        caption.setGravity(Gravity.CENTER);
        item.addView(glyph, new LinearLayout.LayoutParams(-1, dp(28)));
        LinearLayout.LayoutParams labelLp = new LinearLayout.LayoutParams(-1, dp(14));
        labelLp.topMargin = dp(1);
        item.addView(caption, labelLp);
        item.setOnClickListener(v -> {
            if (hapticsEnabled) v.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);
            if (!page.equals(id)) showPage(id);
            else {
                glyph.animate().cancel();
                if (!reduceMotion) glyph.animate().scaleX(1.08f).scaleY(1.08f).setDuration(110)
                        .setInterpolator(new android.view.animation.PathInterpolator(.2f, 0f, 0f, 1f))
                        .withEndAction(() -> glyph.animate().scaleX(1f).scaleY(1f).setDuration(190)
                        .setInterpolator(new android.view.animation.PathInterpolator(.2f, 0f, 0f, 1f)).start()).start();
            }
        });
        nav.addView(item, new LinearLayout.LayoutParams(0, -1, 1));
        item.setTag(id);
    }

    private final class NavIcon extends View {
        private final String kind;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private boolean selected;
        NavIcon(String kind) { super(activity); this.kind = kind; }
        @Override public void setSelected(boolean value) { super.setSelected(value); selected = value; invalidate(); }
        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            float scale = activity.getResources().getDisplayMetrics().density;
            canvas.save();
            canvas.translate((getWidth() - 24f * scale) / 2f, (getHeight() - 24f * scale) / 2f);
            canvas.scale(scale, scale);
            paint.setColor(selected ? BLUE : MUTED);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(1.8f);
            paint.setStrokeCap(Paint.Cap.ROUND);
            paint.setStrokeJoin(Paint.Join.ROUND);
            Path p = new Path();
            if ("home".equals(kind)) {
                p.moveTo(3, 11); p.lineTo(12, 3.5f); p.lineTo(21, 11);
                p.moveTo(5.5f, 9.5f); p.lineTo(5.5f, 21); p.lineTo(18.5f, 21); p.lineTo(18.5f, 9.5f);
                p.moveTo(10, 21); p.lineTo(10, 14); p.lineTo(14, 14); p.lineTo(14, 21);
                canvas.drawPath(p, paint);
            } else if ("setup".equals(kind)) {
                canvas.drawCircle(12, 12, 3.2f, paint);
                canvas.drawCircle(12, 12, 8.2f, paint);
                for (int i = 0; i < 8; i++) {
                    double a = Math.PI * i / 4;
                    float x1 = 12 + (float)Math.cos(a) * 9.3f, y1 = 12 + (float)Math.sin(a) * 9.3f;
                    float x2 = 12 + (float)Math.cos(a) * 11f, y2 = 12 + (float)Math.sin(a) * 11f;
                    canvas.drawLine(x1, y1, x2, y2, paint);
                }
            } else if ("port".equals(kind)) {
                canvas.drawRoundRect(3.5f, 3.5f, 20.5f, 20.5f, 5, 5, paint);
                canvas.drawLine(12, 7.5f, 12, 16.5f, paint);
                canvas.drawLine(7.5f, 12, 16.5f, 12, paint);
            } else if ("activity".equals(kind)) {
                canvas.drawCircle(12, 12, 9, paint);
                canvas.drawLine(12, 6.5f, 12, 12, paint);
                canvas.drawLine(12, 12, 16, 14.5f, paint);
            } else {
                canvas.drawRoundRect(4, 2.5f, 20, 21.5f, 3, 3, paint);
                canvas.drawLine(9, 5.5f, 15, 5.5f, paint);
                canvas.drawCircle(12, 18.5f, .7f, paint);
            }
            canvas.restore();
        }
    }

    private void updateNav() {
        if (nav == null) return;
        final int indicatorToken = ++navAnimationToken;
        if (navIndicator != null) navIndicator.setBackground(round(tint(BLUE, 0x22), 16, 0, 0));
        for (int i = 0; i < nav.getChildCount(); i++) {
            LinearLayout item = (LinearLayout) nav.getChildAt(i);
            boolean isSetup = "setup".equals(item.getTag());
            item.setVisibility(isSetup && setupComplete && !"setup".equals(page) ? View.GONE : View.VISIBLE);
            boolean selected = page.equals(item.getTag());
            NavIcon glyph = (NavIcon) item.getChildAt(0);
            TextView caption = (TextView) item.getChildAt(1);
            glyph.setSelected(selected);
            caption.setTextColor(selected ? BLUE : MUTED);
            item.setBackgroundColor(Color.TRANSPARENT);
            glyph.animate().cancel();
            caption.animate().cancel();
            if (reduceMotion) {
                glyph.setScaleX(1f); glyph.setScaleY(1f); glyph.setTranslationY(0f);
                caption.setAlpha(1f);
            } else {
                glyph.animate().scaleX(selected ? 1.06f : 1f).scaleY(selected ? 1.06f : 1f)
                        .translationY(0).setDuration(260)
                        .setInterpolator(new android.view.animation.PathInterpolator(.2f, 0f, 0f, 1f)).start();
                caption.animate().alpha(selected ? 1f : .68f).setDuration(200)
                        .setInterpolator(new android.view.animation.PathInterpolator(.2f, 0f, 0f, 1f)).start();
            }
        }
        boolean hasVisibleSelection = false;
        for (int i = 0; i < nav.getChildCount(); i++) {
            View item = nav.getChildAt(i);
            if (item.getVisibility() == View.VISIBLE && page.equals(item.getTag())) { hasVisibleSelection = true; break; }
        }
        if (navIndicator != null) navIndicator.setVisibility(hasVisibleSelection ? View.VISIBLE : View.GONE);
        if (navIndicator != null && nav != null && hasVisibleSelection) {
            nav.post(() -> {
                if (indicatorToken != navAnimationToken || nav.getChildCount() == 0 || nav.getWidth() == 0) return;
                int index = -1;
                for (int i = 0; i < nav.getChildCount(); i++) {
                    View candidate = nav.getChildAt(i);
                    if (candidate.getVisibility() == View.VISIBLE && page.equals(candidate.getTag())) { index = i; break; }
                }
                if (index < 0) return;
                View selectedItem = nav.getChildAt(index);
                if (selectedItem == null || selectedItem.getWidth() == 0) return;
                float target = nav.getLeft() + selectedItem.getLeft() + dp(4);
                FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) navIndicator.getLayoutParams();
                int width = Math.max(0, selectedItem.getWidth() - dp(8));
                if (lp.width != width) { lp.width = width; navIndicator.setLayoutParams(lp); }
                navIndicator.animate().cancel();
                if (reduceMotion || !navIndicatorInitialized) {
                    navIndicator.setTranslationX(target);
                    navIndicatorInitialized = true;
                } else {
                    navIndicator.animate().translationX(target + (target >= navIndicator.getTranslationX() ? dp(3) : -dp(3)))
                            .setDuration(330)
                            .setInterpolator(new android.view.animation.OvershootInterpolator(1.15f))
                            .withEndAction(() -> {
                                if (indicatorToken == navAnimationToken)
                                    navIndicator.animate().translationX(target).setDuration(110)
                                            .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
                            })
                            .start();
                }
            });
        }
    }

    private void showPage(String id) {
        page = id;
        final int transition = ++pageTransition;
        updateNav();
        pageHost.animate().cancel();
        pageHost.animate().alpha(0f).translationY(reduceMotion ? 0 : dp(10)).setDuration(reduceMotion ? 0 : 150).setInterpolator(new android.view.animation.AccelerateDecelerateInterpolator()).withEndAction(() -> {
            if (root == null || transition != pageTransition) return;
            pageHost.removeAllViews();
            if ("home".equals(id)) buildHome();
            else if ("setup".equals(id)) buildSetup();
            else if ("port".equals(id)) buildPort();
            else if ("device".equals(id)) buildDevice();
            else buildActivity();
            pageHost.setAlpha(0f);
            pageHost.setTranslationY(reduceMotion ? 0 : dp(12));
            pageHost.animate().alpha(1f).translationY(0).setDuration(reduceMotion ? 0 : 360)
                    .setInterpolator(new android.view.animation.PathInterpolator(.18f,.78f,.22f,1f)).start();
        }).start();
        if ("home".equals(id)) {
            pageTitle.setText(greeting());
            pageSubtitle.setText("Your games, ready for Android.");
        } else if ("setup".equals(id)) {
            pageTitle.setText("Setup");
            pageSubtitle.setText("A quick health check of your build environment.");
        } else if ("port".equals(id)) {
            pageTitle.setText("New port");
            pageSubtitle.setText("Choose a game folder and configure its Android build.");
        } else if ("device".equals(id)) {
            pageTitle.setText("Devices");
            pageSubtitle.setText("Connect your phone and manage game data transfers.");
        } else {
            pageTitle.setText("Builds");
            pageSubtitle.setText("Track progress, inspect logs, and manage finished exports.");
            refreshActivity();
        }
    }

    private void buildHome() {
        LinearLayout hero = card();
        TextView kicker = text("YOUR WORKSPACE", 11, BLUE, true);
        kicker.setLetterSpacing(.12f);
        hero.addView(kicker);
        TextView headline = text("What would you like\nto build today?", 25, TEXT, true);
        headline.setLetterSpacing(-.035f);
        addTop(hero, headline, 9);
        addTop(hero, text("Choose a game, review the options, and create an Android build. Your exports stay here when the task finishes.", 14, MUTED, false), 8);

        Button start = primary("New port");
        addAction(hero, start, "Choose your game files and configure a new build.", 14);
        start.setOnClickListener(v -> showPage("port"));
        Button builds = pill("View builds and exports", false);
        addAction(hero, builds, "Check progress, open logs, and install completed APKs.", 8);
        builds.setOnClickListener(v -> showPage("activity"));
        pageHost.addView(hero);

        LinearLayout status = card();
        status.addView(text("Build environment", 17, TEXT, true));
        healthText = text("Checking required components…", 13, MUTED, false);
        addTop(status, healthText, 7);
        setupEntry = pill("Finish setup", false);
        addTop(status, setupEntry, 12);
        setupEntry.setVisibility(setupComplete ? View.GONE : View.VISIBLE);
        setupEntry.setOnClickListener(v -> showPage("setup"));
        pageHost.addView(status);

        LinearLayout outputs = card();
        outputs.addView(text("Recent exports", 17, TEXT, true));
        outputText = text("Loading completed APKs…", 13, MUTED, false);
        addTop(outputs, outputText, 9);
        pageHost.addView(outputs);
    }

    private void buildSetup() {
        final boolean firstRun = !setupComplete;

        if (firstRun) {
            TextView eyebrow = text("WELCOME TO NX2ANDROID", 11, BLUE, true);
            eyebrow.setLetterSpacing(.12f);
            pageHost.addView(eyebrow);

            TextView headline = text("Let’s get your workspace ready.", 30, TEXT, true);
            headline.setLetterSpacing(-.04f);
            addTop(pageHost, headline, 12);

            TextView intro = text("We’ll prepare the tools needed to turn your Switch game files into Android apps. This only needs to happen once.", 15, MUTED, false);
            intro.setLineSpacing(dp(4), 1f);
            addTop(pageHost, intro, 9);

            LinearLayout progressCard = card();
            progressCard.setPadding(dp(19), dp(20), dp(19), dp(20));
            LinearLayout topLine = new LinearLayout(activity);
            topLine.setGravity(Gravity.CENTER_VERTICAL);
            TextView progressTitle = text("Your workspace", 18, TEXT, true);
            topLine.addView(progressTitle, new LinearLayout.LayoutParams(0, -2, 1));
            TextView oneTime = text("ONE-TIME SETUP", 10, MUTED, true);
            oneTime.setLetterSpacing(.06f);
            topLine.addView(oneTime);
            progressCard.addView(topLine);

            setupSummary = text("Preparing your build environment…", 14, MUTED, false);
            addTop(progressCard, setupSummary, 9);
            setupProgress = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
            setupProgress.setMax(1000);
            setupProgress.setProgressTintList(android.content.res.ColorStateList.valueOf(BLUE));
            setupProgress.setProgressBackgroundTintList(android.content.res.ColorStateList.valueOf(SURFACE_2));
            addTop(progressCard, setupProgress, 15);

            addTop(progressCard, setupStep("1", "Android NDK", "Compiler tools for building native components."), 17);
            addTop(progressCard, setupStep("2", ".NET tools", "Phone-ready utilities used by the porter."), 13);
            addTop(progressCard, setupStep("3", "System components", "Checks the remaining tools and permissions."), 13);
            setupDetails = text("These steps run automatically. Keep nx2android open while the initial downloads finish.", 13, MUTED, false);
            setupDetails.setLineSpacing(dp(3), 1f);
            addTop(progressCard, setupDetails, 16);
            pageHost.addView(progressCard);

            LinearLayout porter = card();
            porter.addView(text("Porter version", 18, TEXT, true));
            addTop(porter, text("Update the porter now so the workspace starts with the newest compatible revision. This can also be done later in Workspace Settings.", 13, MUTED, false), 6);
            Button updatePorter = primary("Check for porter updates");
            addAction(porter, updatePorter, "Downloads and validates the porter in the background. Completed APKs are never touched.", 11);
            updatePorter.setOnClickListener(v -> {
                updatePorter.setEnabled(false);
                post("/api/repair", new JSONObject(), r -> {
                    updatePorter.setEnabled(true);
                    if (r.optBoolean("started")) {
                        toast("Porter update started. Follow its progress in Builds.");
                        showPage("activity");
                        refreshActivity();
                    } else toast(r.optString("error", "Could not start porter update."));
                });
            });
            pageHost.addView(porter);

            LinearLayout next = card();
            next.addView(text("After setup", 17, TEXT, true));
            addTop(next, text("Choose a game folder, review the build options, then create your first Android port. Your completed APKs stay saved on your device.", 14, MUTED, false), 7);
            pageHost.addView(next);

            LinearLayout advanced = card();
            TextView optionalTitle = text("Optional configuration", 17, TEXT, true);
            advanced.addView(optionalTitle);
            addTop(advanced, text("You can set your prod.keys location and default export folder now, or leave both for later.", 13, MUTED, false), 6);
            keys = field("prod.keys file path");
            output = field("Default output folder");
            addTop(advanced, keys, 12);
            Button browseKeys = pill("Choose prod.keys file", false);
            addAction(advanced, browseKeys, "Select the actual prod.keys file from your storage.", 7);
            browseKeys.setOnClickListener(v -> activity.pickNativePath("keys", false));
            addTop(advanced, output, 12);
            Button browseOutput = pill("Choose export folder", false);
            addAction(advanced, browseOutput, "Choose where completed APKs should be saved.", 7);
            browseOutput.setOnClickListener(v -> activity.pickNativePath("setup_output", true));
            Button save = pill("Save preferences", false);
            addTop(advanced, save, 12);
            save.setOnClickListener(v -> saveConfig());
            pageHost.addView(advanced);
        } else {
            TextView eyebrow = text("WORKSPACE SETTINGS", 11, BLUE, true);
            eyebrow.setLetterSpacing(.12f);
            pageHost.addView(eyebrow);
            TextView headline = text("Build environment", 30, TEXT, true);
            headline.setLetterSpacing(-.04f);
            addTop(pageHost, headline, 12);
            addTop(pageHost, text("Check your tools, update the porter, and manage the locations used for exports.", 15, MUTED, false), 8);

            LinearLayout overview = card();
            overview.addView(text("Environment status", 18, TEXT, true));
            setupSummary = text("Checking installed components…", 14, MUTED, false);
            addTop(overview, setupSummary, 8);
            setupProgress = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
            setupProgress.setMax(1000);
            setupProgress.setProgressTintList(android.content.res.ColorStateList.valueOf(BLUE));
            addTop(overview, setupProgress, 12);
            setupDetails = text("Setup checks are loading.", 13, MUTED, false);
            addTop(overview, setupDetails, 9);
            Button check = primary("Check environment");
            addAction(overview, check, "Runs all environment checks and refreshes the status above.", 13);
            check.setOnClickListener(v -> refreshDoctor(true));
            pageHost.addView(overview);

            LinearLayout config = card();
            config.addView(text("File locations", 18, TEXT, true));
            addTop(config, text("Set the paths used by future builds. You can change these at any time.", 13, MUTED, false), 6);
            keys = field("prod.keys file path");
            output = field("Default export folder");
            addTop(config, keys, 12);
            Button browseKeys = pill("Choose prod.keys file", false);
            addAction(config, browseKeys, "Select the actual prod.keys file. A filename by itself is not enough.", 7);
            browseKeys.setOnClickListener(v -> activity.pickNativePath("keys", false));
            addTop(config, output, 12);
            Button browseOutput = pill("Choose export folder", false);
            addAction(config, browseOutput, "Choose where completed APKs should be saved.", 7);
            browseOutput.setOnClickListener(v -> activity.pickNativePath("setup_output", true));
            Button save = primary("Save preferences");
            addTop(config, save, 12);
            save.setOnClickListener(v -> saveConfig());
            pageHost.addView(config);

            LinearLayout tools = card();
            tools.addView(text("Repair build tools", 18, TEXT, true));
            addTop(tools, text("Use these only if a component is missing or damaged. First launch installs the Android NDK and .NET tools automatically.", 13, MUTED, false), 6);
            Button installNdk = primary("Repair Android build tools");
            addAction(tools, installNdk, "Reinstalls or repairs the Android NDK and required utilities.", 11);
            installNdk.setOnClickListener(v -> {
                installNdk.setEnabled(false);
                post("/api/tools", new JSONObject(), r -> {
                    installNdk.setEnabled(true);
                    if (r.optBoolean("started")) { toast("Repairing Android build tools"); showPage("activity"); }
                    else toast(r.optString("error", "Another task is already running"));
                });
            });
            Button installPrebuilt = pill("Repair .NET tools", false);
            addAction(tools, installPrebuilt, "Installs the phone-ready .NET tools for the current porter revision.", 8);
            installPrebuilt.setOnClickListener(v -> {
                installPrebuilt.setEnabled(false);
                post("/api/prebuilt", new JSONObject(), r -> {
                    installPrebuilt.setEnabled(true);
                    if (r.optBoolean("started")) { toast("Repairing .NET tools"); showPage("activity"); }
                    else toast(r.optString("error", "Could not start .NET tools repair"));
                });
            });
            pageHost.addView(tools);

            LinearLayout porter = card();
            porter.addView(text("Porter version", 18, TEXT, true));
            addTop(porter, text("Check upstream and install the newest compatible porter revision. Completed APKs are kept.", 13, MUTED, false), 6);
            Button updatePorter = primary("Check for porter updates");
            addAction(porter, updatePorter, "Fetches the latest compatible porter and validates the local patches.", 11);
            updatePorter.setOnClickListener(v -> {
                updatePorter.setEnabled(false);
                post("/api/repair", new JSONObject(), r -> {
                    updatePorter.setEnabled(true);
                    if (r.optBoolean("started")) {
                        toast("Porter update started. Follow its progress in Builds.");
                        showPage("activity");
                        refreshActivity();
                    } else toast(r.optString("error", "A task is already running."));
                });
            });
            pageHost.addView(porter);

            LinearLayout maintenance = card();
            maintenance.addView(text("Storage", 18, TEXT, true));
            addTop(maintenance, text("Remove temporary build files without touching completed APKs or exported game data.", 13, MUTED, false), 6);
            Button clean = pill("Remove temporary files", false);
            addAction(maintenance, clean, "Completed APKs and game data are preserved.", 10);
            clean.setOnClickListener(v -> post("/api/clean", new JSONObject(), r -> toast(r.optString("freed", "Cleanup finished"))));
            pageHost.addView(maintenance);
        }
        loadConfig();
        refreshDoctor();
    }

    private LinearLayout setupStep(String number, String title, String detail) {
        LinearLayout row = new LinearLayout(activity);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout marker = new LinearLayout(activity);
        marker.setGravity(Gravity.CENTER);
        TextView numberView = text(number, 12, BLUE, true);
        numberView.setGravity(Gravity.CENTER);
        marker.addView(numberView, new LinearLayout.LayoutParams(-1, -1));
        marker.setBackground(round(tint(BLUE, isDarkPalette() ? 0x35 : 0x18), 18, 0, 0));
        row.addView(marker, new LinearLayout.LayoutParams(dp(34), dp(34)));
        LinearLayout copy = new LinearLayout(activity);
        copy.setOrientation(LinearLayout.VERTICAL);
        copy.setPadding(dp(12), 0, 0, 0);
        copy.addView(text(title, 15, TEXT, true));
        TextView subtitle = text(detail, 12, MUTED, false);
        addTop(copy, subtitle, 4);
        row.addView(copy, new LinearLayout.LayoutParams(0, -2, 1));
        return row;
    }

    private void buildPort() {
        LinearLayout source = card();
        source.addView(text("Game files", 17, TEXT, true));
        source.addView(text("Choose the folder that directly contains your NSP, XCI, NSZ, or XCZ files.", 13, MUTED, false));
        folder = field("Game folder path");
        addTop(source, folder, 12);
        Button browse = pill("Browse folders", false);
        addAction(source, browse, "Pick the folder that contains your game files.", 8);
        browse.setOnClickListener(v -> activity.pickNativePath("folder", true));
        pageHost.addView(source);

        LinearLayout identity = card();
        identity.addView(text("App identity", 17, TEXT, true));
        identity.addView(text("Optional. Leave this off to use the game's default name and an automatically generated package ID.", 13, MUTED, false));
        customIdentity = check("Customize app identity");
        addTop(identity, customIdentity, 9);
        appName = field("Display name");
        packageName = field("Package ID (example: com.example.game)");
        addTop(identity, appName, 8);
        addTop(identity, packageName, 8);
        appName.setVisibility(View.GONE);
        packageName.setVisibility(View.GONE);
        customIdentity.setOnCheckedChangeListener((button, checked) -> {
            appName.setVisibility(checked ? View.VISIBLE : View.GONE);
            packageName.setVisibility(checked ? View.VISIBLE : View.GONE);
            if (checked && appName.getText().length() == 0) appName.setHint("Display name (optional)");
        });
        pageHost.addView(identity);

        LinearLayout quickOptions = card();
        quickOptions.addView(text("Build preferences", 17, TEXT, true));
        touch = check("Touch controls");
        fps60 = check("Enable 60 FPS profile");
        install = check("Install APK when finished");
        quickOptions.addView(checkRow(touch, "Adds on-screen controls to the ported game. Leave off if you use a controller or the game has its own touch interface."));
        quickOptions.addView(checkRow(fps60, "Applies the 60 FPS compatibility profile when supported. It may increase heat and battery use."));
        quickOptions.addView(checkRow(install, "Automatically installs the generated APK on this device after a successful port."));
        pageHost.addView(quickOptions);

        LinearLayout advanced = card();
        advanced.addView(text("Advanced options", 17, TEXT, true));
        TextView advancedToggle = text("Show advanced options  +", 14, BLUE, true);
        advancedToggle.setPadding(0, dp(12), 0, dp(8));
        LinearLayout advancedBody = new LinearLayout(activity);
        advancedBody.setOrientation(LinearLayout.VERTICAL);
        advancedBody.setVisibility(preferences.getBoolean("advanced_options_open", false) ? View.VISIBLE : View.GONE);
        addTop(advanced, advancedToggle, 3);
        advanced.addView(advancedBody);
        advancedToggle.setOnClickListener(v -> {
            boolean open = advancedBody.getVisibility() != View.VISIBLE;
            advancedBody.setVisibility(open ? View.VISIBLE : View.GONE);
            advancedToggle.setText(open ? "Hide advanced options  −" : "Show advanced options  +");
            preferences.edit().putBoolean("advanced_options_open", open).apply();
        });
        advancedToggle.setText(advancedBody.getVisibility() == View.VISIBLE ? "Hide advanced options  −" : "Show advanced options  +");
        LinearLayout buildOptions = new LinearLayout(activity);
        buildOptions.setOrientation(LinearLayout.VERTICAL);
        buildOptions.setPadding(dp(15), dp(14), dp(15), dp(14));
        buildOptions.setBackground(round(SURFACE_2, 15, isDarkPalette() ? 0xFF48484A : 0xFFE0E0E5, 1));
        buildOptions.addView(text("Build options", 16, TEXT, true));
        addTop(buildOptions, text("Parallel jobs controls how many compile tasks run at the same time. More jobs can shorten build time, but use more memory. If your phone runs low on RAM, use a lower value.", 13, MUTED, false), 6);
        jobs = field("Parallel jobs (1–8)");
        jobs.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        jobs.setText(preferences.getString("default_jobs", "3"));
        portOutput = field("Output folder override (optional)");
        portOutput.setText(preferences.getString("default_output", ""));
        addTop(buildOptions, jobs, 10);
        addTop(buildOptions, text("Output folder", 13, TEXT, true), 12);
        addTop(buildOptions, portOutput, 6);
        Button browsePortOutput = pill("Choose output folder", false);
        addAction(buildOptions, browsePortOutput, "Select a different destination for this port only.", 7);
        browsePortOutput.setOnClickListener(v -> activity.pickNativePath("port_output", true));
        advancedBody.addView(buildOptions);

        vulkan = field("Vulkan driver override (optional)");
        experimental = check("Experimental port (unsupported profiles)");
        replaceSigner = check("Replace APK signer when needed");
        keepWork = check("Keep temporary build files");
        addTop(advancedBody, text("Graphics", 14, TEXT, true), 14);
        addTop(advancedBody, text("Uses a custom Vulkan driver library for this port instead of the device default. Leave empty unless you need a specific driver.", 13, MUTED, false), 5);
        addTop(advancedBody, vulkan, 8);
        Button browseVulkan = pill("Choose Vulkan driver (.so or .zip)", false);
        addAction(advancedBody, browseVulkan, "Select a compatible driver file. Leave this unchanged to use the device default.", 7);
        browseVulkan.setOnClickListener(v -> activity.pickNativePath("vulkan", false));
        addTop(advancedBody, text("Compatibility", 14, TEXT, true), 9);
        advancedBody.addView(checkRow(experimental, "Allows unsupported or experimental game profiles. Compatibility and stability are not guaranteed."));
        advancedBody.addView(checkRow(replaceSigner, "Re-signs the output APK when its existing signing configuration prevents installation."));
        addTop(advancedBody, text("Build files", 14, TEXT, true), 9);
        advancedBody.addView(checkRow(keepWork, "Keeps intermediate files after the port finishes. Uses additional storage and can help with troubleshooting."));
        pageHost.addView(advanced);

        LinearLayout action = card();
        action.addView(text("Ready when you are", 17, TEXT, true));
        action.addView(text("The build runs in the background and keeps its output files after completion.", 13, MUTED, false));
        Button go = primary("Inspect and start port");
        addAction(action, go, "Checks the selected game folder first, then starts the build if it passes validation.", 14);
        go.setOnClickListener(v -> startPort());
        pageHost.addView(action);
        restoreDraft();
    }

    private void buildDevice() {
        LinearLayout pair = card();
        pair.addView(text("Pair this phone", 17, TEXT, true));
        pair.addView(text("Use Android Wireless debugging to pair nx2android with this same device. Once paired, the app can reconnect automatically.", 13, MUTED, false));
        pairHost = field("IP address and pairing port");
        pairCode = field("6-digit pairing code");
        addTop(pair, pairHost, 12);
        addTop(pair, pairCode, 8);
        Button pairButton = primary("Pair device");
        addAction(pair, pairButton, "Uses the pairing code shown in Android Wireless debugging.", 12);
        pairButton.setOnClickListener(v -> adbAction("pair"));
        pageHost.addView(pair);

        LinearLayout connect = card();
        connect.addView(text("Connection", 17, TEXT, true));
        connectHost = field("IP address and connection port");
        addTop(connect, connectHost, 10);
        Button connectButton = pill("Connect now", false);
        Button autoButton = pill("Reconnect automatically", false);
        Button forgetButton = pill("Forget paired device", false);
        addAction(connect, connectButton, "Connects to the paired device using its connection port.", 9);
        addAction(connect, autoButton, "Reconnects to the saved device when Wireless debugging is available.", 8);
        addAction(connect, forgetButton, "Clears the saved pairing so automatic reconnection stops.", 8);
        connectButton.setOnClickListener(v -> adbAction("connect"));
        autoButton.setOnClickListener(v -> adbAction("auto"));
        forgetButton.setOnClickListener(v -> adbAction("forget"));
        pageHost.addView(connect);

        LinearLayout status = card();
        status.addView(text("Device status", 17, TEXT, true));
        deviceStatus = text("Checking connection…", 14, MUTED, false);
        addTop(status, deviceStatus, 8);
        Button refresh = pill("Refresh devices", false);
        addAction(status, refresh, "Checks the current ADB connection state.", 10);
        refresh.setOnClickListener(v -> refreshDevices());
        deviceOutput = text("", 12, MUTED, false);
        addTop(status, deviceOutput, 8);
        pageHost.addView(status);
        refreshDevices();
    }

    private void adbAction(String operation) {
        JSONObject body = new JSONObject();
        try {
            body.put("op", operation);
            if ("pair".equals(operation)) {
                body.put("host", pairHost.getText().toString().trim());
                body.put("code", pairCode.getText().toString().trim());
            } else if ("connect".equals(operation)) {
                body.put("host", connectHost.getText().toString().trim());
            }
        } catch (Exception ignored) { }
        post("/api/adb", body, result -> {
            String message = result.optString("out", result.optString("error", "Request finished"));
            toast(message);
            if (deviceOutput != null) deviceOutput.setText(message);
            refreshDevices();
        });
    }

    private void refreshDevices() {
        get("/api/devices", result -> {
            if (deviceStatus == null) return;
            boolean ready = result.optBoolean("ready");
            boolean paired = result.optBoolean("paired");
            deviceStatus.setText(ready ? "Connected and ready" : paired ? "Paired. Waiting for Wireless debugging to reconnect." : "Not connected. Pair once to enable wireless debugging.");
            deviceStatus.setTextColor(ready ? GREEN : MUTED);
            JSONArray devices = result.optJSONArray("devices");
            StringBuilder b = new StringBuilder();
            if (devices != null) for (int i=0;i<devices.length();i++) {
                JSONObject d = devices.optJSONObject(i);
                if (d != null) b.append(d.optString("serial")).append(" · ").append(d.optString("state")).append("\n");
            }
            if (result.has("error")) b.append(result.optString("error"));
            if (!result.optString("note").isEmpty()) b.append(result.optString("note"));
            deviceOutput.setText(b.toString());
        });
    }

    private void buildActivity() {
        LinearLayout progress = card();
        progress.addView(text("Current task", 17, TEXT, true));
        buildStage = text("No active task", 14, MUTED, false);
        addTop(progress, buildStage, 8);
        buildElapsed = text("Elapsed: —", 12, MUTED, false);
        addTop(progress, buildElapsed, 4);
        buildFiles = text("Files processed: —", 12, MUTED, true);
        buildFiles.setVisibility(View.GONE);
        addTop(progress, buildFiles, 4);
        buildPercent = text("—", 12, BLUE, true);
        addTop(progress, buildPercent, 4);
        buildProgress = new ProgressBar(activity, null, android.R.attr.progressBarStyleHorizontal);
        buildProgress.setMax(1000);
        addTop(progress, buildProgress, 8);
        Button cancel = pill("Cancel task", false);
        addAction(progress, cancel, "Stops the active task. Completed output files are left untouched.", 12);
        cancel.setOnClickListener(v -> post("/api/cancel", new JSONObject(), r -> toast(r.optString("msg", "Cancellation requested"))));
        currentTaskCard = progress;
        pageHost.addView(progress);

        LinearLayout logs = card();
        logs.addView(text("Build output", 17, TEXT, true));
        buildLog = text(lastBuildPrettyOutput.isEmpty() ? "Build steps will appear here when a task starts." : (showTechnicalBuildLog ? lastBuildOutput : lastBuildPrettyOutput), 13, MUTED, false);
        buildLog.setTextIsSelectable(true);
        addTop(logs, buildLog, 10);
        LinearLayout logActions = new LinearLayout(activity);
        logActions.setOrientation(LinearLayout.HORIZONTAL);
        Button technical = pill(showTechnicalBuildLog ? "Show clean log" : "Technical output", false);
        Button copy = pill("Copy log", false);
        logActions.addView(technical, new LinearLayout.LayoutParams(0, -2, 1));
        LinearLayout.LayoutParams copyLp = new LinearLayout.LayoutParams(0, -2, 1);
        copyLp.leftMargin = dp(8);
        logActions.addView(copy, copyLp);
        addTop(logs, logActions, 10);
        addTop(logs, text("Technical output shows the raw porter diagnostics. Copy log copies the full output so an error can be investigated.", 12, MUTED, false), 5);
        technical.setOnClickListener(v -> {
            showTechnicalBuildLog = !showTechnicalBuildLog;
            technical.setText(showTechnicalBuildLog ? "Show clean log" : "Technical output");
            if (buildLog != null) buildLog.setText(showTechnicalBuildLog ? lastBuildOutput : lastBuildPrettyOutput);
        });
        copy.setOnClickListener(v -> {
            android.content.ClipboardManager cm = (android.content.ClipboardManager) activity.getSystemService(Activity.CLIPBOARD_SERVICE);
            cm.setPrimaryClip(android.content.ClipData.newPlainText("nx2android log", lastBuildOutput));
            toast("Log copied");
        });
        pageHost.addView(logs);

        LinearLayout files = card();
        files.addView(text("Latest outputs", 17, TEXT, true));
        outputText = text("Loading…", 13, MUTED, false);
        addTop(files, outputText, 8);
        Button installButton = pill("Install latest APK", false);
        addAction(files, installButton, "Opens Android’s package installer for the latest completed APK.", 10);
        installButton.setOnClickListener(v -> {
            if (apkPath.isEmpty()) toast("No APK path available yet");
            else activity.installNativeApk(apkPath);
        });
        Button transfer = pill("Transfer game data with Shizuku", false);
        addAction(files, transfer, "Copies the finished game data into Android/data using Shizuku.", 8);
        transfer.setOnClickListener(v -> {
            if (dataPath.isEmpty()) toast("No data pack path available yet");
            else activity.installNativeData(dataPath, dataPackage);
        });
        pageHost.addView(files);
        refreshActivity();
    }

    private void refreshHome() {
        // A completed workspace should open immediately. Full 10-check diagnostics
        // run when Setup is opened, not on every ordinary Home launch.
        if (!setupComplete) refreshDoctor();
        else if (healthText != null) healthText.setText("Ready to build\nEnvironment diagnostics are available in Settings.");
        loadOutputs();
    }

    private void refreshDoctor() { refreshDoctor(false); }

    private void refreshDoctor(boolean force) {
        get(force ? "/api/doctor?refresh=1" : "/api/doctor", r -> {
            if (root == null) return;
            if (r.optBoolean("pending")) {
                if (healthText != null) healthText.setText("Checking build environment…");
                if (setupSummary != null) setupSummary.setText("Checking installed components…");
                if (setupProgress != null) setupProgress.setIndeterminate(true);
                String stage = r.optString("stage", "");
                if (setupDetails != null) setupDetails.setText(stage.isEmpty()
                        ? "Preparing the build tools in the background. The environment check will start automatically afterward."
                        : stage);
                main.removeCallbacks(doctorPoll);
                main.postDelayed(doctorPoll, 1500);
                return;
            }
            JSONArray checks = r.optJSONArray("checks");
            if (checks == null) {
                if (setupProgress != null) setupProgress.setIndeterminate(false);
                String error = r.optString("error", "Setup check unavailable");
                if (healthText != null) healthText.setText(error);
                if (setupSummary != null) setupSummary.setText(error);
                if (setupDetails != null) setupDetails.setText("Retry the setup check in a moment.");
                return;
            }
            int good = 0, required = 0, missing = 0;
            StringBuilder details = new StringBuilder();
            for (int i=0;i<checks.length();i++) {
                JSONObject c = checks.optJSONObject(i);
                if (c == null) continue;
                boolean ok = c.optBoolean("ok"), req = c.optBoolean("required");
                if (ok) good++;
                if (req) { required++; if (!ok) missing++; }
                details.append(ok ? "✓  " : req ? "•  " : "○  ")
                        .append(c.optString("name"))
                        .append(ok ? "  ·  Ready" : req ? "  ·  Needs attention" : "  ·  Optional")
                        .append("\n");
            }
            int pct = checks.length() == 0 ? 0 : (int)(1000L * good / checks.length());
            boolean complete = checks.length() > 0 && missing == 0;
            if (complete != setupComplete) {
                setupComplete = complete;
                savePreference("setup_complete", complete);
                updateNav();
            }
            if (setupEntry != null) setupEntry.setVisibility(complete ? View.GONE : View.VISIBLE);
            if (complete && "setup".equals(page)) showPage("home");
            String state = complete ? "Setup complete" : missing + " required component" + (missing == 1 ? " needs" : "s need") + " attention";
            String summary = good + " of " + checks.length() + " checks passing";
            if (healthText != null) healthText.setText(state + "\n" + summary);
            if (setupSummary != null) setupSummary.setText(state + "\n" + summary + (missing == 0 ? "\nYou can start porting. Setup stays available whenever you need it." : "\nInstall or repair the missing components below."));
            if (setupProgress != null) {
                setupProgress.setIndeterminate(false);
                setupProgress.setProgress(pct);
            }
            if (setupDetails != null) setupDetails.setText(details.toString());
        });
    }

    private void loadOutputs() {
        get("/api/outputs", r -> {
            if (outputText == null) return;
            JSONArray items = r.optJSONArray("items");
            if (items == null || items.length() == 0) { outputText.setText("No completed APKs yet. Your exported games will appear here."); return; }
            StringBuilder b = new StringBuilder("Saved in ").append(r.optString("folder", "output folder")).append("\n\n");
            for (int i=0;i<Math.min(items.length(), 8);i++) {
                JSONObject x = items.optJSONObject(i);
                if (x == null) continue;
                b.append(x.optString("name")).append("\n").append(x.optString("apk"))
                        .append(" · ").append(String.format(java.util.Locale.US, "%.1f MB", x.optDouble("apk_bytes") / 1e6)).append("\n\n");
                if (i == 0) apkPath = x.optString("apk", "");
            }
            outputText.setText(b.toString());
        });
    }

    private void loadConfig() {
        get("/api/config", r -> {
            if (keys != null) keys.setText(r.optString("keys", ""));
            if (output != null) output.setText(r.optString("out", ""));
        });
    }

    private void saveConfig() {
        String keyPath = keys == null ? "" : keys.getText().toString().trim();
        if (!keyPath.isEmpty()) {
            java.io.File keyFile = new java.io.File(keyPath);
            if (!keyFile.isAbsolute()) {
                toast("That is only a filename, not a file location. Use Browse for prod.keys and select the actual file.");
                return;
            }
            if (!keyFile.isFile() || !keyFile.canRead()) {
                toast("nx2android cannot read a prod.keys file at " + keyPath + ". Browse to the file's actual location.");
                return;
            }
        }
        JSONObject a = new JSONObject(), b = new JSONObject();
        try {
            a.put("key", "keys"); a.put("value", keyPath);
            b.put("key", "out"); b.put("value", output == null ? "" : output.getText().toString().trim());
        } catch (Exception ignored) { }
        post("/api/config", a, x -> {
            if (!x.optBoolean("ok", false)) {
                toast(x.optString("msg", "Could not save the prod.keys location"));
                return;
            }
            post("/api/config", b, y -> {
                if (!y.optBoolean("ok", false)) toast(y.optString("msg", "Could not save output folder"));
                else toast("Configuration saved");
                refreshDoctor();
            });
        });
    }

    private void startPort() {
        if (folder == null || folder.getText().toString().trim().isEmpty()) {
            toast("Choose your game folder first");
            return;
        }
        int jobCount = 0;
        String jobText = jobs == null ? "" : jobs.getText().toString().trim();
        if (!jobText.isEmpty()) {
            try { jobCount = Integer.parseInt(jobText); }
            catch (NumberFormatException e) { toast("Enter a valid parallel job count"); return; }
            if (jobCount < 1 || jobCount > 8) { toast("Parallel jobs must be between 1 and 8"); return; }
        }

        JSONObject options = new JSONObject();
        JSONObject inspect = new JSONObject();
        try {
            String gameFolder = folder.getText().toString().trim();
            options.put("folder", gameFolder);
            inspect.put("folder", gameFolder);
            if (customIdentity != null && customIdentity.isChecked()) {
                if (appName.getText().length() > 0) options.put("app_name", appName.getText().toString().trim());
                if (packageName.getText().length() > 0) options.put("package", packageName.getText().toString().trim());
            }
            if (jobCount > 0) options.put("jobs", jobCount);
            options.put("vulkan_driver", vulkan.getText().toString().trim());
            if (portOutput != null && portOutput.getText().length() > 0) options.put("out", portOutput.getText().toString().trim());
            options.put("touch", touch.isChecked());
            options.put("fps60", fps60.isChecked());
            options.put("experimental", experimental.isChecked());
            options.put("install", install.isChecked());
            options.put("replace_signer", replaceSigner.isChecked());
            options.put("keep_work", keepWork.isChecked());
        } catch (Exception e) {
            toast("Could not prepare port settings: " + e.getMessage());
            return;
        }

        post("/api/inspect", inspect, checked -> {
            if (checked.has("error")) { toast(checked.optString("error")); return; }
            if (checked.optBoolean("experimental") && !experimental.isChecked()) {
                toast("No Android profile is available. Enable Experimental to attempt this port.");
                return;
            }
            if (checked.optBoolean("derived") && preferences.getBoolean("confirm_mismatch", true)) {
                new android.app.AlertDialog.Builder(activity)
                        .setTitle("Version mismatch")
                        .setMessage("This game version does not exactly match the tested profile. Some version-specific fixes may be missing. Continue?")
                        .setNegativeButton("Cancel", null)
                        .setPositiveButton("Continue", (d, w) -> submitPort(options)).show();
                return;
            }
            submitPort(options);
        });
    }

    private void submitPort(JSONObject options) {
        post("/api/port", options, result -> {
            if (!result.optBoolean("started")) { toast(result.optString("error", "Another task is already running")); return; }
            since = 0; lastBuildOutput = ""; lastBuildPrettyOutput = ""; showPage("activity"); toast("Port started");
        });
    }

    private void restoreDraft() {
        android.content.SharedPreferences p = activity.getSharedPreferences("native_port_draft", Activity.MODE_PRIVATE);
        if (folder != null) folder.setText(p.getString("folder", ""));
        if (appName != null) appName.setText(p.getString("app_name", ""));
        if (packageName != null) packageName.setText(p.getString("package", ""));
        if (customIdentity != null) {
            customIdentity.setChecked(p.getBoolean("custom_identity", false));
            appName.setVisibility(customIdentity.isChecked() ? View.VISIBLE : View.GONE);
            packageName.setVisibility(customIdentity.isChecked() ? View.VISIBLE : View.GONE);
            customIdentity.setOnCheckedChangeListener((button, checked) -> {
                p.edit().putBoolean("custom_identity", checked).apply();
                appName.setVisibility(checked ? View.VISIBLE : View.GONE);
                packageName.setVisibility(checked ? View.VISIBLE : View.GONE);
            });
        }
        if (portOutput != null) portOutput.setText(p.getString("port_output", preferences.getString("default_output", "")));
        if (jobs != null) jobs.setText(p.getString("jobs", preferences.getString("default_jobs", "3")));
        if (vulkan != null) vulkan.setText(p.getString("vulkan", ""));
        if (touch != null) touch.setChecked(p.getBoolean("touch", false));
        if (fps60 != null) fps60.setChecked(p.getBoolean("fps60", false));
        if (experimental != null) experimental.setChecked(p.getBoolean("experimental", false));
        if (install != null) install.setChecked(p.getBoolean("install", false));
        if (replaceSigner != null) replaceSigner.setChecked(p.getBoolean("replace_signer", false));
        if (keepWork != null) keepWork.setChecked(p.contains("keep_work") ? p.getBoolean("keep_work", false) : preferences.getBoolean("default_keep_work", false));
        if (folder != null) folder.addTextChangedListener(watcher("folder"));
        if (appName != null) appName.addTextChangedListener(watcher("app_name"));
        if (packageName != null) packageName.addTextChangedListener(watcher("package"));
        if (portOutput != null) portOutput.addTextChangedListener(watcher("port_output"));
        if (jobs != null) jobs.addTextChangedListener(watcher("jobs"));
        if (vulkan != null) vulkan.addTextChangedListener(watcher("vulkan"));
        persistToggle(touch, "touch", false);
        persistToggle(fps60, "fps60", false);
        persistToggle(experimental, "experimental", false);
        persistToggle(install, "install", false);
        persistToggle(replaceSigner, "replace_signer", false);
        persistToggle(keepWork, "keep_work", preferences.getBoolean("default_keep_work", false));
    }

    private void persistToggle(CheckBox box, String key, boolean fallback) {
        if (box == null) return;
        box.setOnCheckedChangeListener((button, checked) ->
                activity.getSharedPreferences("native_port_draft", Activity.MODE_PRIVATE)
                        .edit().putBoolean(key, checked).apply());
    }

    private android.text.TextWatcher watcher(String key) {
        return new android.text.TextWatcher() {
            public void beforeTextChanged(CharSequence s,int st,int c,int a) {}
            public void onTextChanged(CharSequence s,int st,int before,int count) {
                activity.getSharedPreferences("native_port_draft", Activity.MODE_PRIVATE).edit().putString(key, s.toString()).apply();
            }
            public void afterTextChanged(android.text.Editable e) {}
        };
    }

    boolean handleBack() {
        if (!"home".equals(page)) { showPage("home"); return true; }
        return false;
    }

    void onPicked(String id, String path) {
        if ("folder".equals(id) && folder != null) folder.setText(path);
        else if ("keys".equals(id) && keys != null) keys.setText(path);
        else if ("setup_output".equals(id) && output != null) output.setText(path);
        else if ("port_output".equals(id) && portOutput != null) portOutput.setText(path);
        else if ("vulkan".equals(id) && vulkan != null) vulkan.setText(path);
        else if ("default_output".equals(id) && defaultOutputPath != null) defaultOutputPath.setText(path);
    }

    void onDataTransfer(String message, boolean success) {
        if (buildStage != null && "activity".equals(page)) buildStage.setText(message);
        if (success) dataPath = "";
    }

    private final Runnable poller = new Runnable() {
        @Override public void run() {
            if (root == null) return;
            if (ProotService.ready && "activity".equals(page)) refreshActivityState();
            main.postDelayed(this, 1100);
        }
    };

    private void startPolling() { main.removeCallbacks(poller); main.post(poller); }

    void destroy() {
        main.removeCallbacks(poller);
        main.removeCallbacks(doctorPoll);
        io.shutdownNow();
        root = null;
    }

    private void refreshActivity() {
        get("/api/job?since=" + since, r -> appendJob(r));
        get("/api/summary", r -> updateSummary(r));
        loadOutputs();
    }

    private void refreshActivityState() {
        if (!"activity".equals(page)) return;
        get("/api/summary", this::updateSummary);
        get("/api/job?since=" + since, this::appendJob);
    }

    private void appendJob(JSONObject r) {
        int next = r.optInt("next", since);
        if (next < since) {          // the server started a new job; read its output from the beginning
            since = 0;
            lastBuildOutput = "";
            lastBuildPrettyOutput = "";
            if (buildLog != null) buildLog.setText("");
            return;
        }
        JSONArray lines = r.optJSONArray("lines");
        if (lines != null) for (int i=0;i<lines.length();i++) {
            String line = lines.optString(i);
            lastBuildOutput += line + "\n";
            try {
                JSONObject ev = new JSONObject(line);
                String type = ev.optString("ev");
                if ("stage".equals(type)) {
                    if (buildFiles != null) { buildFiles.setVisibility(View.GONE); buildFiles.setText("Files processed: —"); }
                    appendPrettyBuildLine("Stage " + ev.optInt("k") + "/" + ev.optInt("n") + " · " + ev.optString("name"));
                } else if ("progress".equals(type)) {
                    String unit = ev.optString("unit");
                    if (("modules".equals(unit) || "files".equals(unit)) && buildFiles != null) {
                        buildFiles.setText("Files processed: " + String.format(java.util.Locale.ROOT, "%,d / %,d", ev.optInt("done"), ev.optInt("total")));
                        buildFiles.setVisibility(View.VISIBLE);
                    }
                } else if ("stage_end".equals(type)) {
                    String summary = ev.optString("summary");
                    appendPrettyBuildLine((ev.optBoolean("ok") ? "✓ " : "✕ ") + ev.optString("name") + (summary.isEmpty() ? "" : " · " + summary));
                } else if ("say".equals(type)) {
                    String message = ev.optString("msg").replaceAll("\\[(RED|GREEN|YELLOW|CYAN|BOLD|DIM|RESET)\\]", "").trim();
                    if (!message.isEmpty()) appendPrettyBuildLine(message);
                } else if ("result".equals(type)) {
                    apkPath = ev.optString("apk", "");
                    dataPath = ev.optString("data", "");
                    dataPackage = ev.optString("package", "");
                    appendPrettyBuildLine("APK created · " + apkPath);
                    appendPrettyBuildLine("Game data · " + dataPath);
                }
            } catch (Exception ignored) {
                String lower = line.toLowerCase(java.util.Locale.ROOT);
                if (lower.contains("error") || lower.contains("failed") || lower.contains("exception") || lower.contains("traceback") || lower.contains("could not start")) appendPrettyBuildLine("! " + line);
                else if (line.startsWith("Preparing ready-made") || line.startsWith("downloading the porter") ||
                        line.startsWith("porter archive downloaded") || line.startsWith("extracting") ||
                        line.startsWith("porter ") || line.startsWith("cannot ask GitHub") ||
                        line.startsWith("existing porter") || line.startsWith("keeping the working porter") ||
                        line.startsWith("our patches")) appendPrettyBuildLine(line);
            }
        }
        since = next;
        if (lastBuildOutput.length() > 60000) lastBuildOutput = lastBuildOutput.substring(lastBuildOutput.length() - 40000);
        if (lastBuildPrettyOutput.length() > 20000) lastBuildPrettyOutput = lastBuildPrettyOutput.substring(lastBuildPrettyOutput.length() - 14000);
        if (buildLog != null) buildLog.setText(showTechnicalBuildLog ? lastBuildOutput : lastBuildPrettyOutput);
        if (r.optBoolean("done")) {
            int seq = r.optInt("seq", -1);
            if (seq != lastCompletedLogSeq) {
                lastCompletedLogSeq = seq;
                int code = r.optInt("code", 0);
                appendPrettyBuildLine(code == 0 ? "Task completed successfully." : "Task failed with exit code " + code + ".");
                if (code != 0) {
                    get("/api/lastlog", detail -> {
                        String tail = detail.optString("tail", "").trim();
                        if (!tail.isEmpty()) {
                            String path = detail.optString("file", "porter build log");
                            lastBuildOutput += "\\n\\n--- detailed porter log: " + path + " ---\\n" + tail + "\\n";
                            appendPrettyBuildLine("Detailed porter diagnostics loaded from " + path + ":");
                            String[] diagnosticLines = tail.split("\\n");
                            int first = Math.max(0, diagnosticLines.length - 60);
                            for (int i = first; i < diagnosticLines.length; i++) appendPrettyBuildLine(diagnosticLines[i]);
                            if (buildLog != null) buildLog.setText(showTechnicalBuildLog ? lastBuildOutput : lastBuildPrettyOutput);
                        }
                    });
                }
                if (buildLog != null) buildLog.setText(showTechnicalBuildLog ? lastBuildOutput : lastBuildPrettyOutput);
            }
        }
    }

    private void appendPrettyBuildLine(String line) {
        if (line == null || line.trim().isEmpty()) return;
        lastBuildPrettyOutput += line.trim() + "\n";
    }

    private String elapsedLabel(double startedAt) {
        if (startedAt <= 0) return "Elapsed: —";
        long seconds = Math.max(0, (System.currentTimeMillis() / 1000L) - (long) startedAt);
        long hours = seconds / 3600, minutes = (seconds % 3600) / 60, remain = seconds % 60;
        return hours > 0 ? String.format(java.util.Locale.ROOT, "Elapsed: %d:%02d:%02d", hours, minutes, remain)
                : String.format(java.util.Locale.ROOT, "Elapsed: %d:%02d", minutes, remain);
    }

    private void updateSummary(JSONObject r) {
        if (buildStage == null) return;
        boolean running = r.optBoolean("running");
        String kind = r.optString("kind", "");
        if (currentTaskCard != null) currentTaskCard.setVisibility(running || !kind.isEmpty() ? View.VISIBLE : View.GONE);
        if (!running) {
            int code = r.optInt("code", 0);
            buildStage.setText(kind.isEmpty() ? "No recent task" : (code == 0 ? "Task completed" : "Task failed · exit code " + code));
            if (buildElapsed != null) buildElapsed.setText(elapsedLabel(r.optDouble("started_at", 0)));
            if (buildPercent != null) buildPercent.setText(code == 0 ? "Complete" : "Failed");
            if (buildProgress != null) buildProgress.setProgress(code == 0 ? 1000 : 0);
            return;
        }
        if (buildElapsed != null) buildElapsed.setText(elapsedLabel(r.optDouble("started_at", 0)));
        buildStage.setText(r.optString("stage", "Working…"));
        if (buildPercent != null) {
            if (r.isNull("frac")) buildPercent.setText("Working…");
            else {
                int pct = (int)(r.optDouble("frac") * 100);
                buildPercent.setText(pct + "%");
                if (buildProgress != null) buildProgress.setProgress(pct * 10);
            }
        }
    }

    private void showSettings() {
        Dialog dialog = new Dialog(activity);
        dialog.requestWindowFeature(Window.FEATURE_NO_TITLE);

        // An iOS-style bottom sheet: rounded top corners, a grabber, and grouped rounded sections.
        LinearLayout panel = new LinearLayout(activity);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(dp(16), dp(8), dp(16), dp(18));
        float sheetRadius = dp(22);
        GradientDrawable sheet = new GradientDrawable();
        sheet.setColor(BG);
        sheet.setCornerRadii(new float[]{sheetRadius, sheetRadius, sheetRadius, sheetRadius, 0, 0, 0, 0});
        panel.setBackground(sheet);

        View grabber = new View(activity);
        grabber.setBackground(round(isDarkPalette() ? 0xFF48484A : 0xFFC7C7CC, 3, 0, 0));
        LinearLayout.LayoutParams grabLp = new LinearLayout.LayoutParams(dp(36), dp(5));
        grabLp.gravity = Gravity.CENTER_HORIZONTAL;
        grabLp.bottomMargin = dp(8);
        panel.addView(grabber, grabLp);

        LinearLayout header = new LinearLayout(activity);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setPadding(dp(4), 0, 0, dp(4));
        TextView title = text("Settings", 22, TEXT, true);
        title.setLetterSpacing(-.02f);
        header.addView(title, new LinearLayout.LayoutParams(0, -2, 1));
        TextView done = text("Done", 17, BLUE, true);
        done.setPadding(dp(10), dp(8), dp(4), dp(8));
        done.setOnClickListener(v -> dialog.dismiss());
        header.addView(done);
        panel.addView(header);

        ScrollView scroll = new ScrollView(activity);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        LinearLayout body = new LinearLayout(activity);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(0, 0, 0, dp(8));
        scroll.addView(body);
        panel.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        LinearLayout g = sectionGroup(body, "Appearance");
        addItem(g, rowText("Theme", "System follows your device appearance. Light and Dark keep the app in the selected mode."));
        addChoiceRow(g, " ", new String[]{"System", "Light", "Dark"}, new String[]{"system", "light", "dark"}, themeMode, value -> {
            themeMode = value; savePreference("theme", value); applyAppearance();
            dialog.dismiss(); showSettings();
        });
        addItem(g, rowText("Accent colour", "Changes the highlight colour used for selected controls and interface accents."));
        addAccentRow(g, accentName, value -> {
            accentName = value; savePreference("accent", value); applyAppearance();
            dialog.dismiss(); showSettings();
        });

        g = sectionGroup(body, "Interface");
        addSwitch(g, "Compact layout", "Reduces spacing so more content fits on screen. Applies to newly opened screens.", compactMode, value -> {
            compactMode = value; savePreference("compact", value);
            toast("Compact layout applies to newly opened screens.");
        });
        addSwitch(g, "Reduce motion", "Limits decorative interface movement and transitions.", reduceMotion, value -> {
            reduceMotion = value; savePreference("reduce_motion", value); updateNav();
        });
        addSwitch(g, "Haptic feedback", "Uses short vibrations for supported interface interactions.", hapticsEnabled, value -> {
            hapticsEnabled = value; savePreference("haptics", value);
        });

        g = sectionGroup(body, "Environment");
        addItem(g, rowText("Build environment", "Review dependencies, update the porter, manage storage, and edit game paths."));
        Button environment = pill("Open environment setup", false);
        addItem(g, environment);
        addItem(g, text("Opens dependency checks, tool installation, porter updates, and storage maintenance.", 12, MUTED, false));
        environment.setOnClickListener(v -> { dialog.dismiss(); showPage("setup"); });

        g = sectionGroup(body, "Porting defaults");
        addItem(g, rowText("Parallel jobs", "How many compile tasks can run at once. Higher values may finish faster but use more RAM. Used for each new port."));
        EditText defaultJobs = field("Parallel jobs");
        defaultJobs.setInputType(android.text.InputType.TYPE_CLASS_NUMBER);
        defaultJobs.setText(preferences.getString("default_jobs", "3"));
        addItem(g, defaultJobs);
        addItem(g, rowText("Default output folder", "Where completed APKs are saved by default. Leave empty to use the app's standard output location."));
        defaultOutputPath = field("Default output folder (optional)");
        defaultOutputPath.setText(preferences.getString("default_output", ""));
        addItem(g, defaultOutputPath);
        Button browseDefaultOutput = pill("Choose default output folder", false);
        addItem(g, browseDefaultOutput);
        addItem(g, text("Choose the folder used when a new port does not specify its own output location.", 12, MUTED, false));
        browseDefaultOutput.setOnClickListener(v -> activity.pickNativePath("default_output", true));
        addSwitch(g, "Keep build files after completion", "Preserves temporary source and intermediate files for troubleshooting. Uses more storage.", preferences.getBoolean("default_keep_work", false), value -> savePreference("default_keep_work", value));
        addSwitch(g, "Confirm version-mismatch builds", "Shows a warning before continuing when the selected profile does not match the detected game version.", preferences.getBoolean("confirm_mismatch", true), value -> savePreference("confirm_mismatch", value));
        Button saveDefaults = primary("Save porting defaults");
        addItem(g, saveDefaults);
        addItem(g, text("Applies the selected defaults to future ports. Existing exports are not changed.", 12, MUTED, false));
        saveDefaults.setOnClickListener(v -> {
            try {
                int count = Integer.parseInt(defaultJobs.getText().toString().trim());
                if (count < 1 || count > 8) { toast("Parallel jobs must be between 1 and 8"); return; }
                savePreference("default_jobs", String.valueOf(count));
            } catch (Exception e) { toast("Enter a valid parallel job count"); return; }
            savePreference("default_output", defaultOutputPath.getText().toString().trim());
            // Drafts on the Port tab would otherwise keep overriding these new defaults.
            activity.getSharedPreferences("native_port_draft", Activity.MODE_PRIVATE).edit()
                    .remove("jobs").remove("port_output").apply();
            toast("Porting defaults saved");
        });

        g = sectionGroup(body, "Services");
        shizukuText = text(shizukuStatus(), 15, TEXT, false);
        addItem(g, shizukuText);
        Button test = pill("Test Shizuku access", false);
        Button open = pill("Open Shizuku", false);
        addItem(g, test);
        addItem(g, text("Checks whether Shizuku can grant the access needed for Android/data transfers.", 12, MUTED, false));
        addItem(g, open);
        addItem(g, text("Opens the Shizuku app so you can start or manage its service.", 12, MUTED, false));
        test.setOnClickListener(v -> activity.runNativeShizukuTest());
        open.setOnClickListener(v -> activity.openShizuku());

        g = sectionGroup(body, "App");
        addItem(g, rowText("nx2android", "Native Android interface · Local porter service"));
        Button reset = pill("Reset appearance settings", false);
        addItem(g, reset);
        addItem(g, text("Restores the theme, accent, spacing, motion, and haptic preferences to their defaults.", 12, MUTED, false));
        reset.setOnClickListener(v -> new android.app.AlertDialog.Builder(activity)
                .setTitle("Reset appearance?")
                .setMessage("Theme, accent and interface preferences return to defaults. Porting settings stay unchanged.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Reset", (d, which) -> {
                    preferences.edit().remove("theme").remove("accent").remove("compact").remove("reduce_motion").remove("haptics").apply();
                    themeMode = "system"; accentName = "blue"; compactMode = false; reduceMotion = false; hapticsEnabled = true;
                    applyAppearance(); toast("Appearance settings reset");
                    dialog.dismiss();
                }).show());

        dialog.setContentView(panel);
        dialog.show();
        Window window = dialog.getWindow();
        if (window != null) {
            window.setBackgroundDrawable(new android.graphics.drawable.ColorDrawable(Color.TRANSPARENT));
            window.addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND);
            WindowManager.LayoutParams params = window.getAttributes();
            int screenWidth = activity.getResources().getDisplayMetrics().widthPixels;
            params.width = Math.min(screenWidth, dp(520));
            params.height = (int) (activity.getResources().getDisplayMetrics().heightPixels * .9f);
            params.gravity = Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL;
            params.dimAmount = .38f;
            window.setAttributes(params);
        }
    }

    private interface SettingChanged { void changed(String value); }
    private interface ToggleChanged { void changed(boolean value); }

    /** A grouped, rounded section (the iOS "inset grouped" style). Returns the card that holds its rows. */
    private LinearLayout sectionGroup(LinearLayout body, String header) {
        TextView label = text(header.toUpperCase(java.util.Locale.US), 13, MUTED, false);
        label.setLetterSpacing(.03f);
        label.setPadding(dp(16), 0, 0, 0);
        LinearLayout.LayoutParams labelLp = new LinearLayout.LayoutParams(-1, -2);
        labelLp.topMargin = dp(22); labelLp.bottomMargin = dp(7);
        body.addView(label, labelLp);
        LinearLayout group = new LinearLayout(activity);
        group.setOrientation(LinearLayout.VERTICAL);
        group.setBackground(round(SURFACE, 14, isDarkPalette() ? 0 : 0xFFE4E4E8, 1));
        body.addView(group, new LinearLayout.LayoutParams(-1, -2));
        return group;
    }

    /** Adds a row to a grouped section, with a hairline separator above every row after the first. */
    private void addItem(LinearLayout group, View child) {
        if (group.getChildCount() > 0) {
            View separator = new View(activity);
            separator.setBackgroundColor(isDarkPalette() ? 0xFF38383A : 0xFFE5E5EA);
            LinearLayout.LayoutParams sLp = new LinearLayout.LayoutParams(-1, Math.max(1, dp(.5f)));
            sLp.leftMargin = dp(16);
            group.addView(separator, sLp);
        }
        LinearLayout wrap = new LinearLayout(activity);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(dp(16), dp(12), dp(16), dp(12));
        wrap.addView(child, new LinearLayout.LayoutParams(-1, -2));
        group.addView(wrap, new LinearLayout.LayoutParams(-1, -2));
    }

    private LinearLayout rowText(String title, String subtitle) {
        LinearLayout col = new LinearLayout(activity);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(text(title, 17, TEXT, false), new LinearLayout.LayoutParams(-1, -2));
        TextView sub = text(subtitle, 13, MUTED, false);
        LinearLayout.LayoutParams subLp = new LinearLayout.LayoutParams(-1, -2);
        subLp.topMargin = dp(3);
        col.addView(sub, subLp);
        return col;
    }

    private void addChoiceRow(LinearLayout group, String title, String[] labels, String[] values, String selected, SettingChanged callback) {
        LinearLayout col = new LinearLayout(activity);
        col.setOrientation(LinearLayout.VERTICAL);
        if (title != null && !title.trim().isEmpty()) {
            col.addView(text(title, 17, TEXT, false), new LinearLayout.LayoutParams(-1, -2));
        }
        // Segmented control: a tinted track with a raised selected segment.
        LinearLayout segments = new LinearLayout(activity);
        segments.setPadding(dp(2), dp(2), dp(2), dp(2));
        segments.setBackground(round(isDarkPalette() ? 0xFF2C2C2E : 0xFFE9E9EE, 9, 0, 0));
        TextView[] choices = new TextView[values.length];
        for (int i = 0; i < labels.length; i++) {
            final String value = values[i];
            TextView choice = text(labels[i], 14, TEXT, true);
            choice.setGravity(Gravity.CENTER);
            choice.setPadding(dp(4), dp(7), dp(4), dp(7));
            choices[i] = choice;
            choice.setOnClickListener(v -> callback.changed(value));
            segments.addView(choice, new LinearLayout.LayoutParams(0, -2, 1));
        }
        paintChoices(choices, values, selected);
        LinearLayout.LayoutParams segLp = new LinearLayout.LayoutParams(-1, -2);
        segLp.topMargin = dp(10);
        col.addView(segments, segLp);
        addItem(group, col);
    }

    private void paintChoices(TextView[] choices, String[] values, String active) {
        for (int i = 0; i < choices.length; i++) {
            boolean on = values[i].equals(active);
            choices[i].setTextColor(TEXT);
            choices[i].setBackground(round(on ? (isDarkPalette() ? 0xFF636366 : Color.WHITE) : Color.TRANSPARENT, 7, 0, 0));
        }
    }

    /** Colour swatches instead of text labels: six names never fit a phone's width. */
    private void addAccentRow(LinearLayout group, String selected, SettingChanged callback) {
        LinearLayout col = new LinearLayout(activity);
        col.setOrientation(LinearLayout.VERTICAL);
        col.addView(text("Accent colour", 17, TEXT, false), new LinearLayout.LayoutParams(-1, -2));
        LinearLayout swatches = new LinearLayout(activity);
        swatches.setGravity(Gravity.CENTER_VERTICAL);
        String[] names = {"blue", "purple", "pink", "green", "orange", "teal"};
        int[] colors = {Color.rgb(0, 122, 255), Color.rgb(175, 82, 222), Color.rgb(255, 55, 95),
                Color.rgb(48, 209, 88), Color.rgb(255, 149, 0), Color.rgb(90, 200, 250)};
        for (int i = 0; i < names.length; i++) {
            final String name = names[i];
            FrameLayout slot = new FrameLayout(activity);
            View dot = new View(activity);
            GradientDrawable d = new GradientDrawable();
            d.setShape(GradientDrawable.OVAL);
            d.setColor(colors[i]);
            if (name.equals(selected)) d.setStroke(dp(2), isDarkPalette() ? 0xFFFFFFFF : 0xFF1C1C1E);
            dot.setBackground(d);
            slot.addView(dot, new FrameLayout.LayoutParams(dp(30), dp(30), Gravity.CENTER));
            slot.setOnClickListener(v -> callback.changed(name));
            swatches.addView(slot, new LinearLayout.LayoutParams(0, dp(40), 1));
        }
        LinearLayout.LayoutParams swLp = new LinearLayout.LayoutParams(-1, -2);
        swLp.topMargin = dp(8);
        col.addView(swatches, swLp);
        addItem(group, col);
    }

    private View checkRow(CheckBox check, String description) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.VERTICAL);
        row.addView(check, new LinearLayout.LayoutParams(-1, -2));
        TextView detail = text(description, 12, MUTED, false);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.leftMargin = dp(30);
        lp.topMargin = dp(-2);
        lp.bottomMargin = dp(7);
        row.addView(detail, lp);
        return row;
    }

    private void addSwitch(LinearLayout group, String label, boolean checked, ToggleChanged callback) {
        addSwitch(group, label, null, checked, callback);
    }

    private void addSwitch(LinearLayout group, String label, String description, boolean checked, ToggleChanged callback) {
        LinearLayout row = new LinearLayout(activity);
        row.setOrientation(LinearLayout.VERTICAL);
        android.widget.Switch toggle = new android.widget.Switch(activity);
        toggle.setText(label);
        toggle.setTextColor(TEXT);
        toggle.setTextSize(17);
        toggle.setShowText(false);
        toggle.setChecked(checked);
        toggle.setThumbTintList(new android.content.res.ColorStateList(
                new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}},
                new int[]{Color.WHITE, isDarkPalette() ? 0xFFB8B8BD : 0xFFFFFFFF}));
        toggle.setTrackTintList(new android.content.res.ColorStateList(
                new int[][]{new int[]{android.R.attr.state_checked}, new int[]{}},
                new int[]{Color.rgb(52, 199, 89), isDarkPalette() ? 0xFF39393D : 0xFFE9E9EA}));
        toggle.setOnCheckedChangeListener((button, value) -> callback.changed(value));
        row.addView(toggle, new LinearLayout.LayoutParams(-1, -2));
        if (description != null) {
            TextView detail = text(description, 13, MUTED, false);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.leftMargin = dp(2);
            lp.topMargin = dp(2);
            lp.bottomMargin = dp(4);
            row.addView(detail, lp);
        }
        addItem(group, row);
    }

    private String shizukuStatus() {
        try {
            if (!rikka.shizuku.Shizuku.pingBinder()) return "Shizuku is not connected. Start its service to enable automatic data transfer.";
            if (rikka.shizuku.Shizuku.checkSelfPermission() != android.content.pm.PackageManager.PERMISSION_GRANTED) return "Shizuku is running, but nx2android has not been authorized yet.";
            return "Shizuku is connected and nx2android is authorized.";
        } catch (Exception e) { return "Shizuku status unavailable: " + e.getMessage(); }
    }

    private void get(String path, java.util.function.Consumer<JSONObject> done) {
        request(path, null, done);
    }
    private void post(String path, JSONObject body, java.util.function.Consumer<JSONObject> done) {
        request(path, body, done);
    }
    private void request(String path, JSONObject body, java.util.function.Consumer<JSONObject> done) {
        io.execute(() -> {
            JSONObject result;
            try {
                HttpURLConnection c = (HttpURLConnection)new URL("http://127.0.0.1:" + ProotService.PORT + path).openConnection();
                c.setConnectTimeout(5000); c.setReadTimeout(path.equals("/api/repair") ? 180000 : path.equals("/api/doctor") ? 60000 : 20000);
                c.setRequestProperty("Cookie", "nx2a=" + ProotService.token);
                if (body != null) {
                    c.setRequestMethod("POST"); c.setDoOutput(true);
                    c.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                    byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
                    c.setFixedLengthStreamingMode(bytes.length);
                    try (OutputStream out = c.getOutputStream()) { out.write(bytes); }
                }
                InputStream stream = c.getResponseCode() >= 400 ? c.getErrorStream() : c.getInputStream();
                StringBuilder data = new StringBuilder();
                if (stream != null) try (BufferedReader br = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
                    String line; while ((line = br.readLine()) != null) data.append(line);
                }
                result = new JSONObject(data.length() == 0 ? "{}" : data.toString());
                c.disconnect();
            } catch (Exception e) {
                result = new JSONObject();
                try { result.put("error", e.getMessage() == null ? e.toString() : e.getMessage()); } catch (Exception ignored) { }
            }
            JSONObject finalResult = result;
            main.post(() -> { if (done != null) done.accept(finalResult); });
        });
    }

    private LinearLayout card() {
        LinearLayout v = new LinearLayout(activity);
        v.setOrientation(LinearLayout.VERTICAL);
        int inset = compactMode ? 15 : 19;
        v.setPadding(dp(inset), dp(compactMode ? 15 : 20), dp(inset), dp(compactMode ? 15 : 20));
        v.setBackground(round(SURFACE, 20, 0, 0));
        v.setElevation(isDarkPalette() ? 0f : dp(.5f));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.bottomMargin = dp(13);
        v.setLayoutParams(lp);
        return v;
    }
    private TextView text(String value, int size, int color, boolean bold) {
        TextView v = new TextView(activity);
        v.setText(value); v.setTextSize(size); v.setTextColor(color);
        v.setTypeface(Typeface.create(bold ? "sans-serif-medium" : "sans-serif", Typeface.NORMAL));
        v.setIncludeFontPadding(false);
        v.setLineSpacing(dp(2), 1f);
        return v;
    }
    private EditText field(String hint) {
        EditText e = new EditText(activity);
        e.setSingleLine(true); e.setTextColor(TEXT); e.setHintTextColor(MUTED);
        e.setHint(hint); e.setPadding(dp(14), dp(12), dp(14), dp(12));
        e.setTextSize(16);
        e.setBackground(round(isDarkPalette() ? 0xFF2C2C2E : 0xFFEEEEF2, 12, 0, 0));
        return e;
    }
    private CheckBox check(String label) {
        CheckBox c = new CheckBox(activity);
        c.setText(label); c.setTextColor(TEXT); c.setTextSize(14);
        c.setButtonTintList(android.content.res.ColorStateList.valueOf(BLUE));
        c.setPadding(0, dp(5), 0, dp(5));
        return c;
    }
    private void addButtonFeedback(Button button, int fill, int radius) {
        GradientDrawable content = round(fill, radius, 0, 0);
        GradientDrawable mask = round(Color.WHITE, radius, 0, 0);
        android.content.res.ColorStateList rippleColor = android.content.res.ColorStateList.valueOf(tint(Color.WHITE, 0x38));
        button.setBackground(new android.graphics.drawable.RippleDrawable(rippleColor, content, mask));
        button.setOnTouchListener((view, event) -> {
            if (reduceMotion || !view.isEnabled()) return false;
            if (event.getAction() == android.view.MotionEvent.ACTION_DOWN) {
                if (hapticsEnabled) view.performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP);
                view.animate().cancel();
                view.animate().scaleX(.965f).scaleY(.965f).setDuration(90)
                        .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
            } else if (event.getAction() == android.view.MotionEvent.ACTION_UP || event.getAction() == android.view.MotionEvent.ACTION_CANCEL) {
                view.animate().cancel();
                view.animate().scaleX(1f).scaleY(1f).setDuration(180)
                        .setInterpolator(new android.view.animation.OvershootInterpolator(1.15f)).start();
            }
            return false;
        });
    }
    private Button primary(String label) {
        Button b = new Button(activity);
        b.setText(label); b.setAllCaps(false); b.setTextSize(17); b.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        b.setTextColor(Color.WHITE); b.setPadding(dp(17), dp(10), dp(17), dp(10));
        b.setMinHeight(dp(50)); b.setElevation(0f); b.setStateListAnimator(null);
        addButtonFeedback(b, CORAL, 14);
        return b;
    }
    private Button pill(String label, boolean primary) {
        Button b = new Button(activity);
        b.setText(label); b.setAllCaps(false); b.setTextSize(15); b.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        b.setTextColor(primary ? Color.WHITE : TEXT); b.setPadding(dp(13), dp(8), dp(13), dp(8)); b.setMinHeight(dp(48));
        b.setElevation(0f); b.setStateListAnimator(null);
        addButtonFeedback(b, primary ? CORAL : SURFACE_2, 13);
        return b;
    }
    private GradientDrawable round(int color, int radius, int stroke, int strokeDp) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(color); d.setCornerRadius(dp(radius));
        if (stroke != 0) d.setStroke(dp(strokeDp), stroke);
        return d;
    }
    private android.graphics.drawable.Drawable dockBackground() {
        GradientDrawable d = new GradientDrawable();
        d.setColor(SURFACE);
        float r = dp(22);
        d.setCornerRadii(new float[]{r, r, r, r, r, r, r, r});
        if (!isDarkPalette()) d.setStroke(dp(1), 0xFFE5E5EA);
        return d;
    }
    private void addAction(LinearLayout parent, Button button, String explanation, int margin) {
        LinearLayout block = new LinearLayout(activity);
        block.setOrientation(LinearLayout.VERTICAL);
        block.addView(button, new LinearLayout.LayoutParams(-1, -2));
        TextView detail = text(explanation, 12, MUTED, false);
        detail.setPadding(dp(4), dp(5), dp(4), 0);
        block.addView(detail, new LinearLayout.LayoutParams(-1, -2));
        addTop(parent, block, margin);
    }

    private void addTop(LinearLayout parent, View child, int margin) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.topMargin = dp(margin); parent.addView(child, lp);
    }
    private int dp(float v) { return Math.round(v * activity.getResources().getDisplayMetrics().density); }
    private void toast(String s) { Toast.makeText(activity, s, Toast.LENGTH_LONG).show(); }
}
