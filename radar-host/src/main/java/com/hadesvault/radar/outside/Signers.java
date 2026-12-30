/*
 * Copyright 2026 Prasad Madusanka <prasadmupwork@gmail.com>
 * SPDX-License-Identifier: Apache-2.0
 */
package com.hadesvault.radar.outside;

import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;

/** Reads who has signed an installed app. */
final class Signers {
    private Signers() {
    }

    /** @return the fingerprint for {@link Approvals}, or null when the app is not there or cannot be read */
    @SuppressWarnings("deprecation")
    static String print(PackageManager m, String app) {
        try {
            Signature[] all;
            if (Build.VERSION.SDK_INT >= 28) {
                PackageInfo p = m.getPackageInfo(app, PackageManager.GET_SIGNING_CERTIFICATES);
                // Only the present signers, not older ones: after a change of the key the user is asked again.
                all = p.signingInfo == null ? null : p.signingInfo.getApkContentsSigners();
            } else {
                all = m.getPackageInfo(app, PackageManager.GET_SIGNATURES).signatures;
            }
            if (all == null) return null;
            byte[][] raw = new byte[all.length][];
            for (int i = 0; i < raw.length; i++) raw[i] = all[i].toByteArray();
            return Approvals.print(raw);
        } catch (PackageManager.NameNotFoundException | RuntimeException e) {
            return null; // Unknown is not approved.
        }
    }
}
