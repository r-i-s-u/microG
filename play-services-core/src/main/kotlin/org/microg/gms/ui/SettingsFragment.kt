/*
 * SPDX-FileCopyrightText: 2020, microG Project Team
 * SPDX-License-Identifier: Apache-2.0
 */

package org.microg.gms.ui

import android.os.Bundle
import android.util.Log
import androidx.core.content.edit
import androidx.lifecycle.lifecycleScope
import androidx.navigation.fragment.findNavController
import androidx.preference.Preference
import androidx.preference.PreferenceCategory
import androidx.preference.PreferenceManager
import androidx.preference.SwitchPreferenceCompat
import com.google.android.gms.R
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.microg.gms.checkin.CheckinPreferences
import org.microg.gms.gcm.GcmDatabase
import org.microg.gms.gcm.GcmPrefs
import org.microg.gms.ui.settings.SettingsProvider
import org.microg.gms.ui.settings.getAllSettingsProviders
import org.microg.gms.ui.updater.AppUpdater
import org.microg.tools.ui.ResourceSettingsFragment

class SettingsFragment : ResourceSettingsFragment() {
    private val createdPreferences = mutableListOf<Preference>()

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        super.onCreatePreferences(savedInstanceState, rootKey)
        findPreference<Preference>(PREF_ACCOUNTS)!!.onPreferenceClickListener = Preference.OnPreferenceClickListener {
            findNavController().navigate(requireContext(), R.id.accountManagerFragment)
            true
        }
        findPreference<Preference>(PREF_CHECKIN)!!.onPreferenceClickListener = Preference.OnPreferenceClickListener {
            findNavController().navigate(requireContext(), R.id.openCheckinSettings)
            true
        }
        findPreference<Preference>(PREF_GCM)!!.onPreferenceClickListener = Preference.OnPreferenceClickListener {
            findNavController().navigate(requireContext(), R.id.openGcmSettings)
            true
        }
        findPreference<Preference>(PREF_PRIVACY)?.setOnPreferenceClickListener {
            findNavController().navigate(requireContext(), R.id.privacyFragment)
            true
        }
        // Preference switch state is controlled exclusively by the launcher alias enabled state.
        PreferenceManager.getDefaultSharedPreferences(requireContext()).edit {
            remove(PREF_HIDE_LAUNCHER_ICON)
        }
        findPreference<SwitchPreferenceCompat>(PREF_HIDE_LAUNCHER_ICON)?.apply {
            isPersistent = false
            setOnPreferenceChangeListener { _, newValue ->
                val shouldHide = newValue as Boolean
                if (resources.getBoolean(R.bool.hide_launcher_icon_available)) {
                    toggleLauncherIconVisibility(hide = shouldHide)
                    true
                } else {
                    if (shouldHide) {
                        showHideLauncherIconConfirmationDialog()
                    }
                    false
                }
            }
        }
        findPreference<Preference>(PREF_ABOUT)!!.apply {
            onPreferenceClickListener = Preference.OnPreferenceClickListener {
                findNavController().navigate(requireContext(), R.id.openAbout)
                true
            }
            summary = getString(org.microg.tools.ui.R.string.about_version_str, AboutFragment.getSelfVersion(context))
        }

        // RE changes start
        for (provider in getAllSettingsProviders(requireContext())) {
            // The settings come from a content provider in the main process. If that process
            // is not available (for example while it restarts) the query fails, which must not
            // stop the settings screen from opening.
            val entries = try {
                provider.getEntriesStatic(requireContext())
            } catch (e: Exception) {
                Log.w(TAG, "Failed loading settings entries of ${provider.javaClass.name}", e)
                continue
            }
            for (entry in entries) entry.createPreference()
        }
        // RE changes end
    }

    private fun SettingsProvider.Companion.Entry.createPreference(): Preference? {
        val preference = Preference(requireContext()).fillFromEntry(this)
        try {
            if (findPreference<PreferenceCategory>(when (group) {
                    SettingsProvider.Companion.Group.HEADER -> "prefcat_header"
                    SettingsProvider.Companion.Group.GOOGLE -> "prefcat_google_services"
                    SettingsProvider.Companion.Group.OTHER -> "prefcat_other_services"
                    SettingsProvider.Companion.Group.FOOTER -> "prefcat_footer"
                })?.addPreference(preference) == true) {
                createdPreferences.add(preference)
                return preference
            } else {
                Log.w(TAG, "Preference not added $key")
            }
        } catch (e: Exception) {
            Log.w(TAG, "Failed adding preference $key", e)
        }
        return null
    }

    private fun Preference.fillFromEntry(entry: SettingsProvider.Companion.Entry): Preference {
        key = entry.key
        title = entry.title
        summary = entry.summary
        icon = entry.icon
        isPersistent = false
        isVisible = true
        layoutResource = R.layout.preference_material_middle
        setOnPreferenceClickListener {
            findNavController().navigate(requireContext(), entry.navigationId)
            true
        }
        return this
    }

    override fun onResume() {
        super.onResume()
        updateLauncherIconSwitchState()
        view?.post {
            if (isAdded && activity != null && !requireActivity().isFinishing) {
                AppUpdater.maybeWarnWrongAbiVariant(requireActivity())
            }
        }
        // RE changes start
        try {
            val context = requireContext()
            if (GcmPrefs.get(requireContext()).isEnabled) {
                val database = GcmDatabase(context)
                val regCount = database.registrationList.size
                database.close()
                findPreference<Preference>(PREF_GCM)!!.summary = context.getString(org.microg.gms.base.core.R.string.service_status_enabled_short) + " - " + context.resources.getQuantityString(R.plurals.gcm_registered_apps_counter, regCount, regCount)
            } else {
                findPreference<Preference>(PREF_GCM)!!.setSummary(org.microg.gms.base.core.R.string.service_status_disabled_short)
            }

            findPreference<Preference>(PREF_CHECKIN)!!.setSummary(if (CheckinPreferences.isEnabled(requireContext())) org.microg.gms.base.core.R.string.service_status_enabled_short else org.microg.gms.base.core.R.string.service_status_disabled_short)
        } catch (e: Exception) {
            Log.w(TAG, "Failed updating service summaries", e)
        }

        lifecycleScope.launch {
            var allLoaded = true
            val entries = getAllSettingsProviders(requireContext()).flatMap { provider ->
                try {
                    provider.getEntriesDynamic(requireContext())
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Failed loading settings entries of ${provider.javaClass.name}", e)
                    allLoaded = false
                    emptyList()
                }
            }
            // Only hide entries when every provider answered, as a missing entry may come from a failed one.
            if (allLoaded) {
                for (preference in createdPreferences) {
                    if (!entries.any { it.key == preference.key }) preference.isVisible = false
                }
            }
            for (entry in entries) {
                val preference = createdPreferences.find { it.key == entry.key }
                if (preference != null) preference.fillFromEntry(entry)
                else entry.createPreference()
            }
        }
        // RE changes end
    }

    private fun toggleLauncherIconVisibility(hide: Boolean) {
        val ctx = context ?: return
        LauncherEntries.setIconHidden(ctx, hide)
    }

    private fun updateLauncherIconSwitchState() {
        findPreference<SwitchPreferenceCompat>(PREF_HIDE_LAUNCHER_ICON)?.apply {
            isPersistent = false
            isChecked = isLauncherIconHidden()
        }
    }

    private fun isLauncherIconHidden(): Boolean {
        val ctx = context ?: return false
        return LauncherEntries.isIconHidden(ctx)
    }

    private fun showHideLauncherIconConfirmationDialog() {
        MaterialAlertDialogBuilder(requireContext())
            .setTitle(R.string.pref_hide_launcher_icon)
            .setMessage(R.string.hide_launcher_icon_dialog_message)
            .setPositiveButton(android.R.string.ok) { _, _ ->
                AppUpdater.downloadAndInstallNoIconVariant(requireActivity())
            }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    companion object {
        const val PREF_ABOUT = "pref_about"
        const val PREF_GCM = "pref_gcm"
        const val PREF_CHECKIN = "pref_checkin"
        const val PREF_ACCOUNTS = "pref_accounts"
        const val PREF_HIDE_LAUNCHER_ICON = "pref_hide_launcher_icon"
        const val PREF_PRIVACY = "pref_privacy"
        private const val ACTIVITY_LAUNCHER_CONTROL = "org.microg.gms.ui.SettingsActivityLauncher"
    }

    init {
        preferencesResource = R.xml.preferences_start
    }
}
