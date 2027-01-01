package fr.dartist.supergallery;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.Application;
import android.content.Context;
import android.os.Build;
import android.os.Bundle;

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

    /**
     * Session déverrouillée dans ce processus (posé par MainActivity
     * après PIN/empreinte, ou d'emblée si le verrou est inactif).
     * Les écrans secondaires s'en servent pour ne pas s'ouvrir sans
     * passer par le verrou (0.7.1, lot 1).
     */
    public static volatile boolean sessionUnlocked = false;

    /** Activités started dans le processus principal. */
    private int startedActivities = 0;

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
            registerBackgroundTracking();
        }
    }

    /**
     * Arrière-plan applicatif (0.7.1, lot 1) : backgroundAt n'est
     * écrit que lorsque plus aucune activité n'est started, donc
     * jamais lors d'une navigation interne (visionneuse, éditeurs,
     * collage, sticker, feuille de partage de l'application… la
     * feuille système, elle, met bien l'application en arrière-plan).
     * Avant, chaque onPause armait le minuteur : plus de 30 s
     * d'édition fermaient la visionneuse et redemandaient le PIN.
     */
    private void registerBackgroundTracking() {
        registerActivityLifecycleCallbacks(
                new ActivityLifecycleCallbacks() {
            @Override public void onActivityCreated(Activity a,
                    Bundle state) { }
            @Override public void onActivityStarted(Activity a) {
                startedActivities++;
            }
            @Override public void onActivityResumed(Activity a) { }
            @Override public void onActivityPaused(Activity a) { }
            @Override public void onActivityStopped(Activity a) {
                startedActivities--;
                if (startedActivities <= 0) {
                    startedActivities = 0;
                    new Store(PixelleApplication.this)
                            .setBackgroundAt(System.currentTimeMillis());
                }
            }
            @Override public void onActivitySaveInstanceState(
                    Activity a, Bundle state) { }
            @Override public void onActivityDestroyed(Activity a) { }
        });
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
