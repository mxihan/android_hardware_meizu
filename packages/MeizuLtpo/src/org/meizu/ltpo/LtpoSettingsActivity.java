// SPDX-License-Identifier: Apache-2.0
package org.meizu.ltpo;

import android.app.Activity;
import android.app.AlertDialog;
import android.database.ContentObserver;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

public final class LtpoSettingsActivity extends Activity {
    private static final long POLL_INTERVAL_MS = 500L;

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ContentObserver observer = new ContentObserver(handler) {
        @Override
        public void onChange(boolean selfChange) {
            refreshUi();
        }
    };
    private final Runnable pollTask = new Runnable() {
        @Override
        public void run() {
            refreshTelemetry();
            handler.postDelayed(this, POLL_INTERVAL_MS);
        }
    };

    private AlertDialog dialog;
    private Switch ltpoSwitch;
    private TextView statusView;
    private TextView teRateView;
    private boolean updatingSwitch;
    private boolean observing;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        AlertDialog.Builder builder = new AlertDialog.Builder(this)
                .setTitle(R.string.ltpo_title)
                .setPositiveButton(android.R.string.ok, null);

        if (LtpoController.isAvailable()) {
            View content = LayoutInflater.from(this).inflate(R.layout.dialog_ltpo_settings, null);
            ltpoSwitch = content.findViewById(R.id.ltpo_switch);
            statusView = content.findViewById(R.id.ltpo_status);
            teRateView = content.findViewById(R.id.ltpo_te_rate);
            ltpoSwitch.setOnCheckedChangeListener((buttonView, isChecked) -> {
                if (updatingSwitch) {
                    return;
                }
                if (!LtpoController.setEnabled(this, isChecked)) {
                    Toast.makeText(this, R.string.ltpo_error, Toast.LENGTH_SHORT).show();
                }
                handler.postDelayed(this::refreshUi, 150L);
            });
            builder.setView(content);
        } else {
            builder.setMessage(R.string.ltpo_unavailable);
        }

        dialog = builder.create();
        dialog.setOnDismissListener(window -> finish());
        dialog.show();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (LtpoController.isAvailable()) {
            LtpoController.setDynamicTeMonitoring(true);
            registerObservers();
            refreshUi();
            handler.removeCallbacks(pollTask);
            handler.postDelayed(pollTask, POLL_INTERVAL_MS);
        }
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(pollTask);
        unregisterObservers();
        LtpoController.setDynamicTeMonitoring(false);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        unregisterObservers();
        LtpoController.setDynamicTeMonitoring(false);
        if (dialog != null) {
            dialog.setOnDismissListener(null);
            dialog.dismiss();
        }
        super.onDestroy();
    }

    private void registerObservers() {
        if (observing) {
            return;
        }
        getContentResolver().registerContentObserver(LtpoController.SUMMARY_URI, false, observer);
        getContentResolver().registerContentObserver(LtpoController.IS_CHECKED_URI, false,
                observer);
        getContentResolver().registerContentObserver(
                Settings.System.getUriFor(Settings.System.PEAK_REFRESH_RATE), false, observer);
        getContentResolver().registerContentObserver(
                Settings.System.getUriFor(Settings.System.MIN_REFRESH_RATE), false, observer);
        observing = true;
    }

    private void unregisterObservers() {
        if (!observing) {
            return;
        }
        getContentResolver().unregisterContentObserver(observer);
        observing = false;
    }

    private void refreshUi() {
        if (ltpoSwitch != null) {
            updatingSwitch = true;
            ltpoSwitch.setChecked(LtpoController.isEnabled());
            updatingSwitch = false;
        }
        refreshTelemetry();
    }

    private void refreshTelemetry() {
        if (statusView != null) {
            LtpoController.HardwareStatus status = LtpoController.readHardwareStatus();
            int modeHz = LtpoController.getCurrentDisplayRefreshRate(this);
            if (status == null) {
                statusView.setText(R.string.ltpo_unavailable);
            } else if (status.active) {
                statusView.setText(getString(R.string.ltpo_status_active, status.minFps, modeHz));
            } else {
                statusView.setText(getString(R.string.ltpo_status_inactive, status.minFps, modeHz));
            }
        }
        if (teRateView != null) {
            int teHz = LtpoController.readDynamicTeHz();
            if (teHz > 0) {
                teRateView.setText(getString(R.string.ltpo_te_live, teHz));
            } else {
                teRateView.setText(R.string.ltpo_te_unavailable);
            }
        }
    }
}
