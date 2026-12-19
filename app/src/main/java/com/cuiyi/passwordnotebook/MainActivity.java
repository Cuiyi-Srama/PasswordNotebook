package com.cuiyi.passwordnotebook;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;
import android.os.Bundle;
import android.text.Editable;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.Base64;
import android.view.Gravity;
import android.net.Uri;
import android.view.MotionEvent;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.OvershootInterpolator;
import android.widget.CompoundButton;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Space;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;
import com.cuiyi.passwordnotebook.data.Entry;
import com.cuiyi.passwordnotebook.data.LegacyReader;
import com.cuiyi.passwordnotebook.crypto.BiometricKeyStore;
import com.cuiyi.passwordnotebook.data.Vault;
import com.cuiyi.passwordnotebook.gen.PasswordFactory;
import com.cuiyi.passwordnotebook.ui.Animations;
import com.cuiyi.passwordnotebook.ui.BiometricPromptFactory;
import com.cuiyi.passwordnotebook.ui.BiometricPromptFactory.BiometricPrompt;
import com.cuiyi.passwordnotebook.ui.AuroraBackdrop;
import com.cuiyi.passwordnotebook.ui.Backdrop;
import com.cuiyi.passwordnotebook.ui.GlassCard;
import com.cuiyi.passwordnotebook.ui.GlassDrawable;
import com.cuiyi.passwordnotebook.ui.GlassPainter;
import com.cuiyi.passwordnotebook.ui.CyberRainView;
import com.cuiyi.passwordnotebook.ui.FilePicker;
import com.cuiyi.passwordnotebook.ui.FileSaver;
import com.cuiyi.passwordnotebook.ui.Theme;
import java.io.File;
import javax.crypto.Cipher;
import java.io.FileOutputStream;
import java.io.OutputStreamWriter;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The single screen, hosting three tabs.
 *
 * Structure notes:
 *  - The rain animation lives in CyberRainView and is paused whenever the
 *    activity is not in front.
 *  - All storage access goes through Vault; this class never touches the key.
 *  - The optional device-credential gate is a user preference stored in plain
 *    SharedPreferences, because it protects nothing on its own: it only decides
 *    whether to ask the system to confirm the user before unlocking.
 */
public class MainActivity extends Activity {

    private static final String PREFS = "pwd_nb_prefs";
    private static final String KEY_HIDE_ON_BG = "hide_on_bg";
    private static final String KEY_PERIOD_ROLL = "period_roll";
    /** Grace period offered as an alternative to the default always-reask. */
    private static final String KEY_BG_GRACE = "bg_grace";

    /** When on, copied passwords are left discoverable by the system. */
    private static final String KEY_CLIP_HISTORY = "clip_history";

    /** Frosted glass cards, on by default. */
    private static final String KEY_GLASS = "glass";
    private static final String KEY_GLASS_BLUR = "glass_blur";

    /** Which interface style is selected. */
    private static final String KEY_STYLE = "style";

    /** Whether screen capture is permitted. Off by default. */
    private static final String KEY_ALLOW_SCREENSHOT = "allow_screenshot";
    private static final long BG_GRACE_MS = 30000L;
    /**
     * Shown on the about page.
     *
     * Hand maintained: this project is built with the SDK tools directly rather
     * than Gradle, so there is no generated BuildConfig to read it from. Kept
     * next to the version passed to aapt2 link so the two stay in step.
     */
    /**
     * Version shown on the about screen.
     *
     * Read from the installed package rather than kept as a constant. The
     * constant was a manual copy of the value passed to aapt2 and it silently
     * drifted: the build was named 6.8 while this screen still said 6.7. The
     * manifest already holds the authoritative number, so ask it.
     */
    private String appVersion() {
        try {
            return getPackageManager().getPackageInfo(getPackageName(), 0).versionName;
        } catch (Exception e) {
            return "未知";
        }
    }

    private static final String KEY_LENGTH = "length";

    /** Whether the recomputable mode uses a device local salt instead of a derived one. */
    private static final String KEY_RANDOM_SALT = "random_salt";

    /** Record list ordering: "time" (newest first) or "name". */
    private static final String KEY_SORT = "sort_mode";
    private static final String SORT_TIME = "time";
    private static final String SORT_NAME = "name";
    private static final String KEY_GEN_UPPER = "gen_upper";
    private static final String KEY_GEN_LOWER = "gen_lower";
    private static final String KEY_GEN_DIGITS = "gen_digits";
    private static final String KEY_GEN_COMMON = "gen_common";
    private static final String KEY_GEN_EXTENDED = "gen_extended";
    private static final String PLAIN_EXPORT_NAME = "PasswordNotebook_plain.csv";
    private static final String SEALED_EXPORT_NAME = "PasswordNotebook_backup.txt";

    private static final Charset UTF8 = Charset.forName("UTF-8");

    private SharedPreferences prefs;
    /** Root container, used as the measured panel for the glass backdrop. */
    private FrameLayout rootLayout;
    private CyberRainView rain;
    /** Colour field the glass style refracts. Painted into the backdrop only. */
    private AuroraBackdrop aurora;

    /** Dimming layer between the rain and the interface. */
    private View scrimLayer;
    /** Blank layer shown over everything while the app is backgrounded. */
    private View privacyShield;
    /** Live readout of the backdrop layers, shown under the style picker. */
    private TextView styleProbe;
    private long backgroundedAt;
    /** Pending lock for the end of the grace window, or null. */
    private Runnable graceExpiry;
    private final android.os.Handler mainHandler = new android.os.Handler();

    /** Single background thread for periodic derivation. */
    private final java.util.concurrent.ExecutorService generateExecutor =
            java.util.concurrent.Executors.newSingleThreadExecutor();
    /** Incremented per request so a late result cannot overwrite a newer one. */
    private long generateRequest;
    /** Animates the "生成中" label while a derivation is in flight. */
    private Runnable generatingRunnable;
    /** Coalesces keystrokes into one derivation. */
    private Animations.Debouncer generateDebouncer;
    private LinearLayout contentArea;
    private TextView[] tabViews;
    private int activeTab;

    // search
    private EditText searchField;
    private LinearLayout recordContainer;
    private Animations.Debouncer searchDebouncer;

    // generator
    private TextView passwordView;
    private TextView strengthView;
    private TextView lengthLabel;
    private SeekBar lengthSlider;
    /**
     * Set while a preset is being applied.
     *
     * Each setChecked would otherwise fire its listener and launch a separate
     * derivation, so four switches meant four PBKDF2 runs for one tap. The flag
     * coalesces them into a single regeneration at the end.
     */
    private boolean suppressCharsetRegenerate;

    /** Line that explains the size of the currently enabled alphabet. */
    private TextView charsetHint;

    /** Line that says which common cases the current length suits. */
    private TextView lengthHint;

    private Switch switchUpper;
    private Switch switchLower;
    private Switch switchDigits;
    private Switch switchCommon;
    private Switch switchExtended;
    private Animations.Typewriter typewriter;
    private int passwordLength = 16;
    // core word mode
    private EditText coreWordField;
    private EditText siteSaltField;
    private TextView periodLabel;
    private int periodYear;
    private int periodWeek;
    private boolean periodicMode;

    /**
     * Recomputable mode only. Off means the salt is derived, so the password
     * survives losing the device; on means it does not.
     */
    private boolean randomSiteSalt;

    /**
     * True sorts the record list by last change, newest first; false sorts it by
     * title. New entries are appended to storage, so without this the newest
     * record sat at the bottom of the list, which is not where anyone looks for
     * the thing they just saved.
     */
    private boolean sortByTime = true;

    private TextView sortTimeChip;
    private TextView sortNameChip;

    /**
     * Export payload waiting for the user to pick a destination.
     *
     * The save dialog is asynchronous, so the text has to survive the trip out
     * to the system picker and back. Cleared once written.
     */
    /** Whether cards are drawn as frosted glass. */
    /** Which of the three looks is active. */
    private int style = Theme.STYLE_DEFAULT;
    /** Drives the periodic backdrop capture used by the glass style. */
    /** Ticks the style readout once a second, in every style. */
    private final android.os.Handler probeHandler = new android.os.Handler();
    private final Runnable probeTick = new Runnable() {
        @Override
        public void run() {
            updateStyleProbe();
            probeHandler.postDelayed(this, 1000L);
        }
    };

    private final android.os.Handler backdropHandler =
            new android.os.Handler(android.os.Looper.getMainLooper());
    private boolean capturingBackdrop;
    /** 0 light, 1 medium, 2 heavy. */
    private int glassBlurIndex = Theme.GLASS_BLUR_DEFAULT;

    private String pendingExportText;
    private boolean pendingExportSealed;

    private HorizontalScrollView tagFilterScroll;
    private LinearLayout tagFilterStrip;

    /**
     * Tag currently narrowing the list, or null for every record.
     *
     * Deliberately not persisted. Reopening the app into a filtered list looks
     * exactly like half the vault has vanished, which is the one scare a
     * password manager must never produce. Scoped to the session, and the bar
     * shows a lit pill whenever it is doing anything.
     */
    private String activeTag;
    /** Whether the weekly rollover selector is shown at all. */
    private boolean periodicRollEnabled;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        prefs = getSharedPreferences(PREFS, MODE_PRIVATE);
        // Screenshot blocking is a setting, not a law. On by default, because a
        // password list is exactly what a screen capture should not pick up,
        // but it also stops the owner from showing anyone what the interface
        // looks like, which is reason enough to make it switchable.
        applySecureFlag();
        periodicRollEnabled = prefs.getBoolean(KEY_PERIOD_ROLL, false);
        randomSiteSalt = prefs.getBoolean(KEY_RANDOM_SALT, false);
        style = prefs.getInt(KEY_STYLE, Theme.STYLE_DEFAULT);
        // Before any view is built: the palette has to be in place, because
        // each view copies the colours it is given at construction time.
        // The glass style follows the system's dark mode setting.
        Theme.useStyle(style, systemNight());
        glassBlurIndex = prefs.getInt(KEY_GLASS_BLUR, Theme.GLASS_BLUR_DEFAULT);
        sortByTime = !SORT_NAME.equals(prefs.getString(KEY_SORT, SORT_TIME));
        // The length was written to preferences on every drag but never read
        // back, so a chosen length silently reverted to the default on the next
        // launch. Clamped here as well because a value stored by an older build
        // could sit outside the range the slider now offers.
        passwordLength = Math.max(PasswordFactory.MIN_LENGTH,
                Math.min(PasswordFactory.MAX_LENGTH,
                        prefs.getInt(KEY_LENGTH, passwordLength)));
        searchDebouncer = new Animations.Debouncer();
        generateDebouncer = new Animations.Debouncer();
        buildShell();
        gate();
    }


    /**
     * Lock only when the activity is genuinely going away.
     *
     * Locking in onPause looked safer but broke the app: showing a dialog can
     * pause the activity, so the key was wiped the instant the unlock prompt
     * appeared and the user could never get back in. onStop still covers the
     * cases that matter (home, recents, screen off) without tripping on our own
     * dialogs.
     */
    /**
     * Covers the interface the moment the app stops being the foreground task,
     * so the recents thumbnail and the first frame after switching back show a
     * blank screen rather than a list of passwords.
     */
    @Override
    protected void onPause() {
        super.onPause();
        if (rain != null) {
            rain.pause();
        }
        // No point recapturing the backdrop while the app is not visible.
        stopBackdropCapture();
        probeHandler.removeCallbacks(probeTick);
        if (!isChangingConfigurations()) {
            backgroundedAt = System.currentTimeMillis();
            showPrivacyShield();
            scheduleGraceExpiry();
        }
    }

    /** Whether the system is currently in dark mode. */
    private boolean systemNight() {
        android.content.res.Configuration config = getResources().getConfiguration();
        return (config.uiMode & android.content.res.Configuration.UI_MODE_NIGHT_MASK)
                == android.content.res.Configuration.UI_MODE_NIGHT_YES;
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (rain != null && style == Theme.STYLE_CYBER) {
            rain.resume();
        }
        // Reapplies the selected style: the rain may have been hidden while the
        // glass backdrop capture, if any, has to be restarted.
        applyStyle();
        if (privacyShield != null && privacyShield.getVisibility() == View.VISIBLE) {
            cancelGraceExpiry();
            maybeDropShield();
        }
    }

    @Override
    protected void onStop() {
        super.onStop();
        if (isChangingConfigurations()) {
            return;
        }
        // Locking here unconditionally made the grace period dead code: onStop
        // fires as soon as the app leaves the foreground, so the key was gone
        // before onResume could ever decide the gap was short enough. The key
        // is kept only while the grace period is enabled, and onResume still
        // locks once the window has passed.
        if (!prefs.getBoolean(KEY_BG_GRACE, false)) {
            Vault.lock();
        }
    }

    /**
     * Removes the shield, re-asking for the master password first unless the
     * user opted into the grace period and the gap was short enough.
     *
     * Default is re-ask on every background trip: a password manager that keeps
     * showing the vault after an app switch is one shoulder-surf at a cafe away
     * from leaking everything.
     */
    private void maybeDropShield() {
        long away = System.currentTimeMillis() - backgroundedAt;
        boolean graceEnabled = prefs.getBoolean(KEY_BG_GRACE, false);

        if (graceEnabled && away < BG_GRACE_MS && Vault.isUnlocked()) {
            // Short trip away and the key is still in memory: just uncover.
            hidePrivacyShield();
            return;
        }

        hidePrivacyShield();
        Vault.lock();
        gate();
    }

    /**
     * Locks the vault when the grace period runs out.
     *
     * onResume covers the normal case, but if the user never comes back the key
     * would otherwise sit in memory indefinitely. This posts a lock for the end
     * of the window; the runnable is removed whenever the app resumes in time.
     */
    private void scheduleGraceExpiry() {
        if (graceExpiry != null) {
            mainHandler.removeCallbacks(graceExpiry);
            graceExpiry = null;
        }
        if (!prefs.getBoolean(KEY_BG_GRACE, false)) {
            return;
        }
        graceExpiry = new Runnable() {
            @Override
            public void run() {
                graceExpiry = null;
                Vault.lock();
            }
        };
        mainHandler.postDelayed(graceExpiry, BG_GRACE_MS);
    }

    private void cancelGraceExpiry() {
        if (graceExpiry != null) {
            mainHandler.removeCallbacks(graceExpiry);
            graceExpiry = null;
        }
    }

    private void showPrivacyShield() {
        if (privacyShield == null) {
            return;
        }
        privacyShield.setVisibility(View.VISIBLE);
        privacyShield.bringToFront();
    }

    private void hidePrivacyShield() {
        if (privacyShield != null) {
            privacyShield.setVisibility(View.GONE);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (rain != null) {
            rain.release();
        }
        stopGeneratingIndicator();
        if (generateDebouncer != null) {
            generateDebouncer.cancel();
        }
        generateExecutor.shutdownNow();
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        FilePicker.handleResult(this, requestCode, resultCode, data,
                new FilePicker.Listener() {
                    @Override
                    public void onPicked(String text, String displayName) {
                        readAndImport(text, displayName);
                    }
                });

        Uri destination = FileSaver.handleResult(requestCode, resultCode, data);
        if (destination == null) {
            // Either not our request or the user backed out of the save dialog.
            return;
        }
        if (pendingExportText == null) {
            // The process was killed while the system dialog was in front, so the
            // text that was going to be written is gone. Say so rather than
            // silently writing nothing.
            toast("导出内容已丢失，请重新导出");
            return;
        }
        try {
            FileSaver.write(this, destination, pendingExportText);
            showExportDone(pendingExportSealed, FileSaver.displayName(destination));
        } catch (Exception e) {
            toast("写入失败：" + e.getMessage());
        } finally {
            pendingExportText = null;
        }
    }

    // ---------------- shell ----------------

    private void buildShell() {
        FrameLayout root = new FrameLayout(this);
        rootLayout = root;
        root.setBackgroundColor(Theme.BG_DEEP);

        rain = new CyberRainView(this);
        root.addView(rain, new FrameLayout.LayoutParams(-1, -1));

        // The glass style needs a backdrop with colour in it. Rain over black
        // blurs to nothing, which made every pane look like grey fog, so this
        // style gets a soft field of blooms instead. It is a renderer rather
        // than a view: it is painted straight into the backdrop bitmap, so it
        // is never on screen itself and cannot fall out of step with the copy
        // the panes sample.
        aurora = new AuroraBackdrop();

        // Created here but kept hidden until the app leaves the foreground. It
        // sits on top of the rain so nothing of the vault is visible in the
        // recents thumbnail.
        privacyShield = new View(this);
        privacyShield.setBackgroundColor(Theme.BG_DEEP);
        privacyShield.setVisibility(View.GONE);
        privacyShield.setClickable(true);
        root.addView(privacyShield, new FrameLayout.LayoutParams(-1, -1));

        // Scrim between the rain and the interface. Without this the glyphs sit
        // directly behind the text and make it unreadable, which reads as the
        // screen being broken rather than as a background.
        scrimLayer = new View(this);
        View scrim = scrimLayer;
        scrim.setBackgroundColor(Theme.SCRIM);
        scrim.setClickable(false);
        scrim.setFocusable(false);
        root.addView(scrim, new FrameLayout.LayoutParams(-1, -1));

        LinearLayout column = new LinearLayout(this);
        column.setOrientation(LinearLayout.VERTICAL);

        // Push the interface clear of the status bar and the gesture nav bar.
        // Drawing edge to edge left the tab row under the clock and the
        // notification icons, which made the tabs hard to hit and hid them
        // behind anything the system drew on top. Uses the platform API only:
        // the project deliberately has no AndroidX dependency, so it cannot
        // call ViewCompat / WindowInsetsCompat here.
        final LinearLayout insetColumn = column;
        root.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @Override
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                int top = 0;
                int bottom = 0;
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    android.graphics.Insets bars = insets.getInsets(
                            WindowInsets.Type.systemBars());
                    // The software keyboard is claimed here as well, not just the
                    // bars. Targeting API 36 puts the app in forced edge to edge,
                    // where the window no longer shrinks for the keyboard and
                    // windowSoftInputMode=adjustResize stops having an effect.
                    // Without the ime insets the keyboard simply covers whatever
                    // field is being typed into.
                    android.graphics.Insets ime = insets.getInsets(WindowInsets.Type.ime());
                    top = bars.top;
                    bottom = Math.max(bars.bottom, ime.bottom);
                } else {
                    top = insets.getSystemWindowInsetTop();
                    // Below API 30 the platform already folds the keyboard into
                    // this value when adjustResize still applies.
                    bottom = insets.getSystemWindowInsetBottom();
                }
                insetColumn.setPadding(0, top, 0, 0);
                FrameLayout.LayoutParams params =
                        (FrameLayout.LayoutParams) insetColumn.getLayoutParams();
                if (params != null) {
                    params.bottomMargin = bottom;
                    insetColumn.setLayoutParams(params);
                }
                return insets;
            }
        });

        LinearLayout tabs = new LinearLayout(this);
        tabs.setOrientation(LinearLayout.HORIZONTAL);
        tabs.setBackgroundColor(Theme.TABS_BG);
        tabs.setPadding(dp(Theme.PAD_SCREEN_H), dp(Theme.SPACE_S),
                dp(Theme.PAD_SCREEN_H), dp(Theme.SPACE_S));

        String[] names = {"生成", "记录", "设置"};
        tabViews = new TextView[names.length];
        for (int i = 0; i < names.length; i++) {
            final int index = i;
            TextView tab = new TextView(this);
            tab.setText(names[i]);
            tab.setTextSize(Theme.SIZE_BODY);
            tab.setGravity(Gravity.CENTER);
            tab.setPadding(dp(8), dp(10), dp(8), dp(10));
            tab.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
            tab.setTextColor(Theme.TEXT_SECONDARY);
            tab.setClickable(true);
            tab.setOnClickListener(new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Animations.pressFeedback(v);
                    showTab(index);
                }
            });
            tabViews[i] = tab;
            tabs.addView(tab);
        }
        column.addView(tabs);

        ScrollView scroller = new ScrollView(this);
        scroller.setLayoutParams(new LinearLayout.LayoutParams(-1, 0, 1f));
        contentArea = new LinearLayout(this);
        contentArea.setOrientation(LinearLayout.VERTICAL);
        // On a tablet or an unfolded foldable the content stops widening past
        // MAX_CONTENT_WIDTH_DP and is centred by splitting the leftover space
        // between the two sides. A phone always falls through to the plain
        // margin, so this is inert on the device it is being built for.
        int screenWidthDp = getResources().getConfiguration().screenWidthDp;
        int sideMargin = Theme.PAD_SCREEN_H;
        if (screenWidthDp > Theme.MAX_CONTENT_WIDTH_DP) {
            sideMargin = (screenWidthDp - Theme.MAX_CONTENT_WIDTH_DP) / 2;
        }
        contentArea.setPadding(dp(sideMargin), dp(Theme.PAD_SCREEN_TOP),
                dp(sideMargin), dp(Theme.PAD_SCREEN_BOTTOM));
        scroller.addView(contentArea);
        column.addView(scroller);

        root.addView(column, new FrameLayout.LayoutParams(-1, -1));
        setContentView(root);
        // A resize (rotation, fold, split screen) needs a fresh snapshot at
        // the new size; nothing else does.
        root.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            @Override
            public void onLayoutChange(View v, int left, int top, int right, int bottom,
                                       int oldLeft, int oldTop, int oldRight, int oldBottom) {
                if ((right - left) != (oldRight - oldLeft)
                        || (bottom - top) != (oldBottom - oldTop)) {
                    if (style == Theme.STYLE_GLASS) {
                        refreshBackdrop();
                    }
                }
            }
        });
        showTab(0);
    }

    private void showTab(int index) {
        activeTab = index;
        for (int i = 0; i < tabViews.length; i++) {
            tabViews[i].setTextColor(i == index ? Theme.TEXT_ACCENT : Theme.TEXT_SECONDARY);
        }
        contentArea.removeAllViews();
        if (!Vault.isUnlocked()) {
            // Reached when the vault was locked while the activity stayed
            // visible. Offer the way back in rather than a dead-end message.
            contentArea.addView(hint(Vault.exists(this)
                    ? "已锁定。输入主密码继续，或使用指纹解锁。"
                    : "还没有创建密码库。"));
            contentArea.addView(space(10));
            contentArea.addView(primaryButton("解锁", Theme.TEXT_ACCENT,
                    new View.OnClickListener() {
                        @Override
                        public void onClick(View v) {
                            Animations.pressFeedback(v);
                            gate();
                        }
                    }));
            return;
        }
        if (index == 0) {
            buildGeneratorTab();
        } else if (index == 1) {
            buildRecordsTab();
        } else {
            buildSettingsTab();
        }
    }

    // ---------------- unlock gate ----------------

    private void gate() {
        if (!Vault.exists(this)) {
            askCreateMasterPassword();
        } else {
            askUnlock();
        }
    }

    private void askCreateMasterPassword() {
        final EditText first = passwordInput("主密码（至少 8 位）");
        final EditText second = passwordInput("再输入一次");
        LinearLayout box = column();
        box.addView(first);
        box.addView(second);
        box.addView(hint("主密码用于加密整个数据库，不会被保存。忘记就无法恢复。\n\n"
                + "之后可以在“设置”里导入数据。"));

        new AlertDialog.Builder(this)
                .setTitle("设置主密码")
                .setCancelable(false)
                .setView(box)
                .setPositiveButton("创建", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String a = first.getText().toString();
                        String b = second.getText().toString();
                        if (a.length() < 8) {
                            toast("主密码至少 8 位");
                            askCreateMasterPassword();
                            return;
                        }
                        if (!a.equals(b)) {
                            toast("两次输入不一致");
                            askCreateMasterPassword();
                            return;
                        }
                        char[] password = a.toCharArray();
                        try {
                            int iterations = Vault.create(MainActivity.this, password);
                            toast("已创建，本机迭代 " + iterations + " 次");
                            showTab(0);
                        } catch (Exception e) {
                            toast("创建失败：" + e.getMessage());
                            askCreateMasterPassword();
                        } finally {
                            com.cuiyi.passwordnotebook.crypto.KeyDerivation.wipe(password);
                        }
                    }
                })
                .show();
    }

    /**
     * Entry point for the unlock step.
     *
     * When fingerprint unlock has been enrolled this goes straight to the system
     * prompt, holding the password dialog back as the fallback. The previous
     * version opened both at once: the password dialog first, then the
     * fingerprint prompt on a 300ms timer so the two would not animate
     * together. That timer was felt as lag, and two stacked dialogs never
     * stopped looking wrong. The password dialog is now only built when the
     * fingerprint route is unavailable or has been abandoned.
     */
    private void askUnlock() {
        if (BiometricKeyStore.isSupported() && BiometricKeyStore.hasWrappedKey(this)) {
            unlockWithBiometric(new Runnable() {
                @Override
                public void run() {
                    showPasswordUnlockDialog(true);
                }
            });
        } else {
            showPasswordUnlockDialog(false);
        }
    }

    /**
     * The password fallback, built only when it is the path actually in use.
     *
     * @param biometricReady whether to also offer the fingerprint route
     */
    private void showPasswordUnlockDialog(final boolean biometricReady) {
        final EditText input = passwordInput("主密码");
        LinearLayout box = column();
        box.addView(input);

        AlertDialog.Builder builder = new AlertDialog.Builder(this)
                .setTitle("解锁")
                .setCancelable(false)
                .setView(box)
                .setPositiveButton("解锁", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        attemptUnlock(input.getText().toString(), true);
                    }
                });

        if (biometricReady) {
            builder.setNeutralButton("指纹解锁", new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface dialog, int which) {
                    // Tapping a button dismisses this dialog, so the prompt gets
                    // the screen to itself. If it is abandoned the password
                    // dialog comes back rather than leaving a dead end.
                    unlockWithBiometric(new Runnable() {
                        @Override
                        public void run() {
                            showPasswordUnlockDialog(true);
                        }
                    });
                }
            });
        } else {
            builder.setNeutralButton("恢复备份", new DialogInterface.OnClickListener() {
                @Override
                public void onClick(DialogInterface dialog, int which) {
                    askRestoreBackup();
                }
            });
        }
        builder.show();
    }
    private void attemptUnlock(final String password, boolean offerEnrolment) {
        char[] chars = password.toCharArray();
        try {
            boolean ok = Vault.unlock(this, chars);
            if (ok) {
                toast("已解锁");
                showTab(0);
                if (offerEnrolment && BiometricKeyStore.isSupported()
                        && !BiometricKeyStore.hasWrappedKey(this)) {
                    offerBiometricEnrolment();
                }
            } else {
                toast("主密码错误");
                // Reopen the password form only. Bouncing straight back to the
                // fingerprint prompt would just fail again.
                showPasswordUnlockDialog(true);
            }
        } catch (Exception e) {
            toast("无法读取数据库：" + e.getMessage());
        } finally {
            com.cuiyi.passwordnotebook.crypto.KeyDerivation.wipe(chars);
        }
    }

    // ---------------- biometric unlock ----------------

    /**
     * Ask the user whether to turn on fingerprint unlock.
     *
     * Offered right after a successful password unlock, which is the only
     * moment the vault key is available to wrap.
     */
    private void offerBiometricEnrolment() {
        new AlertDialog.Builder(this)
                .setTitle("启用指纹解锁？")
                .setMessage("开启后，打开应用可直接用指纹进入，不必每次输入主密码。\n\n"
                        + "主密码仍然有效，也仍然用于导出和恢复备份。\n\n"
                        + "代价：能通过你手机指纹的人就能打开这个密码库。")
                .setPositiveButton("启用", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        enrolBiometric();
                    }
                })
                .setNegativeButton("暂不", null)
                .show();
    }

    private void enrolBiometric() {
        try {
            final Cipher cipher = BiometricKeyStore.cipherForEnrolment();
            BiometricPrompt prompt = BiometricPromptFactory.create(this,
                    "启用指纹解锁", "验证指纹以保存解锁凭据");
            if (prompt == null) {
                toast("此设备不支持指纹验证");
                return;
            }
            prompt.authenticate(cipher, new BiometricPromptFactory.Callback() {
                @Override
                public void onSucceeded(Cipher authorised) {
                    try {
                        byte[] vaultKey = Vault.currentKey();
                        if (vaultKey == null) {
                            toast("解锁状态已失效，请重新输入主密码");
                            return;
                        }
                        BiometricKeyStore.storeWrappedKey(MainActivity.this, vaultKey, authorised);
                        toast("指纹解锁已启用");
                    } catch (Exception e) {
                        toast("保存失败：" + e.getMessage());
                    }
                }

                @Override
                public void onFailed(String reason) {
                    toast(reason);
                }
            });
        } catch (Exception e) {
            toast("无法启用：" + e.getMessage());
        }
    }

    /**
     * Runs the fingerprint flow.
     *
     * The unlock dialog is passed in so it can be dismissed once the prompt
     * succeeds. Without that, the dialog stayed on screen after a successful
     * fingerprint because setCancelable(false) keeps the framework from closing
     * it, and the user was left staring at a prompt for a password they no
     * longer needed to type.
     */
    /**
     * Runs the fingerprint prompt.
     *
     * @param onFallback run when the prompt cannot be shown, is cancelled or
     *                   fails, so the caller can offer the password route.
     *                   Null when the caller has nothing to add.
     */
    private void unlockWithBiometric(final Runnable onFallback) {
        try {
            final Cipher cipher = BiometricKeyStore.cipherForUnlock(this);
            BiometricPrompt prompt = BiometricPromptFactory.create(this,
                    "指纹解锁", "验证指纹以打开密码库");
            if (prompt == null) {
                toast("此设备不支持指纹验证");
                if (onFallback != null) {
                    onFallback.run();
                }
                return;
            }
            prompt.authenticate(cipher, new BiometricPromptFactory.Callback() {
                @Override
                public void onSucceeded(Cipher authorised) {
                    byte[] recovered = BiometricKeyStore.recoverVaultKey(
                            MainActivity.this, authorised);
                    if (recovered == null) {
                        toast("指纹凭据已失效，请用主密码解锁");
                        return;
                    }
                    try {
                        boolean ok = Vault.unlockWithKey(MainActivity.this, recovered);
                        if (ok) {
                            hidePrivacyShield();
                            toast("已解锁");
                            showTab(0);
                        } else {
                            BiometricKeyStore.clear(MainActivity.this);
                            toast("指纹凭据与密码库不匹配，已清除");
                        }
                    } catch (Exception e) {
                        toast("解锁失败：" + e.getMessage());
                    } finally {
                        com.cuiyi.passwordnotebook.crypto.KeyDerivation.wipe(recovered);
                    }
                }

                @Override
                public void onFailed(String reason) {
                    toast(reason);
                    if (onFallback != null) {
                        onFallback.run();
                    }
                }
            });
        } catch (Exception e) {
            toast("无法使用指纹：" + e.getMessage());
            BiometricKeyStore.clear(this);
            if (onFallback != null) {
                onFallback.run();
            }
        }
    }

    // ---------------- generator tab ----------------

    private void buildGeneratorTab() {
        LinearLayout root = column();

        // Name the two modes by what they give the user, not by how they work:
        // "random" and "core word" are implementation words, while "可重建" is
        // the property that actually decides which one to pick.
        TextView modeButton = button(periodicMode
                ? "当前：可重建密码　→　点此改为完全随机"
                : "当前：完全随机　→　点此改为可重建密码", Theme.TEXT_ACCENT);
        modeButton.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Animations.pressFeedback(v);
                periodicMode = !periodicMode;
                showTab(0);
            }
        });
        root.addView(modeButton);
        root.addView(space(10));

        // Fixed height so a longer password cannot shove the controls below it
        // around. Without this every regeneration reflowed the page and the
        // buttons visibly jumped. Long values shrink instead of wrapping onto
        // an ever-growing number of lines.
        ScrollView passwordBox = new ScrollView(this);
        passwordBox.setBackground(style == Theme.STYLE_GLASS
                ? wellBackground(Theme.cornerField()) : styleCardBackground());
        passwordBox.setFillViewport(true);
        // The box keeps a fixed height so the controls below it do not jump on
        // every regeneration. That height is scaled with the system font size,
        // because at 1.5x a 108dp box holds far fewer lines and a long password
        // ends up needing to be scrolled in a window built for two lines.
        float fontScale = getResources().getConfiguration().fontScale;
        int boxHeightDp = Theme.PASSWORD_BOX_DP;
        if (fontScale > 1f) {
            boxHeightDp = Math.min((int) (Theme.PASSWORD_BOX_DP * fontScale),
                    Theme.PASSWORD_BOX_MAX_DP);
        }
        LinearLayout.LayoutParams boxParams = new LinearLayout.LayoutParams(-1, dp(boxHeightDp));
        passwordBox.setLayoutParams(boxParams);
        passwordBox.setVerticalScrollBarEnabled(false);

        passwordView = new TextView(this);
        passwordView.setText("--------");
        passwordView.setTextSize(Theme.SIZE_PASSWORD);
        passwordView.setTextColor(Theme.TEXT_ACCENT);
        passwordView.setTypeface(android.graphics.Typeface.MONOSPACE);
        passwordView.setGravity(Gravity.CENTER);
        passwordView.setPadding(dp(Theme.SPACE_S), dp(Theme.SPACE_M),
                dp(Theme.SPACE_S), dp(Theme.SPACE_M));
        passwordBox.addView(passwordView, new ScrollView.LayoutParams(-1, -2));
        root.addView(passwordBox);
        typewriter = new Animations.Typewriter(passwordView);

        strengthView = new TextView(this);
        strengthView.setTextSize(Theme.SIZE_BODY);
        strengthView.setTextColor(Theme.TEXT_ACCENT);
        strengthView.setGravity(Gravity.CENTER);
        strengthView.setPadding(0, dp(6), 0, dp(6));
        root.addView(strengthView);

        // The one liquid lens of this screen: the primary action, on its own
        // full-width row so nothing competes with it.
        root.addView(primaryButton("重新生成", Theme.TEXT_ACCENT, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Animations.pressFeedback(v);
                regenerate();
            }
        }));

        LinearLayout actions = row();
        actions.setPadding(0, dp(8), 0, 0);
        actions.addView(weightedButton("复制", Theme.TEXT_ACCENT, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Animations.pressFeedback(v);
                copyCurrent();
            }
        }));
        actions.addView(weightedButton("保存", Theme.TEXT_ACCENT, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Animations.pressFeedback(v);
                askSaveCurrent();
            }
        }));
        root.addView(actions);

        if (periodicMode) {
            root.addView(buildPeriodicControls());
        } else {
            root.addView(buildRandomControls());
        }
        // buildCharsetControls() runs inside both branches above and binds
        // charsetHint to the freshly created view, so no extra wiring is needed
        // here: switching mode rebuilds the whole tab through showTab().

        root.addView(section("长度"));
        LinearLayout lengthRow = row();
        TextView lengthCaption = new TextView(this);
        lengthCaption.setText("字符数");
        lengthCaption.setTextColor(Theme.TEXT_PRIMARY);
        lengthCaption.setTextSize(Theme.SIZE_BODY);
        lengthRow.addView(lengthCaption);
        lengthLabel = new TextView(this);
        lengthLabel.setText(String.valueOf(passwordLength));
        lengthLabel.setTextColor(Theme.TEXT_ACCENT);
        lengthLabel.setTextSize(20f);
        lengthLabel.setTypeface(android.graphics.Typeface.MONOSPACE);
        lengthLabel.setPadding(dp(10), 0, 0, 0);
        lengthRow.addView(lengthLabel);
        root.addView(lengthRow);

        lengthHint = new TextView(this);
        lengthHint.setTextColor(Theme.TEXT_MUTED);
        lengthHint.setTextSize(Theme.SIZE_TINY);
        lengthHint.setPadding(0, dp(4), 0, 0);
        root.addView(lengthHint);
        updateLengthHint();

        lengthSlider = new SeekBar(this);
        // The slider used to start at 8, so a six digit bank card or phone PIN
        // could not be produced at all even though the generator itself had
        // always accepted four. MIN_LENGTH now drives both ends, so the control
        // and the factory can never disagree again.
        lengthSlider.setMax(PasswordFactory.MAX_LENGTH - PasswordFactory.MIN_LENGTH);
        lengthSlider.setProgress(passwordLength - PasswordFactory.MIN_LENGTH);
        lengthSlider.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override
            public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
                passwordLength = progress + PasswordFactory.MIN_LENGTH;
                lengthLabel.setText(String.valueOf(passwordLength));
                updateLengthHint();
                if (fromUser) {
                    regenerate();
                }
            }

            @Override
            public void onStartTrackingTouch(SeekBar bar) {
            }

            @Override
            public void onStopTrackingTouch(SeekBar bar) {
                prefs.edit().putInt(KEY_LENGTH, passwordLength).apply();
            }
        });
        root.addView(lengthSlider);

        contentArea.addView(root);
        regenerate();
    }

    private View buildRandomControls() {
        LinearLayout box = column();
        box.addView(section("用哪些字符"));
        box.addView(buildCharsetControls());
        return box;
    }

    /**
     * Character class pickers, presets included.
     *
     * Shared by both modes. They used to exist only in the random mode, which
     * meant a recomputable password was always the full alphabet and a bank
     * card PIN of six digits could not be produced at all.
     *
     * The presets exist because turning four switches off by hand every time is
     * exactly the kind of chore that makes a feature go unused.
     */
    private View buildCharsetControls() {
        LinearLayout box = column();
        // The heading is drawn by the caller. This method used to add its own,
        // and the recomputable branch added a second one above it, so the page
        // showed "用哪些字符" twice in a row.

        // Four short chips on one line. The earlier two by two grid added a
        // second row of tall tiles whose captions repeated what the switches
        // below already say, so the presets took more room than the controls
        // they were meant to shortcut. Short labels fit without wrapping, which
        // was the only reason the grid existed.
        LinearLayout presets = row();
        presets.addView(presetChip("纯数字", false, false, true, false, false));
        presets.addView(presetChip("纯字母", true, true, false, false, false));
        presets.addView(presetChip("字母+数字", true, true, true, false, false));
        presets.addView(presetChip("全部", true, true, true, true, true));
        box.addView(presets);
        box.addView(space(6));

        box.addView(space(2));
        switchUpper = addSwitch(box, "大写 A-Z", KEY_GEN_UPPER, true);
        switchLower = addSwitch(box, "小写 a-z", KEY_GEN_LOWER, true);
        switchDigits = addSwitch(box, "数字 0-9", KEY_GEN_DIGITS, true);
        switchCommon = addSwitch(box, "常见符号", KEY_GEN_COMMON, true);
        switchExtended = addSwitch(box, "扩展符号", KEY_GEN_EXTENDED, false);

        // Only meaningful once the switch can actually be flipped off; the
        // random mode's class count check already refuses impossible lengths.
        charsetHint = new TextView(this);
        charsetHint.setTextColor(Theme.TEXT_MUTED);
        charsetHint.setTextSize(Theme.SIZE_TINY);
        charsetHint.setPadding(0, dp(6), 0, 0);
        box.addView(charsetHint);
        updateCharsetHint();
        return box;
    }

    /**
     * One preset chip.
     *
     * Single line and shallower than a normal button so the row of four reads
     * as a shortcut above the switches rather than as a block of its own. Equal
     * weight keeps them the same width even though the labels differ.
     */
    private TextView presetChip(String label, final boolean upper, final boolean lower,
                                final boolean digits, final boolean common,
                                final boolean extended) {
        TextView view = button(label, Theme.TEXT_ACCENT);
        view.setTextSize(Theme.SIZE_TINY);
        view.setGravity(Gravity.CENTER);
        view.setSingleLine(true);
        view.setPadding(dp(6), dp(6), dp(6), dp(6));
        view.setBackground(buttonBackground(false));
        // No fixed height. A hard 32dp was shorter than the label plus its
        // padding, so the text was clipped, the same mistake the sort chips had.
        view.setMinHeight(dp(32));
        view.setLayoutParams(weightedParams());
        view.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Animations.pressFeedback(v);
                applyCharsetPreset(upper, lower, digits, common, extended);
            }
        });
        return view;
    }

    /**
     * Apply a preset to every class switch at once.
     *
     * Guarded so the resulting change notifications do not each kick off a
     * derivation: the switches are set while a flag is raised, then a single
     * regenerate runs once the final state is in place.
     */
    private void applyCharsetPreset(boolean upper, boolean lower, boolean digits,
                                    boolean common, boolean extended) {
        if (switchUpper == null) {
            return;
        }
        suppressCharsetRegenerate = true;
        switchUpper.setChecked(upper);
        switchLower.setChecked(lower);
        switchDigits.setChecked(digits);
        switchCommon.setChecked(common);
        switchExtended.setChecked(extended);
        suppressCharsetRegenerate = false;
        persistCharset();
        updateCharsetHint();
        regenerate();
    }

    /** Writes the current class selection to preferences. */
    private void persistCharset() {
        if (switchUpper == null) {
            return;
        }
        prefs.edit()
                .putBoolean(KEY_GEN_UPPER, switchUpper.isChecked())
                .putBoolean(KEY_GEN_LOWER, switchLower.isChecked())
                .putBoolean(KEY_GEN_DIGITS, switchDigits.isChecked())
                .putBoolean(KEY_GEN_COMMON, switchCommon.isChecked())
                .putBoolean(KEY_GEN_EXTENDED, switchExtended.isChecked())
                .apply();
    }

    /**
     * Explains the consequence of a narrow alphabet.
     *
     * A six digit PIN has a million possibilities. No number of PBKDF2 rounds
     * changes that, because the rounds protect the core word and not the output
     * space, so an attacker who knows the core word is what they are after can
     * simply enumerate the result. The line is informational and only appears
     * when the alphabet really is small.
     */
    private void updateCharsetHint() {
        if (charsetHint == null || switchUpper == null) {
            return;
        }
        String alphabet = PasswordFactory.buildAlphabet(
                switchUpper.isChecked(), switchLower.isChecked(), switchDigits.isChecked(),
                switchCommon.isChecked(), switchExtended.isChecked());
        if (alphabet.isEmpty()) {
            charsetHint.setText("至少启用一种字符类型");
            charsetHint.setTextColor(Theme.TEXT_DANGER);
            return;
        }
        charsetHint.setTextColor(Theme.TEXT_MUTED);
        if (alphabet.length() <= 10) {
            charsetHint.setText("可用字符只有 " + alphabet.length()
                    + " 种。适合银行卡/PIN，但密码本身容易被穷举，请靠长度取胜。");
        } else {
            charsetHint.setText("共 " + alphabet.length() + " 种字符可选。");
        }
    }

    /**
     * Controls for the recomputable mode.
     *
     * The two inputs answer different questions and the copy says so explicitly:
     * the core word is the secret the user must keep, and the usage label is a
     * public hint that makes each destination produce a different password. An
     * earlier version called the second one “站点标识” with examples that all
     * assumed websites, which read as if the two fields overlapped and left
     * non-web uses like bank cards or device PINs without an obvious answer.
     *
     * The week selector is hidden until the user turns it on. Almost nobody
     * wants a password that silently changes every Monday, and showing an
     * unexplained “W39” by default only invited confusion.
     */
    private View buildPeriodicControls() {
        LinearLayout box = column();

        box.addView(sectionWithInfo("① 核心词", "核心词",
                "只有你知道的一句话。\n\n"
                        + "记住它，就能重新算出下面这些密码。\n"
                        + "不要填写你在其他任何地方用过的密码。\n"
                        + "这句话不要写进任何云笔记，也别告诉别人。"));

        coreWordField = textInput("例如：一句只有你懂的话");
        // Each keystroke would otherwise start a 350 000 round derivation. The
        // debouncer waits for a pause in typing so only the settled value is
        // derived, which is what keeps typing smooth.
        coreWordField.addTextChangedListener(new SimpleWatcher() {
            @Override
            public void onChanged() {
                schedulePeriodicRegenerate();
            }
        });
        box.addView(coreWordField);

        box.addView(space(12));
        box.addView(sectionWithInfoOptional("② 这是给谁用的", "这是给谁用的",
                "可以是网站、App、银行卡、门禁、设备……任何要用密码的地方。\n\n"
                        + "这一项不需要保密，但每个地方要填不一样的内容。\n"
                        + "换一个地方，算出来的密码就完全不同。\n\n"
                        + "留空也可以，但那样所有用途都会算出同一个密码。"));

        siteSaltField = textInput("例如：招商银行 / 淘宝 / iPhone 解锁");
        siteSaltField.addTextChangedListener(new SimpleWatcher() {
            @Override
            public void onChanged() {
                schedulePeriodicRegenerate();
            }
        });
        box.addView(siteSaltField);

        box.addView(space(12));
        box.addView(section("③ 用哪些字符"));
        // Reuse the same pickers as the random mode so the checkboxes carry one
        // meaning across the app, rather than two subtly different ones.
        // buildCharsetControls() no longer draws a heading of its own.
        box.addView(buildCharsetControls());
        if (charsetHint != null) {
            charsetHint.setVisibility(View.VISIBLE);
        }

        box.addView(space(12));
        addSpaced(box, buildSaltToggle());

        // The weekly rollover sits last because it is a deliberate choice: the
        // switch carries its own one-line explanation, and the icon spells out
        // the consequence for anyone who wants it.
        addSpaced(box, buildPeriodToggle());
        if (periodicRollEnabled) {
            addSpaced(box, buildPeriodSelector());
        }
        return box;
    }

    /**
     * Chooses how the recomputable mode salts its derivation.
     *
     * Off (derived salt) is the default because it is the only setting that
     * keeps the promise the mode makes. On is offered for the case where the
     * user cares more about offline resistance than about portability, and the
     * description says plainly what it costs: the password becomes tied to this
     * device.
     */
    private View buildSaltToggle() {
        LinearLayout card = cardColumn(LinearLayout.HORIZONTAL);
        card.setPadding(dp(Theme.PAD_CARD_H), dp(Theme.SPACE_S),
                dp(Theme.PAD_CARD_H), dp(Theme.SPACE_S));

        LinearLayout labels = column();
        labels.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));

        LinearLayout titleRow = row();
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(this);
        title.setText("使用随机盐（更安全）");
        title.setTextColor(Theme.TEXT_PRIMARY);
        title.setTextSize(Theme.SIZE_BODY);
        titleRow.addView(title);
        titleRow.addView(infoIcon("使用随机盐",
                "关闭（默认）：盐值由核心词和用途标识算出，不保存任何东西。\n"
                        + "只要记得核心词、用途和周次，换手机、换应用也能算出同一个密码。\n\n"
                        + "开启：盐值在本机随机生成并保存，无法从核心词推出。\n"
                        + "攻击者更难离线破解，但代价是\u2014\u2014"
                        + "盐值只存在这台手机上，换了手机、卸了应用、清了数据，"
                        + "这些密码就再也算不出来了。\n\n"
                        + "不上传、不同步，盐值不会出现在备份文件里。"));
        labels.addView(titleRow);

        TextView sub = new TextView(this);
        sub.setText(randomSiteSalt
                ? "换手机后无法重建"
                : "换手机也能重建");
        sub.setTextColor(randomSiteSalt ? Theme.TEXT_DANGER : Theme.TEXT_MUTED);
        sub.setTextSize(Theme.SIZE_TINY);
        labels.addView(sub);
        card.addView(labels);

        final Switch toggle = new Switch(this);
        toggle.setChecked(randomSiteSalt);
        toggle.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton button, boolean checked) {
                if (checked == randomSiteSalt) {
                    return;
                }
                randomSiteSalt = checked;
                prefs.edit().putBoolean(KEY_RANDOM_SALT, checked).apply();
                // The salt is part of the derivation input, so flipping this
                // changes every recomputable password. Say so before the user
                // discovers it by comparing against a saved record.
                toast(checked
                        ? "已改为随机盐：换手机后这些密码无法重建"
                        : "已改为确定盐：换手机也能重建");
                showTab(0);
            }
        });
        card.addView(toggle);
        return card;
    }

    /**
     * Optional weekly rollover.
     *
     * Off by default and clearly labelled, because a password that changes on
     * its own every week is a niche need and a silent source of lockouts.
     */
    private View buildPeriodToggle() {
        LinearLayout row = cardColumn(LinearLayout.HORIZONTAL);
        row.setPadding(dp(Theme.PAD_CARD_H), dp(Theme.SPACE_S),
                dp(Theme.PAD_CARD_H), dp(Theme.SPACE_S));

        LinearLayout labels = column();
        labels.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
        LinearLayout titleRow = row();
        titleRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView title = new TextView(this);
        title.setText("密码每周自动变化");
        title.setTextColor(Theme.TEXT_PRIMARY);
        title.setTextSize(Theme.SIZE_BODY);
        titleRow.addView(title);
        titleRow.addView(infoIcon("密码每周自动变化",
                "开启后，同一个用途在这周和下周会得到不同密码。\n\n"
                        + "适合公司 WiFi 这类需要定期换密码的场景。\n"
                        + "日常账号建议保持关闭：关闭时一个用途永远对应同一个密码，"
                        + "不会因为忘记哪一周而算不出来。"));
        labels.addView(titleRow);

        TextView sub = new TextView(this);
        sub.setText("同一用途，这周与下周得到不同密码");
        sub.setTextColor(Theme.TEXT_MUTED);
        sub.setTextSize(Theme.SIZE_TINY);
        labels.addView(sub);
        row.addView(labels);

        final Switch toggle = new Switch(this);
        toggle.setChecked(periodicRollEnabled);
        toggle.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton button, boolean checked) {
                periodicRollEnabled = checked;
                prefs.edit().putBoolean(KEY_PERIOD_ROLL, checked).apply();
                // Rebuild so the selector appears or disappears with the switch.
                showTab(0);
            }
        });
        row.addView(toggle);
        return row;
    }

    /**
     * Week picker, shown only when rollover is on.
     *
     * The label spells out what the number means instead of printing a bare
     * “W39”, and the buttons say what they do.
     */
    /**
     * A one-line label with the explanation tucked behind it.
     *
     * The generator page used to print two or three grey paragraphs under every
     * heading. They were useful once and noise afterwards, and they were the
     * main reason the page read as cluttered. Here the summary stays visible
     * and the detail appears on tap, so nothing is lost and the default view is
     * quiet.
     *
     * @param extra optional control shown beneath the detail once expanded
     */
    private View infoIcon(final String summary, final String detail) {
        TextView icon = new TextView(this);
        icon.setText("ⓘ");
        icon.setTextColor(Theme.TEXT_ACCENT);
        icon.setTextSize(15f);
        icon.setGravity(Gravity.CENTER);
        icon.setPadding(dp(10), dp(4), dp(2), dp(4));
        icon.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Animations.pressFeedback(v);
                new AlertDialog.Builder(MainActivity.this)
                        .setTitle(summary)
                        .setMessage(detail)
                        .setPositiveButton("知道了", null)
                        .show();
            }
        });
        return icon;
    }

    /**
     * Explains what kind of password the current length suits.
     *
     * The generator used to hide its lower bound entirely: the slider simply
     * started at eight with no hint that shorter values existed. Making the
     * bound visible is only half of it; the other half is saying which common
     * cases live at which length.
     */
    private void updateLengthHint() {
        if (lengthHint == null) {
            return;
        }
        lengthHint.setText(lengthComment(passwordLength));
        // The low end is tinted differently on purpose. It is the one range
        // where a casual reader might take the friendly wording as a
        // recommendation, so it has to look like a caveat and not like praise.
        lengthHint.setTextColor(passwordLength <= 6
                ? Theme.TEXT_SECONDARY
                : Theme.TEXT_MUTED);
    }

    /**
     * Plain language for what a given length is good for.
     *
     * The wording is deliberately informal, but the ordering never changes: the
     * short end stays marked as a niche, and the very long end is a joke rather
     * than a suggestion. A hint that read as "longer is better, keep going"
     * would be actively unhelpful because almost nothing accepts those values.
     */
    private String lengthComment(int length) {
        if (length <= 4) {
            return "老式设备的老长度，能过校验就行";
        }
        if (length == 5) {
            return "少见，某些旧系统还在用";
        }
        if (length == 6) {
            return "银行卡、锁屏密码的标准长度";
        }
        if (length <= 8) {
            return "不少网站的底线要求";
        }
        if (length <= 10) {
            return "网站常规长度，够用";
        }
        if (length <= 12) {
            return "主流推荐长度";
        }
        if (length <= 16) {
            return "很扎实，大多数地方都能用";
        }
        if (length <= 20) {
            return "相当长，安全性很充足";
        }
        if (length <= 24) {
            return "很稳，不过恐怕有些网站要先抱怨一句";
        }
        if (length <= 32) {
            return "密码管理器的最爱";
        }
        if (length <= 40) {
            return "手动输入大概是场修行";
        }
        if (length <= 48) {
            return "基本只能靠粘贴了";
        }
        if (length <= 64) {
            return "这个长度已经能当加密密钥用了";
        }
        if (length <= 80) {
            return "真的有网站会接受吗？";
        }
        if (length <= 99) {
            return "已经开始离谱，但还没到极限";
        }
        if (length <= 110) {
            return "这么长的密码你要干啥！";
        }
        if (length <= 120) {
            return "粘贴都会嫌它占地方";
        }
        // MAX_LENGTH is 128, so this is the last stop. Kept as a plain branch
        // rather than a fallback so an out of range value cannot slip through
        // silently if the limits are ever widened.
        return "128 位，好吧，你赢了";
    }

    private View buildPeriodSelector() {
        LinearLayout outer = cardColumn(LinearLayout.VERTICAL);
        outer.setPadding(dp(Theme.PAD_CARD_H), dp(Theme.PAD_CARD_V),
                dp(Theme.PAD_CARD_H), dp(Theme.PAD_CARD_V));

        final TextView caption = new TextView(this);
        caption.setText(periodCaption());
        caption.setTextColor(Theme.TEXT_PRIMARY);
        caption.setTextSize(Theme.SIZE_BODY);
        caption.setGravity(Gravity.CENTER);
        outer.addView(caption);

        LinearLayout buttons = row();
        TextView previous = button("上一周", Theme.TEXT_ACCENT);
        previous.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Animations.pressFeedback(v);
                shiftPeriod(-1);
                caption.setText(periodCaption());
                regenerate();
            }
        });
        TextView reset = button("回到本周", Theme.TEXT_SECONDARY);
        reset.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Animations.pressFeedback(v);
                // 0/0 tells the factory to use the current period, so this also
                // re-follows the week automatically from then on.
                periodYear = 0;
                periodWeek = 0;
                caption.setText(periodCaption());
                regenerate();
            }
        });
        TextView next = button("下一周", Theme.TEXT_ACCENT);
        next.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Animations.pressFeedback(v);
                shiftPeriod(1);
                caption.setText(periodCaption());
                regenerate();
            }
        });
        buttons.addView(previous);
        buttons.addView(reset);
        buttons.addView(next);
        outer.addView(buttons);
        return outer;
    }

    /** Human readable form of the selected period. */
    private String periodCaption() {
        if (!periodicRollEnabled) {
            return "";
        }
        if (periodYear == 0 && periodWeek == 0) {
            int[] now = PasswordFactory.currentPeriod();
            return "本周（" + now[0] + " 年第 " + now[1] + " 周）";
        }
        return periodYear + " 年第 " + periodWeek + " 周";
    }

    private void shiftPeriod(int delta) {
        periodWeek += delta;
        if (periodWeek < 1) {
            periodWeek = 52;
            periodYear--;
        } else if (periodWeek > 52) {
            periodWeek = 1;
            periodYear++;
        }
    }

    private void regenerate() {
        if (passwordView == null || typewriter == null) {
            return;
        }
        if (periodicMode) {
            regeneratePeriodicAsync();
            return;
        }
        // Random is instant, so it stays on the main thread.
        String password;
        try {
            password = PasswordFactory.random(passwordLength,
                    switchUpper.isChecked(), switchLower.isChecked(),
                    switchDigits.isChecked(), switchCommon.isChecked(),
                    switchExtended.isChecked());
        } catch (IllegalArgumentException e) {
            String message = e.getMessage();
            typewriter.finishWith(message == null || message.isEmpty()
                    ? "无法生成：参数不合法" : message);
            strengthView.setText("");
            return;
        } catch (Exception e) {
            typewriter.finishWith("生成失败：" + e.getMessage());
            strengthView.setText("");
            return;
        }
        applyGeneratedPassword(password);
    }

    /**
     * Runs the derivation once typing pauses.
     *
     * Only used by the text fields. Buttons and the slider call regenerate()
     * directly because there the user has already committed to one action and a
     * delay would just feel unresponsive.
     */
    private void schedulePeriodicRegenerate() {
        generateDebouncer.submit(new Runnable() {
            @Override
            public void run() {
                regenerate();
            }
        }, Theme.GENERATE_DEBOUNCE_MS);
    }

    /**
     * Periodic derivation on a worker thread.
     *
     * PBKDF2 at 350 000 rounds costs a few hundred milliseconds, which is long
     * enough to drop a visible amount of frames when run on the UI thread: the
     * page froze mid-tap and the animation stuttered. The work now runs on a
     * single background executor and the interface shows a counting hint in the
     * meantime, so the wait is legible instead of looking like a hang.
     *
     * Results are tagged with a request id. Typing quickly during a slow
     * derivation would otherwise let an older result land after a newer one and
     * leave the wrong password on screen.
     */
    private void regeneratePeriodicAsync() {
        final String core = coreWordField == null ? "" : coreWordField.getText().toString();
        final String site = siteSaltField == null ? "" : siteSaltField.getText().toString();
        if (core.trim().isEmpty()) {
            typewriter.finishWith("请输入核心词");
            strengthView.setText("");
            return;
        }
        final int[] period = PasswordFactory.currentPeriod();
        final int year = periodYear == 0 ? period[0] : periodYear;
        final int week = periodWeek == 0 ? period[1] : periodWeek;
        final int length = passwordLength;
        final byte[] salt = siteSalt(site, core);
        final long requestId = ++generateRequest;
        // Read the checkboxes on the UI thread and hand plain booleans to the
        // worker: touching a View from a background thread is undefined
        // behaviour even for a read this simple.
        final boolean upper = switchUpper == null || switchUpper.isChecked();
        final boolean lower = switchLower == null || switchLower.isChecked();
        final boolean digits = switchDigits == null || switchDigits.isChecked();
        final boolean common = switchCommon == null || switchCommon.isChecked();
        final boolean extended = switchExtended != null && switchExtended.isChecked();

        showGeneratingIndicator();
        generateExecutor.execute(new Runnable() {
            @Override
            public void run() {
                String result = null;
                String error = null;
                try {
                    result = PasswordFactory.periodic(core, site, salt, year, week, length,
                            upper, lower, digits, common, extended);
                } catch (IllegalArgumentException e) {
                    error = e.getMessage() == null ? "参数不合法" : e.getMessage();
                } catch (Exception e) {
                    error = "生成失败：" + e.getMessage();
                }
                final String finalResult = result;
                final String finalError = error;
                runOnUiThread(new Runnable() {
                    @Override
                    public void run() {
                        if (requestId != generateRequest) {
                            // A newer request superseded this one.
                            return;
                        }
                        if (finalResult != null) {
                            applyGeneratedPassword(finalResult);
                        } else {
                            typewriter.finishWith(finalError == null ? "生成失败" : finalError);
                            strengthView.setText("");
                        }
                    }
                });
            }
        });
    }

    /** Paints a finished password and its strength rating. */
    private void applyGeneratedPassword(String password) {
        stopGeneratingIndicator();
        typewriter.type(password);
        fitPasswordText(password);
        int score = PasswordFactory.strength(password);
        StringBuilder stars = new StringBuilder();
        for (int i = 0; i < 5; i++) {
            stars.append(i < score ? "★" : "☆");
        }
        strengthView.setText(stars.toString());
    }

    /**
     * Placeholder shown while the derivation runs.
     *
     * A static label would read as a frozen app, so the dots advance on a timer
     * and the existing typewriter pulse keeps the movement consistent with the
     * rest of the interface.
     */
    private void showGeneratingIndicator() {
        if (generatingRunnable != null) {
            mainHandler.removeCallbacks(generatingRunnable);
        }
        generatingRunnable = new Runnable() {
            private int dots;

            @Override
            public void run() {
                StringBuilder text = new StringBuilder(Theme.GENERATING_LABEL);
                for (int i = 0; i < dots; i++) {
                    text.append('.');
                }
                typewriter.finishWith(text.toString());
                dots = (dots + 1) % 4;
                mainHandler.postDelayed(this, 220L);
            }
        };
        mainHandler.post(generatingRunnable);
    }

    private void stopGeneratingIndicator() {
        if (generatingRunnable != null) {
            mainHandler.removeCallbacks(generatingRunnable);
            generatingRunnable = null;
        }
    }

    /**
     * Shrinks the password text until it fits the reserved box.
     *
     * The box height is fixed, so without this a long password would either be
     * clipped or scroll, both of which are worse than a smaller font. The size
     * only ever steps down to SIZE_PASSWORD_MIN; past that the box scrolls.
     */
    private void fitPasswordText(String password) {
        if (passwordView == null) {
            return;
        }
        int length = password == null ? 0 : password.length();
        float size = Theme.SIZE_PASSWORD;
        if (length > Theme.PASSWORD_FULL_FIT) {
            // Scale down proportionally with how far past the comfortable
            // length we are, clamped so the text never becomes unreadable.
            float ratio = (float) Theme.PASSWORD_FULL_FIT / length;
            size = Math.max(Theme.SIZE_PASSWORD_MIN, Theme.SIZE_PASSWORD * ratio);
        }
        passwordView.setTextSize(size);
    }

    /**
     * Salt for the recomputable mode.
     *
     * Two behaviours, chosen by the user because they trade a real property:
     *
     *   deterministic - derived from the core word and the usage label, nothing
     *                   stored. The same three inputs always reproduce the
     *                   password, on any device, which is the entire point of
     *                   the mode. An attacker who is testing core word guesses
     *                   can do so offline, so the iteration count carries the
     *                   cost of a weak core word.
     *
     *   random        - a fresh salt stored on this device only. Harder to
     *                   attack offline, but the salt lives nowhere else, so
     *                   losing the device means the password can never be
     *                   derived again. Users who pick this are warned.
     *
     * The random path also reaches back to salts written by older builds so an
     * existing password keeps deriving after the upgrade.
     */
    private byte[] siteSalt(String site, String coreWord) {
        if (!randomSiteSalt) {
            byte[] derived = PasswordFactory.deterministicSiteSalt(coreWord, site);
            if (derived != null) {
                return derived;
            }
            // No core word yet; the caller shows "请输入核心词" before this can
            // matter, but a null here would be a crash, so keep it total.
        }
        String key = "site_salt_" + (site == null || site.isEmpty() ? "default" : site);
        String stored = prefs.getString(key, null);
        if (stored != null) {
            try {
                return Base64.decode(stored, Base64.NO_WRAP);
            } catch (IllegalArgumentException ignored) {
                // fall through and mint a new one
            }
        }
        byte[] salt = PasswordFactory.newSiteSalt();
        prefs.edit().putString(key, Base64.encodeToString(salt, Base64.NO_WRAP)).apply();
        return salt;
    }

    private void copyCurrent() {
        String value = passwordView.getText().toString();
        if (value.isEmpty() || value.startsWith("请") || value.equals("--------")) {
            toast("先生成密码");
            return;
        }
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        clipboard.setPrimaryClip(sensitiveClip("password", value));
        toast("已复制");
    }

    private void askSaveCurrent() {
        final String value = passwordView.getText().toString();
        if (value.isEmpty() || value.startsWith("请") || value.equals("--------")) {
            toast("先生成密码");
            return;
        }
        final EditText title = textInput("名称");
        final EditText note = textInput("备注（可选）");
        final EditText tag = textInput("标签（可选）");
        LinearLayout box = column();
        box.addView(title);
        box.addView(note);
        box.addView(tag);
        View tagHints = tagSuggestions(tag);
        if (tagHints != null) {
            box.addView(tagHints);
        }
        new AlertDialog.Builder(this)
                .setTitle("保存密码")
                .setView(box)
                .setPositiveButton("保存", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        Entry entry = new Entry(
                                title.getText().toString().trim(),
                                value,
                                note.getText().toString().trim(),
                                tag.getText().toString().trim());
                        if (entry.title.isEmpty()) {
                            entry.title = "未命名";
                        }
                        try {
                            Vault.add(MainActivity.this, entry);
                            toast("已保存");
                        } catch (Exception e) {
                            toast("保存失败：" + e.getMessage());
                        }
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    // ---------------- records tab ----------------

    private void buildRecordsTab() {
        LinearLayout root = column();

        searchField = textInput("搜索名称、标签或备注");
        searchField.addTextChangedListener(new TextWatcher() {
            @Override
            public void beforeTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void onTextChanged(CharSequence s, int a, int b, int c) {
            }

            @Override
            public void afterTextChanged(Editable s) {
                final String query = s.toString();
                searchDebouncer.submit(new Runnable() {
                    @Override
                    public void run() {
                        renderRecords(query);
                    }
                });
            }
        });
        root.addView(searchField);

        LinearLayout sortRow = row();
        sortRow.setPadding(0, dp(8), 0, dp(4));
        sortTimeChip = sortChip("最近添加", SORT_TIME);
        sortNameChip = sortChip("按名称", SORT_NAME);
        sortRow.addView(sortTimeChip);
        sortRow.addView(sortNameChip);
        root.addView(sortRow);
        refreshSortChips();

        tagFilterScroll = new HorizontalScrollView(this);
        tagFilterScroll.setHorizontalScrollBarEnabled(false);
        tagFilterScroll.setVisibility(View.GONE);
        LinearLayout.LayoutParams tagParams = new LinearLayout.LayoutParams(-1, -2);
        tagParams.bottomMargin = dp(4);
        tagFilterScroll.setLayoutParams(tagParams);
        tagFilterStrip = row();
        tagFilterStrip.setPadding(0, dp(2), 0, dp(2));
        tagFilterScroll.addView(tagFilterStrip);
        root.addView(tagFilterScroll);

        recordContainer = new LinearLayout(this);
        recordContainer.setOrientation(LinearLayout.VERTICAL);
        root.addView(recordContainer);

        contentArea.addView(root);
        renderRecords("");
    }

    /**
     * One ordering option.
     *
     * Two small chips rather than a menu: there are only two orders worth
     * having, and a menu would hide the one that is currently active.
     */
    private TextView sortChip(String label, final String mode) {
        TextView chip = button(label, Theme.TEXT_ACCENT);
        chip.setBackground(buttonBackground(false));
        chip.setTextSize(Theme.SIZE_TINY);
        // A fixed height clipped the label. button() already adds 11dp of
        // vertical padding on both sides, so the text needs more room than a
        // 32dp box allows and the glyphs were cut in half. Let it wrap the
        // content instead.
        chip.setPadding(dp(Theme.SPACE_S), dp(Theme.SPACE_S),
                dp(Theme.SPACE_S), dp(Theme.SPACE_S));
        chip.setMinHeight(dp(34));
        chip.setLayoutParams(weightedParams());
        chip.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Animations.pressFeedback(v);
                boolean byTime = SORT_TIME.equals(mode);
                if (byTime == sortByTime) {
                    return;
                }
                sortByTime = byTime;
                prefs.edit().putString(KEY_SORT, mode).apply();
                refreshSortChips();
                renderRecords(currentQuery());
            }
        });
        return chip;
    }

    /** Highlights whichever ordering is in effect, dimming the other. */
    private void refreshSortChips() {
        if (sortTimeChip == null || sortNameChip == null) {
            return;
        }
        sortTimeChip.setTextColor(sortByTime ? Theme.TEXT_ACCENT : Theme.TEXT_MUTED);
        sortNameChip.setTextColor(sortByTime ? Theme.TEXT_MUTED : Theme.TEXT_ACCENT);
    }

    private void renderRecords(String query) {
        if (recordContainer == null) {
            return;
        }
        recordContainer.removeAllViews();
        renderTagFilter();
        List<Entry> all = Vault.entries();
        sortEntries(all);
        String needle = query == null ? "" : query.trim().toLowerCase();
        int shown = 0;
        for (Entry entry : all) {
            if (activeTag != null && !activeTag.equals(tagOf(entry))) {
                continue;
            }
            if (!needle.isEmpty() && !matches(entry, needle)) {
                continue;
            }
            recordContainer.addView(recordCard(entry));
            recordContainer.addView(space(8));
            shown++;
        }
        if (shown == 0) {
            String message;
            if (all.isEmpty()) {
                message = "暂无记录";
            } else if (activeTag != null) {
                // Say which filter is responsible. "没有匹配的记录" would send the
                // user off to edit a search box that is already empty.
                message = "「" + activeTag + "」下没有匹配的记录";
            } else {
                message = "没有匹配的记录";
            }
            recordContainer.addView(hint(message));
        }
    }

    /** Tag with surrounding blanks removed, or an empty string. Total by design. */
    private String tagOf(Entry entry) {
        return entry.tag == null ? "" : entry.tag.trim();
    }

    /**
     * Every tag in use, most used first, then by pronunciation.
     *
     * Frequency rather than first appearance because the bar is scanned to find
     * a handful of recurring buckets; ordering by insertion would shuffle the
     * strip every time a new tag showed up. Ties fall back to a Collator so
     * Chinese tags group by reading.
     */
    private List<String> knownTags(int limit) {
        final Map<String, Integer> freq = new HashMap<String, Integer>();
        for (Entry entry : Vault.entries()) {
            String tag = tagOf(entry);
            if (tag.isEmpty()) {
                continue;
            }
            Integer count = freq.get(tag);
            freq.put(tag, count == null ? Integer.valueOf(1) : Integer.valueOf(count.intValue() + 1));
        }
        List<String> tags = new ArrayList<String>(freq.keySet());
        final java.text.Collator collator = java.text.Collator.getInstance(java.util.Locale.CHINA);
        java.util.Collections.sort(tags, new java.util.Comparator<String>() {
            @Override
            public int compare(String a, String b) {
                int diff = freq.get(b).intValue() - freq.get(a).intValue();
                return diff != 0 ? diff : collator.compare(a, b);
            }
        });
        if (tags.size() > limit) {
            return new ArrayList<String>(tags.subList(0, limit));
        }
        return tags;
    }

    /**
     * Rebuilds the filter strip from the tags currently in the vault.
     *
     * Hidden entirely when nothing is tagged: an always visible row holding
     * only “全部” would be a permanent empty control on a vault that does not
     * use tags at all.
     */
    private void renderTagFilter() {
        if (tagFilterStrip == null || tagFilterScroll == null) {
            return;
        }
        tagFilterStrip.removeAllViews();
        List<String> tags = knownTags(Theme.MAX_TAG_CHIPS);
        if (tags.isEmpty() && activeTag == null) {
            tagFilterScroll.setVisibility(View.GONE);
            return;
        }
        tagFilterScroll.setVisibility(View.VISIBLE);
        tagFilterStrip.addView(tagFilterChip("全部", activeTag == null, null));
        for (final String tag : tags) {
            tagFilterStrip.addView(tagFilterChip(tag, tag.equals(activeTag), tag));
        }
        // The active tag may sit beyond the display cap (it was reached by
        // tapping a record). Keep its pill visible so the filter can be undone
        // from the strip rather than only from the record it came from.
        if (activeTag != null && !tags.contains(activeTag)) {
            tagFilterStrip.addView(tagFilterChip(activeTag, true, activeTag));
        }
    }

    private TextView tagFilterChip(String label, boolean active, final String tag) {
        return tagChip(label, active, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Animations.pressFeedback(v);
                if (tag == null ? activeTag == null : tag.equals(activeTag)) {
                    return;
                }
                activeTag = tag;
                renderRecords(currentQuery());
            }
        });
    }

    /**
     * One tag pill.
     *
     * Shared by the filter strip, the record cards and the suggestion row so a
     * tag looks the same everywhere it appears.
     */
    private TextView tagChip(String label, boolean active, View.OnClickListener listener) {
        TextView chip = new TextView(this);
        chip.setText(label);
        chip.setTextColor(active ? Theme.TEXT_ACCENT : Theme.TEXT_SECONDARY);
        chip.setTextSize(Theme.SIZE_TINY);
        chip.setGravity(Gravity.CENTER);
        chip.setPadding(dp(Theme.CHIP_PAD_H), dp(Theme.CHIP_PAD_V),
                dp(Theme.CHIP_PAD_H), dp(Theme.CHIP_PAD_V));
        chip.setBackground(chipBackground(active));
        chip.setMinHeight(0);
        chip.setClickable(listener != null);
        chip.setOnClickListener(listener);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-2, -2);
        params.rightMargin = dp(Theme.CHIP_GAP);
        chip.setLayoutParams(params);
        return chip;
    }

    /**
     * One scrolling row of tags already in use, offered under the tag field.
     *
     * Without this, tagging drifts into near-duplicates, because a blank field
     * gives no clue what was used last time and a typo looks exactly like a new
     * label. Tapping a suggestion fills the field.
     *
     * Returns null when nothing is tagged yet, so the dialog does not grow an
     * empty shelf on the first save.
     */
    private View tagSuggestions(final EditText target) {
        final List<String> tags = knownTags(Theme.MAX_TAG_SUGGESTIONS);
        if (tags.isEmpty()) {
            return null;
        }
        LinearLayout wrap = column();
        wrap.setPadding(0, dp(9), 0, 0);

        TextView label = new TextView(this);
        label.setText("已有标签");
        label.setTextColor(Theme.TEXT_MUTED);
        label.setTextSize(Theme.SIZE_TINY);
        label.setPadding(dp(2), 0, 0, dp(5));
        wrap.addView(label);

        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout strip = row();
        for (final String tag : tags) {
            strip.addView(tagChip(tag, false, new View.OnClickListener() {
                @Override
                public void onClick(View v) {
                    Animations.pressFeedback(v);
                    target.setText(tag);
                    target.setSelection(tag.length());
                }
            }));
        }
        scroll.addView(strip);
        wrap.addView(scroll);
        return wrap;
    }

    private GradientDrawable chipBackground(boolean active) {
        android.graphics.drawable.GradientDrawable shape =
                new android.graphics.drawable.GradientDrawable();
        shape.setShape(android.graphics.drawable.GradientDrawable.RECTANGLE);
        shape.setCornerRadius(dp(Theme.RADIUS_CHIP));
        shape.setColor(active ? Theme.TAG_FILL_ACTIVE : Theme.TAG_FILL);
        // The chip is told apart by its fill alone. An outline on top of a
        // filled pill is redundant, and the minimal style drops outlines
        // everywhere else too.
        int chipStroke = Theme.strokeWidth();
        if (chipStroke > 0) {
            shape.setStroke(dp(chipStroke), active ? Theme.TEXT_ACCENT : Theme.TAG_STROKE);
        }
        return shape;
    }

    /**
     * Orders the list in place for display.
     *
     * Storage order is left alone: entries are appended when added, and
     * reordering the file itself would make an export depend on whatever the
     * user happened to be looking at. Sorting here keeps the persisted data
     * stable and the visible order a pure presentation choice.
     *
     * Name order uses a Collator rather than String.compareTo so Chinese titles
     * group by pronunciation. Codepoint order would scatter them by stroke
     * shape, which is not how anyone reads a list.
     */
    private void sortEntries(List<Entry> list) {
        if (sortByTime) {
            java.util.Collections.sort(list, new java.util.Comparator<Entry>() {
                @Override
                public int compare(Entry a, Entry b) {
                    // Newest first. updatedAt is the creation time until the entry
                    // is edited, so a freshly saved record lands on top and a
                    // record that was just changed surfaces the same way.
                    return b.updatedAt < a.updatedAt ? -1 : (b.updatedAt > a.updatedAt ? 1 : 0);
                }
            });
        } else {
            final java.text.Collator collator = java.text.Collator.getInstance(java.util.Locale.CHINA);
            java.util.Collections.sort(list, new java.util.Comparator<Entry>() {
                @Override
                public int compare(Entry a, Entry b) {
                    return collator.compare(a.displayTitle(), b.displayTitle());
                }
            });
        }
    }

    private boolean matches(Entry entry, String needle) {
        return contains(entry.title, needle)
                || contains(entry.tag, needle)
                || contains(entry.note, needle);
    }

    private boolean contains(String value, String needle) {
        return value != null && value.toLowerCase().contains(needle);
    }

    private View recordCard(final Entry entry) {
        LinearLayout card = cardColumn(LinearLayout.VERTICAL);
        card.setPadding(dp(Theme.PAD_CARD_H), dp(Theme.PAD_CARD_V),
                dp(Theme.PAD_CARD_H), dp(Theme.PAD_CARD_V));
        card.setClickable(true);

        // Title and timestamp share a line. Stacking them separately made every
        // card six rows tall, which pushed the password and the actions apart
        // and made a short list feel like a wall.
        LinearLayout head = row();
        TextView title = new TextView(this);
        title.setText(entry.displayTitle());
        title.setTextColor(Theme.TEXT_PRIMARY);
        title.setTextSize(Theme.SIZE_TITLE);
        title.setMaxLines(1);
        title.setEllipsize(android.text.TextUtils.TruncateAt.END);
        title.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
        head.addView(title);
        if (entry.updatedAt > 0L) {
            TextView stamp = new TextView(this);
            stamp.setText(formatTime(entry.updatedAt));
            stamp.setTextColor(Theme.TEXT_MUTED);
            stamp.setTextSize(Theme.SIZE_TINY);
            stamp.setPadding(dp(8), 0, 0, 0);
            head.addView(stamp);
        }
        card.addView(head);

        final String tagText = tagOf(entry);
        boolean hasNote = entry.note != null && !entry.note.trim().isEmpty();
        if (!tagText.isEmpty() || hasNote) {
            LinearLayout meta = row();
            meta.setPadding(0, dp(7), 0, 0);
            if (!tagText.isEmpty()) {
                // Tapping the pill narrows the list to its tag. The pill is the
                // most direct place to ask the question, so the filter is
                // reachable without hunting for the strip at the top.
                TextView chip = tagChip(tagText, tagText.equals(activeTag), new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        Animations.pressFeedback(v);
                        activeTag = tagText.equals(activeTag) ? null : tagText;
                        renderRecords(currentQuery());
                    }
                });
                meta.addView(chip);
            }
            if (hasNote) {
                TextView note = new TextView(this);
                note.setText(entry.note);
                note.setTextColor(Theme.TEXT_SECONDARY);
                note.setTextSize(Theme.SIZE_SMALL);
                note.setMaxLines(1);
                note.setEllipsize(android.text.TextUtils.TruncateAt.END);
                if (!tagText.isEmpty()) {
                    note.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
                }
                meta.addView(note);
            }
            card.addView(meta);
        }

        final TextView masked = new TextView(this);
        masked.setText("••••••••");
        masked.setTextColor(Theme.TEXT_ACCENT);
        masked.setTextSize(Theme.SIZE_BODY);
        masked.setTypeface(android.graphics.Typeface.MONOSPACE);
        masked.setPadding(0, dp(6), 0, dp(6));
        masked.setClickable(true);
        masked.setOnClickListener(new View.OnClickListener() {
            private boolean revealed;

            @Override
            public void onClick(View v) {
                revealed = !revealed;
                masked.setText(revealed ? entry.password : "••••••••");
            }
        });
        card.addView(masked);

        LinearLayout actions = row();
        actions.addView(weightedButton("复制", Theme.TEXT_ACCENT, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Animations.pressFeedback(v);
                ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
                clipboard.setPrimaryClip(sensitiveClip("password", entry.password));
                toast("已复制");
            }
        }));
        actions.addView(weightedButton("编辑", Theme.TEXT_ACCENT, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Animations.pressFeedback(v);
                askEditEntry(entry);
            }
        }));
        actions.addView(weightedButton("删除", Theme.TEXT_DANGER, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Animations.pressFeedback(v);
                askDeleteEntry(entry);
            }
        }));
        card.addView(actions);

        // Long press shows the password without a second tap.
        card.setOnLongClickListener(new View.OnLongClickListener() {
            @Override
            public boolean onLongClick(View v) {
                boolean revealing = masked.getText().toString().startsWith("•");
                masked.setText(revealing ? entry.password : "••••••••");
                toast(revealing ? "已显示密码" : "已隐藏密码");
                return true;
            }
        });
        return card;
    }

    private void askEditEntry(final Entry entry) {
        final EditText title = textInput("名称");
        title.setText(entry.title);
        final EditText password = textInput("密码");
        password.setText(entry.password);
        final EditText note = textInput("备注");
        note.setText(entry.note);
        final EditText tag = textInput("标签");
        tag.setText(entry.tag);

        LinearLayout box = column();
        box.addView(title);
        box.addView(password);
        box.addView(note);
        box.addView(tag);
        View tagHints = tagSuggestions(tag);
        if (tagHints != null) {
            box.addView(tagHints);
        }

        new AlertDialog.Builder(this)
                .setTitle("编辑")
                .setView(box)
                .setPositiveButton("保存", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        entry.title = title.getText().toString().trim();
                        entry.password = password.getText().toString();
                        entry.note = note.getText().toString().trim();
                        entry.tag = tag.getText().toString().trim();
                        entry.updatedAt = System.currentTimeMillis();
                        try {
                            Vault.replaceAll(MainActivity.this, Vault.entries());
                            toast("已更新");
                        } catch (Exception e) {
                            toast("保存失败：" + e.getMessage());
                        }
                        renderRecords(currentQuery());
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void askDeleteEntry(final Entry entry) {
        new AlertDialog.Builder(this)
                .setTitle("删除")
                .setMessage("确定删除「" + entry.displayTitle() + "」？")
                .setPositiveButton("删除", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        try {
                            Vault.remove(MainActivity.this, entry);
                            toast("已删除");
                        } catch (Exception e) {
                            toast("删除失败：" + e.getMessage());
                        }
                        renderRecords(currentQuery());
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private String currentQuery() {
        return searchField == null ? "" : searchField.getText().toString();
    }

    // ---------------- settings tab ----------------

    private void buildSettingsTab() {
        LinearLayout root = column();

        root.addView(section("安全"));

        root.addView(space(6));
        addSpaced(root, buildBiometricRow());
        addSpaced(root, buildBackgroundRow());
        addSpaced(root, buildClipboardRow());
        addSpaced(root, buildScreenshotRow());
        root.addView(space(6));
        root.addView(fullButton("立即锁定", Theme.TEXT_ACCENT, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Animations.pressFeedback(v);
                Vault.lock();
                toast("已锁定");
                gate();
            }
        }));

        root.addView(section("外观"));
        addSpaced(root, buildStyleRow());
        styleProbe = hint("");
        root.addView(styleProbe);

        root.addView(section("数据"));
        root.addView(fullButton("导入数据", Theme.TEXT_ACCENT, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Animations.pressFeedback(v);
                askImportLegacy();
            }
        }));
        root.addView(hint("从文件或粘贴内容导入。支持旧版加密备份、逐行加密文本、"
                + "Tab/逗号分隔的明文，以及“名称一行、密码一行”的双行格式。重复条目自动跳过。"));
        root.addView(space(6));
        root.addView(fullButton("导出加密备份", Theme.TEXT_ACCENT, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Animations.pressFeedback(v);
                exportSealed();
            }
        }));
        root.addView(space(6));
        root.addView(fullButton("从备份恢复整库（覆盖）", Theme.TEXT_DANGER, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Animations.pressFeedback(v);
                askRestoreBackup();
            }
        }));
        root.addView(hint("“从备份恢复整库”会清空当前全部记录再写入备份内容，请谨慎操作。"));
        root.addView(space(6));
        root.addView(fullButton("导出明文 CSV（危险）", Theme.TEXT_DANGER, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Animations.pressFeedback(v);
                askExportPlain();
            }
        }));

        root.addView(section("关于"));
        root.addView(hint("密码小本 " + appVersion() + "\n\n"
                + "数据使用 AES-256-GCM 加密，密钥由主密码通过 PBKDF2-HMAC-SHA256 派生，"
                + "迭代次数按本机性能校准。主密码不保存，忘记则无法恢复。\n\n"
                + "可重建密码的派生输入只有核心词、用途标识和周次，不含任何本机数据："
                + "只要记住这三样，换设备、换应用也能算出同一个密码。\n\n"
                + "应用不申请任何权限，不联网。备份文件本身是加密的。"));

        contentArea.addView(root);
    }

    // ---------------- import and export ----------------

    /**
     * Import from a pasted blob or from a file on disk.
     *
     * Two entry points rather than one, because the old build only offered a
     * paste box and users could not find where their backup had gone. The file
     * route reads the text itself so a 9 KB backup does not have to survive the
     * system clipboard.
     */
    /**
     * Controls what happens when the app comes back from the background.
     *
     * The default is to re-ask every time. The switch trades a little of that
     * for convenience by allowing a short grace period, which is what most
     * people actually want when they glance at a message and come straight
     * back. Anything longer than the window still forces a re-ask.
     */
    /**
     * Whether copied passwords may be recorded by the system.
     *
     * Off by default. Someone who wants to paste a password on another device
     * has a legitimate reason to turn this on, so it is a choice rather than a
     * rule; the subtitle spells out what is being traded away.
     */
    private boolean allowClipHistory() {
        return prefs.getBoolean(KEY_CLIP_HISTORY, false);
    }

    /**
     * Applies the screenshot preference to the window.
     *
     * FLAG_SECURE does three things at once: it blocks screenshots, blocks
     * screen recording, and hides the vault from the recents thumbnail. All
     * three are wanted by default and all three disappear together, because
     * the platform does not offer them separately.
     */
    private void applySecureFlag() {
        boolean allow = prefs.getBoolean(KEY_ALLOW_SCREENSHOT, false);
        if (allow) {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_SECURE);
        } else {
            getWindow().setFlags(WindowManager.LayoutParams.FLAG_SECURE,
                    WindowManager.LayoutParams.FLAG_SECURE);
        }
    }

    /** Screenshot permission, with the cost spelled out. */
    private View buildScreenshotRow() {
        LinearLayout card = cardColumn(LinearLayout.VERTICAL);
        card.setPadding(dp(Theme.PAD_CARD_H), dp(Theme.SPACE_S),
                dp(Theme.PAD_CARD_H), dp(Theme.SPACE_S));

        LinearLayout head = row();
        TextView label = new TextView(this);
        label.setText("允许截屏");
        label.setTextColor(Theme.TEXT_PRIMARY);
        label.setTextSize(Theme.SIZE_BODY);
        label.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
        head.addView(label);

        final Switch toggle = new Switch(this);
        toggle.setChecked(prefs.getBoolean(KEY_ALLOW_SCREENSHOT, false));
        head.addView(toggle);
        card.addView(head);

        final TextView note = new TextView(this);
        note.setTextSize(Theme.SIZE_TINY);
        note.setPadding(0, dp(6), 0, 0);
        note.setLineSpacing(dp(3), 1f);
        card.addView(note);
        updateScreenshotNote(note, toggle.isChecked());

        toggle.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton button, boolean checked) {
                prefs.edit().putBoolean(KEY_ALLOW_SCREENSHOT, checked).apply();
                applySecureFlag();
                updateScreenshotNote(note, checked);
            }
        });
        return card;
    }

    private void updateScreenshotNote(TextView note, boolean allowed) {
        if (allowed) {
            note.setText("已允许截屏和录屏，最近任务里也会显示界面预览。截图可能被相册、云备份或其他应用读到，看完记得关掉。");
            note.setTextColor(Theme.TEXT_DANGER);
            return;
        }
        note.setText("默认关闭：无法截图、无法录屏，最近任务里也不显示界面预览。");
        note.setTextColor(Theme.TEXT_MUTED);
    }

    private View buildClipboardRow() {
        LinearLayout card = cardColumn(LinearLayout.VERTICAL);
        card.setPadding(dp(Theme.PAD_CARD_H), dp(Theme.SPACE_S),
                dp(Theme.PAD_CARD_H), dp(Theme.SPACE_S));

        LinearLayout head = row();
        TextView label = new TextView(this);
        label.setText("复制后允许系统记录");
        label.setTextColor(Theme.TEXT_PRIMARY);
        label.setTextSize(Theme.SIZE_BODY);
        label.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
        head.addView(label);

        final Switch toggle = new Switch(this);
        toggle.setChecked(allowClipHistory());
        head.addView(toggle);
        card.addView(head);

        final TextView note = new TextView(this);
        note.setTextSize(Theme.SIZE_TINY);
        note.setPadding(0, dp(6), 0, 0);
        note.setLineSpacing(dp(3), 1f);
        card.addView(note);
        updateClipboardNote(note);

        toggle.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton button, boolean checked) {
                prefs.edit().putBoolean(KEY_CLIP_HISTORY, checked).apply();
                updateClipboardNote(note);
            }
        });
        return card;
    }

    /** Says plainly what each state of the clipboard switch costs. */
    private void updateClipboardNote(TextView note) {
        boolean allow = allowClipHistory();
        note.setText(allow
                ? "开启：密码可粘贴到其他设备，但复制时系统提示会显示密码明文，且会进入剪贴板历史。"
                : "关闭（默认）：密码不进入剪贴板历史，不跨设备同步，复制时系统提示也不显示明文。");
        note.setTextColor(allow ? Theme.TEXT_DANGER : Theme.TEXT_MUTED);
    }

    private View buildBackgroundRow() {
        LinearLayout row = cardColumn(LinearLayout.HORIZONTAL);
        row.setPadding(dp(Theme.PAD_CARD_H), dp(Theme.SPACE_S),
                dp(Theme.PAD_CARD_H), dp(Theme.SPACE_S));

        TextView label = new TextView(this);
        label.setText("切回时 30 秒内免验证");
        label.setTextColor(Theme.TEXT_PRIMARY);
        label.setTextSize(Theme.SIZE_BODY);
        label.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
        row.addView(label);

        final Switch toggle = new Switch(this);
        toggle.setChecked(prefs.getBoolean(KEY_BG_GRACE, false));
        toggle.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton button, boolean checked) {
                prefs.edit().putBoolean(KEY_BG_GRACE, checked).apply();
                toast(checked
                        ? "30 秒内切回不需验证，超过则需重新验证"
                        : "每次切回都需要验证");
            }
        });
        row.addView(toggle);
        return row;
    }

    /** Fingerprint toggle for the settings tab. */
    private View buildBiometricRow() {
        LinearLayout row = cardColumn(LinearLayout.HORIZONTAL);
        row.setPadding(dp(Theme.PAD_CARD_H), dp(Theme.SPACE_S),
                dp(Theme.PAD_CARD_H), dp(Theme.SPACE_S));

        TextView label = new TextView(this);
        label.setText(BiometricKeyStore.isSupported()
                ? "指纹解锁" : "指纹解锁（此设备不支持）");
        label.setTextColor(Theme.TEXT_PRIMARY);
        label.setTextSize(Theme.SIZE_BODY);
        label.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
        row.addView(label);

        final Switch toggle = new Switch(this);
        toggle.setEnabled(BiometricKeyStore.isSupported());
        toggle.setChecked(BiometricKeyStore.hasWrappedKey(this));
        toggle.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton button, boolean checked) {
                if (!BiometricKeyStore.isSupported()) {
                    return;
                }
                if (checked) {
                    enrolBiometric();
                } else {
                    BiometricKeyStore.clear(MainActivity.this);
                    toast("指纹解锁已关闭");
                }
            }
        });
        row.addView(toggle);
        return row;
    }

    /**
     * Import, with the text box right here.
     *
     * It used to take a tap on a "paste" button to reveal a field, which made
     * saving a single password a five step detour. The field is editable, so it
     * can be typed into a line at a time or pasted into whole, and there is
     * still a button for filling it from the clipboard in one tap.
     */
    private void askImportLegacy() {
        final EditText input = textInput("每行一条：名称 → 密码 → 备注 → 标签");
        input.setMinLines(7);
        input.setMaxLines(11);
        input.setGravity(Gravity.TOP);
        input.setTextSize(Theme.SIZE_SMALL);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE);
        // Monospace, so tab separated columns line up while typing.
        input.setTypeface(android.graphics.Typeface.MONOSPACE);

        LinearLayout box = column();
        box.setPadding(dp(18), 0, dp(18), 0);

        TextView guide = new TextView(this);
        guide.setText("每行一条记录，直接输入或用「从剪贴板填入」。\n"
                + "Tab 或逗号分隔都行，Tab 最稳（密码含逗号也不会被切错）。\n"
                + "也可两行一组：第 1 行名称、第 2 行密码。加密备份的全文也认。");
        guide.setTextColor(Theme.TEXT_SECONDARY);
        guide.setTextSize(Theme.SIZE_TINY);
        guide.setLineSpacing(dp(3), 1f);
        guide.setPadding(0, 0, 0, dp(8));
        box.addView(guide);
        box.addView(input);

        LinearLayout quick = row();
        quick.setPadding(0, dp(8), 0, 0);
        quick.addView(weightedButton("从剪贴板填入", Theme.TEXT_ACCENT, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Animations.pressFeedback(v);
                String clip = clipboardText();
                if (clip == null || clip.trim().isEmpty()) {
                    toast("剪贴板是空的");
                    return;
                }
                input.setText(clip);
                input.setSelection(input.getText().length());
            }
        }));
        quick.addView(weightedButton("选择文件", Theme.TEXT_ACCENT, new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Animations.pressFeedback(v);
                pickBackupFile();
            }
        }));
        box.addView(quick);

        new AlertDialog.Builder(this)
                .setTitle("导入数据")
                .setView(box)
                .setPositiveButton("导入", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        String text = input.getText().toString();
                        if (text.trim().isEmpty()) {
                            toast("还没有填写内容");
                            return;
                        }
                        confirmImport(text, "手动输入");
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    /** Whatever the clipboard holds as text, or null. */
    private String clipboardText() {
        try {
            ClipboardManager clipboard =
                    (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (clipboard == null || !clipboard.hasPrimaryClip()) {
                return null;
            }
            android.content.ClipData clip = clipboard.getPrimaryClip();
            if (clip == null || clip.getItemCount() == 0) {
                return null;
            }
            CharSequence text = clip.getItemAt(0).coerceToText(this);
            return text == null ? null : text.toString();
        } catch (Throwable t) {
            return null;
        }
    }

    private void pickBackupFile() {
        try {
            FilePicker.show(this);
        } catch (Exception e) {
            toast("无法打开文件选择器：" + e.getMessage());
        }
    }

    /** Called from onActivityResult once the system picker returns a document. */
    private void readAndImport(String text, String displayName) {
        if (text == null) {
            toast("读取失败，换一个文件试试");
            return;
        }
        if (text.trim().isEmpty()) {
            toast("文件是空的");
            return;
        }
        confirmImport(text, displayName == null ? "所选文件" : displayName);
    }


    /**
     * Parse first, then tell the user what was found before writing anything.
     *
     * The old flow wrote straight to storage, so a wrong guess about the format
     * either silently imported garbage or reported a bare failure with no clue
     * about why. Showing the counts first makes a bad parse obvious.
     */
    private void confirmImport(String text, String sourceName) {
        LegacyReader.Result parsed = LegacyReader.parse(text);
        if (parsed.entries.isEmpty()) {
            new AlertDialog.Builder(this)
                    .setTitle("没有解析到记录")
                    .setMessage("来源：" + sourceName + "\n\n"
                            + parsed.describe() + "\n\n"
                            + "可能的原因：文件被截断、内容不是本应用的备份，"
                            + "或者复制时只复制了一部分。")
                    .setPositiveButton("知道了", null)
                    .show();
            return;
        }

        StringBuilder preview = new StringBuilder();
        preview.append("来源：").append(sourceName).append("\n\n");
        preview.append(parsed.describe()).append("\n\n");
        preview.append("前几条：\n");
        int shown = Math.min(5, parsed.entries.size());
        for (int i = 0; i < shown; i++) {
            Entry entry = parsed.entries.get(i);
            preview.append("  ").append(i + 1).append(". ")
                    .append(entry.displayTitle()).append("\n");
        }
        if (parsed.entries.size() > shown) {
            preview.append("  …还有 ").append(parsed.entries.size() - shown).append(" 条\n");
        }

        final LegacyReader.Result toImport = parsed;
        new AlertDialog.Builder(this)
                .setTitle("确认导入")
                .setMessage(preview.toString())
                .setPositiveButton("导入", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        commitImport(toImport);
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void commitImport(LegacyReader.Result parsed) {
        try {
            int added = Vault.addAllSkippingDuplicates(this, parsed.entries);
            int duplicates = parsed.entries.size() - added;
            toast("导入 " + added + " 条" + (duplicates > 0 ? "，跳过重复 " + duplicates : ""));
            showTab(1);
        } catch (Exception e) {
            toast("写入失败：" + e.getMessage());
        }
    }

    private void runLegacyImport(String text) {
        if (text == null || text.trim().isEmpty()) {
            toast("内容为空");
            return;
        }
        LegacyReader.Result parsed = LegacyReader.parse(text);
        if (parsed.entries.isEmpty()) {
            toast("没有解析到记录（" + parsed.describe() + "）");
            return;
        }
        try {
            int added = Vault.addAllSkippingDuplicates(this, parsed.entries);
            int skipped = parsed.entries.size() - added;
            toast("导入 " + added + " 条" + (skipped > 0 ? "，跳过重复 " + skipped : ""));
            showTab(1);
        } catch (Exception e) {
            toast("写入失败：" + e.getMessage());
        }
    }

    private void exportSealed() {
        try {
            beginExport(Vault.exportSealed(this), SEALED_EXPORT_NAME, true);
        } catch (Exception e) {
            toast("导出失败：" + e.getMessage());
        }
    }

    /**
     * Hands the payload to the system save dialog.
     *
     * The destination is chosen by the user instead of guessed at, which is the
     * only way to write somewhere they can actually find again without asking
     * for a storage permission.
     */
    private void beginExport(String text, String fileName, boolean sealed) {
        pendingExportText = text;
        pendingExportSealed = sealed;
        try {
            FileSaver.show(this, fileName, "text/plain");
        } catch (Exception e) {
            pendingExportText = null;
            toast("无法打开保存对话框：" + e.getMessage());
        }
    }

    /** Report the full path so the user can actually find the file again. */
    private void showExportDone(boolean safeToShare, String fileName) {
        String extra = safeToShare
                ? "这份文件本身是加密的，可以安全地放进网盘。"
                : "这份文件是明文的，用完请立即删除。";
        new AlertDialog.Builder(this)
                .setTitle(safeToShare ? "加密备份已保存" : "明文 CSV 已保存")
                .setMessage("文件：" + fileName + "\n\n" + extra)
                .setPositiveButton("知道了", null)
                .show();
    }

    private void askExportPlain() {
        new AlertDialog.Builder(this)
                .setTitle("导出明文？")
                .setMessage("明文 CSV 包含所有密码，任何能读到该文件的应用都能看到它们。\n\n"
                        + "只在需要迁移到其他密码管理器时使用，用完立即删除。")
                .setPositiveButton("我知道风险，导出", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        exportPlain();
                    }
                })
                .setNegativeButton("取消", null)
                .show();
    }

    private void exportPlain() {
        try {
            StringBuilder csv = new StringBuilder();
            csv.append("title,password,note,tag,updatedAt\n");
            for (Entry entry : Vault.entries()) {
                csv.append(csvField(entry.title)).append(',')
                        .append(csvField(entry.password)).append(',')
                        .append(csvField(entry.note)).append(',')
                        .append(csvField(entry.tag)).append(',')
                        .append(entry.updatedAt).append('\n');
            }
            beginExport(csv.toString(), PLAIN_EXPORT_NAME, false);
        } catch (Exception e) {
            toast("导出失败：" + e.getMessage());
        }
    }

    private String csvField(String value) {
        if (value == null) {
            return "";
        }
        if (value.contains(",") || value.contains("\"") || value.contains("\n")) {
            return "\"" + value.replace("\"", "\"\"") + "\"";
        }
        return value;
    }

    private void askRestoreBackup() {
        final EditText input = textInput("粘贴加密备份的全文");
        input.setMinLines(6);
        input.setGravity(Gravity.TOP);
        final EditText password = passwordInput("该备份的主密码");

        LinearLayout box = column();
        box.addView(input);
        box.addView(password);
        box.addView(hint("导入会覆盖当前数据库中的所有记录。"));

        new AlertDialog.Builder(this)
                .setTitle("恢复加密备份")
                .setCancelable(false)
                .setView(box)
                .setPositiveButton("恢复", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        char[] chars = password.getText().toString().toCharArray();
                        try {
                            int count = Vault.importSealed(MainActivity.this,
                                    input.getText().toString(), chars);
                            toast("已恢复 " + count + " 条记录");
                            showTab(1);
                        } catch (Exception e) {
                            toast("恢复失败：" + e.getMessage());
                            gate();
                        } finally {
                            com.cuiyi.passwordnotebook.crypto.KeyDerivation.wipe(chars);
                        }
                    }
                })
                .setNegativeButton("取消", new DialogInterface.OnClickListener() {
                    @Override
                    public void onClick(DialogInterface dialog, int which) {
                        gate();
                    }
                })
                .show();
    }

    // ---------------- small helpers ----------------

    /**
     * Builds a clipboard payload the system will not preview.
     *
     * Android 13 and later show the copied text in a system bubble. That bubble
     * is drawn by SystemUI, so the window level FLAG_SECURE on this activity does
     * not cover it: copying a password flashed it on screen in plain sight, and
     * a screenshot taken in that moment captured it. Marking the clip sensitive
     * makes the system show a neutral notice instead, and also keeps the value
     * out of clipboard history and cross device sync.
     *
     * On releases before API 33 the extra is ignored and the clipboard behaves as
     * it did before.
     */
    private ClipData sensitiveClip(String label, String value) {
        ClipData clip = ClipData.newPlainText(label, value);
        if (allowClipHistory()) {
            // The user asked for the password to travel. The system flag cannot
            // be split: it governs the preview bubble, clipboard history and
            // cross device sync together, so honouring this one request gives up
            // all three. The settings screen says so in as many words.
            return clip;
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            android.os.PersistableBundle extras = clip.getDescription().getExtras();
            if (extras != null) {
                extras.putBoolean(android.content.ClipDescription.EXTRA_IS_SENSITIVE, true);
            }
        }
        return clip;
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private LinearLayout row() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.HORIZONTAL);
        layout.setGravity(Gravity.CENTER_VERTICAL);
        return layout;
    }

    /**
     * Gives a stacked card the same breathing room its neighbours have.
     *
     * Used by the settings and generator cards, which are added straight to a
     * vertical container. Without it two adjacent cards each draw their own
     * rounded border with nothing between them and the pair reads as one thick
     * outline instead of two separate rows.
     */
    private void addSpaced(LinearLayout parent, View card) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(-1, -2);
        params.bottomMargin = dp(Theme.SPACE_BLOCK);
        card.setLayoutParams(params);
        parent.addView(card);
    }

    /**
     * Margin for a control that shares its row with others.
     *
     * Only the weight based buttons get a gap, and it is applied to the button
     * instead of the row. A container wide gutter would also separate label
     * pairs such as "字符数 16" that are meant to read as one line, and a
     * transparent spacer view would compete with the button's layout weight and
     * shrink every button in the row.
     */
    private LinearLayout.LayoutParams weightedParams() {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(0, -2, 1f);
        int gap = dp(Theme.SPACE_INLINE);
        params.setMargins(gap / 2, 0, gap / 2, 0);
        return params;
    }

    private TextView section(String text) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextColor(Theme.TEXT_SECONDARY);
        view.setTextSize(Theme.SIZE_BODY);
        view.setPadding(0, dp(18), 0, dp(8));
        return view;
    }

    /**
     * Section heading with the help icon on the same line.
     *
     * The help used to be a separate row under the heading, printing a one line
     * summary that the dialog then repeated in full. That made every field two
     * rows of text for no extra information, so the summary is gone and only the
     * icon remains, moved up beside the label where it reads as part of the
     * heading rather than as body copy.
     */
    private View sectionWithInfo(String title, String dialogTitle, String detail) {
        LinearLayout line = row();
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setPadding(0, dp(18), 0, dp(8));

        TextView label = new TextView(this);
        label.setText(title);
        label.setTextColor(Theme.TEXT_SECONDARY);
        label.setTextSize(Theme.SIZE_BODY);
        line.addView(label);

        line.addView(infoIcon(dialogTitle, detail));
        return line;
    }

    /** Section heading carrying an optional marker, e.g. for a field that may be left blank. */
    private View sectionWithInfoOptional(String title, String dialogTitle, String detail) {
        LinearLayout line = row();
        line.setGravity(Gravity.CENTER_VERTICAL);
        line.setPadding(0, dp(18), 0, dp(8));

        TextView label = new TextView(this);
        label.setText(title);
        label.setTextColor(Theme.TEXT_SECONDARY);
        label.setTextSize(Theme.SIZE_BODY);
        line.addView(label);

        TextView optional = new TextView(this);
        optional.setText("可选");
        optional.setTextColor(Theme.TEXT_MUTED);
        optional.setTextSize(Theme.SIZE_TINY);
        optional.setPadding(dp(8), dp(2), 0, 0);
        line.addView(optional);

        line.addView(infoIcon(dialogTitle, detail));
        return line;
    }

    private TextView hint(String text) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextColor(Theme.TEXT_SECONDARY);
        view.setTextSize(Theme.SIZE_SMALL);
        view.setLineSpacing(dp(4), 1f);
        view.setPadding(dp(4), dp(8), dp(4), dp(8));
        return view;
    }

    private View space(int heightDp) {
        Space space = new Space(this);
        space.setLayoutParams(new LinearLayout.LayoutParams(-1, dp(heightDp)));
        return space;
    }

    private TextView button(String text, int color) {
        TextView view = new TextView(this);
        view.setText(text);
        view.setTextColor(color);
        view.setTextSize(Theme.SIZE_BODY);
        view.setGravity(Gravity.CENTER);
        view.setPadding(dp(Theme.PAD_FIELD_H), dp(Theme.PAD_FIELD_V),
                dp(Theme.PAD_FIELD_H), dp(Theme.PAD_FIELD_V));
        view.setBackground(buttonBackground());
        view.setClickable(true);
        // A minimum height keeps short and long labels the same size, so a row
        // of buttons lines up instead of looking like stray boxes.
        view.setMinHeight(dp(44));
        if (style == Theme.STYLE_GLASS) {
            // Glass style: the button is a frosted pane at rest and turns
            // liquid while held. The driver reads the background at touch
            // time because some buttons (presetChip) swap their background
            // right after this factory returns.
            view.setOnTouchListener(LIQUID_TOUCH);
        }
        return view;
    }
    /**
     * Press driver for glass-style buttons.
     *
     * <p>Down: the pane melts into a liquid lens and the button squashes.
     * Up or cancel: the same fade plays backwards, and the squash springs
     * back with an overshoot. Returning false leaves the normal click
     * handling untouched.
     */
    private static final View.OnTouchListener LIQUID_TOUCH = new View.OnTouchListener() {
        @Override
        public boolean onTouch(View v, MotionEvent event) {
            android.graphics.drawable.Drawable background = v.getBackground();
            if (!(background instanceof GlassDrawable)) {
                return false;
            }
            GlassDrawable glass = (GlassDrawable) background;
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    glass.press(event.getX(), event.getY());
                    v.animate().cancel();
                    v.animate()
                            .scaleX(Theme.LIQUID_PRESS_SCALE)
                            .scaleY(Theme.LIQUID_PRESS_SCALE)
                            .setDuration(Theme.LIQUID_IN_MS)
                            .setInterpolator(new DecelerateInterpolator())
                            .start();
                    break;
                case MotionEvent.ACTION_UP:
                case MotionEvent.ACTION_CANCEL:
                    glass.release();
                    v.animate().cancel();
                    v.animate()
                            .scaleX(1f)
                            .scaleY(1f)
                            .setDuration(Theme.LIQUID_OUT_MS)
                            .setInterpolator(new OvershootInterpolator(1.6f))
                            .start();
                    break;
                default:
                    break;
            }
            return false;
        }
    };
    /** Same button, but sized to share a row equally. */
    private TextView weightedButton(String text, int color, View.OnClickListener listener) {
        TextView view = button(text, color);
        view.setLayoutParams(weightedParams());
        view.setOnClickListener(listener);
        return view;
    }

    /** Same button, spanning the full width. */
    private TextView fullButton(String text, int color, View.OnClickListener listener) {
        TextView view = button(text, color);
        view.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
        view.setOnClickListener(listener);
        return view;
    }

    /**
     * The single liquid focal control of a screen.
     *
     * Only the primary action of a screen may use it (unlock, regenerate).
     * Browsing and settings screens have no primary action and therefore no
     * liquid element at all; keeping the lens unique is what keeps it a focal
     * point and keeps the shader cost to one small pane.
     */
    private TextView primaryButton(String text, int color, View.OnClickListener listener) {
        TextView view = button(text, color);
        if (style == Theme.STYLE_GLASS) {
            view.setBackground(buttonBackground(true));
        }
        view.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
        view.setOnClickListener(listener);
        return view;
    }

    private EditText textInput(String hintText) {
        EditText field = new EditText(this);
        field.setHint(hintText);
        field.setTextColor(Theme.TEXT_PRIMARY);
        field.setHintTextColor(Theme.TEXT_SECONDARY);
        field.setTextSize(Theme.SIZE_BODY);
        field.setBackground(glassField());
        field.setPadding(dp(Theme.PAD_FIELD_H), dp(Theme.PAD_FIELD_V),
                dp(Theme.PAD_FIELD_H), dp(Theme.PAD_FIELD_V));
        field.setLayoutParams(new LinearLayout.LayoutParams(-1, -2));
        return field;
    }

    private EditText passwordInput(String hintText) {
        EditText field = textInput(hintText);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD);
        return field;
    }

    private Switch addSwitch(LinearLayout parent, String label, final String prefKey,
                             boolean defaultValue) {
        LinearLayout row = row();
        TextView caption = new TextView(this);
        caption.setText(label);
        caption.setTextColor(Theme.TEXT_PRIMARY);
        caption.setTextSize(Theme.SIZE_BODY);
        caption.setLayoutParams(new LinearLayout.LayoutParams(0, -2, 1f));
        row.addView(caption);

        final Switch toggle = new Switch(this);
        toggle.setChecked(prefs.getBoolean(prefKey, defaultValue));
        toggle.setOnCheckedChangeListener(new CompoundButton.OnCheckedChangeListener() {
            @Override
            public void onCheckedChanged(CompoundButton button, boolean checked) {
                prefs.edit().putBoolean(prefKey, checked).apply();
                // Presets drive several switches in one tap; while that is in
                // progress each notification must stay silent or the page would
                // derive once per switch instead of once per tap.
                if (suppressCharsetRegenerate) {
                    return;
                }
                updateCharsetHint();
                regenerate();
            }
        });
        row.addView(toggle);
        parent.addView(row);
        return toggle;
    }

    /**
     * How often the backdrop still is rebuilt.
     *
     * <p>The glass style has no rain any more: the aurora field drifts over a
     * dozen seconds, so four refreshes a second is already more than the eye
     * can tell apart, and every refresh forces every pane on screen to repaint.
     * The old 130 ms came from the rain, where the glyphs moved fast enough to
     * make the cadence visible.
     */
    private static final long CAPTURE_RETRY_MS = 80L;
    private int backdropRetries;

    /**
     * A card container in the current style.
     *
     * Everything that builds a card goes through here, so switching style moves
     * a single decision rather than a dozen call sites.
     */
    private LinearLayout cardColumn(int orientation) {
        boolean horizontal = orientation == LinearLayout.HORIZONTAL;
        if (style == Theme.STYLE_GLASS) {
            GlassCard glass = new GlassCard(this, Theme.cornerCard());
            glass.setOrientation(orientation);
            if (horizontal) {
                glass.setGravity(Gravity.CENTER_VERTICAL);
            }
            return glass;
        }
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(orientation);
        if (horizontal) {
            layout.setGravity(Gravity.CENTER_VERTICAL);
        }
        layout.setBackground(styleCardBackground());
        return layout;
    }

    /** Flat panel used by the non-glass styles and by the password box. */
    private GradientDrawable styleCardBackground() {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.RECTANGLE);
        drawable.setCornerRadius(dp(Theme.cornerCard()));
        drawable.setColor(style == Theme.STYLE_MINIMAL
                ? Theme.SURFACE_MINIMAL : Theme.SURFACE);
        drawable.setStroke(dp(Theme.strokeWidth()), Theme.SURFACE_STROKE);
        return drawable;
    }

    /**
     * Applies whatever the style needs beyond the view tree itself.
     *
     * Called on resume and whenever the style changes. The rain is hidden in
     * the minimal style, and the backdrop capture only runs while glass is
     * selected, so the other two styles pay nothing for it.
     */
    private void applyStyle() {
        // Exactly one backdrop per style, never two: the capture would
        // otherwise stack them and the glass would show the wrong colours.
        if (rain != null) {
            // The rain belongs to the cyber style only now. It was dropped from
            // the glass style: glyphs redrawn every frame were the single most
            // expensive layer on the glass screen, and the aurora field alone
            // already gives the panes something to transmit.
            boolean showRain = style == Theme.STYLE_CYBER;
            rain.setVisibility(showRain ? View.VISIBLE : View.GONE);
            rain.setAlpha(1f);
            if (showRain) {
                rain.resume();
            } else {
                rain.pause();
            }
        }
        if (scrimLayer != null) {
            // The scrim only exists to pull down the contrast of the rain; the
            // aurora is already low contrast and does not want dimming.
            scrimLayer.setVisibility(style == Theme.STYLE_GLASS ? View.GONE : View.VISIBLE);
        }
        updateStyleProbe();
        GlassPainter.resetShader();
        if (style == Theme.STYLE_GLASS) {
            startBackdropCapture();
        } else {
            stopBackdropCapture();
            Backdrop.release();
        }
        // The probe has to keep ticking in the other styles too, which is
        // where the missing rain is being reported.
        probeHandler.removeCallbacks(probeTick);
        probeHandler.post(probeTick);
    }

    private void startBackdropCapture() {
        if (capturingBackdrop || rootLayout == null) {
            return;
        }
        capturingBackdrop = true;
        backdropRetries = 0;
        backdropHandler.post(backdropRefresh);
    }

    private void stopBackdropCapture() {
        capturingBackdrop = false;
        backdropHandler.removeCallbacks(backdropRefresh);
    }

    /**
     * Captures the backdrop the glass panes sample.
     *
     * Only on demand: when the style is applied, when the window size changes
     * and when the app comes back to the foreground. The aurora is frozen, so
     * a periodic recapture would only burn battery and redraw every pane five
     * times a second for an identical image.
     */
    private final Runnable backdropRefresh = new Runnable() {
        @Override
        public void run() {
            if (!capturingBackdrop) {
                return;
            }
            if (refreshBackdrop()) {
                capturingBackdrop = false;
                return;
            }
            // Layout may not have happened yet on the first frame.
            backdropRetries++;
            if (backdropRetries <= 20) {
                backdropHandler.postDelayed(this, CAPTURE_RETRY_MS);
            }
        }
    };

    /**
     * Writes the running state of the backdrop layers into the settings page.
     *
     * Eight rounds of glass work went wrong partly because the only way to see
     * what was happening was a screenshot, which cannot show why a layer is
     * empty. This prints the numbers instead.
     */
    private void updateStyleProbe() {
        if (styleProbe == null) {
            return;
        }
        String rainState = rain == null
                ? "null"
                : (rain.getVisibility() == View.VISIBLE ? "VIS" : "GONE")
                        + " " + rain.getWidth() + "x" + rain.getHeight();
        android.graphics.Bitmap backdrop = Backdrop.blurred();
        String backdropState = backdrop == null
                ? "none"
                : backdrop.getWidth() + "x" + backdrop.getHeight();
        styleProbe.setText("style=" + style
                + "  rain=" + rainState
                + "  alpha=" + (rain == null ? "-" : String.valueOf(rain.getAlpha()))
                + "  backdrop=" + backdropState
                + "  capturing=" + capturingBackdrop
                + "  panes=" + GlassCard.liveCount()
                + "  repaints=" + GlassCard.repaintCount()
                + "  glassOK=" + GlassPainter.paintedCount()
                + "  glassMiss=" + GlassPainter.missedCount()
                + "  sdk=" + Build.VERSION.SDK_INT);
    }

    private boolean refreshBackdrop() {
        // The glass style no longer draws the rain, so the root layout is the
        // panel that has real geometry to measure.
        View sizeSource = rootLayout != null ? rootLayout : rain;
        if (sizeSource == null || sizeSource.getWidth() <= 0 || sizeSource.getHeight() <= 0) {
            return false;
        }
        AuroraBackdrop field = style == Theme.STYLE_GLASS ? aurora : null;
        // Two snapshots per refresh: a sharp one for the liquid lens and a low
        // resolution one that bilinear filtering turns into frosted glass.
        Backdrop.setSoftnessLevel(glassBlurIndex);
        if (Backdrop.capture(sizeSource, rain, field, scrimLayer, Theme.BG_DEEP)) {
            // The panes have to be invalidated one by one. Invalidating their
            // parent is not enough: an unchanged display list is reused and
            // onDraw never runs again.
            GlassCard.invalidateAll();
            return true;
        }
        return false;
    }
    /** Style picker: one chip per look. */
    private View buildStyleRow() {
        LinearLayout card = cardColumn(LinearLayout.VERTICAL);
        card.setPadding(dp(Theme.PAD_CARD_H), dp(Theme.SPACE_S),
                dp(Theme.PAD_CARD_H), dp(Theme.SPACE_S));

        TextView label = new TextView(this);
        label.setText("界面风格");
        label.setTextColor(Theme.TEXT_PRIMARY);
        label.setTextSize(Theme.SIZE_BODY);
        card.addView(label);

        final TextView note = new TextView(this);
        note.setTextSize(Theme.SIZE_TINY);
        note.setPadding(0, dp(6), 0, 0);
        note.setLineSpacing(dp(3), 1f);
        note.setTextColor(Theme.TEXT_MUTED);
        note.setText(styleDescription());
        card.addView(note);

        LinearLayout chips = row();
        chips.setPadding(0, dp(8), 0, 0);
        chips.addView(styleChip("赛博朋克", Theme.STYLE_CYBER, note));
        chips.addView(styleChip("简约", Theme.STYLE_MINIMAL, note));
        chips.addView(styleChip("玻璃拟态", Theme.STYLE_GLASS, note));
        card.addView(chips);
        return card;
    }

    private String styleDescription() {
        if (style == Theme.STYLE_MINIMAL) {
            return "关闭动画，纯色面板。最清晰、最省电。";
        }
        if (style == Theme.STYLE_GLASS) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
                return "本机系统不支持着色器折射，效果会退化为半透明面板。";
            }
            return "卡片是磨砂玻璃，按钮是液态镜头，边缘会折射背后的极光。"
                    + "开销最大，若卡顿可换回前两种。";
        }
        return "雨中霓虹，半透明面板。";
    }

    private TextView styleChip(String label, final int index, final TextView note) {
        final TextView chip = button(label, Theme.TEXT_ACCENT);
        chip.setBackground(buttonBackground(false));
        chip.setTextSize(Theme.SIZE_TINY);
        chip.setPadding(dp(Theme.SPACE_S), dp(Theme.SPACE_S),
                dp(Theme.SPACE_S), dp(Theme.SPACE_S));
        chip.setMinHeight(dp(34));
        chip.setLayoutParams(weightedParams());
        chip.setTextColor(index == style ? Theme.TEXT_ACCENT : Theme.TEXT_MUTED);
        chip.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                Animations.pressFeedback(v);
                if (index == style) {
                    return;
                }
                style = index;
                prefs.edit().putInt(KEY_STYLE, index).apply();
                Theme.useStyle(style, systemNight());
                applyStyle();
                showTab(activeTab);
            }
        });
        return chip;
    }
    private GradientDrawable glassCard() {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(Theme.SURFACE);
        drawable.setCornerRadius(dp(Theme.cornerCard()));
        drawable.setStroke(dp(Theme.strokeWidth()), Theme.SURFACE_STROKE);
        return drawable;
    }

    /**
     * Background for a button.
     *
     * In the glass style a button is a pane like any other, which is why this
     * returns the drawable interface rather than a gradient.
     */
    private android.graphics.drawable.Drawable buttonBackground() {
        return buttonBackground(false);
    }

    /**
     * @param liquid true for a clear lens (main actions), false for the
     *               frosted grade that matches the cards (chips and tags).
     */
    private android.graphics.drawable.Drawable buttonBackground(boolean liquid) {
        if (style == Theme.STYLE_GLASS) {
            return new GlassDrawable(getResources().getDisplayMetrics().density,
                    Theme.cornerCard(), liquid);
        }
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.RECTANGLE);
        drawable.setCornerRadius(dp(Theme.cornerCard()));
        drawable.setColor(style == Theme.STYLE_MINIMAL
                ? Theme.BUTTON_BG_MINIMAL : Theme.BUTTON_BG);
        drawable.setStroke(dp(Theme.strokeWidth()), Theme.SURFACE_STROKE);
        return drawable;
    }

    private GradientDrawable glassField() {
        return wellBackground(Theme.cornerField());
    }

    /** Recessed well: inputs and the password display sit below the surface. */
    private GradientDrawable wellBackground(int radiusDp) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setShape(GradientDrawable.RECTANGLE);
        drawable.setColor(Theme.FIELD);
        drawable.setCornerRadius(dp(radiusDp));
        if (style == Theme.STYLE_GLASS) {
            drawable.setStroke(Math.max(1, dp(1)), Theme.WELL_STROKE);
        } else {
            drawable.setStroke(dp(Theme.strokeWidth()), Theme.SURFACE_STROKE);
        }
        return drawable;
    }

    private String formatTime(long millis) {
        java.text.SimpleDateFormat format =
                new java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault());
        return format.format(new java.util.Date(millis));
    }

    private int dp(int value) {
        return Theme.dp(this, value);
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    /** Adapter so simple watchers do not need to implement all three methods. */
    private abstract static class SimpleWatcher implements TextWatcher {
        public abstract void onChanged();

        @Override
        public void beforeTextChanged(CharSequence s, int start, int count, int after) {
        }

        @Override
        public void onTextChanged(CharSequence s, int start, int before, int count) {
        }

        @Override
        public void afterTextChanged(Editable s) {
            onChanged();
        }
    }
}
