package fr.levente.dxlight.system;

import java.util.Optional;

/**
 * Accès minimal à la ruche HKEY_CURRENT_USER du registre Windows (aucun droit administrateur requis).
 * Les chemins de clé sont relatifs à HKEY_CURRENT_USER, par exemple {@code Software\Microsoft\...}.
 */
interface Registry {

    Optional<String> readString(String key, String name);

    Optional<byte[]> readBinary(String key, String name);

    /** Supprime une valeur ; ne fait rien si elle n'existe pas. */
    void deleteValue(String key, String name);
}
