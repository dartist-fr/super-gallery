package fr.dartist.supergallery;

/**
 * Logique pure du verrou d'application (0.7.1, lot 1).
 * L'arrière-plan est détecté au niveau de toute l'application par
 * PixelleApplication (compteur d'activités started) : ouvrir un
 * éditeur, la visionneuse ou un collage ne compte plus comme un
 * arrière-plan. Le délai de grâce ne court qu'à partir du moment où
 * plus aucune activité Pixelle n'est visible.
 */
public final class AppLockLogic {

    /** Délai de grâce avant de redemander le PIN, en millisecondes. */
    public static final long GRACE_MS = 30_000L;

    private AppLockLogic() { }

    /** Le verrou doit-il se refermer maintenant ? */
    public static boolean expired(boolean lockEnabled, boolean hasPin,
                                  long backgroundAt, long now) {
        return lockEnabled && hasPin && backgroundAt > 0
                && now - backgroundAt > GRACE_MS;
    }

    /**
     * Un écran secondaire (éditeur, collage, sticker) doit-il se
     * fermer au retour au premier plan ? Oui si le délai est dépassé,
     * ou si la session n'a jamais été déverrouillée dans ce processus
     * (entrée directe, par exemple depuis la fenêtre captures) alors
     * que le verrou est actif.
     */
    public static boolean secondaryMustClose(boolean lockEnabled,
            boolean hasPin, boolean sessionUnlocked,
            long backgroundAt, long now) {
        if (!lockEnabled || !hasPin) return false;
        if (!sessionUnlocked) return true;
        return expired(true, true, backgroundAt, now);
    }
}
