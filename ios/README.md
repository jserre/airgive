# AirGive pour iPhone (donneur)

Version iPhone d'AirGive, réservée aux personnes qui donnent. Elle repère en Bluetooth les personnes
rendues visibles par l'application Android, propose 1, 2 ou 5 €, puis ouvre leur page de paiement Lydia.
Pour recevoir des dons, il faut l'application Android.

Comme sur Android : aucun serveur, aucun compte, et l'app ne touche jamais à l'argent.

## Où en est-on

- Le code compile sur un Mac de GitHub et les écrans ont été vérifiés dans le simulateur, en mode démo.
- À surveiller : dans le simulateur, très lent, de GitHub, l'écran du choix du montant met beaucoup plus de temps
  que les autres à s'afficher la première fois (plus de 40 secondes, contre moins de 20). Il finit par s'afficher
  correctement. À mesurer sur un vrai iPhone avant de chercher à l'alléger.
- **Rien n'a encore été essayé sur un vrai iPhone.** Le simulateur n'a pas de Bluetooth.
- Point à vérifier en premier sur un vrai iPhone : l'application Android émet en « diffusion étendue »
  (Bluetooth 5, environ 190 octets). Il n'est pas certain qu'un iPhone lise ce signal. L'écran
  Paramètres > Diagnostic affiche ce que l'iPhone entend réellement, pour trancher.

## Organisation

| Dossier ou fichier | Rôle |
|---|---|
| `Core/` | Le cœur, sans écran ni Bluetooth : décodage du signal, lien Lydia, règle de confirmation, distances. Testé automatiquement. Doit rester identique à `BeaconPayload.kt` et `LydiaLink.kt` côté Android. |
| `App/` | L'application : recherche Bluetooth, téléchargement de la photo, écrans. |
| `project.yml` | Description du projet Xcode. Le projet lui-même est fabriqué par XcodeGen au moment de compiler. |
| `Info.plist` | Réglages de l'app, dont le texte affiché lors de la demande d'autorisation Bluetooth. |

## Compiler sans Mac

Le fichier `.github/workflows/ios.yml` lance les tests du cœur sur Linux à chaque modification de ce dossier.
La compilation sur un Mac de GitHub ne se lance qu'à la main (onglet Actions, « iOS », « Run workflow »),
avec une case à cocher pour obtenir des captures d'écran du simulateur.

Les minutes sont comptées. Le forfait du compte inclut 2 000 minutes par mois, et une minute de Mac en
consomme dix : cela fait 200 minutes de Mac par mois au plus, tous projets confondus (relevé le 2 décembre 2026,
1 820 minutes déjà consommées ce jour-là). Une compilation seule prend environ 5 minutes de Mac, un envoi vers
TestFlight environ 4, une compilation avec captures environ 20.
La compilation tourne sur un Mac Intel : le 1er décembre 2026, les Mac Apple Silicon de GitHub étaient saturés.

## Envoi vers TestFlight

L'app est déclarée chez Apple depuis le 1er décembre 2026, dans le compte de l'organisation eduPad
(équipe `U36XC26FD6`) : identifiant `app.airgive`, fiche « AirGive » dans App Store Connect (numéro 6841558524).
Le vendeur affiché sur l'App Store serait donc « eduPad » : à décider avant une mise en ligne publique.

Le fichier `.github/workflows/ios-testflight.yml` signe l'app et l'envoie vers TestFlight. Il se lance à la main
(onglet Actions, « iOS TestFlight », « Run workflow »). Premier envoi réussi le 1er décembre 2026 (version 0.1.0, build 1, environ 4 minutes de Mac).

## Ce qui manque avant un essai sur iPhone

La clé API App Store Connect (« GitHub AirGive », rôle Admin) est rangée dans trois secrets du dépôt :
`ASC_KEY_ID`, `ASC_ISSUER_ID`, `ASC_KEY_P8`.

1. Le groupe de testeurs internes « Famille » existe dans TestFlight. Une testeuse a été invitée le 2 décembre 2026 :
   elle doit accepter l'e-mail d'Apple avant de pouvoir être ajoutée au groupe.
2. Un iPhone, pour installer l'app depuis TestFlight et la tester face à un téléphone Android « Visible ».

## Avant une publication sur l'App Store

Textes de la fiche, questionnaire de confidentialité et notes pour l'examen : `docs/app-store/fiche.md` (brouillon).

## Différences voulues avec l'application Android

- Donneur uniquement : pas de mode « Je reçois ».
- La page Lydia s'ouvre par-dessus l'app, dans le navigateur du téléphone. La recherche Bluetooth continue
  pendant le paiement, ce qui permet de confirmer le don sans notification.
- Une seule autorisation demandée : le Bluetooth.
- Le journal technique ne contient ni prénom, ni lien, ni photo des personnes détectées.
- En mode démo, aucune page de paiement ne s'ouvre : la confirmation est simulée.
- Le mode démo s'active par un interrupteur visible dans les Paramètres, alors qu'Android le cache
  (7 touches sur le numéro de version, puis un code). Apple interdit les fonctions cachées ou non documentées
  (règle 2.3.1 des règles de l'App Store) : l'interrupteur visible évite ce motif de refus.
