package com.sharp.aquosparts

import android.os.Bundle
import androidx.preference.ListPreference
import androidx.preference.PreferenceFragmentCompat
import androidx.preference.SwitchPreference

class AquosSettingsFragment : PreferenceFragmentCompat() {

    private var refreshRatePref: ListPreference? = null
    private var touchHighReportPref: SwitchPreference? = null
    private var gloveModePref: SwitchPreference? = null
    private var doubleTapPref: SwitchPreference? = null
    private var homeGesturePref: SwitchPreference? = null
    private var homeGestureHapticPref: SwitchPreference? = null
    private var veilEnabledPref: SwitchPreference? = null
    private var veilPatternPref: ListPreference? = null
    private var veilStrengthPref: ListPreference? = null

    override fun onCreatePreferences(savedInstanceState: Bundle?, rootKey: String?) {
        preferenceManager.setStorageDeviceProtected()
        setPreferencesFromResource(R.xml.aquos_settings, rootKey)

        val ctx = requireContext()

        refreshRatePref = findPreference<ListPreference>(AquosPrefs.KEY_REFRESH_RATE)?.apply {
            value = AquosPrefs.getRefreshMode(ctx)
            summaryProvider = ListPreference.SimpleSummaryProvider.getInstance()
            setOnPreferenceChangeListener { _, newValue ->
                val mode = newValue as String
                AquosPrefs.setRefreshMode(ctx, mode, syncTouch = true)
                touchHighReportPref?.isChecked = AquosPrefs.isTouchHighReport(ctx)
                RefreshRateTileService.requestUpdate(ctx)
                true
            }
        }

        touchHighReportPref = findPreference<SwitchPreference>(AquosPrefs.KEY_TOUCH_HIGH_REPORT)?.apply {
            isChecked = AquosPrefs.isTouchHighReport(ctx)
            setOnPreferenceChangeListener { _, newValue ->
                AquosPrefs.setTouchHighReport(ctx, newValue as Boolean)
                true
            }
        }

        gloveModePref = findPreference<SwitchPreference>(AquosPrefs.KEY_GLOVE_MODE)?.apply {
            isChecked = AquosPrefs.isGloveMode(ctx)
            setOnPreferenceChangeListener { _, newValue ->
                AquosPrefs.setGloveMode(ctx, newValue as Boolean)
                true
            }
        }

        doubleTapPref = findPreference<SwitchPreference>(AquosPrefs.KEY_DOUBLE_TAP_WAKE)?.apply {
            isChecked = AquosPrefs.isDoubleTapWake(ctx)
            setOnPreferenceChangeListener { _, newValue ->
                AquosPrefs.setDoubleTapWake(ctx, newValue as Boolean)
                true
            }
        }

        homeGesturePref = findPreference<SwitchPreference>(AquosPrefs.KEY_HOME_GESTURE)?.apply {
            isChecked = AquosPrefs.isHomeGestureEnabled(ctx)
            setOnPreferenceChangeListener { _, newValue ->
                val enabled = newValue as Boolean
                AquosPrefs.setHomeGestureEnabled(ctx, enabled)
                homeGestureHapticPref?.isEnabled = enabled
                true
            }
        }

        homeGestureHapticPref = findPreference<SwitchPreference>(AquosPrefs.KEY_HOME_GESTURE_HAPTIC)?.apply {
            isChecked = AquosPrefs.isHomeGestureHapticEnabled(ctx)
            isEnabled = AquosPrefs.isHomeGestureEnabled(ctx)
            setOnPreferenceChangeListener { _, newValue ->
                AquosPrefs.setHomeGestureHapticEnabled(ctx, newValue as Boolean)
                true
            }
        }

        veilEnabledPref = findPreference<SwitchPreference>(AquosPrefs.KEY_VEILVIEW_ENABLED)?.apply {
            isChecked = AquosPrefs.isVeilViewEnabled(ctx)
            setOnPreferenceChangeListener { _, newValue ->
                val enabled = newValue as Boolean
                AquosPrefs.setVeilViewEnabled(ctx, enabled)
                updateVeilControlsState(enabled)
                VeilViewTileService.requestUpdate(ctx)
                true
            }
        }

        veilPatternPref = findPreference<ListPreference>(AquosPrefs.KEY_VEILVIEW_PATTERN)?.apply {
            value = AquosPrefs.getVeilViewPattern(ctx).toString()
            summaryProvider = ListPreference.SimpleSummaryProvider.getInstance()
            setOnPreferenceChangeListener { _, newValue ->
                AquosPrefs.setVeilViewPattern(ctx, (newValue as String).toInt())
                true
            }
        }

        veilStrengthPref = findPreference<ListPreference>(AquosPrefs.KEY_VEILVIEW_STRENGTH)?.apply {
            value = AquosPrefs.getVeilViewStrength(ctx).toString()
            summaryProvider = ListPreference.SimpleSummaryProvider.getInstance()
            setOnPreferenceChangeListener { _, newValue ->
                AquosPrefs.setVeilViewStrength(ctx, (newValue as String).toInt())
                true
            }
        }

        updateVeilControlsState(AquosPrefs.isVeilViewEnabled(ctx))
    }

    override fun onResume() {
        super.onResume()
        val ctx = requireContext()
        refreshRatePref?.value = AquosPrefs.getRefreshMode(ctx)
        touchHighReportPref?.isChecked = AquosPrefs.isTouchHighReport(ctx)
        gloveModePref?.isChecked = AquosPrefs.isGloveMode(ctx)
        doubleTapPref?.isChecked = AquosPrefs.isDoubleTapWake(ctx)
        val homeGest = AquosPrefs.isHomeGestureEnabled(ctx)
        homeGesturePref?.isChecked = homeGest
        homeGestureHapticPref?.isChecked = AquosPrefs.isHomeGestureHapticEnabled(ctx)
        homeGestureHapticPref?.isEnabled = homeGest
        FingerprintNavHal.ensureSyncedAsync(homeGest)
        val veilOn = AquosPrefs.isVeilViewEnabled(ctx)
        veilEnabledPref?.isChecked = veilOn
        veilStrengthPref?.value = AquosPrefs.getVeilViewStrength(ctx).toString()
        updateVeilControlsState(veilOn)
        if (!veilOn) {
            val saved = AquosPrefs.getSavedNormalColorMode(ctx)
            Thread { DisplayColorHal.ensureNormalMode(saved) }.start()
        }
    }

    private fun updateVeilControlsState(enabled: Boolean) {
        veilPatternPref?.isEnabled = enabled
        veilStrengthPref?.isEnabled = enabled
    }
}
