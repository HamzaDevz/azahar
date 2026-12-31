# Compatibilité Odin 3 : Azahar (3DS)

Notre propre liste de compatibilité, tenue d'après nos tests sur l'AYN Odin 3 (Snapdragon 8 Elite, Adreno 830) avec notre build de la branche `odin3`. Chaque test met à jour la ligne du jeu : statut, mesure, date et commit testé.

Autres émulateurs : [Eden (Switch)](https://github.com/HamzaDevz/eden/blob/odin3/ODIN3_COMPAT.md) · [Azahar (3DS)](https://github.com/HamzaDevz/azahar/blob/odin3/ODIN3_COMPAT.md) · [Dolphin (GC/Wii)](https://github.com/HamzaDevz/dolphin/blob/odin3/ODIN3_COMPAT.md) · [Cemu (Wii U)](https://github.com/HamzaDevz/Cemu/blob/odin3/ODIN3_COMPAT.md) · [Vita3K (Vita)](https://github.com/HamzaDevz/Vita3K/blob/odin3/ODIN3_COMPAT.md) · [aPS3e (PS3)](https://github.com/HamzaDevz/aps3e/blob/odin3/ODIN3_COMPAT.md) · [Bachata S4 (PS4)](https://github.com/HamzaDevz/bachata-s4/blob/odin3/ODIN3_COMPAT.md) · [xemu (Xbox)](https://github.com/HamzaDevz/xemu/blob/odin3/ODIN3_COMPAT.md)

## Échelle

| Statut | Sens |
|---|---|
| 🟢 Parfait | vu en partie, plein régime, aucun défaut vu |
| 🔵 Jouable | vu en partie, défauts mineurs |
| 🟡 Problèmes | vu en partie, défauts gênants (fps, graphismes, son) |
| 🟠 Menus/intro | démarre, pas encore vu en partie |
| 🔴 Ne marche pas | crash, écran noir ou blocage |
| ⚪ Non testé | présent sur la console, jamais lancé |

## Comment on teste

Paquet `org.azahar_emu.azahar.odin3`, lancé depuis ES-DE (règle `AZAHAR-ODIN3`) ou par adb. Notre build écrit chaque seconde `AzaharPerf: fps=… speed=… frame_ms=…` dans logcat quand l'overlay est coupé ; « fps » compte les soumissions GSP, la vraie cadence du jeu. Le banc lance le jeu, appuie sur A à l'aveugle et mesure environ 75 s : il voit le titre et l'intro, pas encore une partie. Depuis le 2026-10-22, le banc commun odin3-lab (`emus/azahar/`, local) rejoue aussi chaque test dans une VM qui simule la console, image par image.

Config globale (`config.ini`) : Vulkan, `async_shader_compilation = 1`, grand écran à gauche et écran tactile à droite (`layout_option = 2`, paysage forcé), œil droit coupé. Le premier lancement d'un jeu compile ses shaders ; au second (cache `shaders/vulkan/transferable/`), les saccades disparaissent presque.

## Jeux

Mesure : fps médian, vitesse moyenne (1,00 = plein régime) et vitesse minimale sur une seconde.

| Jeu | Statut | Vu jusqu'à | Mesure | Notes | Testé le | Build |
|---|---|---|---|---|---|---|
| Captain Toad: Treasure Tracker | 🟠 Menus/intro | titre, intro | 30 fps, vitesse 1,00, min 0,95 | 30 fps natifs | 2026-10-18 | 2fc8920e9 |
| Legend of Zelda: A Link Between Worlds | 🟠 Menus/intro | titre | 60 fps, vitesse 0,96, min 0,64 | banc bloqué à la saisie du nom : 10 s mesurées seulement | 2026-10-18 | 2fc8920e9 |
| Legend of Zelda: Majora's Mask 3D (EU) | 🟠 Menus/intro | titre | 29 fps, vitesse 0,89, min 0,20 ; avec le pack HD, sur la télé : 59,5 images présentées/s sur 4 s (SurfaceFlinger) | 7 s mesurées seulement, à refaire ; pack HD Henriko 3.0b (1080p) dans `load/textures/0004000000125600` (dossier USA 125500 renommé), textures fines vues sur la télé, menus en français | 2026-12-22 | 9cd2258bd |
| Legend of Zelda: Ocarina of Time 3D | 🟠 Menus/intro | titre, intro | 30 fps, vitesse 0,99, min 0,48 | 30 fps natifs ; pack HD Henriko 6.0d (1080p) dans `load/textures/0004000000033600` (dossier 33500 renommé) : le titre affiche le logo « 4K » du pack, « Appuyez sur START » en français ; fps avec le pack pas encore mesurés | 2026-12-22 | 9cd2258bd |
| Legend of Zelda: Tri Force Heroes | 🟠 Menus/intro | titre, intro | 60 fps, vitesse 0,99, min 0,60 | | 2026-10-18 | 2fc8920e9 |
| Luigi's Mansion | 🟠 Menus/intro | titre, intro | 30 fps, vitesse 0,99, min 0,47 (cache chaud) | à froid vitesse 0,95, min 0,23 | 2026-10-18 | 011e5df1b |
| Luigi's Mansion 2 | 🟠 Menus/intro | titre, intro | 60 fps, vitesse 1,00 (min 0,97) en 1x par jeu (`config/custom/0004000000076500.ini`) | sur la télé, la résolution auto donne 3x : vitesse 0,50 (gpu_ms 26, le GPU reste à 660 MHz) ; 2x 0,78 ; 3x avec le GPU figé à 1100 MHz 0,82 ; rendre l'œil droit ne change rien | 2026-12-20 | 9cd2258bd |
| Mario & Luigi: Dream Team Bros. | 🟠 Menus/intro | titre, intro | 30 fps, vitesse 0,99, min 0,47 | 30 fps natifs | 2026-10-18 | 2fc8920e9 |
| Mario & Luigi: Paper Jam Bros. | 🟠 Menus/intro | titre, intro | 30 fps, vitesse 1,00, min 0,99 (cache chaud) | à froid vitesse 0,95, min 0,23 ; pack « 4x Texture Pack » zillaHD (52 889 textures) dans `load/textures/0004000000132800` (dossier USA 132700 renommé) : logo et Paper Mario nets sur la télé, titre en français ; fps avec le pack pas encore mesurés | 2026-12-22 | 9cd2258bd |
| Mario & Luigi: Superstar Saga + Bowser's Minions | 🟠 Menus/intro | titre, intro | 60 fps, vitesse 0,98, min 0,17 | à-coups au premier lancement (cache froid) | 2026-10-18 | 2fc8920e9 |
| Mario Kart 7 (EU) | 🟠 Menus/intro | titre, intro | 60 fps, vitesse 0,99, min 0,87 | pack « Texture Enhanced » Kusen Tek dans `load/textures/0004000000030700` (dossier USA 30800 renommé) : illustration du titre nette sur la télé, menus en français ; fps avec le pack pas encore mesurés, course non vue | 2026-12-22 | 9cd2258bd |
| Mario Party: Star Rush | 🟠 Menus/intro | titre, intro | 30 fps, vitesse 0,99, min 0,52 | 30 fps natifs | 2026-10-18 | 2fc8920e9 |
| Mario Party: The Top 100 | 🟠 Menus/intro | titre | 30 fps, vitesse 0,98, min 0,77 | 11 s mesurées seulement | 2026-10-18 | 2fc8920e9 |
| Mario Tennis Open | 🟠 Menus/intro | titre | 30 fps, vitesse 0,97, min 0,73 | 11 s mesurées seulement | 2026-10-18 | 2fc8920e9 |
| New Super Mario Bros. 2 | 🟠 Menus/intro | titre, intro | 60 fps, vitesse 0,99, min 0,64 | | 2026-10-18 | 2fc8920e9 |
| Paper Mario: Sticker Star | 🟠 Menus/intro | titre, intro | 30 fps, vitesse 1,00, min 0,72 | 30 fps natifs | 2026-10-18 | 2fc8920e9 |
| Super Mario 3D Land | 🟠 Menus/intro | titre, démo d'attraction (3000 images) ; niveaux 1-1 et 1-2 | 12/12 après la fusion amont 8a4f2cbe3 : 59-60 présentations/s sur 50 s, du titre au premier niveau, manette auto-mappée qui répond ; avant : 59-60 présentations/s sur 50 s, 0 image perdue, deux runs ; revérifié avec ccf92fef5 (sauvegarde d'état à Select+Start) : 59-60, mêmes images ; 30/12 après la fusion amont : 59,9 fps avant comme après, images lentes 0,2 à 0,5 % des deux côtés, même image | banc odin3-lab validé : la VM rend les mêmes images, décalées de 50 à 70 images (démarrage plus lent sur la console) ; une nouvelle partie bloque au sélecteur de Mii (aucun Mii dans la NAND) ; le jeu demande le micro au lancement (accordé) ; Select+Start garde la partie, elle reprend au même endroit, état de la version d'avant repris ; lancé par ES-DE ; 30/12 : deux crashs après une longue pause (file du micro jamais bornée), corrigés par 222dc7007 ; 31/12 : huit minutes en pause micro actif, reprise, choix de fichier, sortie par Select+Start, aucun crash, mémoire stable pendant la pause | 2026-12-31 | 222dc7007 |
| Super Smash Bros. for Nintendo 3DS (EU) | 🟠 Menus/intro | titre, intro | 60 fps, vitesse 0,99, min 0,80 | | 2026-10-18 | 2fc8920e9 |
| Monster Hunter 4 Ultimate (EU) | 🔵 Jouable | ville de Val Habar, promenade ; quête en forêt (zones 3, 4, 5, 6) | 5x par jeu (`config/custom/0004000000126100.ini`) : 5,8 W et 54 °C, contre 10,6 W et 81 °C en 8x au même endroit ; en 8x : 59,8 fps en moyenne sur 15 s de marche, pire seconde 59,0 (marche pas remesurée en 5x) ; 30/12 après la fusion amont : camp de la forêt en 5x, 59,8 fps avant comme après, images lentes 0,3 à 1,0 % (avant 0,4 à 0,9 %), 52-54 °C, même image | décor cassé en Vulkan (étal rayé, surfaces noires) corrigé : vertex input perdu par le pilote Qualcomm (bb631a4b7) ; image double due à l'anticrénelage 2D du jeu, coupé dans Azahar au-dessus de 1x (2aa69054f) ; MSAA x4 : 47 fps ; pack HD jM5557 ; barre de vie, noms et objets qui disparaissaient en quête (zone 5) : code de triche d'une autre version resté dans l'état sauvé, code du jeu remis au chargement (1afc62b30), vu sur le Mac (lavapipe, 1x, 6 trajets sur 6 sans défaut avec la partie concernée), puis sur l'Odin en 8x : même état sauvé, zone 5 puis zone 3, tout l'affichage présent ; lancement (reprise de l'état, pack HD) : 36 s → 3 s, liste des fichiers du pack gardée (e3189e621), 4 lancements sur 4, fichiers déjà en mémoire ; images perdues au passage d'une zone à l'autre : processeur 3DS trop lent, `cpu_clock_percentage = 200` par jeu, tenu à la reprise d'un état depuis a4ed19f87 : pire seconde 50-52 fps à 100 % (3 passages), 54-57 fps à 200 % (4 passages) ; reste un accroc à la première entrée dans une zone (code du jeu à compiler, envoi des textures HD) ; en ligne : choisir « Multijoueur en ligne » dans le jeu ouvre la liste des salons publics (les serveurs Nintendo sont fermés), le salon choisi est rejoint seul les fois suivantes, puis « Multijoueur local » ; vu sur l'Odin avec un salon privé, Grand-Salle à deux par le Wi-Fi vue des deux côtés, quête à deux et vrai salon public pas essayés ; plantage au lancement en portable corrigé (a097b00b5) ; Select+Start garde la partie et ferme l'appli en 1,2 s ; état de la version d'avant repris | 2026-12-30 | 8aeadb902 |
| `ctr-amhp.cci` (CTR-P-AMHP, 00040000000B1D00) | ⚪ Non testé | | | probablement Monster Hunter 3 Ultimate (EU) | | |

Aucun crash sur l'ensemble du banc. Prochaine étape : jouer chaque titre en partie (manette ou `input` adb) pour passer de 🟠 à un vrai statut.
