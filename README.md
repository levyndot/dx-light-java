# DX Light Java

Pilote Java indépendant pour le rétroéclairage d'écran USB **"pc_sync_backlight"** vendu avec le logiciel *DX Light* (Robobloq / Dongguan DaXian).

Il remplace DX Light pour l'usage courant (synchro écran, couleur fixe, extinction), avec une architecture pensée pour ajouter facilement ses propres fonctionnalités.

> ⚠️ Fermez DX Light (et retirez-le du démarrage automatique) avant de lancer ce programme : les deux logiciels se disputeraient la lampe.

## Matériel ciblé

| Élément | Valeur |
|---|---|
| USB | HID, VID `0x1A86`, PID `0xFE07`, interface 0, fabricant `ROBOBLOQ` |
| Modèle | `000609` – pc_sync_backlight |
| Firmware testé | 1.8.2 |
| LED | 92 = 2 × (29 + 17), écran 27" |

## Prérequis et compilation

- JDK 21
- Maven 3.9+

```bat
cd C:\dev\projects\dx-light-java
mvn clean verify
```

Le JAR exécutable (dépendances incluses) est produit dans `target\dx-light.jar`.

## Utilisation

```bat
REM Icône dans la zone de notification (mode normal)
javaw -jar target\dx-light.jar

REM Ligne de commande
java -jar target\dx-light.jar info
java -jar target\dx-light.jar color #FF8800
java -jar target\dx-light.jar off
java -jar target\dx-light.jar chase     & REM allume les LED une par une
java -jar target\dx-light.jar sync      & REM synchro écran sans interface
```

Menu de l'icône : synchro écran (double-clic pour basculer), couleur fixe, luminosité, éteindre, test de disposition, configuration, informations.

La lampe est **reconnectée automatiquement** après une mise en veille ou un débranchement (vérification toutes les 3 s).

## Premier lancement : vérifier la disposition

1. Menu **Tester la disposition des LED**.
2. Attendu : 1re LED **blanche**, bord haut **rouge**, droite **verte**, bas **bleu**, gauche **jaune**.
3. Si ça ne correspond pas, ouvrez la configuration et ajustez `layout.start` (coin où se trouve le connecteur, vu de face), `layout.direction` ou `layout.offset`, puis **Recharger la configuration**.

La commande `chase` aide aussi à repérer le sens du ruban : la LED n° 1 s'allume en rouge.

## Configuration

Fichier : `%APPDATA%\dx-light-java\config.properties` (créé au premier lancement, éditable à la main).

| Clé | Défaut | Rôle |
|---|---|---|
| `layout.top/right/bottom/left` | 29/17/29/17 | LED par bord (`bottom=0` si le ruban ne couvre que 3 côtés) |
| `layout.start` | `BOTTOM_LEFT` | coin de départ du ruban |
| `layout.direction` | `CLOCKWISE` | sens de pose, vu de face |
| `layout.offset` | 0 | décalage si le ruban ne commence pas pile au coin |
| `layout.depth` | 0.12 | profondeur de la zone d'écran analysée par LED |
| `sync.display` | -1 | écran à suivre (-1 = écran principal, sinon index listé dans le log) |
| `sync.capture` | `AUTO` | méthode de capture : `AUTO` (DXGI, puis GDI, puis Robot), `DXGI`, `GDI`, `ROBOT` |
| `sync.fps` | 30 | images capturées par seconde |
| `sync.maxSendFps` | 30 | images envoyées à la lampe par seconde, au plus : au-delà, la lampe mélange les trames (couleurs parasites) |
| `sync.maxSegments` | 48 | plages de couleur max par image : au-delà, la lampe sature et se bloque |
| `sync.smoothing` | 0.3 | inertie des transitions (0 = instantané, 0.9 = très doux) |
| `color.brightness` | 1.0 | luminosité logicielle |
| `color.saturation` | 1.2 | renforce les couleurs |
| `color.blackThreshold` | 15 | si le canal le plus fort est à ce niveau ou en dessous, la LED s'éteint |
| `color.darkFade` | 30 | au-dessus du seuil, la LED remonte progressivement sur cette plage (pas de saut brutal) |
| `color.gamma` | 2.2 | correction de perception : les zones sombres restent sombres sur les LED (1.0 = désactivé, 2.5-2.8 = encore plus éteint) |
| `color.powerLimit` | `true` | plafonne R+G+B à 255 par LED |
| `color.wireOrder` | `RGB` | ordre des canaux du ruban |
| `static.color` | `#0000FF` | couleur du mode fixe |
| `startup.mode` | `SYNC` | mode au démarrage (`SYNC`, `STATIC`, `OFF`, `DAYLIGHT`) |

> `color.powerLimit` reproduit la protection du logiciel d'origine : 92 LED en blanc pur demandent bien plus que ce qu'un port USB peut fournir. Ne le désactivez qu'avec une alimentation adaptée (ou une luminosité réduite).

## Mode « lumière du jour »

Menu **Lumière du jour** : la bande suit la course du soleil, à la manière de f.lux, mais en reproduisant la couleur du ciel. Nuit bleue, aube orangée en bas et bleutée en haut, blanc en journée, coucher doré puis orangé, crépuscule violet, et retour au bleu de la nuit.

- Les heures de lever, de midi solaire et de coucher sont **calculées localement** chaque jour (algorithme NOAA, précis à la minute près), à partir de `daylight.latitude` et `daylight.longitude`. Pas besoin d'Internet, et les horaires suivent les saisons.
- Les couleurs se règlent avec `daylight.keyframes`, une liste de points clés `moment=horizon/ciel` séparés par `;` :
  - `moment` : `lever`, `midi` ou `coucher`, avec un décalage en minutes (`lever-20`, `coucher+30`), ou une heure fixe (`22:30`) ;
  - `horizon` : couleur du bas de l'écran ; `/ciel` (optionnel) : couleur du haut. Les côtés font le dégradé entre les deux.
- Entre deux points clés, les couleurs passent progressivement de l'une à l'autre.
- Menu **Aperçu de la journée (24 s)** : déroule minuit → minuit en 24 secondes, pour régler les couleurs sans attendre.
- Une erreur de saisie dans les points clés n'empêche pas l'application de démarrer : la journée par défaut est utilisée et une notification indique l'erreur.

```properties
daylight.latitude=46.6
daylight.longitude=2.4
daylight.keyframes=lever-60=#0A1030 ; \
    lever-20=#E0603A/#2A3C8C ; \
    lever+30=#FFA060/#7FA0E0 ; \
    lever+150=#FFFFFF ; \
    coucher-150=#FFFFFF ; \
    coucher-60=#FFC080 ; \
    coucher-10=#FF7A30/#C05030 ; \
    coucher+30=#802050/#202A70 ; \
    coucher+75=#0A1030
```

## Architecture

```
fr.levente.dxlight
├── DxLightApp          lanceur (zone de notification / ligne de commande)
├── LightController     mode actif, connexion et reconnexion automatique
├── protocol            trames binaires (RB / SC), checksum, infos lampe
├── device              transport HID (hid4java) et API haut niveau de la lampe
├── color               Rgb, ordre des fils, chaîne de traitement des couleurs
├── sync                disposition des LED, capture d'écran, lissage, moteur de synchro
├── daylight            calcul solaire, points clés de la journée, moteur « lumière du jour »
├── config              configuration persistée (.properties)
└── ui                  icône et menu de la zone de notification
```

Pour ajouter une fonctionnalité, passez par `LightController`. Une API REST (Quarkus, par exemple) ou une autre interface n'a besoin que de lui.

## Protocole (résumé)

Rapports HID de 64 octets, identifiant de rapport 0. Les trames plus longues sont découpées en plusieurs rapports.

**Trame de commande `RB`**

```
'R' 'B' | longueur totale (1 o) | id message (1..254) | commande | paramètres… | checksum
checksum = somme de tous les octets précédents mod 256
```

La réponse de la lampe reprend l'en-tête `RB` et le même id message (octet 3).

**Trame de synchro `SC`** (firmware > 1.0.2)

```
'S' 'C' | longueur (2 o, big-endian) | id message | 0x80 | segments… | checksum
```

**Segment** (5 octets) : `début, R, G, B, fin`. Indices de LED à partir de 1, bornes incluses ; `fin = 254` signifie « jusqu'au bout du ruban ».

| Code | Commande | Paramètres |
|---|---|---|
| 0x82 | lire les infos | → réponse : modèle [5..7], écran [8], nb LED [11], UUID [12..19], firmware [21..23] |
| 0x85 | effet intégré | type, index |
| 0x86 | couleurs par plages | segments |
| 0x87 | luminosité | 0..100 |
| 0x89 | extinction auto | 2 octets |
| 0x8A | vitesse d'effet | 0..100 |
| 0x8B | sensibilité micro | 0..100 |
| 0x93 | (envoyé après lecture des infos) | 0 |
| 0x97 | éteindre | — |
| 0x98 | niveau sonore du PC | index effet, niveau 0..100 |
| 0xF1 | notification lampe → PC | octet 6 = état synchro |

## Limites connues / pistes d'évolution

- Capture d'écran : **DXGI Desktop Duplication** par défaut (réduction de l'image sur la carte graphique, seule une vignette ~240×135 est lue). Repli automatique sur GDI (~70 ms par image en 4K) puis `java.awt.Robot`. Les vidéos protégées par DRM peuvent apparaître noires. Les écrans pivotés ne sont pas gérés par DXGI (repli sur GDI).
- Le bord bas capte la barre des tâches : on pourrait l'ignorer ou la masquer.
- Les effets intégrés (0x85) sont exposés tels quels (`setEffect(type, index)`) ; leur catalogue reste à explorer.
- Pas encore de lancement automatique au démarrage de Windows (un raccourci vers `dx-light.bat` dans `shell:startup` suffit en attendant).

## Mention

Implémentation indépendante, écrite à partir du protocole observé pour assurer l'interopérabilité avec la lampe. Aucun code du logiciel d'origine n'est repris.
