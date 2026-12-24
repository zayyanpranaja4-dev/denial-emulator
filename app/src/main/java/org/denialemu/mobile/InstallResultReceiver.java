package org.denialemu.mobile;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageInstaller;
import android.widget.Toast;

/** Receives the result of the in-app update install (PackageInstaller). */
public class InstallResultReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context context, Intent intent) {
        int status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE);
        if (status == PackageInstaller.STATUS_PENDING_USER_ACTION) {
            Intent confirm = intent.getParcelableExtra(Intent.EXTRA_INTENT);
            if (confirm != null) {
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
                context.startActivity(confirm);
            }
        } else if (status == PackageInstaller.STATUS_SUCCESS) {
            Toast.makeText(context, S.t("Updated. Reopen the app.", "Berhasil diperbarui. Buka lagi aplikasinya."),
                    Toast.LENGTH_LONG).show();
        } else {
            String msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE);
            String hint = status == PackageInstaller.STATUS_FAILURE_CONFLICT
                    ? S.t("This build uses a different signing key. Uninstall the app once, then install the new APK.",
                    "APK ini memakai kunci tanda tangan berbeda. Copot aplikasi sekali, lalu pasang APK baru.")
                    : (msg == null ? "" : msg);
            Toast.makeText(context, S.t("Update failed. ", "Pembaruan gagal. ") + hint, Toast.LENGTH_LONG).show();
        }
    }
}
