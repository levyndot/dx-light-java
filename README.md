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

Rien d'autre : Maven télécharge lui-même Node.js (dans `frontend/node`) pour compiler l'interface Angular.

```bat
cd C:\dev\projects\dx-light-java
mvn clean package
```

Le JAR exécutable (dépendances et interface incluses) est produit dans `target\dx-light.jar`.
Pour recompiler seulement le Java : `mvn package -DskipFrontend` (garde l'interface déjà construite dans `target`).

### Exe autonome (sans Java installé)

```bat
package-exe.bat
```

Produit `target\dist\DX Light Java\DX Light Java.exe`, avec son propre Java embarqué (~60 Mo). Le dossier `DX Light Java` peut être copié où vous voulez.

L'exe n'est pas signé : sur un poste protégé (AppLocker, règles Defender, Contrôle intelligent des applications), Windows peut refuser de le lancer avec le message « Windows ne parvient pas à accéder au périphérique, au chemin d'accès ou au fichier spécifié ». Utilisez alors `DX Light Java.bat`, placé à côté : il lance la même application avec le `javaw.exe` embarqué, signé par l'éditeur du JDK.

### Publier une release

Les releases sont construites par GitHub Actions (`.github/workflows/release.yml`) :

1. mettez la version dans `pom.xml` (ex. `<version>0.2.0</version>`) et, si vous le souhaitez, les notes dans `docs/releases/v0.2.0.md` ;
2. commitez, puis poussez un tag du même numéro :

```powershell
git tag v0.2.0
git push origin v0.2.0
```

GitHub compile et teste le projet sur Windows, construit le dossier autonome, puis publie la release avec `DX-Light-Java-0.2.0-windows.zip` (à dézipper et lancer, aucun Java requis), `dx-light-0.2.0.jar` et les sources. Le build échoue si le tag ne correspond pas à la version du pom.

## Utilisation

Lancez `dx-light.bat` (ou l'exe) : l'icône apparaît dans la zone de notification et **l'interface s'ouvre dans le navigateur** (`http://localhost:7979`). Un double-clic sur l'icône la rouvre.

**Démarrer avec Windows** : case à cocher dans l'écran Configuration et dans le menu de l'icône. L'application crée un raccourci « DX Light Java » (avec son icône) dans le dossier Démarrage de l'utilisateur (`shell:startup`, sans droits administrateur) ; elle sera relancée à l'ouverture de session avec `--no-ui`, dans le mode de démarrage choisi. Le raccourci apparaît sous ce nom dans le Gestionnaire des tâches (onglet « Applications de démarrage ») ; si vous le désactivez là, l'interface l'affiche comme désactivé. Le raccourci est réécrit à chaque lancement : il suit l'application si elle change d'emplacement. Une ancienne entrée de la clé `Run` (première version de l'option) est convertie automatiquement.

| Écran | Contenu |
|---|---|
| Accueil | mode (synchro, lumière du jour, couleur fixe, éteint), luminosité, couleur fixe, aperçu des LED en direct, état de la lampe |
| Lumière du jour | frise de 24 h (ciel et horizon), points clés déplaçables à la souris, couleurs, coordonnées (ou « Utiliser ma position »), aperçu 24 s |
| Synchro & couleurs | écran suivi, méthode de capture, cadences, lissage, gamma, seuil de noir, saturation… appliqués immédiatement |
| Disposition | schéma du ruban, coin de départ, sens, LED par bord, test sur la bande |
| Configuration | mode au démarrage, édition du fichier brut (vérifiée avant enregistrement), rechargement, journal, quitter |

Options de lancement :

```bat
dx-light.bat --no-ui      & REM icône seule, sans ouvrir le navigateur (utilisé par le démarrage avec Windows)
dx-light.bat info         & REM informations de la lampe
dx-light.bat color #FF8800
dx-light.bat off
dx-light.bat chase        & REM allume les LED une par une
dx-light.bat sync         & REM synchro écran sans interface
```

Le port se change avec `-Ddxlight.port=8080`. Si l'application est déjà lancée, une seconde exécution ouvre simplement son interface.

### API REST

L'interface s'appuie sur une API locale (serveur HTTP du JDK, aucune dépendance), utilisable aussi en script :

| Route | Rôle |
|---|---|
| `GET /api/status` | mode, lampe, horaires solaires du jour |
| `POST /api/mode` `{"mode":"SYNC"}` | change de mode (`SYNC`, `STATIC`, `OFF`, `DAYLIGHT`, `LAYOUT_TEST`) |
| `GET` / `PUT /api/config` | configuration complète en JSON (un `PUT` partiel ne modifie que les valeurs fournies) |
| `POST /api/config/reload` | relit le fichier |
| `GET` / `PUT /api/config/raw` | fichier brut (validé avant écriture) |
| `GET /api/leds/stream` | couleurs des LED en direct (Server-Sent Events) |
| `GET /api/sun?lat=&lon=&date=` | lever, midi solaire, coucher |
| `POST /api/daylight/preview` | aperçu de la journée en 24 s |
| `GET` / `PUT /api/autostart` | démarrage avec Windows (`{enabled}`) |
| `GET /api/logs`, `GET /api/displays`, `GET /api/layout`, `POST /api/quit` | journal, écrans, positions des LED, arrêt |

Sécurité : écoute uniquement sur `127.0.0.1`, refus des requêtes dont l'en-tête `Host` n'est pas local, et en-tête `X-DxLight: 1` obligatoire pour toute modification (un site web tiers ne peut pas l'ajouter).

```bat
curl -X POST -H "X-DxLight: 1" -d "{\"mode\":\"DAYLIGHT\"}" http://localhost:7979/api/mode
```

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
├── api                 API REST, JSON, service de l'interface web
└── ui                  icône et menu de la zone de notification

frontend/               interface Angular (standalone, signals, SCSS), compilée par Maven dans le jar
```

Pour ajouter une fonctionnalité, passez par `LightController` : la zone de notification, la ligne de commande et l'API REST ne font que l'appeler.

Développement de l'interface : lancez l'application, puis `cd frontend` et `npm start` ; `ng serve` relaie `/api` vers `localhost:7979` (voir `proxy.conf.json`).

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

## Mention

Implémentation indépendante, écrite à partir du protocole observé pour assurer l'interopérabilité avec la lampe. Aucun code du logiciel d'origine n'est repris.

DX Light et Robobloq sont des marques de leurs propriétaires respectifs ; ce projet n'est ni affilié à ces sociétés ni approuvé par elles.

## Licence

Distribué sous licence [MIT](LICENSE) : vous pouvez utiliser, modifier, forker et redistribuer ce code, y compris dans un projet commercial, à condition de conserver la mention de copyright et le texte de la licence. Le logiciel est fourni sans garantie.

Les contributions (issues, pull requests) sont les bienvenues.
