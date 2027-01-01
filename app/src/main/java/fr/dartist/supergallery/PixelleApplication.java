package fr.dartist.supergallery;

import android.app.ActivityManager;
import android.app.Application;
import android.content.Context;
import android.os.Build;

/**
 * Point d'entrée processus (0.6.1) : le journal de crash est installé
 * dès l'attachement du processus, avant les providers et les écrans,
 * dans le processus principal comme dans le processus détourage
 * (:sticker). Avant, il n'était installé que dans les activités :
 * un crash tôt (provider ML Kit, service) ou natif ne laissait rien.
 * Au démarrage du processus principal, un marqueur détourage resté
 * en place est converti en entrée de journal.
 */
public class PixelleApplication extends Application {

    @Override
    protected void attachBaseContext(Context base) {
        super.attachBaseContext(base);
        CrashLog.install(base);
    }

    @Override
    public void onCreate() {
        super.onCreate();
        CrashLog.install(this);
        if (isMainProcess()) {
            CrashLog.checkStaleStickerMarker(this);
        }
    }

    private boolean isMainProcess() {
        try {
            String process = Build.VERSION.SDK_INT >= 28
                    ? Application.getProcessName() : null;
            if (process == null) {
                ActivityManager manager = (ActivityManager)
                        getSystemService(ACTIVITY_SERVICE);
                int pid = android.os.Process.myPid();
                if (manager != null) {
                    for (ActivityManager.RunningAppProcessInfo info
                            : manager.getRunningAppProcesses()) {
                        if (info.pid == pid) {
                            process = info.processName;
                            break;
                        }
                    }
                }
            }
            return process == null || process.equals(getPackageName());
        } catch (Throwable ignored) {
            return true;
        }
    }
}
