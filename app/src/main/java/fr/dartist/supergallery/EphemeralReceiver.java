package fr.dartist.supergallery;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * Récepteur des Captures éphémères (0.7.0) : redémarrage du
 * téléphone, échéances de suppression, rappel mensuel, choix de
 * délai depuis la notification de repli.
 */
public class EphemeralReceiver extends BroadcastReceiver {

    @Override
    public void onReceive(Context context, Intent intent) {
        if (intent == null || intent.getAction() == null) return;
        String action = intent.getAction();
        EphemeralStore store = new EphemeralStore(context);
        switch (action) {
            case Intent.ACTION_BOOT_COMPLETED:
            case Intent.ACTION_MY_PACKAGE_REPLACED:
                // Reprise après redémarrage/mise à jour : échéances
                // passées traitées, alarmes réarmées, service relancé
                // s'il était activé.
                EphemeralEngine.processDue(context);
                EphemeralEngine.armAlarm(context);
                EphemeralEngine.armMonthlyReminder(context);
                if (store.enabled()) {
                    ScreenshotWatcherService.start(context);
                }
                break;
            case EphemeralEngine.ACTION_DUE:
                EphemeralEngine.processDue(context);
                break;
            case EphemeralEngine.ACTION_MONTHLY:
                if (store.monthlyReminder()) {
                    EphemeralEngine.notifyMonthly(context);
                    EphemeralEngine.armMonthlyReminder(context);
                }
                break;
            case EphemeralEngine.ACTION_CHOOSE: {
                String uri = intent.getStringExtra(EphemeralEngine.EXTRA_URI);
                long delay = intent.getLongExtra(
                        EphemeralEngine.EXTRA_DELAY_MIN,
                        EphemeralLogic.DEFAULT_DELAY_1_MIN);
                if (uri != null && !uri.isEmpty()) {
                    EphemeralEngine.scheduleUri(context, uri,
                            intent.getStringExtra("name"),
                            intent.getLongExtra("size", 0L), delay);
                }
                break;
            }
            default:
                break;
        }
    }
}
