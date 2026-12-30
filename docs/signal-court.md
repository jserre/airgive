# Signal court : rendre les receveurs visibles sur tous les appareils Apple

## Pourquoi

L'application Android émet le profil du receveur dans un seul message Bluetooth « étendu » d'environ 190 octets.
Constat du 4 décembre 2026 : un iPad Pro 11 pouces (iPadOS 26.7.3) annonce savoir lire ces messages,
entend plus de 17 000 signaux Bluetooth, mais ne lit aucun signal AirGive, alors que l'iPhone posé à côté voit le receveur.
La lecture des messages étendus n'est donc pas fiable sur les appareils Apple.

Tous les appareils Bluetooth lisent en revanche les messages « classiques » de 31 octets.
C'est trop court pour un profil, mais assez pour dire « un receveur AirGive est ici, voici l'empreinte de son profil ».
L'appareil Apple se connecte alors brièvement au téléphone du receveur pour lire le profil complet,
comme il le fait déjà pour la photo.

## Ce qui ne change pas

- Le message étendu actuel reste émis à l'identique. Les donneurs Android et les iPhone qui le lisent ne voient aucune différence.
- Le service photo (`7a1e0001-5c2b-4c8e-9a6f-0a1b2c3d4e5f`, caractéristique `7a1e0002-…`) garde son fonctionnement.
- Les donneurs Android ignorent le signal court : sa version (2) fait échouer `BeaconPayload.decode`, qui n'accepte que la version 1.

## Côté Android (receveur) : trois ajouts

### 1. Un second message, classique et connectable

Émis en même temps que le message étendu, seulement quand la diffusion étendue est utilisée
et que l'autorisation de connexion Bluetooth est accordée (`PhotoShare.hasConnect`).

| Réglage | Valeur |
|---|---|
| Mode | classique (`setLegacyMode(true)`) |
| Connectable | oui |
| Répond aux demandes d'information (« scannable ») | oui, avec une réponse vide : Android refuse un message classique connectable qui ne le serait pas |
| Intervalle, puissance | comme le message étendu |
| Nom de l'appareil, puissance d'émission dans le message | non |

Contenu : données « fabricant » `0xFFFF`, 7 octets.

| Octets | Valeur |
|---|---|
| 0 et 1 | `A`, `G` (0x41, 0x47) |
| 2 | 2 (version « signal court ») |
| 3 à 6 | empreinte du profil, poids fort en tête |

L'empreinte est le CRC-32 (`java.util.zip.CRC32`) des octets exacts du profil servi par connexion (point 2).
En diffusion étendue, ce sont les mêmes octets que ceux passés à `addManufacturerData` pour le message étendu.
Quand le profil change (don reçu, prénom, message, photo), l'empreinte change : il faut relancer ce second message
en même temps que le premier.

Si le téléphone refuse ce second message, on l'écrit dans le journal et on continue : le message étendu ne doit pas en souffrir.

### 2. Une caractéristique « profil » dans le service existant

| Réglage | Valeur |
|---|---|
| Service | `7a1e0001-5c2b-4c8e-9a6f-0a1b2c3d4e5f` (existant) |
| Caractéristique | `7a1e0003-5c2b-4c8e-9a6f-0a1b2c3d4e5f` (nouvelle) |
| Propriété | lecture seule (`PROPERTY_READ`, `PERMISSION_READ`), sans chiffrement ni appairage |
| Valeur | le profil au format `BeaconPayload.encode` : `AG`, version 1, champs séparés par 0x1F |
| Taille | 187 octets au plus, comme le message étendu |

Le profil dépasse la taille d'un paquet : l'appareil Apple le lit en plusieurs fois.
`onCharacteristicReadRequest` doit donc tenir compte du décalage (`offset`) : répondre avec les octets à partir de `offset`,
une réponse vide si `offset` vaut la taille, et `GATT_INVALID_OFFSET` au-delà.

### 3. Le service ouvert même sans photo

Aujourd'hui `PhotoServer` n'ouvre le service que si une photo existe. Il doit rester ouvert tant que le receveur est visible,
pour servir le profil. Un changement de profil (nouveau don) ne doit pas fermer et rouvrir le service : seule la valeur change.
Sans photo, la caractéristique photo peut rester présente ; personne ne la demande, car l'empreinte photo du profil est vide.

Le message étendu reste connectable seulement quand une photo est servie, comme aujourd'hui.

## Côté iPhone et iPad (donneur)

Fait dans `ios/App/BleScanner.swift` et `ios/Core/Sources/AirGiveCore/BeaconPayload.swift` (`ShortBeacon`).

1. Message étendu lu : comportement inchangé. L'appareil retient en plus l'empreinte du profil.
2. Signal court dont l'empreinte est connue : il compte comme un signal de cette personne (présence, distance). Aucune connexion.
3. Signal court dont l'empreinte est inconnue : connexion, lecture de la caractéristique profil, puis, dans la même connexion,
   téléchargement de la photo s'il y en a une et qu'elle n'est pas déjà en mémoire. Nouvel essai au plus toutes les 6 secondes.
4. Pendant la relecture qui suit un changement de profil, la personne reste à l'écran.

L'écran Diagnostic affiche deux compteurs de plus : « Signaux courts AirGive reçus » et « Profils lus par connexion ».

## Valeurs de contrôle

Les deux côtés doivent obtenir les mêmes empreintes.

- CRC-32 de `123456789` (9 caractères) : `0xCBF43926`.
- Profil `abc123`, lien `https://pay.lydia.me/l?t=XYZ` (compacté en `~XYZ`), prénom `Léa`, message `Merci`,
  dernier champ `3,100,1,1a2b,` : 39 octets, empreinte `0x90EDF22F`.
  Signal court correspondant : `41 47 02 90 ED F2 2F`.

## Limites connues

- Chaque appareil Apple qui ne lit pas le message étendu se connecte une fois par changement de profil.
  Après chaque connexion, l'application Android relance sa diffusion (comportement existant), soit environ 1,5 seconde de silence.
- Un téléphone Android sans diffusion étendue n'émet pas le signal court : il continue d'émettre le profil réduit de 24 octets.
- Versions qui portent ce chantier : Android 0.9.7 et iPhone 0.9.7 (build 3, TestFlight, 4 décembre 2026). L'essai sur l'iPad reste à faire.
