package fr.levente.dxlight.ui;

import fr.levente.dxlight.LightController;
import fr.levente.dxlight.color.Rgb;
import fr.levente.dxlight.config.AppConfig;
import fr.levente.dxlight.config.ConfigStore;
import fr.levente.dxlight.sync.RobotScreenSampler;
import fr.levente.dxlight.system.Autostart;

import javax.swing.JColorChooser;
import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import java.awt.AWTException;
import java.awt.CheckboxMenuItem;
import java.awt.Color;
import java.awt.Desktop;
import java.awt.Graphics2D;
import java.awt.Image;
import java.awt.Menu;
import java.awt.MenuItem;
import java.awt.PopupMenu;
import java.awt.RenderingHints;
import java.awt.SystemTray;
import java.awt.TrayIcon;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.net.URI;
import java.util.List;

/**
 * Icône dans la zone de notification Windows, avec un menu pour piloter la lampe.
 */
public final class TrayApp {

    private static final int[] BRIGHTNESS_STEPS = {100, 75, 50, 25, 10};

    private final LightController controller;
    private final ConfigStore store;
    private final Autostart autostart;
    private final URI interfaceUrl;
    private final Runnable shutdown;
    private final CheckboxMenuItem syncItem = new CheckboxMenuItem("Synchro écran");
    private final CheckboxMenuItem autostartItem = new CheckboxMenuItem("Démarrer avec Windows");
    private TrayIcon trayIcon;

    /**
     * @param interfaceUrl adresse de l'interface web (ouverte par double-clic sur l'icône)
     * @param shutdown     arrêt complet de l'application (serveur, lampe)
     */
    public TrayApp(LightController controller, ConfigStore store, Autostart autostart, URI interfaceUrl,
                   Runnable shutdown) {
        this.controller = controller;
        this.store = store;
        this.autostart = autostart;
        this.interfaceUrl = interfaceUrl;
        this.shutdown = shutdown;
    }

    public void show() throws AWTException {
        if (!SystemTray.isSupported()) {
            throw new IllegalStateException("La zone de notification n'est pas disponible sur ce système");
        }
        trayIcon = new TrayIcon(createIcon(), "DX Light Java", buildMenu());
        trayIcon.setImageAutoSize(true);
        trayIcon.addActionListener(e -> openInterface());
        trayIcon.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override
            public void mousePressed(java.awt.event.MouseEvent e) {
                refresh(); // coches à jour si l'interface web a changé quelque chose entre-temps
            }
        });
        SystemTray.getSystemTray().add(trayIcon);
        refresh();
        if (!store.warnings().isEmpty()) {
            trayIcon.displayMessage("Configuration", String.join("\n", store.warnings()), TrayIcon.MessageType.WARNING);
        }
    }

    private PopupMenu buildMenu() {
        PopupMenu menu = new PopupMenu();

        MenuItem open = item("Ouvrir l'interface", this::openInterface);
        open.setFont(new java.awt.Font(java.awt.Font.DIALOG, java.awt.Font.BOLD, 12));
        menu.add(open);
        menu.addSeparator();
        syncItem.addItemListener(e -> toggleSync());
        menu.add(syncItem);
        menu.add(item("Couleur fixe…", this::chooseColor));
        menu.add(item("Lumière du jour", controller::startDaylight));
        menu.add(item("Aperçu de la journée (24 s)", this::previewDaylight));

        Menu brightness = new Menu("Luminosité");
        for (int step : BRIGHTNESS_STEPS) {
            brightness.add(item(step + " %", () -> controller.setBrightness(step / 100.0)));
        }
        menu.add(brightness);

        Menu displays = new Menu("Écran suivi");
        displays.add(item("Écran principal (auto)", () -> controller.setDisplay(AppConfig.PRIMARY_DISPLAY)));
        List<String> descriptions = RobotScreenSampler.describeDisplays();
        for (int i = 0; i < descriptions.size(); i++) {
            int index = i;
            displays.add(item(descriptions.get(i), () -> controller.setDisplay(index)));
        }
        menu.add(displays);

        menu.add(item("Éteindre", controller::turnOff));
        menu.addSeparator();
        menu.add(item("Tester la disposition des LED", this::layoutTest));
        menu.add(item("Ouvrir la configuration", this::openConfig));
        menu.add(item("Recharger la configuration", this::reloadConfig));
        menu.add(item("Retenir ce mode au démarrage", controller::rememberCurrentModeAtStartup));
        autostartItem.setEnabled(autostart.isSupported());
        autostartItem.addItemListener(e -> runSafely(() -> autostart.setEnabled(autostartItem.getState())));
        menu.add(autostartItem);
        menu.add(item("Informations lampe", this::showInfo));
        menu.addSeparator();
        menu.add(item("Quitter", this::quit));
        return menu;
    }

    private MenuItem item(String label, Runnable action) {
        MenuItem item = new MenuItem(label);
        item.addActionListener(e -> runSafely(action));
        return item;
    }

    private void toggleSync() {
        runSafely(() -> {
            if (controller.mode() == LightController.Mode.SYNC) {
                controller.showStaticColor(controller.config().staticColor());
            } else {
                controller.startSync();
            }
        });
    }

    private void chooseColor() {
        SwingUtilities.invokeLater(() -> {
            Rgb current = controller.config().staticColor();
            Color chosen = JColorChooser.showDialog(null, "Couleur fixe", new Color(current.r(), current.g(), current.b()));
            if (chosen != null) {
                runSafely(() -> controller.showStaticColor(new Rgb(chosen.getRed(), chosen.getGreen(), chosen.getBlue())));
            }
        });
    }

    private void layoutTest() {
        controller.showLayoutTest();
        trayIcon.displayMessage("Test de disposition",
                "1re LED : blanc · haut : rouge · droite : vert · bas : bleu · gauche : jaune.\n"
                        + "Si ça ne correspond pas, ajustez layout.start / layout.direction.",
                TrayIcon.MessageType.INFO);
    }

    private void reloadConfig() {
        controller.reloadConfig();
        List<String> problems = store.warnings();
        if (!problems.isEmpty()) {
            trayIcon.displayMessage("Configuration", String.join("\n", problems), TrayIcon.MessageType.WARNING);
        }
    }

    private void previewDaylight() {
        controller.previewDaylight();
        trayIcon.displayMessage("Aperçu de la journée",
                "Minuit → minuit en 24 s, puis retour à l'heure réelle.", TrayIcon.MessageType.INFO);
    }

    private void openConfig() {
        try {
            Desktop.getDesktop().open(store.file().toFile());
        } catch (IOException | UnsupportedOperationException e) {
            notifyError("Ouvrez le fichier manuellement : " + store.file());
        }
    }

    private void showInfo() {
        String text = controller.deviceInfo()
                .map(i -> "Modèle : " + i.modelId() + "\nFirmware : " + i.firmwareVersion() + "\nLED : " + i.lampsAmount()
                        + "\nÉcran : " + i.displaySize() + "\"\nUUID : " + i.uuid())
                .orElse("Lampe non connectée");
        SwingUtilities.invokeLater(() -> JOptionPane.showMessageDialog(null, text, "DX Light Java",
                JOptionPane.INFORMATION_MESSAGE));
    }

    /** Ouvre l'interface web dans le navigateur par défaut. */
    public void openInterface() {
        try {
            Desktop.getDesktop().browse(interfaceUrl);
        } catch (IOException | UnsupportedOperationException e) {
            notifyError("Ouvrez l'interface à l'adresse " + interfaceUrl);
        }
    }

    /** Retire l'icône (appelé à l'arrêt de l'application). */
    public void remove() {
        if (trayIcon != null) {
            SystemTray.getSystemTray().remove(trayIcon);
        }
    }

    private void quit() {
        shutdown.run();
    }

    private void runSafely(Runnable action) {
        try {
            action.run();
        } catch (RuntimeException e) {
            notifyError(e.getMessage());
        } finally {
            refresh();
        }
    }

    private void refresh() {
        syncItem.setState(controller.mode() == LightController.Mode.SYNC);
        autostartItem.setState(isAutostartEnabled());
        if (trayIcon != null) {
            trayIcon.setToolTip("DX Light Java – " + switch (controller.mode()) {
                case SYNC -> "synchro écran";
                case STATIC -> "couleur fixe";
                case OFF -> "éteint";
                case LAYOUT_TEST -> "test de disposition";
                case DAYLIGHT -> "lumière du jour";
            });
        }
    }

    /** L'état peut aussi changer depuis l'interface web ou le Gestionnaire des tâches : on relit le registre. */
    private boolean isAutostartEnabled() {
        try {
            return autostart.isEnabled();
        } catch (IllegalStateException e) {
            return false;
        }
    }

    private void notifyError(String message) {
        if (trayIcon != null) {
            trayIcon.displayMessage("DX Light Java", message, TrayIcon.MessageType.ERROR);
        }
    }

    /** Icône dessinée en code : un anneau dégradé, pour ne dépendre d'aucune ressource. */
    private static Image createIcon() {
        int size = 64;
        BufferedImage img = new BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        for (int angle = 0; angle < 360; angle += 30) {
            g.setColor(Color.getHSBColor(angle / 360f, 0.9f, 1f));
            g.fillArc(4, 4, size - 8, size - 8, angle, 31);
        }
        g.setColor(new Color(30, 30, 30));
        g.fillOval(18, 18, size - 36, size - 36);
        g.dispose();
        return img;
    }
}
