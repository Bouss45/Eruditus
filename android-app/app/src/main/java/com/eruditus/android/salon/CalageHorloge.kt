package com.eruditus.android.salon

/**
 * Le calage de l'horloge (D141, spec/ecrans.md § 18.4) : l'écart entre l'heure du serveur et
 * l'horloge monotone du téléphone (`elapsedRealtime`), mesuré à chaque réponse qui porte
 * `maintenant` et gardé sur **l'aller-retour le plus court** : le serveur a répondu vers le milieu,
 * à une demi-latence près. Les heures de l'horaire deviennent des instants de l'horloge monotone.
 * L'heure du téléphone n'est jamais lue : cette classe n'a aucune horloge, tout lui est donné.
 */
class CalageHorloge {
    private var plusCourtMs = Long.MAX_VALUE
    private var ecart = 0L // heure du serveur − horloge monotone

    /** Au moins une mesure est arrivée. */
    val calee: Boolean get() = plusCourtMs != Long.MAX_VALUE

    /**
     * Une réponse : la requête est partie à [envoyeMs] et la réponse arrivée à [recuMs] (horloge
     * monotone) ; le serveur y a mis [maintenantServeur]. Un aller-retour négatif est absurde : écarté.
     */
    fun mesurer(envoyeMs: Long, recuMs: Long, maintenantServeur: Long) {
        val allerRetour = recuMs - envoyeMs
        if (allerRetour < 0 || allerRetour >= plusCourtMs) return
        plusCourtMs = allerRetour
        ecart = maintenantServeur - (envoyeMs + allerRetour / 2)
    }

    /** L'instant de l'horloge monotone d'une heure du serveur (une heure de l'horaire). */
    fun instant(heureServeur: Long): Long = heureServeur - ecart

    /** L'heure du serveur à un instant de l'horloge monotone. */
    fun heureServeur(instant: Long): Long = instant + ecart
}
