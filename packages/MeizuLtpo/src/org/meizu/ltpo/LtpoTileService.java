// SPDX-License-Identifier: Apache-2.0
package org.meizu.ltpo;

import android.database.ContentObserver;
import android.graphics.drawable.Icon;
import android.os.Handler;
import android.os.Looper;
import android.provider.Settings;
import android.service.quicksettings.Tile;
import android.service.quicksettings.TileService;
import android.widget.Toast;

public final class LtpoTileService extends TileService {
    private final ContentObserver observer = new ContentObserver(
            new Handler(Looper.getMainLooper())) {
        @Override
        public void onChange(boolean selfChange) {
            refreshTile();
        }
    };
    private boolean listening;

    @Override
    public void onStartListening() {
        super.onStartListening();
        if (!listening) {
            getContentResolver().registerContentObserver(LtpoController.SUMMARY_URI, false,
                    observer);
            getContentResolver().registerContentObserver(LtpoController.IS_CHECKED_URI, false,
                    observer);
            getContentResolver().registerContentObserver(
                    Settings.System.getUriFor(Settings.System.PEAK_REFRESH_RATE), false, observer);
            getContentResolver().registerContentObserver(
                    Settings.System.getUriFor(Settings.System.MIN_REFRESH_RATE), false, observer);
            listening = true;
        }
        refreshTile();
    }

    @Override
    public void onStopListening() {
        stopObserving();
        super.onStopListening();
    }

    @Override
    public void onClick() {
        super.onClick();
        boolean nextState = !LtpoController.isEnabled();
        if (!LtpoController.setEnabled(this, nextState)) {
            Toast.makeText(this, R.string.ltpo_error, Toast.LENGTH_SHORT).show();
        }
        refreshTile();
    }

    @Override
    public void onDestroy() {
        stopObserving();
        super.onDestroy();
    }

    private void stopObserving() {
        if (listening) {
            getContentResolver().unregisterContentObserver(observer);
            listening = false;
        }
    }

    private void refreshTile() {
        Tile tile = getQsTile();
        if (tile == null) {
            return;
        }

        tile.setLabel(getString(R.string.ltpo_tile_label));
        tile.setIcon(Icon.createWithResource(this, R.drawable.ic_ltpo_vrr));
        if (!LtpoController.isAvailable()) {
            tile.setState(Tile.STATE_UNAVAILABLE);
            tile.setSubtitle(null);
            tile.updateTile();
            return;
        }

        int peakHz = LtpoController.getPeakRefreshRate(this);
        if (LtpoController.isEnabled()) {
            tile.setState(Tile.STATE_ACTIVE);
            tile.setSubtitle(peakHz == 90
                    ? getString(R.string.ltpo_tile_fixed, peakHz)
                    : getString(R.string.ltpo_tile_range, peakHz));
        } else {
            tile.setState(Tile.STATE_INACTIVE);
            tile.setSubtitle(getString(R.string.ltpo_tile_fixed, peakHz));
        }
        tile.updateTile();
    }
}
