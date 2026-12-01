// SPDX-License-Identifier: Apache-2.0
package org.meizu.ltpo;

import android.content.ContentResolver;
import android.content.Context;
import android.hardware.display.DisplayManager;
import android.net.Uri;
import android.os.SystemProperties;
import android.provider.Settings;
import android.util.Log;
import android.view.Display;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

final class LtpoController {
    static final String AUTHORITY = "org.meizu.ltpo.settings";
    static final String PREFERENCE_KEY = "meizu_ltpo_vrr";
    static final Uri SUMMARY_URI = Uri.parse(
            "content://" + AUTHORITY + "/getDynamicSummary/" + PREFERENCE_KEY);
    static final Uri IS_CHECKED_URI = Uri.parse(
            "content://" + AUTHORITY + "/isChecked/" + PREFERENCE_KEY);

    private static final String TAG = "MeizuLtpo";
    private static final String PROPERTY_LTPO_VRR = "persist.sys.meizu.ltpo_vrr";
    private static final String PROPERTY_DYNAMIC_TE = "sys.meizu.dynamic_te_monitor";
    private static final Path ADFR_NODE = Paths.get("/sys/kernel/display_drivers/adfr_minfps");
    private static final Path DYNAMIC_TE_NODE = Paths.get("/sys/kernel/display_drivers/dynamic_te");
    private static final int DEFAULT_FALLBACK_PEAK_HZ = 120;

    static final class HardwareStatus {
        final boolean active;
        final int minFps;

        HardwareStatus(boolean active, int minFps) {
            this.active = active;
            this.minFps = minFps;
        }
    }

    private LtpoController() {
    }

    static boolean isAvailable() {
        return Files.isReadable(ADFR_NODE);
    }

    static boolean isEnabled() {
        return !"0".equals(SystemProperties.get(PROPERTY_LTPO_VRR, "1"));
    }

    static boolean setEnabled(Context context, boolean enable) {
        if (!isAvailable()) {
            return false;
        }

        String previousValue = SystemProperties.get(PROPERTY_LTPO_VRR, "1");
        try {
            SystemProperties.set(PROPERTY_LTPO_VRR, enable ? "1" : "0");
        } catch (RuntimeException exception) {
            Log.w(TAG, "Failed to update " + PROPERTY_LTPO_VRR, exception);
            return false;
        }

        ContentResolver resolver = context.getContentResolver();
        float targetMinRefreshRate = enable ? 0f : (float) getPeakRefreshRate(context);
        try {
            Settings.System.putFloat(resolver, Settings.System.MIN_REFRESH_RATE,
                    targetMinRefreshRate);
        } catch (RuntimeException exception) {
            Log.w(TAG, "Failed to update MIN_REFRESH_RATE", exception);
            try {
                SystemProperties.set(PROPERTY_LTPO_VRR, previousValue);
            } catch (RuntimeException restoreException) {
                Log.w(TAG, "Failed to restore " + PROPERTY_LTPO_VRR, restoreException);
            }
            return false;
        }

        resolver.notifyChange(SUMMARY_URI, null);
        resolver.notifyChange(IS_CHECKED_URI, null);
        return true;
    }

    static void setDynamicTeMonitoring(boolean enable) {
        if (!Files.isReadable(DYNAMIC_TE_NODE)) {
            return;
        }
        try {
            SystemProperties.set(PROPERTY_DYNAMIC_TE, enable ? "1" : "0");
        } catch (RuntimeException exception) {
            Log.w(TAG, "Failed to update " + PROPERTY_DYNAMIC_TE, exception);
        }
    }

    static HardwareStatus readHardwareStatus() {
        if (!Files.isReadable(ADFR_NODE)) {
            return null;
        }
        try {
            String raw = Files.readString(ADFR_NODE, StandardCharsets.US_ASCII).trim();
            boolean active = false;
            int minFps = 0;
            for (String token : raw.split("\\s+")) {
                if (token.startsWith("display_panel_adfr_is_support=")) {
                    active = Integer.parseInt(token.substring(token.indexOf('=') + 1)) != 0;
                } else if (token.startsWith("minfps=")) {
                    minFps = Integer.parseInt(token.substring(token.indexOf('=') + 1));
                }
            }
            return new HardwareStatus(active, minFps);
        } catch (IOException | NumberFormatException exception) {
            Log.w(TAG, "Failed to parse " + ADFR_NODE, exception);
            return null;
        }
    }

    static int readDynamicTeHz() {
        if (!Files.isReadable(DYNAMIC_TE_NODE)) {
            return -1;
        }
        try {
            String raw = Files.readString(DYNAMIC_TE_NODE, StandardCharsets.US_ASCII).trim();
            return Integer.parseInt(raw);
        } catch (IOException | NumberFormatException exception) {
            return -1;
        }
    }

    static int getPeakRefreshRate(Context context) {
        List<Integer> supportedRates = getSupportedRefreshRates(context);
        int defaultPeak = context.getResources().getInteger(
                com.android.internal.R.integer.config_defaultPeakRefreshRate);
        if (defaultPeak <= 0) {
            defaultPeak = supportedRates.isEmpty()
                    ? DEFAULT_FALLBACK_PEAK_HZ
                    : supportedRates.get(supportedRates.size() - 1);
        }

        int configuredPeak = Math.round(Settings.System.getFloat(
                context.getContentResolver(), Settings.System.PEAK_REFRESH_RATE,
                (float) defaultPeak));
        if (supportedRates.isEmpty()) {
            return configuredPeak > 0 ? configuredPeak : defaultPeak;
        }

        int minSupported = supportedRates.get(0);
        int maxSupported = supportedRates.get(supportedRates.size() - 1);
        if (configuredPeak < minSupported) {
            return maxSupported;
        }
        int matched = minSupported;
        for (int candidate : supportedRates) {
            if (candidate > configuredPeak) {
                break;
            }
            matched = candidate;
        }
        return matched;
    }

    static int getMinRefreshRate(Context context) {
        return Math.round(Settings.System.getFloat(
                context.getContentResolver(), Settings.System.MIN_REFRESH_RATE, 0f));
    }

    static int getCurrentDisplayRefreshRate(Context context) {
        Display display = getDefaultDisplay(context);
        if (display == null || display.getMode() == null) {
            return getPeakRefreshRate(context);
        }
        return Math.round(display.getMode().getRefreshRate());
    }

    static String buildSummary(Context context) {
        if (!isAvailable()) {
            return context.getString(R.string.ltpo_unavailable);
        }

        int peakHz = getPeakRefreshRate(context);
        if (!isEnabled()) {
            return context.getString(R.string.ltpo_summary_off, peakHz);
        }
        if (peakHz == 90) {
            return context.getString(R.string.ltpo_summary_on_90hz);
        }
        int minHz = getMinRefreshRate(context);
        if (minHz > 0) {
            return context.getString(R.string.ltpo_summary_on_system_locked, peakHz, minHz);
        }
        return context.getString(R.string.ltpo_summary_on, peakHz);
    }

    private static Display getDefaultDisplay(Context context) {
        DisplayManager displayManager = context.getSystemService(DisplayManager.class);
        return displayManager != null ? displayManager.getDisplay(Display.DEFAULT_DISPLAY) : null;
    }

    private static List<Integer> getSupportedRefreshRates(Context context) {
        Display display = getDefaultDisplay(context);
        if (display == null) {
            return Collections.emptyList();
        }
        List<Integer> rates = new ArrayList<>();
        for (Display.Mode mode : display.getSupportedModes()) {
            int rate = Math.round(mode.getRefreshRate());
            if (!rates.contains(rate)) {
                rates.add(rate);
            }
        }
        Collections.sort(rates);
        return rates;
    }
}
