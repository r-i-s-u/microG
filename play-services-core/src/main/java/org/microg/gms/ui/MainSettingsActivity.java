package org.microg.gms.ui;

import android.content.Intent;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.PowerManager;
import android.provider.Settings;
import android.view.View;
import android.view.ViewTreeObserver;

import androidx.annotation.Nullable;
import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.widget.Toolbar;
import androidx.fragment.app.Fragment;
import androidx.navigation.NavBackStackEntry;
import androidx.navigation.NavController;
import androidx.navigation.fragment.NavHostFragment;
import androidx.navigation.ui.AppBarConfiguration;
import androidx.navigation.ui.NavigationUI;
import androidx.transition.TransitionManager;

import com.google.android.gms.R;
import com.google.android.material.appbar.CollapsingToolbarLayout;

import org.microg.gms.common.Constants;
import org.microg.gms.ui.settings.SettingsProvider;
import org.microg.tools.ui.FrostedDrawable;
import org.microg.tools.ui.WindowInsetsHelper;

import java.util.Objects;

import static org.microg.gms.ui.UtilsKt.buildAlertDialog;
import static org.microg.gms.ui.settings.SettingsProviderKt.getAllSettingsProviders;

public class MainSettingsActivity extends AppCompatActivity {
    private AppBarConfiguration appBarConfiguration;
    private boolean batteryOptimizationPromptShown;
    // The title on show, and the one waiting for its page to come in
    private CharSequence shownTitle;
    private CharSequence pendingTitle;
    private String pendingTitleEntry;

    private static final String FIRST_RUN_MASTER = "org.microg.gms_firstRun";
    private static final String FIRST_RUN_PREF = "as_run";
    private static final long TITLE_MAX_DELAY_MS = 500;

    private void showTitle(CollapsingToolbarLayout toolbarLayout, CharSequence title) {
        pendingTitle = null;
        pendingTitleEntry = null;
        shownTitle = title;
        toolbarLayout.setTitle(title);
        // A new title is only redrawn, not laid out: one that takes two lines was drawn at the old
        // height for a frame or two before the app bar grew for it. Lay it out right away.
        toolbarLayout.requestLayout();
    }

    private Fragment getNavHost() {
        return Objects.requireNonNull(getSupportFragmentManager().findFragmentById(R.id.navhost), "No navigation host");
    }

    private NavController getNavController() {
        return ((NavHostFragment) getNavHost()).getNavController();
    }

    private void showDialogIfNeeded() {
        SharedPreferences prefs = getSharedPreferences(FIRST_RUN_MASTER, MODE_PRIVATE);
        // The limited services build only (its package name is set per build flavor)
        if (Constants.USER_MICROG_PACKAGE_NAME.equals(getPackageName()) &&
                prefs.getBoolean(FIRST_RUN_PREF, true)) {
            buildAlertDialog(this)
                    .setMessage(R.string.limited_services_dialog_information)
                    .setTitle(R.string.limited_services_app_name)
                    .setPositiveButton(R.string.limited_services_dialog_information_ack, (dialog, id) ->
                            prefs.edit().putBoolean(FIRST_RUN_PREF, false).apply())
                    .create()
                    .show();
        }
    }

    @Override
    protected void onCreate(@Nullable Bundle savedInstanceState) {
        WindowInsetsHelper.enableEdgeToEdge(this);
        super.onCreate(savedInstanceState);

        Intent intent = getIntent();
        for (SettingsProvider settingsProvider : getAllSettingsProviders(this)) {
            settingsProvider.preProcessSettingsIntent(intent);
        }

        setContentView(R.layout.settings_root_activity);

        Toolbar toolbar = findViewById(R.id.toolbar);
        CollapsingToolbarLayout toolbarLayout = findViewById(R.id.collapsing_toolbar);
        setSupportActionBar(toolbar);

        // Edge-to-edge: the app bar takes the status bar inset, the scrolling content and
        // the FAB take the navigation bar / IME inset.
        WindowInsetsHelper.applySettingsInsets(findViewById(R.id.root_layout),
                findViewById(R.id.nested_scroll_view), findViewById(R.id.preference_fab));

        FrostedDrawable.applyAppBar(findViewById(R.id.app_bar), findViewById(R.id.nested_scroll_view));
        FrostedDrawable.applyFab(findViewById(R.id.preference_fab), findViewById(R.id.nested_scroll_view));

        for (SettingsProvider settingsProvider : getAllSettingsProviders(this)) {
            settingsProvider.extendNavigation(getNavController());
        }

        appBarConfiguration = new AppBarConfiguration.Builder(getNavController().getGraph()).build();
        NavigationUI.setupWithNavController(toolbarLayout, toolbar, getNavController(), appBarConfiguration);
        // On the way back to the main page NavigationUI fades the up arrow out through a delayed
        // transition on the toolbar, which runs for almost a second and holds the toolbar's layout
        // meanwhile: a page opened within it got its arrow drifting below the title and its menu
        // late. The arrow goes at once instead, as the title does. Added after NavigationUI's
        // listener, this one runs after it, before the transition starts.
        // The title itself changes as its page comes in, not when the page is asked for: a page
        // holding its entrance until its list is in (See all) had its title up well before it.
        getNavController().addOnDestinationChangedListener((controller, destination, arguments) -> {
            TransitionManager.endTransitions(toolbar);
            CharSequence title = toolbarLayout.getTitle();
            NavBackStackEntry entry = controller.getCurrentBackStackEntry();
            if (shownTitle == null || entry == null) {
                showTitle(toolbarLayout, title);
                return;
            }
            toolbarLayout.setTitle(shownTitle);
            pendingTitle = title;
            String entryId = entry.getId();
            pendingTitleEntry = entryId;
            // A page's fragment is tagged with its back stack entry, and its view is kept fully
            // transparent until it is let in, its entrance starting with that frame
            Fragment navHost = getNavHost();
            View container = navHost.getView();
            if (container == null) {
                showTitle(toolbarLayout, title);
                return;
            }
            container.getViewTreeObserver().addOnPreDrawListener(new ViewTreeObserver.OnPreDrawListener() {
                @Override
                public boolean onPreDraw() {
                    if (!entryId.equals(pendingTitleEntry)) {
                        container.getViewTreeObserver().removeOnPreDrawListener(this);
                        return true;
                    }
                    Fragment page = navHost.getChildFragmentManager().findFragmentByTag(entryId);
                    View view = page != null ? page.getView() : null;
                    if (view == null || view.getParent() == null || view.getAlpha() == 0f) return true;
                    container.getViewTreeObserver().removeOnPreDrawListener(this);
                    showTitle(toolbarLayout, pendingTitle);
                    // Drawn again once the title is laid out, so that both show in one frame
                    return false;
                }
            });
            // Never held for long, whatever becomes of the page
            toolbar.postDelayed(() -> {
                if (entryId.equals(pendingTitleEntry)) showTitle(toolbarLayout, pendingTitle);
            }, TITLE_MAX_DELAY_MS);
        });

        // Each page opens at the top with its large title expanded and gets its scroll position
        // back when returned to, without the page being left jumping during the transition.
        getNavController().addOnDestinationChangedListener(new PageScrollKeeper(
                findViewById(R.id.nested_scroll_view), findViewById(R.id.app_bar), getNavHost()));

        showDialogIfNeeded();
        LauncherEntries.sync(this);
        if (savedInstanceState == null) {
            LegacyMicroGDialog.showIfNeeded(this, () -> {});
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        requestBatteryOptimizationExemption();
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        batteryOptimizationPromptShown = false;
        requestBatteryOptimizationExemption();
    }

    private void requestBatteryOptimizationExemption() {
        if (batteryOptimizationPromptShown) return;
        batteryOptimizationPromptShown = true;
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.M) return;
        PowerManager powerManager = (PowerManager) getSystemService(POWER_SERVICE);
        if (powerManager == null || powerManager.isIgnoringBatteryOptimizations(getPackageName())) return;

        Intent intent = new Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                .setData(Uri.parse("package:" + getPackageName()));
        if (intent.resolveActivity(getPackageManager()) != null) {
            startActivity(intent);
        }
    }

    @Override
    public boolean onSupportNavigateUp() {
        return NavigationUI.navigateUp(getNavController(), appBarConfiguration) || super.onSupportNavigateUp();
    }
}
