package fr.levente.dxlight.system;

import java.nio.file.Path;

/** Écrit un raccourci Windows (.lnk). */
interface ShortcutWriter {

    /**
     * @param iconPath fichier .ico ou .exe dont prendre l'icône ; {@code null} pour l'icône du programme lancé
     */
    void write(Path shortcut, LaunchCommand launch, String description, Path iconPath);
}
