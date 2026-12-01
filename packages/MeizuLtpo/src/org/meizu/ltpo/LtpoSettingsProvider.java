// SPDX-License-Identifier: Apache-2.0
package org.meizu.ltpo;

import android.Manifest;
import android.content.ContentProvider;
import android.content.ContentValues;
import android.database.Cursor;
import android.net.Uri;
import android.os.Bundle;

public final class LtpoSettingsProvider extends ContentProvider {
    private static final String METHOD_GET_DYNAMIC_SUMMARY = "getDynamicSummary";
    private static final String METHOD_IS_CHECKED = "isChecked";
    private static final String METHOD_ON_CHECKED_CHANGED = "onCheckedChanged";
    private static final String EXTRA_SUMMARY = "com.android.settings.summary";
    private static final String EXTRA_CHECKED_STATE = "checked_state";
    private static final String EXTRA_SET_CHECKED_ERROR = "set_checked_error";
    private static final String EXTRA_SET_CHECKED_ERROR_MESSAGE = "set_checked_error_message";

    @Override
    public boolean onCreate() {
        return true;
    }

    @Override
    public Bundle call(String method, String arg, Bundle extras) {
        getContext().enforceCallingOrSelfPermission(Manifest.permission.WRITE_SECURE_SETTINGS,
                "Accessing LTPO refresh rate settings requires a system settings client");

        Bundle result = new Bundle();
        if (METHOD_GET_DYNAMIC_SUMMARY.equals(method)) {
            result.putString(EXTRA_SUMMARY, LtpoController.buildSummary(getContext()));
            return result;
        }
        if (METHOD_IS_CHECKED.equals(method)) {
            result.putBoolean(EXTRA_CHECKED_STATE,
                    LtpoController.isAvailable() && LtpoController.isEnabled());
            return result;
        }
        if (METHOD_ON_CHECKED_CHANGED.equals(method)) {
            boolean checked = extras != null && extras.getBoolean(EXTRA_CHECKED_STATE, false);
            boolean updated = LtpoController.setEnabled(getContext(), checked);
            result.putBoolean(EXTRA_SET_CHECKED_ERROR, !updated);
            if (!updated) {
                result.putString(EXTRA_SET_CHECKED_ERROR_MESSAGE, getContext().getString(
                        LtpoController.isAvailable() ? R.string.ltpo_error
                                : R.string.ltpo_unavailable));
            }
            return result;
        }
        return null;
    }

    @Override
    public Cursor query(Uri uri, String[] projection, String selection, String[] selectionArgs,
            String sortOrder) {
        return null;
    }

    @Override
    public String getType(Uri uri) {
        return null;
    }

    @Override
    public Uri insert(Uri uri, ContentValues values) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int delete(Uri uri, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException();
    }

    @Override
    public int update(Uri uri, ContentValues values, String selection, String[] selectionArgs) {
        throw new UnsupportedOperationException();
    }
}
